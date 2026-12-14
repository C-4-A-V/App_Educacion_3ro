# Migración de MPAZ PRO a Supabase

## Estado

La aplicación aún utiliza las rutas y cookies de Spring para el acceso docente y operaciones remotas. Room conserva perfiles, cursos, actividades y avances locales. El esquema `mpaz` existente contiene datos y no se debe modificar ni exponer sin una migración revisada y probada.

## Transición

- Mantener Room como fuente local y conservar todas las migraciones e identificadores existentes.
- Autenticar docentes mediante Supabase Auth; asociar su UUID con el perfil local solo después de comprobar la identidad y la recuperación de datos. No asociar perfiles por coincidencia de correo.
- Conservar el ingreso estudiantil con RUT y PIN, confirmado por el usuario. Diseñar la verificación remota y la autorización por curso antes de activar el cliente remoto: un RUT o PIN enviado por el cliente no constituye por sí solo autorización para leer tablas. El PIN de cuatro dígitos requiere controles efectivos de intentos en el servidor; nunca se debe tratar como una contraseña robusta. Las claves secretas de Supabase y credenciales PostgreSQL nunca se distribuyen en el APK.
- Preparar migraciones aditivas y políticas RLS con permisos mínimos en un entorno aislado. Probar acceso cruzado entre docentes, cursos y estudiantes, y denegación de operaciones no autorizadas antes de considerar cambios de producción.
- Sincronizar mediante identificadores estables y operaciones idempotentes: registrar cambios pendientes en Room y marcar envío confirmado únicamente tras respuesta satisfactoria; conservar los intentos y reintentar sin duplicarlos.
- Validar progresos, estrellas, actividad retirada y resultados con los mismos datos en ambos dispositivos. Las pruebas en memoria y mocks no demuestran conectividad con Supabase.

## Información del incremento recibido

El siguiente contenido proviene del paquete de traspaso. Sus pruebas son históricas; no acreditan conectividad alojada de esta copia.

# Migración directa de MPAZ PRO a Supabase

## Estado: primer incremento, no activar como entrega completa

Revisión del 12 de diciembre de 2026. La experiencia final sigue siendo una app híbrida Kotlin/Compose/MVVM con Room y Supabase Auth/API/PostgreSQL. No se añadieron selectores de modo ni otro panel docente. El diseño y Pudú se conservan.

Este incremento prepara un contrato SQL aislado, un cliente directo docente, un cliente estudiantil y una cola durable de respuestas. **Todavía no conecta todo el recorrido estudiantil y los resultados de las pantallas existentes con ese contrato.** No demuestra sincronización entre teléfonos. No habilita ni migra producción automáticamente.

Sin propiedades de Supabase la infraestructura actual conserva Spring. Con las dos propiedades configuradas, registro/ingreso, catálogo, cursos, publicación y consultas docentes usan el adaptador directo. Las rutas heredadas todavía sin reemplazo rechazan la llamada: no vuelven silenciosamente a Spring. Esta configuración es para ensayos de integración; no producir un APK de entrega así hasta completar las pantallas pendientes.

## Base y acceso verificados

- Rama publicada `fix/integracion-final`: `04f55ac084f408734f58a838d97eff64b446ea4f`.
- `master`: `09debc55be2f48f37f090d722fd2b8e2dfc706f5`.
- PR #1 cerrado y fusionado; GitHub informa merge `6ca906b8732fef5c8693cfada77868a67ad818a6`.
- Copia nueva de trabajo: `codex/supabase-directo-20261212`, desde `04f55ac`. No se hizo pull/reset, commit, push ni despliegue. La copia antigua con cambios sin commit quedó intacta.
- No se encontró AGENTS.md aplicable. El documento de migración y TOML no estaban publicados; se incorporaron a partir del contenido facilitado por Camilo.
- El Dashboard alojado solicitó iniciar sesión. No se consultaron sus filas ni privilegios y no se ejecutó SQL allí. Se ofreció conectar Supabase para continuar con lectura autorizada.

