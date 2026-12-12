# Backend de MPAZ PRO

Proyecto Spring Boot independiente de Android. La versión de depuración permite conectar cursos, compartir preguntas confirmadas y recibir respuestas de prueba. Existe una API docente autenticada para sesiones y cursos; la sincronización de estudiantes y resultados entre dispositivos aún no está terminada.

## Estado de autenticación y resultados

El perfil `sesion-prueba` dispone de sesiones de estudiante y consulta por el curso asociado a la identidad del servidor. El progreso de prueba cuenta solo publicaciones activas y el último intento finalizado de cada actividad; un reenvío idéntico no aumenta el avance ni las estrellas. Las respuestas de actividades retiradas se conservan en el historial.

La sesión de estudiante de prueba aún no está conectada a las pantallas Android de entrega. El perfil `aula-autenticada` incluye ahora una API docente separada, descrita más abajo. `aula-local` y `sesion-prueba` son perfiles experimentales locales y no deben exponerse como servicio de entrega.

La prueba `ActividadesSesionPruebaTest` comprueba separación de cursos y estudiantes, reenvío, reintento, progreso y retiro en H2 en memoria. Se ejecuta desde la raíz:

```powershell
.\gradlew.bat -p backend '-Dorg.gradle.java.home=C:\Program Files\Android\Android Studio\jbr' test --tests 'com.example.mpazpro.backend.ActividadesSesionPruebaTest'
```

## API docente autenticada

El perfil `aula-autenticada` expone una API separada. Las rutas antiguas de cursos, publicaciones y aula local quedan desactivadas cuando este perfil está activo. Android integra el acceso docente y la consulta y creación de cursos con esta API. El resto de los recorridos autenticados y las medidas para el despliegue siguen pendientes.

- `POST /api/docentes/sesion/registro`: `{"correo":"docente@ejemplo.cl","clave":"una-clave-de-10-o-mas"}`.
- `POST /api/docentes/sesion/login`: mismo cuerpo. Devuelve una cookie de sesión.
- `GET /api/docentes/sesion` y `POST /api/docentes/sesion/logout`: consultar o cerrar la sesión.
- `GET /api/docentes/cursos` y `POST /api/docentes/cursos` con `{"seccion":"B"}`: listar cursos asignados y crear uno nuevo. Para crear, Android envía `Idempotency-Key` con un UUID canónico persistido para la operación.
- `POST /api/docentes/cursos/{cursoId}/publicaciones`: recibe el cuerpo de actividad completa y la cabecera `Idempotency-Key` con UUID.
- `POST /api/docentes/cursos/{cursoId}/publicaciones/retirar`: recibe una lista JSON de claves.
- `GET /api/docentes/cursos/{cursoId}/actividades/{actividadId}/resultados`: resumen de finalizadas y correctas.

La clave de creación queda asociada al docente autenticado y a la sección solicitada. El primer envío exitoso responde `201`; repetir la misma clave y sección devuelve el mismo curso con `200`. Reutilizar la clave para otra sección responde `409` y una clave inválida responde `400`. Curso, permiso y operación se guardan en una sola transacción. Por compatibilidad, el servidor todavía acepta solicitudes sin clave, pero estas no permiten reconciliar de forma idempotente un resultado incierto.

Las operaciones de curso usan la identidad de la sesión. **La sección sigue siendo única en todo el catálogo**, por lo que dos docentes no pueden crear cada uno su propio 3.º A: la segunda creación recibe `409`. Esta limitación debe resolverse mediante una migración y un rediseño del catálogo que preserven las relaciones existentes. Un curso existente no se asigna al registrarse ni puede reclamarse por HTTP. Para la transición, una persona administradora con acceso a la base debe verificar manualmente la pertenencia y ejecutar la tarea local explícita `asignarCursoLocal --args="correo seccion"` con las variables MySQL configuradas; esta operación no crea cursos ni cuentas y es idempotente. No se ha ejecutado sobre los datos existentes.

