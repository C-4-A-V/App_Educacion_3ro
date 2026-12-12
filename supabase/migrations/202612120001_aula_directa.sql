-- SOLO candidato de transición. Ensayar antes de autorizar producción.
-- No lee, modifica, copia ni atribuye filas del esquema legado `mpaz`.
-- Los nombres son nuevos a propósito: si ya existen, revisar antes de continuar.
begin;
create schema mpaz_v2;
create schema mpaz_seguridad;
create schema if not exists extensions;
create extension if not exists pgcrypto with schema extensions;
do $$begin
 if not exists(select 1 from pg_extension e join pg_namespace n on n.oid=e.extnamespace
   where e.extname='pgcrypto' and n.nspname='extensions') then
  raise exception 'Revisar ubicación de pgcrypto antes de continuar; no se trasladará automáticamente';
 end if;
end $$;
revoke all on schema mpaz_v2, mpaz_seguridad from public, anon, authenticated;
grant usage on schema mpaz_v2 to authenticated;

create table mpaz_v2.catalogo (
  unico boolean primary key default true check (unico),
  identificador uuid not null unique default gen_random_uuid()
);
insert into mpaz_v2.catalogo(unico) values(true);
create table mpaz_v2.docentes (
  id bigint generated always as identity primary key,
  usuario uuid not null unique references auth.users(id),
  nombre text not null check(length(btrim(nombre)) between 2 and 120)
);
create table mpaz_v2.cursos (
  id bigint generated always as identity primary key,
  docente uuid not null references auth.users(id),
  nombre text not null,
  seccion text not null check(seccion ~ '^[A-Z]$'),
  operacion uuid not null,
  unique(docente,seccion), unique(docente,operacion)
);
create table mpaz_v2.estudiantes (
  id uuid primary key default gen_random_uuid(),
  curso bigint not null references mpaz_v2.cursos(id),
  rut text not null unique,
  nombre text not null check(length(btrim(nombre)) between 2 and 120),
  retirado boolean not null default false,
  operacion uuid not null,
  unique(curso,operacion)
);
create table mpaz_seguridad.accesos (
  estudiante uuid primary key references mpaz_v2.estudiantes(id),
  pin_hash text not null,
  fallos integer not null default 0 check(fallos>=0),
  bloqueado_hasta timestamptz,
  ventana timestamptz not null default clock_timestamp(),
  fallos_dia integer not null default 0
);
create table mpaz_seguridad.limites_ingreso (
  usuario uuid primary key references auth.users(id),
  fallos integer not null default 0,
  ventana timestamptz not null default clock_timestamp()
);
create table mpaz_seguridad.sesiones_estudiante (
  usuario uuid primary key references auth.users(id),
  estudiante uuid not null references mpaz_v2.estudiantes(id),
  vence timestamptz not null default clock_timestamp()+interval '8 hours'
);
create table mpaz_v2.preguntas (
  id bigint generated always as identity primary key,
  curso bigint not null references mpaz_v2.cursos(id),
  operacion uuid not null,
  asignatura text not null check(asignatura in ('lenguaje','matematica','ciencias','historia')),
  titulo text not null check(length(btrim(titulo)) between 1 and 160),
  instrucciones text not null check(length(btrim(instrucciones)) between 1 and 2000),
  pregunta text not null check(length(btrim(pregunta)) between 1 and 2000),
  alternativas text[] not null check(array_ndims(alternativas)=1 and array_length(alternativas,1)=4),
  correcta smallint not null check(correcta between 0 and 3),
  max_intentos smallint not null check(max_intentos in (1,3)),
  explicacion text not null check(length(btrim(explicacion)) between 1 and 2000),
  pista text not null default '' check(length(pista)<=500),
  visible boolean not null default false,
  retirada boolean not null default false,
  version bigint not null default 1,
  unique(curso,operacion), check(max_intentos=3 or pista='')
);
create table mpaz_v2.intentos (
  estudiante uuid not null references mpaz_v2.estudiantes(id),
  actividad bigint not null references mpaz_v2.preguntas(id),
  numero smallint not null check(numero between 1 and 3),
  operacion uuid not null,
  elegida smallint not null check(elegida between 0 and 3),
  correcta boolean not null,
  finalizada boolean not null,
  fecha timestamptz not null default clock_timestamp(),
  primary key(estudiante,actividad,numero), unique(estudiante,operacion)
);
create index on mpaz_v2.estudiantes(curso);
create index on mpaz_v2.preguntas(curso,asignatura);
create index on mpaz_v2.intentos(actividad);
-- No depender de los DEFAULT PRIVILEGES del proyecto alojado.
revoke all on all tables in schema mpaz_v2,mpaz_seguridad from public,anon,authenticated;
revoke all on all sequences in schema mpaz_v2,mpaz_seguridad from public,anon,authenticated;