El esquema `mpaz` y sus 13 tablas son información facilitada por el usuario, **no un inventario remoto comprobado**. No se confirmaron los GRANT efectivos, políticas, exposición en Data API, ubicación de extensiones, filas ni relaciones actuales. `supabase/auditoria_solo_lectura.sql` prepara esas consultas de metadatos sin modificar nada. La exposición alojada se debe confirmar también en API settings; una GUC nula no prueba que el esquema esté oculto.

## Contrato candidato, sin cambios en el legado

`supabase/migrations/202612120001_aula_directa.sql` crea exclusivamente objetos nuevos en `mpaz_v2` y `mpaz_seguridad`, y RPC `public.mpaz_*`. No consulta ni copia el esquema `mpaz`, no cambia sus políticas y no asigna sus cursos a cuentas nuevas. Si esos nombres ya existen, la migración falla para exigir revisión. Se ejecuta en una transacción.

Las tablas nuevas tienen RLS. Los roles cliente no tienen escritura directa. Los docentes solo pueden consultar sus propias filas mediante políticas. Las soluciones, hashes de PIN y sesiones no se exponen al estudiante por SELECT. Los RPC autorizan usando `auth.uid()` y propiedad comprobada en servidor. Se revocan también los privilegios predeterminados sobre los objetos nuevos y EXECUTE implícito en funciones; no se depende de los defaults del proyecto alojado.

| Operación | Contrato preparado |
| --- | --- |
| Registro e ingreso docente | Supabase Auth; cuenta con correo confirmado; RPC `mpaz_docente_perfil` |
| Catálogo | `mpaz_catalogo`, UUID persistente nuevo e independiente del legado |
| Cursos propios | `mpaz_cursos`, `mpaz_crear_curso`, clave UUID de operación estable |
| Estudiantes | `mpaz_guardar_estudiante`, `mpaz_estudiantes`, `mpaz_retirar_estudiante` |
| Acceso estudiantil | Auth anónimo + `mpaz_ingreso_estudiante` verificando RUT/PIN; sesión DB ligada al UID |
| Preguntas | `mpaz_guardar_pregunta`: creación idempotente y edición con versión esperada |
| Habilitar/retirar | `mpaz_visibilidad`, `mpaz_estado_publicacion` |
| Actividades autorizadas | `mpaz_actividades_estudiante`, `mpaz_actividades_docente` |
| Respuestas | `mpaz_responder`, `mpaz_estado_respuesta`; no se filtra solución durante un reintento |
| Avance y resultados | `mpaz_progreso`, `mpaz_resultados`; mismo conjunto activo y último intento |

Una creación reenviada no sobrescribe contenido ni vuelve a habilitar una pregunta ocultada. Una edición explícita requiere `p_version`; los conflictos devuelven rechazo y exigen volver a consultar. Con intentos existentes no se modifica el contenido: se crea otra actividad para conservar la interpretación del historial. Retirar conserva intentos, pero excluye la pregunta del avance activo.

Los cursos A/B/C son únicos por docente, no globalmente. El alumno nunca autoriza consultas proporcionando un curso o ID de otro estudiante. El contrato mantiene RUT único en el conjunto nuevo, coherente con el almacenamiento local actual; la convivencia de un mismo RUT en cursos simultáneos necesitaría otro modelo de matrículas, no duplicar credenciales.

## Acceso RUT/PIN

El PIN no se usa como contraseña de Supabase Auth ni como token. Auth crea una identidad anónima; el RPC verifica el PIN con bcrypt y registra una sesión estudiantil que vence a las ocho horas. Los RPC estudiantiles comprueban esa relación y que el alumno siga activo. El cierre elimina la sesión de DB cuando hay conexión; el cliente limpia su estado en memoria incluso si falla la red.

El servidor admite RUT con/sin puntos y guion, comprueba módulo 11 y rechaza prefijos cero. La primera revisión encontró que Android devuelve RUT sin guion: se agregó una regresión específica.

Controles preparados: cinco fallos bloquean 15 minutos; veinte fallos por alumno en 24 horas detienen intentos durante esa ventana; diez intentos por UID anónimo en 15 minutos. Cambiar el UID anónimo no evita el límite por alumno. Los rechazos se DEVUELVEN como respuesta negativa en vez de lanzar una excepción que revertiría los contadores. El mensaje no distingue RUT inexistente de PIN erróneo. El hash y los contadores no son accesibles al cliente.

