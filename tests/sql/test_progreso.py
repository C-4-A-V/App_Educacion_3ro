"""Regresiones SQL del progreso local, sin abrir la base de la app.

Ejecutar: python -B -m unittest discover -s tests/sql -v
Usa SQLite en memoria, el esquema exportado y las consultas reales del DAO.
No sustituye la compilacion de Room ni las pruebas instrumentadas Android.
"""

import json
from pathlib import Path
import re
import sqlite3
import unittest


ROOT = Path(__file__).resolve().parents[2]
LOCAL = ROOT / "app/src/main/java/com/example/mpazpro/data/local"


def consulta(nombre, dao="ActividadDao"):
    fuente = (LOCAL / f"{dao}.kt").read_text(encoding="utf-8")
    patron = r'@Query\(\s*"""(.*?)"""\s*\)\s*(?:suspend\s+)?fun\s+(\w+)'
    consultas = {metodo: sql for sql, metodo in re.findall(patron, fuente, re.S)}
    return consultas[nombre]


class ProgresoSqlTest(unittest.TestCase):
    def setUp(self):
        version = re.search(r"\bversion\s*=\s*(\d+)", (LOCAL / "MpazDatabase.kt").read_text()).group(1)
        ruta = ROOT / f"app/schemas/com.example.mpazpro.data.local.MpazDatabase/{version}.json"
        esquema = json.loads(ruta.read_text(encoding="utf-8"))["database"]
        self.db = sqlite3.connect(":memory:")
        self.addCleanup(self.db.close)
        self.db.execute("PRAGMA foreign_keys=ON")
        for entidad in esquema["entities"]:
            self.db.execute(entidad["createSql"].replace("${TABLE_NAME}", entidad["tableName"]))
            for indice in entidad.get("indices", []):
                self.db.execute(indice["createSql"].replace("${TABLE_NAME}", entidad["tableName"]))
        self.db.execute("INSERT INTO docentes (id,nombre,correo,claveHash,claveSalt,claveIteraciones) VALUES (1,'Docente','sql@example.test','hash','salt',1)")
        self.db.executemany("INSERT INTO cursos (id,docenteId,nombre) VALUES (?,1,?)", [(1, "A"), (2, "B")])
        self.db.execute("INSERT INTO estudiantes (id,cursoId,nombre) VALUES (1,1,'Alumno')")

    def actividad(self, id=1, curso=1, asignatura="matematica", visible=True):
        self.db.execute("""INSERT INTO actividades
            (id,cursoId,asignaturaId,titulo,instrucciones,pregunta,alternativaA,alternativaB,
             alternativaC,alternativaD,respuestaCorrecta,maxIntentos,creadaEn,visibleEnDispositivo)
            VALUES (?,?,?,'Pregunta','Lee','Cuanto','A','B','C','D',0,3,1,?)""", (id, curso, asignatura, visible))

    def intento(self, actividad=1, numero=1, correcta=True, finalizada=True, estudiante=1):
        self.db.execute("""INSERT INTO intentos_actividad
            (estudianteId,actividadId,respuestaElegida,respuestaCorrecta,correcta,numero,finalizada,creadaEn)
            VALUES (?,?,?,0,?,?,?,?)""",
            (estudiante, actividad, 0 if correcta else 1, correcta, numero, finalizada, numero))

    def progreso(self, asignatura=None, estudiante=1, solo_visibles=False):
        metodo = "observarProgresoEstudiante" if asignatura is None else "observarProgresoAsignatura"
        return self.db.execute(consulta(metodo), {"estudianteId": estudiante, "asignaturaId": asignatura,
                                                 "soloVisibles": solo_visibles}).fetchone()

    def test_ocultas_y_retiradas_no_inflan_avance_activo_y_conservan_historial(self):
        self.actividad()
        self.actividad(2, visible=False)
        self.actividad(3)
        self.intento(actividad=2)
        self.intento(actividad=3)
        self.db.execute("INSERT INTO actividades_retiradas (actividadId) VALUES (3)")
        self.assertEqual((1, 0, 0), self.progreso(solo_visibles=True))
        self.assertEqual((1, 0, 0), self.progreso("matematica", solo_visibles=True))
        self.assertEqual((3, 2, 2), self.progreso())
        self.assertEqual(2, self.db.execute("SELECT COUNT(*) FROM intentos_actividad").fetchone()[0])

    def test_informe_docente_y_avance_activo_del_estudiante_coinciden(self):
        self.actividad()
        self.actividad(2, visible=False)
        self.intento()
        self.intento(actividad=2)
        sql = consulta("observarAvancesDocente", "EstudianteDao")
        fila = self.db.execute(sql, {"docenteId": 1, "soloVisibles": True}).fetchone()
        self.assertEqual(self.progreso("matematica", solo_visibles=True), fila[5:8])
        self.assertEqual([], self.db.execute(sql, {"docenteId": 999, "soloVisibles": True}).fetchall())

    def test_historial_respaldo_conserva_intentos_y_exige_docente(self):
        self.actividad()
        self.intento(numero=1, correcta=False, finalizada=False)
        self.intento(numero=2, correcta=True, finalizada=True)
        sql = consulta("listarHistorialDocente", "IntentoActividadDao")
        filas = self.db.execute(sql, {"actividadId": 1, "docenteId": 1}).fetchall()
        self.assertEqual(2, len(filas))
        self.assertEqual([], self.db.execute(sql, {"actividadId": 1, "docenteId": 999}).fetchall())
        self.db.execute("UPDATE estudiantes SET cursoId=2 WHERE id=1")
        self.assertEqual(2, len(self.db.execute(sql, {"actividadId": 1, "docenteId": 1}).fetchall()))

    def test_sin_actividades_y_estudiante_inexistente(self):
        self.assertEqual((0, 0, 0), self.progreso())
        self.assertEqual((0, 0, 0), self.progreso("matematica"))
        self.assertEqual((0, 0, 0), self.progreso(estudiante=999))

    def test_progreso_general_excluye_historial_de_curso_anterior(self):
        self.actividad()
        self.intento()
        self.db.execute("UPDATE estudiantes SET cursoId=2 WHERE id=1")
        self.actividad(2, curso=2)
        self.assertEqual((1, 0, 0), self.progreso())
        self.assertEqual(1, self.db.execute("SELECT COUNT(*) FROM intentos_actividad").fetchone()[0])

    def test_progreso_asignatura_excluye_historial_de_curso_anterior(self):
        self.actividad()
        self.intento()
        self.db.execute("UPDATE estudiantes SET cursoId=2 WHERE id=1")
        self.actividad(2, curso=2)
        self.assertEqual((1, 0, 0), self.progreso("matematica"))

    def test_acierto_tras_reintento_cuenta_una_estrella_y_conserva_historial(self):
        self.actividad()
        self.intento(correcta=False, finalizada=False)
        self.intento(numero=2)
        self.assertEqual((1, 1, 1), self.progreso())
        self.assertEqual((1, 1, 1), self.progreso("matematica"))
        self.assertEqual(2, self.db.execute("SELECT COUNT(*) FROM intentos_actividad").fetchone()[0])

    def test_respuesta_intermedia_no_completa_la_actividad(self):
        self.actividad()
        self.intento(correcta=False, finalizada=False)
        self.assertEqual((1, 0, 0), self.progreso())
        self.assertEqual((1, 0, 0), self.progreso("matematica"))

    def test_tres_errores_completan_sin_estrella(self):
        self.actividad()
        for numero in range(1, 4):
            self.intento(numero=numero, correcta=False, finalizada=numero == 3)
        self.assertEqual((1, 1, 0), self.progreso())
        self.assertEqual((1, 1, 0), self.progreso("matematica"))

    def test_asignaturas_y_estudiantes_no_comparten_resultados(self):
        self.actividad()
        self.actividad(2, asignatura="lenguaje")
        self.db.execute("INSERT INTO estudiantes (id,cursoId,nombre) VALUES (2,1,'Otro')")
        self.intento(estudiante=2)
        self.intento(actividad=2)
        self.assertEqual((2, 1, 1), self.progreso())
        self.assertEqual((1, 0, 0), self.progreso("matematica"))
        self.assertEqual((1, 1, 1), self.progreso("lenguaje"))


if __name__ == "__main__":
    unittest.main()