-- Funciones internas: search_path fijo; ninguna autorización usa IDs del cliente.
create function mpaz_seguridad.docente() returns uuid language plpgsql security definer
set search_path='' as $$
declare u uuid:=auth.uid();
begin
 if not exists(select 1 from auth.users where id=u and not coalesce(is_anonymous,false)
               and email_confirmed_at is not null) then
   raise sqlstate '42501' using message='Sesión docente verificada requerida';
 end if;
 return u;
end $$;
create function mpaz_seguridad.exigir_curso(p_curso bigint) returns void language plpgsql security definer
set search_path='' as $$
begin
 if not exists(select 1 from mpaz_v2.cursos where id=p_curso and docente=mpaz_seguridad.docente()) then
  raise sqlstate '42501' using message='Curso no disponible';
 end if;
end $$;
create function mpaz_seguridad.estudiante() returns uuid language plpgsql security definer
set search_path='' as $$
declare e uuid;
begin
 select s.estudiante into e from mpaz_seguridad.sesiones_estudiante s
 join mpaz_v2.estudiantes a on a.id=s.estudiante
 where s.usuario=auth.uid() and s.vence>clock_timestamp() and not a.retirado;
 if e is null then raise sqlstate '42501' using message='Sesión estudiantil requerida'; end if;
 return e;
end $$;
create function mpaz_seguridad.es_dueno(p_curso bigint) returns boolean language sql stable security definer
set search_path='' as $$
 select exists(select 1 from mpaz_v2.cursos where id=p_curso and docente=auth.uid())
$$;
create function mpaz_seguridad.rut(p_rut text) returns text language plpgsql immutable
set search_path='' as $$
declare r text:=upper(regexp_replace(p_rut,'[.[:space:]-]','','g')); cuerpo text; suma integer:=0;
 factor integer:=2; dv text; i integer;
begin
 if r is null or r !~ '^[1-9][0-9]{6,7}[0-9K]$' then return null; end if;
 cuerpo:=left(r,length(r)-1);
 for i in reverse length(cuerpo)..1 loop
  suma:=suma+substr(cuerpo,i,1)::integer*factor;
  factor:=case when factor=7 then 2 else factor+1 end;
 end loop;
 dv:=case 11-suma%11 when 11 then '0' when 10 then 'K' else (11-suma%11)::text end;
 if dv<>right(r,1) then return null; end if;
 return cuerpo||'-'||dv;
end $$;

-- RLS es defensa adicional incluso si se expusiera accidentalmente mpaz_v2.
-- Alumno no tiene SELECT sobre soluciones, PINs, compañeros ni intentos ajenos.
alter table mpaz_v2.catalogo enable row level security;
alter table mpaz_v2.docentes enable row level security;
alter table mpaz_v2.cursos enable row level security;
alter table mpaz_v2.estudiantes enable row level security;
alter table mpaz_v2.preguntas enable row level security;
alter table mpaz_v2.intentos enable row level security;
alter table mpaz_seguridad.accesos enable row level security;
alter table mpaz_seguridad.limites_ingreso enable row level security;
alter table mpaz_seguridad.sesiones_estudiante enable row level security;
create policy docente_propio on mpaz_v2.docentes for select to authenticated using(usuario=auth.uid());
create policy cursos_propios on mpaz_v2.cursos for select to authenticated using(docente=auth.uid());
create policy estudiantes_propios on mpaz_v2.estudiantes for select to authenticated using(mpaz_seguridad.es_dueno(curso));
create policy preguntas_propias on mpaz_v2.preguntas for select to authenticated using(mpaz_seguridad.es_dueno(curso));
create policy intentos_propios on mpaz_v2.intentos for select to authenticated
using(exists(select 1 from mpaz_v2.preguntas p where p.id=actividad and mpaz_seguridad.es_dueno(p.curso)));
grant select on mpaz_v2.docentes,mpaz_v2.cursos,mpaz_v2.estudiantes,mpaz_v2.preguntas,mpaz_v2.intentos to authenticated;
-- Solo helper booleano apto para RLS. No permite buscar PINs ni crear sesiones.
grant usage on schema mpaz_seguridad to authenticated;

