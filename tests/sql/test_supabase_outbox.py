"""Migración aditiva y aislamiento de la outbox; usa SQL real de Room sobre SQLite.
No sustituye las pruebas instrumentadas ni prueba envío HTTPS.
"""
import json
from pathlib import Path
import re
import sqlite3
import tempfile
import unittest

ROOT=Path(__file__).resolve().parents[2]
LOCAL=ROOT/'app/src/main/java/com/example/mpazpro/data/local'

def queries():
    return {name:sql for sql,name in re.findall(r'@Query\("(.*?)"\)\s*suspend fun (\w+)',(LOCAL/'EnvioSupabaseEntity.kt').read_text(),re.S)}

class OutboxSqlTest(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory(prefix='mpaz-outbox-')
        self.path=Path(self.temp.name)/'prueba.db'
        self.db=sqlite3.connect(self.path)
        self.db.execute('PRAGMA foreign_keys=ON')
        self.addCleanup(self.temp.cleanup)
        self.addCleanup(self.db.close)
        schema=json.loads((ROOT/'app/schemas/com.example.mpazpro.data.local.MpazDatabase/18.json').read_text())['database']
        for e in schema['entities']:
            self.db.execute(e['createSql'].replace('${TABLE_NAME}',e['tableName']))
            for i in e.get('indices',[]):self.db.execute(i['createSql'].replace('${TABLE_NAME}',e['tableName']))
        self.db.execute("INSERT INTO docentes(id,nombre,correo,claveHash,claveSalt,claveIteraciones) VALUES(1,'Ficticio','ensayo@example.invalid','h','s',1)")
        self.db.execute("INSERT INTO cursos(id,docenteId,nombre) VALUES(1,1,'3A')")
        self.db.execute("INSERT INTO estudiantes(id,cursoId,nombre) VALUES(1,1,'Ficticio')")
        self.db.execute("INSERT INTO actividades(id,cursoId,asignaturaId,titulo,instrucciones,pregunta,alternativaA,alternativaB,alternativaC,alternativaD,respuestaCorrecta,maxIntentos,creadaEn) VALUES(1,1,'ciencias','x','x','x','a','b','c','d',0,3,1)")
        self.db.execute("INSERT INTO intentos_actividad(estudianteId,actividadId,respuestaElegida,respuestaCorrecta,correcta,numero,finalizada,creadaEn) VALUES(1,1,0,0,1,1,1,1)")
        self.cuentas={t:self.db.execute('select count(*) from '+t).fetchone()[0] for t in ['docentes','cursos','estudiantes','actividades','intentos_actividad']}
        source=(LOCAL/'MpazDatabase.kt').read_text().split('val MIGRATION_18_19 =',1)[1].split('val MIGRATION_19_20',1)[0]
        for s in re.findall(r'db.execSQL\("""(.*?)"""\)|db.execSQL\("([^"\n]+)"\)',source,re.S): self.db.execute(s[0] or s[1])
        self.sql=queries()
    def insertar(self,operacion='ensayo-1',estudiante='alumno-a',catalogo='catalogo-a'):
        self.db.execute("INSERT OR IGNORE INTO envios_supabase VALUES(?,?,1,1,0,?,0,NULL)",(catalogo,estudiante,operacion))
        self.db.commit()
    def test_migracion_conserva_cursos_alumnos_y_respuestas(self):
        for t,c in self.cuentas.items():self.assertEqual(c,self.db.execute('select count(*) from '+t).fetchone()[0])
        self.assertEqual(1,self.db.execute('select correcta from intentos_actividad').fetchone()[0])
        esperado=json.loads((ROOT/'app/schemas/com.example.mpazpro.data.local.MpazDatabase/19.json').read_text())['database']
        tabla=next(e for e in esperado['entities'] if e['tableName']=='envios_supabase')
        origen=self.db.execute('pragma table_info(envios_supabase)').fetchall()
        otro=sqlite3.connect(':memory:')
        try:
            otro.execute(tabla['createSql'].replace('${TABLE_NAME}','envios_supabase'))
            self.assertEqual(origen,otro.execute('pragma table_info(envios_supabase)').fetchall())
        finally:otro.close()
    def test_pendiente_sobrevive_reapertura_sin_marcarse_enviado(self):
        self.insertar();self.db.close();self.db=sqlite3.connect(self.path);self.addCleanup(self.db.close)
        rows=self.db.execute(self.sql['pendientes'],dict(catalogo='catalogo-a',estudiante='alumno-a')).fetchall()
        self.assertEqual(1,len(rows));self.assertEqual(0,rows[0][6]);self.assertIsNone(rows[0][7])
    def test_otra_cuenta_o_catalogo_no_lee_ni_confirma(self):
        self.insertar()
        for cat,student in [('catalogo-b','alumno-a'),('catalogo-a','alumno-b')]:
            args=dict(catalogo=cat,estudiante=student,operacion='ensayo-1',resultado='{}')
            self.assertEqual([],self.db.execute(self.sql['pendientes'],args).fetchall())
            self.assertEqual(0,self.db.execute(self.sql['confirmar'],args).rowcount)
    def test_reenvio_no_reemplaza_operacion_y_ack_se_confirma_una_vez(self):
        self.insertar();self.insertar('otro-uuid')
        self.assertEqual('ensayo-1',self.db.execute('select operacion from envios_supabase').fetchone()[0])
        args=dict(catalogo='catalogo-a',estudiante='alumno-a',operacion='ensayo-1',resultado='{"numero":1}')
        self.assertEqual(1,self.db.execute(self.sql['confirmar'],args).rowcount)
        self.assertEqual(0,self.db.execute(self.sql['confirmar'],args).rowcount)
        self.assertEqual([],self.db.execute(self.sql['pendientes'],args).fetchall())
    def test_asociacion_uuid_no_admite_dos_cuentas_para_mismo_perfil(self):
        self.db.execute("INSERT INTO identidades_supabase VALUES('catalogo','uuid-a',7,1)")
        with self.assertRaises(sqlite3.IntegrityError):
            self.db.execute("INSERT INTO identidades_supabase VALUES('catalogo','uuid-b',8,1)")
        with self.assertRaises(sqlite3.IntegrityError):
            self.db.execute("INSERT INTO identidades_supabase VALUES('catalogo','uuid-c',9,999)")
        self.assertEqual([],self.db.execute('PRAGMA foreign_key_check').fetchall())
