"""PostgreSQL real aislado. No usa Docker, datos reales ni URLs alojadas. TCP solo en 127.0.0.1.
Los stubs auth.uid/users SOLO simulan el contexto que GoTrue/PostgREST verificarían.
Esto prueba SQL/RLS/concurrencia, NO el recorrido HTTPS ni Supabase Auth completo.
Ejecutar: python -m unittest discover -s supabase/tests -v
Dependencias de pruebas: pgserver==0.1.4, psycopg[binary]>=3.2,<4.
"""
import concurrent.futures
import json
import os
from pathlib import Path
import tempfile
import unittest
import uuid
import psycopg
from postgres_local import PostgresLocal

CONNECT = psycopg.connect
SERVER_FACTORY = PostgresLocal

ROOT = Path(__file__).resolve().parents[2]
TEACHER = '10000000-0000-0000-0000-000000000001'
OTHER = '10000000-0000-0000-0000-000000000002'
CHILD = '20000000-0000-0000-0000-000000000001'
CHILD2 = '20000000-0000-0000-0000-000000000002'
UNCONFIRMED = '10000000-0000-0000-0000-000000000003'
RUT = '12345678-5'  # Dato de ensayo; nunca consulta producción.

def key(): return str(uuid.uuid4())

def question(**changes):
    d = dict(asignaturaId='ciencias', titulo='Plantas', instrucciones='Lee.', pregunta='¿Qué absorbe agua?',
             alternativaA='Raíz', alternativaB='Tallo', alternativaC='Hoja', alternativaD='Flor',
             respuestaCorrecta=0, maxIntentos=3, explicacion='La raíz absorbe agua.', pista='Mira el suelo.')
    d.update(changes)
    return d

class AulaPostgresTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.directory = Path(tempfile.mkdtemp(prefix='mpaz-pg-'))
        os.chmod(cls.directory, 0o700)
        cls.server = SERVER_FACTORY(cls.directory / 'data', cleanup_mode='stop')
        cls.uri = cls.server.get_uri()
        with CONNECT(cls.uri, autocommit=True) as db:
            # No publicar puertos. Fallar antes de preparar datos si no está aislado.
            assert db.execute('show listen_addresses').fetchone()[0] == '127.0.0.1'
            assert db.execute('show unix_socket_directories').fetchone()[0] == ''
            db.execute("create role anon nologin; create role authenticated nologin;")
            db.execute("create schema auth; create table auth.users(id uuid primary key, email text, is_anonymous boolean, email_confirmed_at timestamptz);")
            db.execute("""create function auth.uid() returns uuid language sql stable as $$
                select nullif(current_setting('request.jwt.claim.sub',true),'')::uuid $$""")
            db.execute('grant usage on schema auth to authenticated,anon; grant execute on function auth.uid() to authenticated,anon')
            # Ensayar también proyectos con DEFAULT PRIVILEGES demasiado amplios.
            db.execute('alter default privileges grant all on tables to anon,authenticated')
            db.execute('alter default privileges grant all on sequences to anon,authenticated')
            db.execute('alter default privileges grant execute on functions to anon,authenticated')
            db.execute("create schema mpaz; create table mpaz.dato_legado(id integer primary key, valor text); insert into mpaz.dato_legado values(1,'conservar');")
            for u, anon, confirmed in [(TEACHER,False,True),(OTHER,False,True),(CHILD,True,False),(CHILD2,True,False),(UNCONFIRMED,False,False)]:
                db.execute("insert into auth.users values(%s,%s,%s,case when %s then now() else null end)",
                           (u,'ensayo-'+u+'@example.invalid',anon,confirmed))
            sql = (ROOT/'supabase/migrations/202612120001_aula_directa.sql').read_text()
            db.execute(sql)

    @classmethod
    def tearDownClass(cls):
        cls.server.cleanup()  # Conserva datos de ensayo y detiene solo este proceso.

    def connect(self, user=TEACHER, role='authenticated'):
        db = CONNECT(self.uri, autocommit=True)
        db.execute('set role '+role)
        db.execute("select set_config('request.jwt.claim.sub',%s,false)", (user,))
        return db

    def rpc(self, name, params=(), user=TEACHER, role='authenticated'):
        with self.connect(user, role) as db:
            return db.execute('select public.'+name+'('+','.join(['%s']*len(params))+')',params).fetchone()[0]

    def setUp(self):
        with CONNECT(self.uri, autocommit=True) as db:
            # Solo tablas NUEVAS del clúster temporal creado por esta suite.
            db.execute('truncate mpaz_seguridad.sesiones_estudiante,mpaz_seguridad.limites_ingreso,mpaz_seguridad.accesos,mpaz_v2.intentos,mpaz_v2.preguntas,mpaz_v2.estudiantes,mpaz_v2.cursos,mpaz_v2.docentes')
        self.rpc('mpaz_docente_perfil', ('Docente de ensayo',))
        self.course = self.rpc('mpaz_crear_curso',('A',key()))['id']
        self.student = self.rpc('mpaz_guardar_estudiante',(self.course,key(),'Estudiante ficticio',RUT,'4839'))['id']

    def publish(self, **changes):
        operation = key()
        p = self.rpc('mpaz_guardar_pregunta',(self.course,operation,json.dumps(question(**changes)),True))
        return p['actividadId'], operation

    def login(self, user=CHILD, pin='4839'):
        return self.rpc('mpaz_ingreso_estudiante',(RUT,pin),user=user)

    def test_01_migracion_aditiva_y_rls_cerrada(self):
        with CONNECT(self.uri) as db:
            self.assertEqual('conservar',db.execute('select valor from mpaz.dato_legado').fetchone()[0])
            self.assertEqual(9,db.execute("select count(*) from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname in ('mpaz_v2','mpaz_seguridad') and relkind='r' and relrowsecurity").fetchone()[0])
            self.assertFalse(db.execute("select has_function_privilege('anon','public.mpaz_responder(bigint,uuid,integer,integer)','EXECUTE')").fetchone()[0])
        with self.assertRaises(psycopg.errors.InsufficientPrivilege):
            self.rpc('mpaz_cursos',role='anon')
        with self.connect(OTHER) as db:
            self.assertTrue(db.execute("select row_security_active('mpaz_v2.estudiantes')").fetchone()[0])
        with self.assertRaises(psycopg.errors.InsufficientPrivilege):
            with self.connect(CHILD) as db: db.execute('select * from mpaz_seguridad.accesos')
        with self.assertRaises(psycopg.errors.InsufficientPrivilege):
            with self.connect() as db: db.execute("insert into mpaz_v2.cursos(docente,nombre,seccion,operacion) values(%s,'x','B',%s)",(OTHER,key()))

    def test_02_docentes_aislados_y_anonimo_no_puede_escalar(self):
        self.assertEqual([],self.rpc('mpaz_cursos',user=OTHER))
        with self.connect(OTHER) as db:
            self.assertEqual(0,db.execute('select count(*) from mpaz_v2.estudiantes').fetchone()[0])
        for user in [CHILD,UNCONFIRMED]:
            with self.assertRaises(psycopg.errors.InsufficientPrivilege): self.rpc('mpaz_docente_perfil',user=user)
        with self.assertRaises(psycopg.errors.InsufficientPrivilege): self.rpc('mpaz_estudiantes',(self.course,),user=OTHER)
        # Dos docentes sí pueden tener una sección A: ya no hay colisión global.
        self.assertNotEqual(self.course,self.rpc('mpaz_crear_curso',('A',key()),user=OTHER)['id'])

    def test_03_idempotencia_curso_y_alumno(self):
        operation=key()
        a=self.rpc('mpaz_crear_curso',('B',operation))
        self.assertEqual(a,self.rpc('mpaz_crear_curso',('B',operation)))
        with self.assertRaises(psycopg.errors.UniqueViolation): self.rpc('mpaz_crear_curso',('C',operation))
        operation=key()
        args=(a['id'],operation,'Otro ficticio','11111111-1','5726')
        self.assertEqual(self.rpc('mpaz_guardar_estudiante',args),self.rpc('mpaz_guardar_estudiante',args))
        with self.assertRaises(psycopg.errors.UniqueViolation): self.rpc('mpaz_guardar_estudiante',args[:-1]+('2222',))

    def test_04_rut_valido_y_pin_protegido(self):
        with self.assertRaises(psycopg.errors.InvalidParameterValue):
            self.rpc('mpaz_guardar_estudiante',(self.course,key(),'Prueba','12345678-0','4839'))
        with CONNECT(self.uri) as db:
            value=db.execute('select pin_hash from mpaz_seguridad.accesos').fetchone()[0]
            self.assertTrue(value.startswith('$2a$') or value.startswith('$2b$'))
            self.assertNotIn('4839',value)
        self.assertTrue(self.login()['autenticado'])
        with self.assertRaises(psycopg.errors.InsufficientPrivilege): self.rpc('mpaz_ingreso_estudiante',(RUT,'4839'))

    def test_05_bloqueo_servidor_persiste_y_cambiar_usuario_no_lo_elude(self):
        for _ in range(5): self.assertFalse(self.login(pin='0000')['autenticado'])
        self.assertFalse(self.login(user=CHILD2)['autenticado'])
        with CONNECT(self.uri) as db:
            self.assertEqual(5,db.execute('select fallos_dia from mpaz_seguridad.accesos').fetchone()[0])
        with self.assertRaises(psycopg.errors.InsufficientPrivilege): self.rpc('mpaz_actividades_estudiante',user=CHILD2)

    def test_06_anonimo_y_companeros_no_leen_soluciones(self):
        self.publish()
        with self.assertRaises(psycopg.errors.InsufficientPrivilege): self.rpc('mpaz_actividades_estudiante',user=CHILD)
        self.login()
        visible=self.rpc('mpaz_actividades_estudiante',user=CHILD)[0]
        self.assertNotIn('respuestaCorrecta',visible)
        self.assertNotIn('explicacion',visible)
        with self.connect(CHILD) as db:
            for table in ['estudiantes','preguntas','intentos','cursos']:
                self.assertEqual(0,db.execute('select count(*) from mpaz_v2.'+table).fetchone()[0])
        with self.assertRaises(psycopg.errors.InsufficientPrivilege): self.rpc('mpaz_resultados',(self.course,),user=CHILD)

    def test_07_visibilidad_y_retiro_preservan_historial(self):
        activity,operation=self.publish()
        self.login()
        self.rpc('mpaz_responder',(activity,key(),1,0),user=CHILD)
        self.assertEqual({'total':1,'completadas':1,'correctas':1},self.rpc('mpaz_progreso',user=CHILD))
        self.rpc('mpaz_visibilidad',(self.course,operation,False,True))
        self.assertEqual([],self.rpc('mpaz_actividades_estudiante',user=CHILD))
        self.assertEqual(0,self.rpc('mpaz_progreso',user=CHILD)['total'])
        result=self.rpc('mpaz_resultados',(self.course,))[0]
        self.assertEqual(1,len(result['historial']))
        self.assertEqual(0,result['progreso']['total'])

    def test_08_practica_y_evaluacion(self):
        activity,_=self.publish()
        evaluation,_=self.publish(titulo='Evaluación',maxIntentos=1,pista='')
        self.login()
        first=self.rpc('mpaz_responder',(activity,key(),1,1),user=CHILD)
        self.assertIsNone(first['respuestaCorrecta'])
        self.assertIsNone(first['explicacion'])
        second=self.rpc('mpaz_responder',(activity,key(),2,0),user=CHILD)
        self.assertTrue(second['correcta'])
        self.assertTrue(second['finalizada'])
        with self.assertRaises(psycopg.errors.UniqueViolation): self.rpc('mpaz_responder',(activity,key(),3,0),user=CHILD)
        self.assertTrue(self.rpc('mpaz_responder',(evaluation,key(),1,2),user=CHILD)['finalizada'])
        with self.assertRaises(psycopg.errors.UniqueViolation): self.rpc('mpaz_responder',(evaluation,key(),2,0),user=CHILD)

    def test_09_reenvio_y_concurrencia_no_duplican_estrellas(self):
        activity,_=self.publish()
        self.login(); self.login(CHILD2)
        operation=key()
        def send(user): return self.rpc('mpaz_responder',(activity,operation,1,0),user=user)
        with concurrent.futures.ThreadPoolExecutor(2) as pool:
            a,b=list(pool.map(send,[CHILD,CHILD2]))
        self.assertEqual(a,b)
        self.assertEqual(a,send(CHILD))
        self.assertEqual({'total':1,'completadas':1,'correctas':1},self.rpc('mpaz_progreso',user=CHILD))
        teacher=self.rpc('mpaz_resultados',(self.course,))[0]
        self.assertEqual(teacher['progreso'],self.rpc('mpaz_progreso',user=CHILD))
        self.assertEqual(1,len(teacher['historial']))
        with self.assertRaises(psycopg.errors.UniqueViolation): self.rpc('mpaz_responder',(activity,operation,1,2),user=CHILD)

    def test_10_intentos_ajenos_y_salto_de_numero(self):
        own,_=self.publish()
        other=self.rpc('mpaz_crear_curso',('B',key()),user=OTHER)['id']
        foreign=self.rpc('mpaz_guardar_pregunta',(other,key(),json.dumps(question()),True),user=OTHER)['actividadId']
        self.login()
        with self.assertRaises(psycopg.errors.InsufficientPrivilege): self.rpc('mpaz_responder',(foreign,key(),1,0),user=CHILD)
        with self.assertRaises(psycopg.errors.UniqueViolation): self.rpc('mpaz_responder',(own,key(),2,0),user=CHILD)
        with self.assertRaises(psycopg.errors.InsufficientPrivilege): self.rpc('mpaz_resultados',(self.course,),user=OTHER)

    def test_11_validaciones_y_edicion_con_historial(self):
        with self.assertRaises(psycopg.errors.InvalidParameterValue): self.publish(alternativaB='RAÍZ')
        activity,operation=self.publish()
        self.login()
        self.rpc('mpaz_responder',(activity,key(),1,1),user=CHILD)
        with self.assertRaises(psycopg.errors.UniqueViolation):
            self.rpc('mpaz_guardar_pregunta',(self.course,operation,json.dumps(question(respuestaCorrecta=1)),True))
        self.assertEqual(1,len(self.rpc('mpaz_resultados',(self.course,))[0]['historial']))

    def test_12_cierre_expiracion_y_retiro_rechazan_sesion(self):
        self.login(); self.rpc('mpaz_salida_estudiante',user=CHILD)
        with self.assertRaises(psycopg.errors.InsufficientPrivilege): self.rpc('mpaz_progreso',user=CHILD)
        self.login()
        with CONNECT(self.uri,autocommit=True) as db:
            db.execute("update mpaz_seguridad.sesiones_estudiante set vence=now()-interval '1 second'")
        with self.assertRaises(psycopg.errors.InsufficientPrivilege): self.rpc('mpaz_progreso',user=CHILD)
        self.login()
        self.rpc('mpaz_retirar_estudiante',(self.student,True))
        self.assertFalse(self.login()['autenticado'])
        with self.assertRaises(psycopg.errors.InsufficientPrivilege): self.rpc('mpaz_progreso',user=CHILD)

    def test_13_formato_rut_android_sin_guion_y_con_puntos(self):
        for rut in ['123456785','12.345.678-5',RUT]:
            self.assertTrue(self.rpc('mpaz_ingreso_estudiante',(rut,'4839'),user=CHILD)['autenticado'])
        self.assertFalse(self.rpc('mpaz_ingreso_estudiante',(None,'4839'),user=CHILD)['autenticado'])

    def test_14_edicion_versionada_y_reenvio_tardio_no_sobrescribe(self):
        activity,operation=self.publish()
        edited=json.dumps(question(titulo='Nueva versión'))
        response=self.rpc('mpaz_guardar_pregunta',(self.course,operation,edited,True,1))
        self.assertEqual(2,response['version'])
        self.assertEqual(response['version'],self.rpc('mpaz_guardar_pregunta',(self.course,operation,edited,True,1))['version'])
        with self.assertRaises(psycopg.errors.UniqueViolation):
            self.rpc('mpaz_guardar_pregunta',(self.course,operation,json.dumps(question()),True))
        self.login();self.rpc('mpaz_responder',(activity,key(),1,0),user=CHILD)
        with self.assertRaises(psycopg.errors.UniqueViolation):
            self.rpc('mpaz_guardar_pregunta',(self.course,operation,json.dumps(question(titulo='Otro')),True,2))

    def test_15_reenvio_de_publicacion_no_deshace_ocultacion(self):
        activity,operation=self.publish()
        self.rpc('mpaz_visibilidad',(self.course,operation,False,False))
        replay=self.rpc('mpaz_guardar_pregunta',(self.course,operation,json.dumps(question()),True))
        self.assertEqual(activity,replay['actividadId'])
        self.login()
        self.assertEqual([],self.rpc('mpaz_actividades_estudiante',user=CHILD))

    def test_16_auditoria_solo_lectura_no_modifica_legacy(self):
        with CONNECT(self.uri,autocommit=True) as db:
            cursor=db.execute((ROOT/'supabase/auditoria_solo_lectura.sql').read_text())
            while cursor.nextset(): pass
            self.assertEqual('conservar',db.execute('select valor from mpaz.dato_legado').fetchone()[0])

if __name__=='__main__': unittest.main()