create function public.mpaz_catalogo() returns jsonb language sql security definer set search_path='' as $$
 select jsonb_build_object('identificador',identificador,'persistente',true) from mpaz_v2.catalogo
$$;
create function public.mpaz_docente_perfil(p_nombre text default null) returns jsonb
language plpgsql security definer set search_path='' as $$
declare u uuid:=mpaz_seguridad.docente(); d mpaz_v2.docentes; correo text;
begin
 select email into correo from auth.users where id=u;
 select * into d from mpaz_v2.docentes where usuario=u;
 if d.id is null then
  insert into mpaz_v2.docentes(usuario,nombre) values(u,coalesce(nullif(btrim(p_nombre),''),'Docente'))
  on conflict(usuario) do nothing;
  select * into d from mpaz_v2.docentes where usuario=u;
 end if;
 return jsonb_build_object('id',d.id,'usuario',u,'correo',correo,'nombre',d.nombre);
end $$;
create function public.mpaz_cursos() returns jsonb language sql security definer set search_path='' as $$
 select coalesce(jsonb_agg(jsonb_build_object('id',id,'nombre',nombre) order by id),'[]')
 from mpaz_v2.cursos where docente=mpaz_seguridad.docente()
$$;
create function public.mpaz_crear_curso(p_seccion text,p_operacion uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare u uuid:=mpaz_seguridad.docente(); c mpaz_v2.cursos;
begin
 if p_seccion !~ '^[A-Z]$' or p_operacion is null then raise sqlstate '22023' using message='Curso inválido'; end if;
 perform pg_advisory_xact_lock(hashtextextended(u::text,0));
 select * into c from mpaz_v2.cursos where docente=u and operacion=p_operacion;
 if c.id is not null then
  if c.seccion<>p_seccion then raise sqlstate '23505' using message='Operación reutilizada con otros datos'; end if;
 else
  insert into mpaz_v2.cursos(docente,nombre,seccion,operacion)
  values(u,'3.º Básico '||p_seccion,p_seccion,p_operacion) returning * into c;
 end if;
 return jsonb_build_object('id',c.id,'nombre',c.nombre);
end $$;
create function public.mpaz_guardar_estudiante(p_curso bigint,p_operacion uuid,p_nombre text,p_rut text,p_pin text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare e mpaz_v2.estudiantes; r text:=mpaz_seguridad.rut(p_rut);
begin
 perform mpaz_seguridad.exigir_curso(p_curso);
 if r is null or p_pin !~ '^[0-9]{4}$' or p_pin is null or p_operacion is null then
  raise sqlstate '22023' using message='Acceso inválido'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_curso::text||p_operacion::text,0));
 select * into e from mpaz_v2.estudiantes where curso=p_curso and operacion=p_operacion;
 if e.id is null then
  insert into mpaz_v2.estudiantes(curso,operacion,nombre,rut) values(p_curso,p_operacion,btrim(p_nombre),r) returning * into e;
  insert into mpaz_seguridad.accesos(estudiante,pin_hash) values(e.id,extensions.crypt(p_pin,extensions.gen_salt('bf',10)));
 elsif e.nombre<>btrim(p_nombre) or e.rut<>r or not exists(select 1 from mpaz_seguridad.accesos
  where estudiante=e.id and pin_hash=extensions.crypt(p_pin,pin_hash)) then
  raise sqlstate '23505' using message='Operación reutilizada con otros datos';
 end if;
 return jsonb_build_object('id',e.id,'cursoId',e.curso,'nombre',e.nombre,'rut',e.rut);
end $$;
create function public.mpaz_estudiantes(p_curso bigint) returns jsonb language plpgsql security definer set search_path='' as $$
begin
 perform mpaz_seguridad.exigir_curso(p_curso);
 return (select coalesce(jsonb_agg(jsonb_build_object('id',id,'cursoId',curso,'nombre',nombre,'rut',rut,'retirado',retirado) order by nombre),'[]')
 from mpaz_v2.estudiantes where curso=p_curso);
