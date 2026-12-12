"""Importa respaldos MPAZ con asociaciones explícitas de curso y alumno."""
import argparse
from getpass import getpass
from http.cookiejar import CookieJar
import json
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import build_opener, HTTPCookieProcessor, Request
from uuid import UUID, uuid5


def leer(ruta):
    return json.loads(ruta.read_text(encoding="utf-8"))


def preparar(respaldo, mapa):
    if (respaldo.get("formato"), respaldo.get("version")) != ("mpazpro-respaldo-actividad", 1):
        raise ValueError("Formato de respaldo no admitido")
    curso_local = str(respaldo["cursoLocalId"])
    curso_servidor = int(mapa["cursos"][curso_local])
    if curso_servidor < 1:
        raise ValueError("El curso de destino debe ser positivo")
    pregunta = respaldo["actividad"]
    clave = uuid5(UUID(mapa["origen"]), f"{curso_local}/{pregunta['idLocal']}")
    actividad = {"cursoId": curso_servidor}
    for campo in ("asignaturaId", "titulo", "instrucciones", "pregunta",
                  "respuestaCorrecta", "maxIntentos", "explicacion", "pista"):
        actividad[campo] = pregunta[campo]
    for letra, alternativa in zip("ABCD", pregunta["alternativas"], strict=True):
        actividad[f"alternativa{letra}"] = alternativa

    grupos = {}
    destinos = {}
    for intento in respaldo["intentos"]:
        estudiante = str(intento["estudianteLocalId"])
        identidad = str(UUID(mapa["alumnos"][curso_local][estudiante]))
        if destinos.setdefault(identidad, estudiante) != estudiante:
            raise ValueError("Dos alumnos locales apuntan a la misma identidad")
        grupos.setdefault(identidad, []).append({
            campo: intento[campo] for campo in ("numero", "respuestaElegida", "creadaEn")
        })
    for historial in grupos.values():
        historial.sort(key=lambda intento: intento["numero"])
        if [i["numero"] for i in historial] != list(range(1, len(historial) + 1)):
            raise ValueError("El historial contiene números repetidos o intentos faltantes")
        if len(historial) > actividad["maxIntentos"]:
            raise ValueError("El historial supera los intentos permitidos")
    return curso_servidor, str(clave), actividad, grupos


def solicitar(cliente, base, ruta, datos, clave=None):
    cabeceras = {"Content-Type": "application/json", "Accept": "application/json"}
    if clave is not None:
        cabeceras["Idempotency-Key"] = clave
    peticion = Request(base + ruta, data=json.dumps(datos).encode("utf-8"),
                       headers=cabeceras, method="POST")
    try:
        with cliente.open(peticion, timeout=180) as respuesta:
            contenido = respuesta.read()
            return json.loads(contenido) if contenido else None
    except HTTPError as error:
        raise ValueError(f"Spring rechazó la operación con HTTP {error.code}") from error


def ejecutar():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("carpeta", type=Path, help="Carpeta con los respaldos de actividad")
    parser.add_argument("asociaciones", type=Path, help="Archivo local con asociaciones verificadas")
    parser.add_argument("--url", help="URL HTTPS de Spring con aula-sincronizada habilitada")
    opciones = parser.parse_args()
    mapa = leer(opciones.asociaciones)
    rutas = sorted(ruta for ruta in opciones.carpeta.glob("MPAZ-actividad-*.json") if ruta.is_file())
    if not rutas:
        raise ValueError("No hay archivos MPAZ-actividad-*.json")
    if len({ruta.name.split(".json")[0] for ruta in rutas}) != len(rutas):
        raise ValueError("Hay respaldos duplicados")
    trabajos = [preparar(leer(ruta), mapa) for ruta in rutas]
    if len({clave for _, clave, _, _ in trabajos}) != len(trabajos):
        raise ValueError("Hay más de un archivo para la misma actividad de origen")

    print(f"Respaldos verificados: {len(trabajos)}.", flush=True)
    if not opciones.url:
        return
    destino = urlsplit(opciones.url)
    if (destino.scheme != "https" or not destino.hostname or destino.username or destino.password
            or destino.query or destino.fragment or destino.path not in ("", "/")):
        raise ValueError("Usa la URL base HTTPS de Spring")
    base = opciones.url.rstrip("/")
    cliente = build_opener(HTTPCookieProcessor(CookieJar()))
    correo = input("Correo docente: ").strip()
    credenciales = {"correo": correo, "clave": getpass("Contraseña docente: ")}
    solicitar(cliente, base, "/api/docentes/sesion/login", credenciales)
    for curso, clave, actividad, grupos in trabajos:
        prefijo = f"/api/docentes/cursos/{curso}"
        publicacion = solicitar(cliente, base, prefijo + "/publicaciones", actividad, clave)
        pendientes = 0
        for identidad, intentos in grupos.items():
            datos = {"actividadId": publicacion["actividadId"], "intentos": intentos,
                     "maxIntentos": actividad["maxIntentos"],
                     "respuestaCorrecta": actividad["respuestaCorrecta"]}
            resultado = solicitar(cliente, base, f"{prefijo}/alumnos/{identidad}/historial", datos)
            pendientes += resultado["intentosConfirmados"]
        print(f"Actividad remota {publicacion['actividadId']}: {pendientes} intentos confirmados.")
    solicitar(cliente, base, "/api/docentes/sesion/logout", {})


if __name__ == "__main__":
    try:
        ejecutar()
    except (ValueError, KeyError, TypeError, OSError, URLError) as error:
        raise SystemExit(f"Importación detenida: {error}")
