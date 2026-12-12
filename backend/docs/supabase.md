# Ejecutar MPAZ PRO con Supabase

Android llama a la API propia de Spring Boot. Spring se conecta a PostgreSQL de Supabase. Room conserva los datos locales. Este perfil permite probar el acceso docente y la API autenticada. El catálogo anterior y los datos Room requieren procesos de traslado independientes.

## Crear un catálogo nuevo

1. En el SQL Editor del proyecto Supabase crea un esquema dedicado. Déjalo fuera de los esquemas expuestos por la Data API.

   ```sql
   create schema if not exists mpaz;
   revoke all on schema mpaz from public, anon, authenticated;
   ```

2. En **Connect → Session pooler** copia el host y el usuario del puerto 5432. Descarga el certificado raíz de PostgreSQL del proyecto desde los ajustes de la base de datos. Usa una ruta absoluta a ese archivo. Define lo siguiente en PowerShell, desde la raíz del proyecto:

   ```powershell
   $env:SPRING_PROFILES_ACTIVE = 'supabase'
   $env:MPAZ_SUPABASE_HOST = 'HOST_DEL_SESSION_POOLER'
   $env:MPAZ_SUPABASE_USUARIO = 'postgres.REFERENCIA_DEL_PROYECTO'
   $env:MPAZ_SUPABASE_CERT = 'C:/certificados/supabase.crt'
   $env:MPAZ_SUPABASE_CLAVE = Read-Host 'Contraseña de PostgreSQL' -MaskInput
   .\gradlew.bat -p backend bootRun
   ```

   El proyecto usa Java 25 para el backend. El primer arranque crea las tablas mediante Hibernate y genera la identidad del catálogo. Las variables pertenecen al proceso de Spring.

3. Desde otra terminal, verifica que ambos recursos respondan y que el catálogo indique persistente = true:

   ```powershell
   Invoke-RestMethod 'http://127.0.0.1:8080/api/salud'
   Invoke-RestMethod 'http://127.0.0.1:8080/api/catalogo/identidad'
   ```

4. Para probar Android por USB, con depuración USB habilitada, ejecuta `adb reverse tcp:8080 tcp:8080` y abre la variante debug. Registra un docente ficticio y crea un curso. Confirma en Supabase que se guardaron el docente en `mpaz.docentes_aula` y la asociación con el curso en `mpaz.cursos_docentes_aula`. Reinicia Spring y vuelve a ingresar para comprobar que se conservan.

## APK y servidor remoto

Configura el perfil y las variables en el servidor, compila el backend con `./gradlew -p backend bootJar` y ejecuta el JAR generado en `backend/build/libs` con Java 25. Si un proxy HTTPS corre en el mismo servidor, Spring puede seguir escuchando en 127.0.0.1:8080. Si el alojamiento en contenedor requiere acceso desde otro proceso o interfaz, configura `SERVER_ADDRESS=0.0.0.0` y el puerto interno que indique el alojamiento. Usa el perfil supabase para la API autenticada.

Comprueba primero /api/salud y /api/catalogo/identidad dentro del servidor y después desde la URL HTTPS pública. Si falla la primera prueba, revisa los logs de Spring por errores de Java, DNS, TLS o credenciales. Si solo falla la segunda, revisa el proxy, el puerto y las reglas de red. Luego genera el APK apuntando a la URL HTTPS de Spring:

```powershell
.\gradlew.bat :app:assembleRelease "-PmpazServidorUrl=https://TU_BACKEND/"
```

Para la firma del equipo, configura las cuatro variables MPAZ_FIRMA_* descritas en el README principal.

## Traslado de registros existentes

El ZIP trae el código y los esquemas Room. Para importar un catálogo anterior hace falta el respaldo H2 o MySQL de Spring. El migrador existente está diseñado para H2 → MySQL. Para trasladar un catálogo a Supabase, conserva sus identificadores y relaciones, incluido el identificador de identidad_catalogo, y valida conteos y secuencias de identidad antes de usarlo desde Android. Haz la prueba en un esquema vacío con el arranque inicial deshabilitado (MPAZ_INICIALIZAR_CATALOGO=false) hasta verificar la copia. Los datos guardados en Room requieren acceso a la instalación original y sincronización explícita.

[Documentación oficial de conexión a Postgres](https://supabase.com/docs/guides/database/connecting-to-postgres)

## Despliegue HTTPS en Render

Crea un Web Service con runtime Docker, la rama que contiene el Dockerfile y la raíz del repositorio como contexto. El contenedor escucha en el puerto 10000. Configura /api/catalogo/identidad como ruta de salud para comprobar también el acceso a PostgreSQL.

En las variables de entorno de Render, configura SPRING_PROFILES_ACTIVE=supabase, MPAZ_SUPABASE_HOST, MPAZ_SUPABASE_USUARIO y MPAZ_SUPABASE_CLAVE. Añade el certificado descargado desde Supabase como archivo secreto supabase.crt y configura MPAZ_SUPABASE_CERT=/etc/secrets/supabase.crt. Solo el contenedor de Spring necesita esos valores. Usa la URL HTTPS que Render asigne al servicio al compilar Android.