end $$;
create function public.mpaz_retirar_estudiante(p_estudiante uuid,p_retirado boolean) returns void
language plpgsql security definer set search_path='' as $$
declare c bigint;
begin
 select curso into c from mpaz_v2.estudiantes where id=p_estudiante;
 perform mpaz_seguridad.exigir_curso(c);
 update mpaz_v2.estudiantes set retirado=p_retirado where id=p_estudiante;
 delete from mpaz_seguridad.sesiones_estudiante where estudiante=p_estudiante;
end $$;

-- GoTrue crea primero un usuario anónimo. El RPC no confía en RUT/curso como identidad.
-- Los rechazos se DEVUELVEN (no RAISE) para que el contador sobreviva al commit HTTP.
create function public.mpaz_ingreso_estudiante(p_rut text,p_pin text) returns jsonb
language plpgsql security definer set search_path='' as $$
declare u uuid:=auth.uid(); e mpaz_v2.estudiantes; a mpaz_seguridad.accesos;
 l mpaz_seguridad.limites_ingreso; ahora timestamptz:=clock_timestamp();
 rechazo constant jsonb:='{"autenticado":false,"mensaje":"Revisa tu acceso o espera antes de reintentar."}';
begin
 if not exists(select 1 from auth.users where id=u and is_anonymous) then
  raise sqlstate '42501' using message='Sesión anónima requerida'; end if;
 delete from mpaz_seguridad.sesiones_estudiante where usuario=u;
 insert into mpaz_seguridad.limites_ingreso(usuario) values(u) on conflict do nothing;
 select * into l from mpaz_seguridad.limites_ingreso where usuario=u for update;
 if l.ventana<ahora-interval '15 minutes' then
  update mpaz_seguridad.limites_ingreso set fallos=0,ventana=ahora where usuario=u;
  l.fallos:=0;
 end if;
 if l.fallos>=10 then return rechazo; end if;
 update mpaz_seguridad.limites_ingreso set fallos=fallos+1 where usuario=u;
 select * into e from mpaz_v2.estudiantes where rut=mpaz_seguridad.rut(p_rut) and not retirado;
 if e.id is null then
  perform extensions.crypt(coalesce(p_pin,''),'$2a$10$abcdefghijklmnopqrstuu');
  return rechazo;
 end if;
 select * into a from mpaz_seguridad.accesos where estudiante=e.id for update;
 if a.estudiante is null then return rechazo; end if;
 if a.ventana<ahora-interval '24 hours' then
  update mpaz_seguridad.accesos set fallos_dia=0,ventana=ahora where estudiante=e.id;
  a.fallos_dia:=0;
 end if;
 if a.bloqueado_hasta>ahora or a.fallos_dia>=20 then return rechazo; end if;
 if p_pin is null or p_pin !~ '^[0-9]{4}$' or a.pin_hash<>extensions.crypt(p_pin,a.pin_hash) then
  update mpaz_seguridad.accesos set fallos=case when fallos>=4 then 0 else fallos+1 end,
   fallos_dia=fallos_dia+1,
   bloqueado_hasta=case when fallos>=4 then ahora+interval '15 minutes' else bloqueado_hasta end
   where estudiante=e.id;
  return rechazo;
 end if;
 update mpaz_seguridad.accesos set fallos=0,bloqueado_hasta=null where estudiante=e.id;
 insert into mpaz_seguridad.sesiones_estudiante(usuario,estudiante) values(u,e.id);
 return jsonb_build_object('autenticado',true,'estudianteId',e.id,'cursoId',e.curso,'nombre',e.nombre);
end $$;
create function public.mpaz_salida_estudiante() returns void language sql security definer set search_path='' as $$
 delete from mpaz_seguridad.sesiones_estudiante where usuario=auth.uid()
$$;