Las contraseñas docentes se derivan con PBKDF2-HMAC-SHA256 y salt aleatorio. El límite de intentos es local al proceso y la sesión usa memoria del servidor: antes de exponerlo hay que completar HTTPS, cookies seguras y protección adecuada para despliegue. Los resultados de la API docente son agregados; la integración autenticada de publicaciones y del informe detallado en Android sigue pendiente.

## Aula autenticada de desarrollo

Para el flujo de estudiante, activa conjuntamente los perfiles `aula-autenticada,sesion-prueba`. El docente autenticado puede dar de alta una identidad con `POST /api/docentes/cursos/{cursoId}/estudiantes`, enviando `rut` con guion y `pin` de cuatro dígitos. Solo se admiten cursos asignados al docente; un RUT existente produce 409 y no modifica su cuenta. El estudiante inicia sesión en `/api/sesion-estudiante-prueba/login` y la respuesta incluye el `cursoId` asociado. Estas rutas de estudiante son locales y experimentales; no se deben exponer a Internet.

La carga opcional de una cuenta docente de demostración requiere el perfil adicional `desarrollo-demo` y las variables de entorno `MPAZ_DEMO_CORREO` y `MPAZ_DEMO_CLAVE`. Sin ellas no crea cuentas. Deshabilitar el perfil no elimina datos existentes.

## Requisitos

- JDK 25 (por ejemplo, el que viene con Android Studio).
- Acceso a Maven Central para descargar las dependencias.

## Ejecutar en Windows

Desde la raíz de MPAZ PRO, usando el wrapper de Gradle existente:

```powershell
.\gradlew.bat -p backend '-Dorg.gradle.java.home=C:\Program Files\Android\Android Studio\jbr' bootRun
```

El servidor escucha únicamente en el computador local. Abre `http://127.0.0.1:8080/api/salud`: debe indicar que el servicio está activo. Para detenerlo, presiona Ctrl+C en la terminal.

## Catálogo compartido de desarrollo

Se utiliza una base separada de la base anterior `datos/mpaz`. Desde la raíz del proyecto:

```powershell
.\gradlew.bat -p backend '-Dorg.gradle.java.home=C:\Program Files\Android\Android Studio\jbr' bootRun '--args=--server.port=8083 --spring.datasource.url=jdbc:h2:file:./datos/catalogo_compartido --spring.jpa.hibernate.ddl-auto=update --spring.profiles.active=aula-local'
```

Para el emulador conectado, en otra terminal ejecuta:

```powershell
adb -s emulator-5554 reverse tcp:8080 tcp:8083
```

Si el identificador del emulador cambia, consulta `adb devices` y usa el indicado. La pantalla docente «Actividades del servidor · prueba» permite revisar cursos. Los cursos vinculados mantienen sus datos locales. Las actividades nuevas se guardan primero en el dispositivo y el docente decide cuáles compartir; el envío requiere confirmación. Las publicaciones pendientes se pueden reintentar desde la app. En depuración, un estudiante cuyo curso esté vinculado puede consultar y responder preguntas remotas, usando un identificador aleatorio local en lugar de RUT o PIN. Este flujo es experimental: los resultados remotos todavía no aparecen en el resumen docente ni se incluyen en el progreso local, y la identidad del estudiante no se sincroniza entre dispositivos. El perfil `aula-local` es solo para pruebas con datos ficticios: escucha en el computador local, no autentica docentes y no debe exponerse a Internet. Las bases temporales no permiten guardar vínculos.

## MySQL local de prueba

El perfil opcional `mysql` usa las variables `MPAZ_MYSQL_URL`, `MPAZ_MYSQL_USUARIO` y `MPAZ_MYSQL_CLAVE`. H2 sigue siendo la base predeterminada. Configura las variables en la terminal y no subas contraseñas a Git. Por ejemplo, con un servidor local y una base de prueba previamente creada:

