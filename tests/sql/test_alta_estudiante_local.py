"""SQLite aislado: migración Room y persistencia de altas; no prueba HTTPS ni Supabase."""
import json
from pathlib import Path
import re
import sqlite3
import unittest

ROOT = Path(__file__).resolve().parents[2]

class AltaEstudianteLocalTest(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(':memory:')
        self.addCleanup(self.db.close)
        self.db.execute('PRAGMA foreign_keys=ON')
        schema = json.loads((ROOT/'app/schemas/com.example.mpazpro.data.local.MpazDatabase/19.json').read_text())['database']
        for entity in schema['entities']:
            self.db.execute(entity['createSql'].replace('${TABLE_NAME}', entity['tableName']))
            for index in entity.get('indices', []):
                self.db.execute(index['createSql'].replace('${TABLE_NAME}', entity['tableName']))
        self.db.execute("INSERT INTO docentes(id,nombre,correo,claveHash,claveSalt,claveIteraciones) VALUES(1,'Ficticio','ensayo@example.invalid','h','s',1)")
        self.db.execute("INSERT INTO cursos(id,docenteId,nombre) VALUES(1,1,'3A')")
        self.db.execute("INSERT INTO estudiantes(id,cursoId,nombre) VALUES(1,1,'Ficticio')")
        source = (ROOT/'app/src/main/java/com/example/mpazpro/data/local/MpazDatabase.kt').read_text().split('val MIGRATION_19_20 =',1)[1].split('fun obtenerInstancia',1)[0]
        for a,b in re.findall(r'db.execSQL\("""(.*?)"""\)|db.execSQL\("([^"\n]+)"\)',source,re.S):
            self.db.execute(a or b)

    def test_migracion_conserva_datos_y_no_contiene_pin(self):
        self.assertEqual(('Ficticio',), self.db.execute('select nombre from estudiantes where id=1').fetchone())
        columnas = [row[1] for row in self.db.execute('pragma table_info(altas_estudiante_supabase)')]
        self.assertNotIn('pin', ' '.join(columnas).lower())
        self.assertEqual([], self.db.execute('pragma foreign_key_check').fetchall())
        esperado = json.loads((ROOT/'app/schemas/com.example.mpazpro.data.local.MpazDatabase/20.json').read_text())['database']
        tabla = next(e for e in esperado['entities'] if e['tableName']=='altas_estudiante_supabase')
        otro = sqlite3.connect(':memory:')
        try:
            otro.execute(tabla['createSql'].replace('${TABLE_NAME}',tabla['tableName']))
            self.assertEqual(self.db.execute('pragma table_info(altas_estudiante_supabase)').fetchall(),
                             otro.execute('pragma table_info(altas_estudiante_supabase)').fetchall())
        finally:
            otro.close()

    def test_operacion_pendiente_no_se_reemplaza_ante_reintento(self):
        self.db.execute("INSERT OR IGNORE INTO altas_estudiante_supabase(estudianteId,operacion) VALUES(1,'op-uno')")
        self.db.execute("INSERT OR IGNORE INTO altas_estudiante_supabase(estudianteId,operacion) VALUES(1,'op-dos')")
        self.assertEqual(('op-uno',None), self.db.execute('select operacion,estudianteServidorId from altas_estudiante_supabase').fetchone())

    def test_no_confirma_para_otra_cuenta(self):
        self.db.execute("INSERT INTO altas_estudiante_supabase VALUES(1,'op','catalogo','usuario-a',7,NULL)")
        source = (ROOT/'app/src/main/java/com/example/mpazpro/data/local/AltaEstudiantePendiente.kt').read_text()
        sql = re.search(r'@Query\("""(UPDATE altas_estudiante_supabase SET estudianteServidorId.*?)"""\)\s+suspend fun confirmar', source, re.S).group(1)
        args = dict(remoto='remoto', id=1, operacion='op', catalogo='catalogo', usuario='usuario-b', curso=7)
        self.assertEqual(0,self.db.execute(sql,args).rowcount)
        args['usuario'] = 'usuario-a'
        self.assertEqual(1,self.db.execute(sql,args).rowcount)
        args['remoto'] = 'otro'
        self.assertEqual(0,self.db.execute(sql,args).rowcount)