create function public.mpaz_guardar_pregunta(p_curso bigint,p_operacion uuid,p_datos jsonb,p_visible boolean default false,p_version bigint default null)
returns jsonb language plpgsql security definer set search_path='' as $$
declare p mpaz_v2.preguntas; alts text[]; distinto boolean; nueva boolean:=false;
begin
 perform mpaz_seguridad.exigir_curso(p_curso);
 if p_operacion is null then raise sqlstate '22023' using message='Falta operación'; end if;
 alts:=array[btrim(p_datos->>'alternativaA'),btrim(p_datos->>'alternativaB'),btrim(p_datos->>'alternativaC'),btrim(p_datos->>'alternativaD')];
 if exists(select 1 from unnest(alts) x where x is null or length(x) not between 1 and 500)
 or (select count(distinct lower(x)) from unnest(alts) x)<>4 then
  raise sqlstate '22023' using message='Cuatro alternativas distintas requeridas'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_curso::text||p_operacion::text,0));
 select * into p from mpaz_v2.preguntas where curso=p_curso and operacion=p_operacion for update;
 if p.id is null then
  nueva:=true;
  if p_version is not null then raise sqlstate '23505' using message='Pregunta no disponible para editar'; end if;
  insert into mpaz_v2.preguntas(curso,operacion,asignatura,titulo,instrucciones,pregunta,alternativas,correcta,max_intentos,explicacion,pista,visible)
  values(p_curso,p_operacion,p_datos->>'asignaturaId',btrim(p_datos->>'titulo'),btrim(p_datos->>'instrucciones'),btrim(p_datos->>'pregunta'),alts,
    (p_datos->>'respuestaCorrecta')::smallint,(p_datos->>'maxIntentos')::smallint,btrim(p_datos->>'explicacion'),coalesce(p_datos->>'pista',''),p_visible)
  returning * into p;
 else
  -- Cambios de contenido tras recibir intentos requieren una NUEVA actividad.
  distinto:=(p.asignatura,p.titulo,p.instrucciones,p.pregunta,p.alternativas,p.correcta,p.max_intentos,p.explicacion,p.pista) is distinct from
   (p_datos->>'asignaturaId',btrim(p_datos->>'titulo'),btrim(p_datos->>'instrucciones'),btrim(p_datos->>'pregunta'),alts,
    (p_datos->>'respuestaCorrecta')::smallint,(p_datos->>'maxIntentos')::smallint,btrim(p_datos->>'explicacion'),coalesce(p_datos->>'pista',''));
  -- Una creación reenviada no vuelve a publicar ni sobrescribe una edición posterior.
  if p_version is null then
   if distinto then raise sqlstate '23505' using message='Operación reutilizada con otros datos'; end if;
   return jsonb_build_object('actividadId',p.id,'creada',false,'version',p.version);
  end if;
  if p.version<>p_version then
   if p.version=p_version+1 and not distinto and p.visible=p_visible then
    return jsonb_build_object('actividadId',p.id,'creada',false,'version',p.version);
   end if;
   raise sqlstate '23505' using message='La pregunta cambió; vuelve a consultarla';
  end if;
  if distinto and exists(select 1 from mpaz_v2.intentos where actividad=p.id) then
   raise sqlstate '23505' using message='Conserva el historial creando otra pregunta'; end if;
  if distinto then
   update mpaz_v2.preguntas set asignatura=p_datos->>'asignaturaId',titulo=btrim(p_datos->>'titulo'),instrucciones=btrim(p_datos->>'instrucciones'),
    pregunta=btrim(p_datos->>'pregunta'),alternativas=alts,correcta=(p_datos->>'respuestaCorrecta')::smallint,
    max_intentos=(p_datos->>'maxIntentos')::smallint,explicacion=btrim(p_datos->>'explicacion'),pista=coalesce(p_datos->>'pista','') where id=p.id;
  end if;
  update mpaz_v2.preguntas set visible=p_visible,version=version+1 where id=p.id returning * into p;
 end if;
 return jsonb_build_object('actividadId',p.id,'creada',nueva,'version',p.version);
end $$;
create function public.mpaz_visibilidad(p_curso bigint,p_operacion uuid,p_visible boolean,p_retirada boolean default false)
returns void language plpgsql security definer set search_path='' as $$
begin
 perform mpaz_seguridad.exigir_curso(p_curso);
 -- Bloqueo de la misma fila usado al responder: retirada y envío se serializan.
 perform 1 from mpaz_v2.preguntas where curso=p_curso and operacion=p_operacion for update;
 if not found then raise sqlstate '22023' using message='Pregunta no disponible'; end if;
 update mpaz_v2.preguntas set visible=p_visible,retirada=p_retirada,version=version+1
 where curso=p_curso and operacion=p_operacion and (visible,retirada) is distinct from (p_visible,p_retirada);
end $$;
create function public.mpaz_estado_publicacion(p_curso bigint,p_operacion uuid) returns jsonb language plpgsql security definer set search_path='' as $$
begin
 perform mpaz_seguridad.exigir_curso(p_curso);
 return (select jsonb_build_object('publicada',not retirada,'retirada',retirada) from mpaz_v2.preguntas where curso=p_curso and operacion=p_operacion);