Estos límites no convierten un PIN de cuatro dígitos en una contraseña robusta. Antes de producción hay que ensayar la configuración real de Auth anónimo, límites de alta de Auth, recuperación de PIN docente y observabilidad. No se habilitaron estas opciones en el proyecto alojado. La restauración/reset de PIN y su interfaz aún están pendientes.

## Room e identidad

Room pasa de 18 a 19 con una migración aditiva:

- `identidades_supabase`: catálogo + UUID real de Auth + ID de perfil remoto + ID local. No cambia ni elimina las relaciones antiguas.
- `envios_supabase`: catálogo + UUID estudiantil verificado + actividad + número, alternativa, UUID de operación, confirmación y ACK. No contiene PIN, contraseñas ni tokens.

La cola guarda antes del HTTP y confirma solo tras comprobar número, alternativa y coherencia del resultado. Una desconexión mantiene exactamente la misma orden. Otro alumno/catálogo no puede confirmar su fila. El cierre/reingreso no borra pendientes. Los pendientes no suman estrellas ni se presentan como respuestas recibidas por el servidor. Un conflicto permanece pendiente para una conciliación explícita; su UX está pendiente.

El cliente Auth conserva tokens solo en memoria y renueva con refresh token durante el proceso. Al reabrir se requiere ingreso; no hay persistencia de sesión cifrada ni nuevo acceso docente sin conexión. Room conserva los datos anteriores. No se guardan contraseñas y no se usa SavedStateHandle para tokens.

El perfil docente se obtiene con JWT confirmado y su UUID se comprueba contra el usuario de Auth. Una coincidencia de correo no reclama un perfil anterior. La recuperación exige credenciales del dispositivo; si el perfil ya tiene una relación de otro catálogo, se rechaza sin eliminarla. **La transferencia de perfiles ya vinculados a Spring aún requiere un procedimiento explícito y ensayado.** No copiar cursos por coincidencia de nombre ni IDs numéricos de catálogos diferentes.

## Sustitución de dependencias Android

| Código actual | Reemplazo / estado real |
| --- | --- |
| `DocenteRemotoRepository` + cookies Spring | Acepta `DocenteAutenticadoApi`; `ApiDocenteSupabase` usa Auth/RPC sin cookies. Adaptador preparado e integrado mediante configuración interna. |
| `ServicioActividadesServidor` | Identidad y cursos autorizados via `CatalogoSupabase`; operaciones genéricas inseguras se rechazan. |
| `CursosAutenticadosRepository` | Reutiliza sus claves durables y vínculos por catálogo con el nuevo adaptador. Falta recorrido UI contra Supabase real. |
| `PublicadorActividad` y retiro docente | Adaptador directo con claves conservadas. Edición versionada SQL preparada; todavía no conectada al editor actual. |
| Alta de estudiantes del ViewModel | El contrato antiguo carece de nombre y operación durable; se rechaza en Supabase. Falta conectar el formulario a `mpaz_guardar_estudiante` sin persistir PIN. |
| `SesionAulaEstudiante` / `AulaEnLineaApi` / rutas de prueba | Conservadas para transición; bloqueadas al seleccionar infraestructura Supabase. No son la implementación del cliente nuevo. |
| `ClienteAlumnoSupabase` | Acceso RUT/PIN, contexto verificado, actividades, estado y avance directos preparados; falta integrar con la navegación/Room actuales. |
| `RespuestaAulaRepository` | Reemplazo preparado: `RespuestasSupabaseRepository` + outbox Room. Todavía sin conectar al resolver de las pantallas. |
| Informes y avance de los ViewModels | Continúan consultando Room. `mpaz_resultados` y DTO remoto preparados; falta importar/conciliar y mostrar resultados reales. |
| Fotografías, preferencias, Pudú y Banco Mundial | Conservados; no se migraron fotos a Storage ni se verificaron estos flujos en un dispositivo en esta revisión. |

## Configuración para ensayos futuros

Solo URL y publishable/anon key públicas pueden entrar en BuildConfig mediante propiedades Gradle `mpazSupabaseUrl` y `mpazSupabaseClavePublica`. Se requieren ambas o ninguna. Se rechazan claves secretas/service_role y URL con credenciales. No se incluyó una clave real. El cliente evita reenvíos y redirecciones automáticas de solicitudes con credenciales.

