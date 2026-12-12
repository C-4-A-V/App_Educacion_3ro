# Consolidación de copias de MPAZ PRO

## Comparación

La carpeta principal parte de `fd9e2f6d3c266a85eb60da809c0587583b07f9b6` y contiene cambios locales sin commit del incremento Supabase. La copia aislada `.artifacts/integracion-pr` está limpia en `04f55ac` y tiene como ancestro común `fd9e2f6`. Se compararon las 25 rutas cambiadas entre ambos commits y los cambios y archivos nuevos locales; no se hizo merge, reset ni pull.

El respaldo previo legible `.artifacts/respaldo_consolidacion_mpaz.json` contiene 52 archivos de código, pruebas, documentación y SQL, incluyendo el incremento Supabase. No incluye archivos ZIP ni bases de datos. Las dos carpetas originales se conservan.

## Resultado

El respaldo de intentos por actividad de la copia aislada ya fue incorporado a la carpeta principal, junto con una corrección que conserva los intentos de estudiantes trasladados. La prueba SQL comprueba que conserva el historial y restringe la consulta al docente propietario. Los cambios de Supabase en curso y la migración Room 18→19 se conservan.

La copia aislada incluye una pantalla independiente que autentica con un código y llama endpoints de Spring, junto con controladores, scripts y configuración de ese backend. No se conectó ese recorrido heredado ni se activó su perfil en Supabase; hacerlo reintroduciría Spring en el flujo nuevo y un segundo acceso, sin demostrar compatibilidad con RUT/PIN o RLS. Esos archivos permanecen disponibles en la copia aislada para consultar y migrar sus reglas explícitamente. Las diferencias de documentación de release se refieren a la URL de Spring y no acreditan configuración directa de Supabase.

## Comprobaciones posteriores

- `:app:assembleDebug`, `:app:testDebugUnitTest`, `:app:lintDebug` y `:app:compileDebugAndroidTestKotlin`: correctos; Gradle reutilizó tareas ya actualizadas cuando correspondía. La compilación de pruebas instrumentadas no equivale a ejecutarlas.
- `python -B -m unittest discover -s tests/sql -v`: 15 pruebas aprobadas con SQLite en memoria, incluida la migración 18→19 y conservación de datos. No sustituye una prueba instrumentada de Room.
- No se han ejecutado pruebas contra Supabase alojado ni la interfaz completa en dos dispositivos.

## Pendiente

Integrar las pantallas de estudiante, edición, progreso y resultados con el cliente Supabase existente; validar RLS y autenticación RUT/PIN, migración y mapeo de identidades, conciliación y sincronización entre dispositivos en un entorno aislado. Los datos existentes de Room y las tablas alojadas no se han modificado. No se ha demostrado el recorrido completo con Supabase ni se ha desplegado la integración.

## Incremento de alta docente y estudiante

Se conectó el formulario existente de estudiantes al cliente directo para la configuración experimental de Supabase. Room 19→20 agrega una operación durable sin PIN ni tokens. El alta local y su operación se insertan en una transacción. Antes de enviar se verifica la sesión, la identidad local y el vínculo del curso; el RPC candidato también comprueba la propiedad en el servidor. La respuesta debe corresponder al curso, nombre, RUT y UUID esperado antes de marcarse confirmada. Si falla, se conserva el pendiente y el docente puede reintentar con el mismo PIN. El acceso no se modifica localmente después de iniciar un alta remota. La fotografía sigue disponible y es opcional para el alta con nombre, RUT y PIN.

La configuración de Supabase está vacía en la compilación debug comprobada. No se han enviado datos a Supabase ni probado las pantallas contra un servidor aislado. El cliente directo se habilita únicamente en debug aunque se proporcionen propiedades de Supabase; la ruta release permanece desactivada hasta completar y verificar el recorrido.

Pruebas de esta ejecución: compilación debug, pruebas unitarias y lint correctos; 18 pruebas SQL en SQLite aislado correctas, con tres pruebas nuevas de migración y estado local. SQLite no demuestra RLS, Auth ni la comunicación remota. La suite PostgreSQL aislada no arrancó: al Python disponible le falta psycopg. La migración Room 19→20 requiere además una prueba instrumentada con base de ensayo. Ninguna de estas pruebas confirma datos en Supabase.