end $$;

create function mpaz_seguridad.pregunta_visible(p mpaz_v2.preguntas) returns jsonb language sql immutable set search_path='' as $$
 select jsonb_build_object('id',p.id,'asignaturaId',p.asignatura,'titulo',p.titulo,'instrucciones',p.instrucciones,'pregunta',p.pregunta,
  'alternativaA',p.alternativas[1],'alternativaB',p.alternativas[2],'alternativaC',p.alternativas[3],'alternativaD',p.alternativas[4],
  'maxIntentos',p.max_intentos,'pista',case when p.max_intentos=3 then p.pista else '' end)
$$;
create function public.mpaz_actividades_estudiante(p_asignatura text default null) returns jsonb
language plpgsql security definer set search_path='' as $$
declare e uuid:=mpaz_seguridad.estudiante(); c bigint;
begin
 select curso into c from mpaz_v2.estudiantes where id=e;
 return (select coalesce(jsonb_agg(mpaz_seguridad.pregunta_visible(p) order by p.id),'[]')
  from mpaz_v2.preguntas p where p.curso=c and p.visible and not p.retirada and (p_asignatura is null or p.asignatura=p_asignatura));
end $$;
create function public.mpaz_actividades_docente(p_curso bigint,p_asignatura text default null) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 perform mpaz_seguridad.exigir_curso(p_curso);
 return (select coalesce(jsonb_agg(mpaz_seguridad.pregunta_visible(p)||jsonb_build_object('visible',p.visible,'retirada',p.retirada,
  'respuestaCorrecta',p.correcta,'explicacion',p.explicacion,'operacion',p.operacion,'version',p.version) order by p.id),'[]')
  from mpaz_v2.preguntas p where p.curso=p_curso and (p_asignatura is null or p.asignatura=p_asignatura));
end $$;
create function mpaz_seguridad.resultado(i mpaz_v2.intentos,p mpaz_v2.preguntas) returns jsonb language sql immutable set search_path='' as $$
 select jsonb_build_object('numero',i.numero,'respuestaElegida',i.elegida,'correcta',i.correcta,'finalizada',i.finalizada,
  'respuestaCorrecta',case when i.finalizada then p.correcta else null end,'explicacion',case when i.finalizada then p.explicacion else null end)
$$;
create function public.mpaz_estado_respuesta(p_actividad bigint) returns jsonb language plpgsql security definer set search_path='' as $$
declare e uuid:=mpaz_seguridad.estudiante(); p mpaz_v2.preguntas; i mpaz_v2.intentos;
begin
 select q.* into p from mpaz_v2.preguntas q join mpaz_v2.estudiantes a on a.curso=q.curso
 where a.id=e and q.id=p_actividad;
 if p.id is null then raise sqlstate '42501' using message='Pregunta no disponible'; end if;
 select * into i from mpaz_v2.intentos where estudiante=e and actividad=p.id order by numero desc limit 1;
 if i.numero is null then return null; end if;
 return mpaz_seguridad.resultado(i,p);
end $$;
create function public.mpaz_responder(p_actividad bigint,p_operacion uuid,p_numero integer,p_respuesta integer) returns jsonb
language plpgsql security definer set search_path='' as $$
declare e uuid:=mpaz_seguridad.estudiante(); p mpaz_v2.preguntas; i mpaz_v2.intentos; anterior mpaz_v2.intentos;
begin
 if p_operacion is null or p_respuesta is null or p_respuesta not between 0 and 3 or p_numero is null then
  raise sqlstate '22023' using message='Intento inválido'; end if;
 select q.* into p from mpaz_v2.preguntas q join mpaz_v2.estudiantes a on a.curso=q.curso
 where a.id=e and q.id=p_actividad for update of q;
 if p.id is null then raise sqlstate '42501' using message='Pregunta no disponible'; end if;
 select * into i from mpaz_v2.intentos where estudiante=e and operacion=p_operacion;
 if i.numero is not null then
  if (i.actividad,i.numero,i.elegida) is distinct from (p_actividad,p_numero,p_respuesta) then
   raise sqlstate '23505' using message='Operación reutilizada'; end if;
  return mpaz_seguridad.resultado(i,p);
 end if;
 -- Otro dispositivo puede haber confirmado este número con otra clave. Mismo dato: ACK.
 select * into i from mpaz_v2.intentos where estudiante=e and actividad=p.id and numero=p_numero;
 if i.numero is not null then
  if i.elegida<>p_respuesta then raise sqlstate '23505' using message='El intento cambió'; end if;
  return mpaz_seguridad.resultado(i,p);
 end if;
 if not p.visible or p.retirada then raise sqlstate '42501' using message='Pregunta no disponible'; end if;
 select * into anterior from mpaz_v2.intentos where estudiante=e and actividad=p.id order by numero desc limit 1;
 if coalesce(anterior.finalizada,false) or p_numero<>coalesce(anterior.numero,0)+1 or p_numero>p.max_intentos then
  raise sqlstate '23505' using message='El intento cambió'; end if;
 insert into mpaz_v2.intentos(estudiante,actividad,numero,operacion,elegida,correcta,finalizada)
 values(e,p.id,p_numero,p_operacion,p_respuesta,p_respuesta=p.correcta,p_respuesta=p.correcta or p_numero=p.max_intentos) returning * into i;
 return mpaz_seguridad.resultado(i,p);
