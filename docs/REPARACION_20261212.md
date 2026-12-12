# Reparación verificada — 12 de diciembre de 2026

## Incremento Supabase recibido

Se incorporaron selectivamente el cliente directo de ensayo, la migración Room 18→19, una cola local de respuestas y un contrato SQL candidato. El paquete indica que sus pruebas anteriores incluyeron SQL y clientes simulados; esos resultados son históricos y no prueban conexión alojada. El acceso estudiantil, la conciliación offline y los resultados todavía no están conectados de extremo a extremo. El SQL no se ha aplicado a producción y se conserva el TOML local.

## Continuación posterior

- Nueva consulta: `master` sigue en `ee7cc90da472105a0d56d589a7451dfd262ff224`. La comparación en GitHub respecto a `e1d7bd2` muestra un aula sincronizada, cambios de resultados y backend, pruebas y herramientas de importación; no se han integrado ni evaluado completamente contra los cambios locales.
- El APK del teléfono tenía un SHA-256 distinto del APK debug compilado. `adb install -r` actualizó la app sin desinstalarla y terminó correctamente; la app abrió en el HONOR y se navegó hasta el formulario «Crear cuenta docente». Aún no se ha enviado el registro ni comprobado datos en el servidor.

- Se confirmó la rama `fix/integracion-final` y HEAD `cd0ec217b77f8b0918d46c39f75539d3f84aa404`; los cambios existentes permanecen sin commit. `git ls-remote` mostró que master avanzó a `ee7cc90da472105a0d56d589a7451dfd262ff224`; no se hizo pull ni se actualizaron referencias.
- Render respondió HTTP 200 en `/api/salud`. Esta respuesta no verifica credenciales, sincronización ni persistencia en Supabase.
- Se corrigió una carrera en `ResolverActividadViewModel`: un envío que termina después de cambiar el contexto ya no actualiza la pantalla de otra actividad. La persistencia anterior se conserva. La carrera se identificó por inspección; no se ha reproducido mediante una prueba específica.
- Ejecución nueva: `assembleDebug` y 35 pruebas unitarias aprobadas; nueve instrumentadas de `RecorridoLocalDocenteEstudianteTest` y `ActividadesAprendizajeTest` aprobadas en el emulador, con bases de prueba y la protección de conservación de APK activa. No se ejecutaron instrumentadas en la base real del teléfono.
- El teléfono HONOR fue detectado y MPAZ PRO estaba en primer plano. El acceso autenticado y el recorrido visual completo siguen pendientes de que el usuario ingrese directamente. No se ha verificado sincronización real: el resumen docente consulta Room y el aula remota estudiantil continúa restringida a debug.

## Base y conservación de avances

- Repositorio: `C-4-A-V/App_Educacion_3ro`.
- Rama de trabajo: `fix/integracion-final`; HEAD local: `cd0ec21`.
- La página de GitHub y el comentario del ZIP descargado confirmaron `master` en `e1d7bd22f0010d12d34160663fe4a6b5fb57a220`, sin commits posteriores visibles.
- Git no pudo consultar el remoto desde la terminal por DNS. No se actualizaron las referencias locales ni se realizó un merge de Git.
- Se incorporó el contenido de ese commit comparando tres versiones: HEAD, archivos locales y ZIP remoto. Los archivos afectados se respaldaron antes de escribirlos en `.artifacts/reconcile-e1d7/local-before.zip`. El resto de los cambios previos y archivos sin seguimiento se conservó.
- El borrador adjunto fallaba inicialmente en cinco archivos. Se revisó y trasladó selectivamente después de incorporar la base actual. Todo sigue sin commit, push ni despliegue.

## Comportamiento corregido

- Listado, resolución y Continuar usan las preguntas habilitadas también en depuración; la navegación local ya no se bloquea por ser debug.
- El progreso activo general, por asignatura y en el resumen docente excluye preguntas ocultas o retiradas. Las consultas históricas siguen disponibles.
- El total y los resultados se calculan sobre el mismo curso y el último intento de cada actividad, conservando el historial y una estrella por actividad acertada.
- La resolución experimental del aula usa la misma sesión autenticada que su listado y progreso. Sus envíos pendientes se guardan separados del mecanismo anterior. Esta ruta conserva la restricción a depuración.
- Se recuperó la migración Room 17→18 y la configuración PostgreSQL/Supabase ya existente en el remoto. No se ejecutaron operaciones sobre Supabase.
- Debug y release apuntan por defecto a `https://mpaz-pro.onrender.com/`. Para un servidor de pruebas local se permite `-PmpazServidorPruebasUrl=http://127.0.0.1:8080/` solo en debug.
- Release conserva la minificación deshabilitada y exige una configuración de firma completa o ninguna. No sustituye silenciosamente la firma externa por debug. No se generó ni instaló un release nuevo.
- Se desactivó la desinstalación automática del ejecutor instrumentado con `android.injected.androidTest.leaveApksInstalledAfterRun=true`, opción comprobada en las fuentes de AGP 9.5.2.
- El acceso docente distingue rechazos de credenciales, sesión vencida después del login, permisos, límite de intentos, indisponibilidad HTTP 5xx, demoras y conexión. Los errores HTTP del catálogo reciben el mismo tratamiento. Los detalles internos de las excepciones no se muestran. Un 404 previo al login puede significar cuenta inexistente o servicio ausente; no se presenta como contraseña incorrecta.

