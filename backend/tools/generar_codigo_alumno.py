"""Genera un código de acceso personal para un alumno de un curso remoto."""
import argparse
from getpass import getpass
from http.cookiejar import CookieJar
import json
from pathlib import Path
import secrets
from urllib.parse import urlsplit
from urllib.request import build_opener, HTTPCookieProcessor

from importar_intentos import solicitar


def ejecutar():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("url")
    parser.add_argument("curso", type=int)
    parser.add_argument("archivo", type=Path, help="Archivo privado para guardar el código")
    argumentos = parser.parse_args()
    destino = urlsplit(argumentos.url)
    if (destino.scheme != "https" or not destino.hostname or destino.username or destino.password
            or destino.query or destino.fragment or destino.path not in ("", "/")):
        raise ValueError("Usa la URL base HTTPS de Spring")
    if argumentos.curso < 1:
        raise ValueError("El curso debe ser positivo")

    base = argumentos.url.rstrip("/")
    if argumentos.archivo.exists():
        registro = json.loads(argumentos.archivo.read_text(encoding="utf-8"))
        if registro["curso"] != argumentos.curso or registro["url"] != base:
            raise ValueError("El archivo ya está asociado a otro curso o servidor")
    else:
        registro = {"curso": argumentos.curso, "url": base, "codigo": secrets.token_hex(32)}
        with argumentos.archivo.open("x", encoding="utf-8") as salida:
            json.dump(registro, salida, indent=2)

    cliente = build_opener(HTTPCookieProcessor(CookieJar()))
    credenciales = {"correo": input("Correo docente: ").strip(), "clave": getpass("Contraseña docente: ")}
    solicitar(cliente, base, "/api/docentes/sesion/login", credenciales)
    alumno = solicitar(cliente, base, f"/api/docentes/cursos/{argumentos.curso}/alumnos",
                       {"codigo": registro["codigo"]})
    registro["identidad"] = alumno["identidad"]
    temporal = argumentos.archivo.with_name(argumentos.archivo.name + ".nuevo")
    with temporal.open("x", encoding="utf-8") as salida:
        json.dump(registro, salida, indent=2)
    temporal.replace(argumentos.archivo)
    solicitar(cliente, base, "/api/docentes/sesion/logout", {})
    print(f"Identidad de alumno confirmada: {alumno['identidad']}")


if __name__ == "__main__":
    try:
        ejecutar()
    except (KeyError, OSError, ValueError) as error:
        raise SystemExit(f"No se confirmó el acceso: {error}")