end $$;
create function mpaz_seguridad.progreso(p_estudiante uuid,p_asignatura text default null) returns jsonb language sql stable security definer set search_path='' as $$
 select jsonb_build_object('total',count(*),'completadas',count(*) filter(where i.finalizada),'correctas',count(*) filter(where i.correcta))
 from mpaz_v2.preguntas p join mpaz_v2.estudiantes a on a.curso=p.curso
 left join lateral(select * from mpaz_v2.intentos x where x.estudiante=a.id and x.actividad=p.id order by numero desc limit 1)i on true
 where a.id=p_estudiante and p.visible and not p.retirada and(p_asignatura is null or p.asignatura=p_asignatura)
$$;
create function public.mpaz_progreso(p_asignatura text default null) returns jsonb language sql security definer set search_path='' as $$
 select mpaz_seguridad.progreso(mpaz_seguridad.estudiante(),p_asignatura)
$$;
create function public.mpaz_resultados(p_curso bigint) returns jsonb language plpgsql security definer set search_path='' as $$
begin
 perform mpaz_seguridad.exigir_curso(p_curso);
 return (select coalesce(jsonb_agg(jsonb_build_object('estudianteId',a.id,'nombre',a.nombre,'retirado',a.retirado,
  'progreso',mpaz_seguridad.progreso(a.id), 'asignaturas',(select jsonb_object_agg(s,mpaz_seguridad.progreso(a.id,s))
   from unnest(array['lenguaje','matematica','ciencias','historia'])s),
  'historial',(select coalesce(jsonb_agg(jsonb_build_object('actividadId',i.actividad,'numero',i.numero,'respuestaElegida',i.elegida,
   'correcta',i.correcta,'finalizada',i.finalizada,'fecha',i.fecha) order by i.actividad,i.numero),'[]')
   from mpaz_v2.intentos i where i.estudiante=a.id)) order by a.nombre),'[]') from mpaz_v2.estudiantes a where a.curso=p_curso);
end $$;

-- Las funciones de PostgreSQL conceden EXECUTE a PUBLIC por defecto. Cerrar solo las nuevas.
revoke all on all functions in schema mpaz_seguridad from public,anon,authenticated;
grant execute on function mpaz_seguridad.es_dueno(bigint) to authenticated;
do $$declare r record; begin
 for r in select p.oid::regprocedure as firma from pg_proc p join pg_namespace n on n.oid=p.pronamespace
 where n.nspname='public' and p.proname in ('mpaz_catalogo','mpaz_docente_perfil','mpaz_cursos','mpaz_crear_curso',
 'mpaz_guardar_estudiante','mpaz_estudiantes','mpaz_retirar_estudiante','mpaz_ingreso_estudiante','mpaz_salida_estudiante',
 'mpaz_guardar_pregunta','mpaz_visibilidad','mpaz_estado_publicacion','mpaz_actividades_estudiante','mpaz_actividades_docente',
 'mpaz_estado_respuesta','mpaz_responder','mpaz_progreso','mpaz_resultados') loop
  execute format('revoke all on function %s from public,anon,authenticated',r.firma);
  execute format('grant execute on function %s to authenticated',r.firma);
 end loop;
end $$;
-- Identidad del nuevo catálogo es pública; no revela filas académicas.
grant execute on function public.mpaz_catalogo() to anon;
commit;
