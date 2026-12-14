-- Ejecutar solo con acceso administrativo autorizado. No consulta filas personales.
-- No modifica tablas, políticas, privilegios ni configuración.
begin read only;
select n.nspname as esquema, c.relname as tabla,
       c.relrowsecurity as rls, c.relforcerowsecurity as rls_forzada,
       pg_get_userbyid(c.relowner) as propietario
from pg_class c join pg_namespace n on n.oid=c.relnamespace
where n.nspname in ('mpaz','mpaz_v2','mpaz_seguridad') and c.relkind='r'
order by 1,2;
select table_schema, table_name, column_name, data_type, is_nullable
from information_schema.columns where table_schema='mpaz' order by table_name, ordinal_position;
select n.nspname, c.relname, con.conname, pg_get_constraintdef(con.oid)
from pg_constraint con join pg_class c on c.oid=con.conrelid
join pg_namespace n on n.oid=c.relnamespace where n.nspname='mpaz' order by 2,3;
select schemaname, tablename, policyname, roles, cmd, qual, with_check
from pg_policies where schemaname in ('mpaz','mpaz_v2','mpaz_seguridad');
select grantee, table_schema, table_name, privilege_type
from information_schema.table_privileges
where table_schema in ('mpaz','mpaz_v2','mpaz_seguridad') order by 2,3,1,4;
select grantee, routine_schema, routine_name, privilege_type
from information_schema.routine_privileges
where routine_schema in ('mpaz','mpaz_v2','mpaz_seguridad')
   or (routine_schema='public' and left(routine_name,5)='mpaz_') order by 2,3,1;
-- Efectivos, incluyendo membresías/herencia; la lista de GRANT explícitos no basta.
select r.rolname,n.nspname,c.relname,
 has_schema_privilege(r.oid,n.oid,'USAGE') as uso_esquema,
 has_table_privilege(r.oid,c.oid,'SELECT') as puede_select,
 has_table_privilege(r.oid,c.oid,'INSERT') as puede_insert,
 has_table_privilege(r.oid,c.oid,'UPDATE') as puede_update,
 has_table_privilege(r.oid,c.oid,'DELETE') as puede_delete,
 has_table_privilege(r.oid,c.oid,'TRUNCATE') as puede_truncate
from pg_roles r cross join pg_class c join pg_namespace n on n.oid=c.relnamespace
where r.rolname in ('anon','authenticated') and c.relkind='r'
 and n.nspname in ('mpaz','mpaz_v2','mpaz_seguridad') order by 2,3,1;
select e.extname,n.nspname as esquema_extension from pg_extension e
join pg_namespace n on n.oid=e.extnamespace where e.extname='pgcrypto';
select current_setting('pgrst.db_schemas', true) as esquemas_data_api;
-- NULL aquí no confirma qué esquemas expone el servicio alojado: revisar API settings.
rollback;