## Pruebas ejecutadas en esta sesión

| Comprobación | Resultado |
| --- | --- |
| `:app:assembleDebug` y arranque observado | Correctos en el emulador Medium Phone API 37.0 |
| `:app:testDebugUnitTest` | 35 aprobadas, cero fallos; incluye cinco pruebas nuevas de mensajes de acceso |
| `:app:lintDebug` | Cero errores, 28 advertencias |
| Compilación de pruebas instrumentadas | Correcta |
| Instrumentadas seleccionadas | 15 aprobadas, cero fallos y cero omitidas |
| Backend, tarea `test` | 32 aprobadas y dos MySQL omitidas, cero fallos |
| `python -B -m unittest discover -s tests/sql -v` | Nueve aprobadas |
| `git diff --check` | Sin errores |

Las instrumentadas ejecutaron `RecorridoLocalDocenteEstudianteTest`, `ActividadesAprendizajeTest`, `PistasAprendizajeTest` y `SesionAulaEstudianteIntegracionTest`. Cubren habilitación, RUT/PIN, Continuar, prácticas/evaluaciones, reintentos simultáneos, estrellas, informes, migraciones desde los esquemas 6 y 7 hasta 18, y recuperación de envíos con MockWebServer. Utilizan Room en memoria o bases temporales de prueba; no borran `mpaz.db`.

Spring se comprobó con H2 y catálogos de prueba, no con PostgreSQL desplegado. Las dos pruebas omitidas corresponden a migraciones MySQL. No equivalen a pruebas aprobadas.

En Android Studio quedaron las configuraciones `Verificar MPAZ`, `Probar recorrido local` y `Verificar backend local` para repetir estas comprobaciones.

En la continuación se repitieron las pruebas unitarias, lint, assembleDebug y compilación instrumentada por los cambios de mensajes. Las 15 instrumentadas, nueve pruebas SQL y pruebas del backend corresponden a la ejecución anterior de esta misma reparación; no se repitieron para este cambio de mensajes.

## Límites pendientes

- Recorrido completo en pantallas con una cuenta docente real contra Render, incluida cámara y galería.
- Sincronización de estudiantes, respuestas, progreso e informes entre dispositivos. Las pruebas locales y los mocks no la demuestran.
- Suite instrumentada completa, validación de release y compatibilidad de firma con la instalación del teléfono.
- Los avisos de lint existentes no se consideran resueltos.
- En la continuación, el emulador permanecía en el formulario docente vacío. Se solicitó al usuario ingresar directamente con su cuenta, sin comunicar la contraseña por chat. No se pudo comprobar aún el panel autenticado contra Render.
- En el nuevo intento del 12 de diciembre, la consulta HTTPS desde la terminal falló por resolución DNS. El navegador sí mostró la página de Render «Application loading» / «Service waking up» al consultar `GET /api/docentes/sesion`; no se obtuvo todavía una respuesta de Spring. Esta observación no demuestra un fallo de credenciales ni confirma el estado de PostgreSQL. El emulador seguía con los campos de acceso vacíos. No se enviaron credenciales, ni se instaló o desinstaló la app en este intento.
- Posteriormente Android Studio detectó el teléfono físico HONOR MTN-NX3 (API 36). Se abrió su vista de pantalla, se localizó la app ya instalada y se comprobó visualmente el arranque hasta la bienvenida y la navegación a «Acceso docente». Los campos estaban vacíos; el recorrido autenticado continúa pendiente de ingreso del usuario. En esta comprobación no se instalaron APK, no se borraron datos ni se ejecutaron pruebas instrumentadas sobre el teléfono.

## APK comprobado

- Archivo: `app/build/outputs/apk/debug/app-debug.apk`.
- Variante debug, con el destino HTTPS de Render comprobado dentro del APK.
- El APK recompilado con los mensajes de acceso nuevos no se instaló durante la continuación. El emulador conserva la versión de la prueba anterior, en la pantalla de acceso docente; el teléfono no se modificó.
- SHA-256 actualizado: `BFC3FE054111FD132768500C4FDC97677811FD56D224E1845814CE27A1A94B0A`.
- Incidencia: antes de configurar la opción anterior, el ejecutor instrumentado retiró automáticamente la app del emulador al terminar. No se puede afirmar que sus datos previos se conservaran. El teléfono físico no se modificó. Se informó al usuario y se corrigió la configuración para las siguientes ejecuciones.
- Después de activar la conservación se repitieron las 15 instrumentadas, todas aprobadas. Se comprobó visualmente que MPAZ PRO permanecía instalada al finalizar y se abrió de nuevo hasta la bienvenida.