```powershell
$env:MPAZ_MYSQL_URL = 'jdbc:mysql://127.0.0.1:3307/mpaz_prueba'
$env:MPAZ_MYSQL_USUARIO = 'usuario_de_prueba'
$env:MPAZ_MYSQL_CLAVE = 'contraseña_de_prueba'
.\gradlew.bat -p backend '-Dorg.gradle.java.home=C:\Program Files\Android\Android Studio\jbr' bootRun '--args=--server.port=18083 --spring.profiles.active=mysql,aula-local'
```

En el computador de desarrollo, el catálogo migrado utiliza el contenedor `mpaz-mysql-aula`, la base `mpaz_aula` y el puerto local 3308. Para iniciarlo, usa Docker Desktop y configura la URL `jdbc:mysql://127.0.0.1:3308/mpaz_aula`; inicia Spring con los perfiles `mysql,aula-local` y el puerto 8083. El contenedor `mpaz-mysql-prueba` es una base separada y no contiene el catálogo migrado.

El migrador H2→MySQL existente todavía no admite las tablas de identidades docentes ni `operaciones_curso_docente`: ante tablas desconocidas detiene la operación antes de copiar. No se deben considerar migradas esas cuentas, permisos u operaciones; su migración segura está pendiente.

Este perfil crea o actualiza las tablas para desarrollo en la base elegida. Una base nueva tiene su propio identificador de catálogo: no se deben reemplazar los vínculos existentes de Android ni interpretar esa base vacía como una migración. Antes de trasladar H2 a MySQL hay que preparar una copia, conservar la identidad del catálogo y verificar todas las relaciones y datos. La conexión MySQL no sincroniza automáticamente estudiantes, fotos ni resultados.

## Consulta de actividades

- `POST http://127.0.0.1:8080/api/actividades`: crea una actividad de prueba con `asignaturaId`, `titulo` y `pregunta`.
- `GET http://127.0.0.1:8080/api/actividades/{id}`: consulta una actividad por su identificador.
- `PUT http://127.0.0.1:8080/api/actividades/{id}`: actualiza los tres campos de una actividad de prueba.
- `DELETE http://127.0.0.1:8080/api/actividades/{id}`: elimina esa actividad; responde con 404 si no existe.
- `GET http://127.0.0.1:8080/api/actividades`: devuelve todas las actividades del backend.
- `GET http://127.0.0.1:8080/api/actividades?asignaturaId=matematica`: filtra por asignatura.
- Una instalación nueva devuelve `[]` porque la base comienza vacía. Las actividades guardadas en Room no se copian automáticamente.

Para crear una actividad ficticia con el servidor en ejecución, usa una segunda terminal de PowerShell:

```powershell
Invoke-RestMethod -Uri 'http://127.0.0.1:8080/api/actividades' -Method Post -ContentType 'application/json' -Body '{"asignaturaId":"matematica","titulo":"Suma de prueba","pregunta":"Cuanto es 2 + 2?"}'
```

Se aceptan las asignaturas `matematica`, `lenguaje`, `ciencias` e `historia`; el título y la pregunta son obligatorios. Esta primera versión es un registro de prueba de tres campos, no una actividad completa con alternativas y curso.

La base H2 de desarrollo se guarda en `backend/datos/`, que está excluida de Git. La configuración de actualización automática de tablas es para desarrollo local; antes de una entrega con datos reales habrá que definir migraciones y protección apropiadas.

Para ejecutar la prueba de la API con datos ficticios en una base independiente en memoria:

```powershell
.\gradlew.bat -p backend '-Dorg.gradle.java.home=C:\Program Files\Android\Android Studio\jbr' test
```

El backend usa sus propios archivos de configuración Gradle, aunque por ahora comparte el wrapper del proyecto Android. La API de actividades completas permanece deshabilitada por defecto: su perfil experimental no debe usarse con datos reales.

## PostgreSQL de Supabase

Consulta [Ejecutar MPAZ PRO con Supabase](docs/supabase.md) para configurar y verificar el perfil de la entrega.