No configurar estas propiedades para un APK de entrega hasta terminar la integración estudiantil y resultados. No hay selector visible de proveedores ni fallback al servidor anterior cuando falla Supabase. Las pruebas con Auth simulado no verifican correo, configuración GoTrue, PostgREST ni el backend alojado.

`supabase/config.toml` es exactamente un entorno local de prueba con API 54321, DB 54322 y Studio 54323. **No vincula el proyecto alojado.** El Docker anterior sigue fuera de este trabajo: no se arrancó ni se borraron volúmenes. Debe verificarse su aislamiento antes de usarlo.

## Pruebas y reproducción

Comandos Android, desde la raíz (en Windows usar `gradlew.bat`):

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintDebug
./gradlew :app:compileReleaseKotlin
python -B -m unittest discover -s tests/sql -v
```

Ejecutar variantes secuencialmente. Durante esta revisión KSP encontró un JSON vacío al generar el esquema compartido de dos variantes; la ejecución secuencial volvió a generar el esquema completo. No se borró una base del usuario para resolverlo.

Suite PostgreSQL aislada (Linux):

```sh
python -m pip install -r supabase/tests/requirements.txt
# Solo si los binarios privados de pgserver no incluyen pgcrypto:
python supabase/tests/preparar_pgcrypto.py
python -B -m unittest discover -s supabase/tests -v
```

`PostgresLocal` crea un clúster NUEVO, no acepta una URL de producción, publica exclusivamente `127.0.0.1`, desactiva sockets Unix, comprueba el binding y lo detiene conservando sus archivos. La biblioteca empaqueta PostgreSQL 16.2; el proyecto local TOML declara 17. Repetir en PostgreSQL 17/Supabase local aislado antes de desplegar. `pgcrypto` se compiló desde la fuente oficial 16.2, con SHA-256 oficial verificado. El ensayo inicial con sockets Unix no pudo arrancar; se sustituyó por TCP de loopback y se ejecutó la suite completa, incluida concurrencia.

La suite usa contexto `auth.uid()` y usuarios ficticios creados únicamente en ese clúster. Prueba SQL y RLS reales, no la emisión de JWT por GoTrue. No presenta ese ensayo como conectividad alojada.

## Siguientes pasos obligatorios

1. Inspeccionar metadatos/privilegios y relaciones reales con acceso autorizado de solo lectura; completar inventario antes de proponer cualquier cambio alojado.
2. Ensayar el contrato en una rama/proyecto Supabase aislado con Auth + PostgREST reales, correo/anon configurados y cuenta ficticia autorizada. La configuración alojada requiere acuerdo previo.
3. Conectar alta/baja/recuperación de PIN, estudiante RUT/PIN, caché autorizado y resolver a los clientes nuevos en las pantallas existentes. Conservar una sola experiencia y distinguir guardado local, pendiente y confirmado.
4. Conectar consulta docente e importación/cache del progreso usando identidades verificadas. Mantener histórico aparte del conjunto activo.
5. Ensayar pérdida de ACK, conflicto entre teléfonos, cierre real del proceso, desconexión y recuperación. Verificar los mismos intentos y estrellas en ambos teléfonos.
6. Ensayar Room 18→19 instrumentado y la transferencia explícita de identidades del legado. No reclamar perfiles por correo.
7. Recién con el recorrido completo demostrado considerar activar la infraestructura nueva en la entrega. Spring y el esquema `mpaz` permanecen conservados.


## Bloqueos identificados

Docker Desktop está iniciado y la CLI de Supabase 3.6.0 se ejecutó mediante `npx`. El entorno local arrancó, pero publicó puertos en todas las interfaces incluso usando una red de solo localhost; se detuvo conservando sus volúmenes hasta resolver el aislamiento. No se cuenta con una rama aislada de Supabase ni con lectura confirmada de privilegios efectivos. No se han aplicado migraciones, políticas, cambios de configuración ni consultas a datos de producción. El acceso remoto RUT/PIN requiere diseño e implementación de autenticación y limitación de intentos en el servidor.
