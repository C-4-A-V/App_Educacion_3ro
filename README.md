# MPAZ PRO

Esta rama contiene una [reconstrucción parcial del Piloto 1.4.1](docs/RECONSTRUCCION_PILOTO.md), con instrucciones de arranque y configuración de Supabase.

Aplicación Android educativa para estudiantes de 3.º básico en Chile. Permite que docentes organicen cursos y actividades, y que estudiantes practiquen Lenguaje, Matemática, Ciencias Naturales e Historia con retroalimentación y seguimiento de progreso.

Proyecto académico de **DSY1105: Desarrollo de Aplicaciones Móviles**, Duoc UC.

## Equipo y seguimiento

- Grupo 4.
- Camilo Alejandro Alegría Vargas.
- Javier Ignacio Alegría Vargas.
- Repositorio configurado: [App_Educacion_3ro](https://github.com/C-4-A-V/App_Educacion_3ro).
- Tablero Trello: pendiente de proporcionar el enlace.
- [Planificación para trasladar al tablero](docs/PLANIFICACION.md).
- [Cumplimiento técnico y evidencias pendientes](docs/CUMPLIMIENTO_GUIAS_DSY1105.md).

El historial de Git registra cambios del proyecto; las evidencias de colaboración se incorporarán cuando estén disponibles.

## Funcionalidades

- Acceso y registro local de docentes, con hash y salt de contraseña.
- Creación de cursos con secciones automáticas y confirmación, y registro de estudiantes con fotografía, RUT validado y PIN de cuatro dígitos configurado por el docente. Los nombres reconocidos se muestran uniformemente. En la versión de prueba, la app conecta automáticamente los cursos con el servidor y reintenta mientras el panel está abierto; las secciones ambiguas o catálogos diferentes requieren revisión. El docente puede retirar varios estudiantes del curso y restaurarlos con su perfil y avances; mientras están retirados no pueden acceder.
- Cámara mediante TakePicture, galería mediante GetContent y FileProvider de alcance limitado.
- Creación de actividades con cuatro alternativas, validaciones por campo y explicación de la respuesta. En el flujo de prueba, el docente debe compartirlas para que aparezcan al estudiante; guardar una actividad no la publica automáticamente.
- En la versión de prueba, los cursos y las preguntas compartidas se consultan al entrar o regresar a su pantalla y cada 20 segundos mientras está visible. Se vuelve a intentar si falla la conexión; la flecha del panel también permite revisar los cursos manualmente. La actualización no publica preguntas sin confirmación ni sincroniza estudiantes, fotos o resultados entre dispositivos.
- El selector presenta una sola lista de cursos e incorpora los cursos existentes en el servidor cuando no hay ambigüedades. En Actividades se filtra entre todas, compartidas y no compartidas; las preguntas que no tienen copia local son de solo consulta. Los estudiantes y sus resultados aún no se sincronizan entre dispositivos.
- El docente selecciona una o varias preguntas, elige el curso actual u otro curso local vinculado y confirma antes de compartir. Cada curso recibe una copia independiente y los reintentos reutilizan su clave de publicación.
- La selección permite retirar varias preguntas conservando respuestas históricas. Las preguntas locales sin compartir se editan individualmente; cuando hay un envío pendiente, se comprueba con el servidor antes de permitir cambios. Las preguntas con respuestas muestran una marca.
- Las prácticas locales anteriores se conservan con sus resultados. En el aula se muestran las preguntas compartidas; el progreso histórico local todavía no incluye las respuestas del servidor. El aula compartida está disponible solo en depuración y requiere el servidor local de prueba.
- Prácticas de hasta tres intentos y evaluaciones de un intento.
- Pistas opcionales de hasta 500 caracteres: creación y edición docente, visibles solo en prácticas.
- Pudú junto al avance, ayudas desplegables, celebración de asignatura y acceso directo a una pregunta pendiente.
- Aprende con Pudú: curiosidades por tema con fuentes consultables, lectura en voz alta y selección sin repeticiones hasta agotar el ciclo de cada tema durante la sesión. El dato de la capital de Chile se consulta mediante Retrofit al Banco Mundial; hay datos locales cuando no se puede consultar.
- Informes docentes por estudiante y por pregunta: porcentaje de quienes tuvieron algún error y de quienes terminaron sin acertar, con el número de estudiantes que respondieron.
- Retroalimentación del docente por estudiante y actividad, guardada localmente y visible desde el aviso de Pudú; los mensajes leídos siguen disponibles en el inicio del estudiante.
- Bienvenida personalizada después de seleccionar el perfil del estudiante.
- Perfil estudiantil desde el saludo: foto con cámara/galería, objetivo escrito por el estudiante y guardado por perfil (hasta 160 caracteres), progreso y estrellas.
- Tres paletas (morado y rosado, azul y verde, rojo y amarillo), cada una con modo claro u oscuro. Estudiantes y docentes guardan su elección por separado; el docente también puede restaurar su apariencia original.
- Una estrella por actividad acertada; el progreso cuenta actividades terminadas, sin duplicar reintentos.
- Informes por estudiante, curso y asignatura y exportación JSON.
- Cuadrículas de una, dos y tres columnas para ventanas compactas, medianas y expandidas.
- Navegación docente con barra inferior o lateral, según espacio disponible.
- Feedback animado de selección, errores y resultados.
- Preferencia de Lectura cómoda guardada con DataStore.

## Ejecutar en Android Studio

1. Clonar este repositorio o abrir su carpeta raíz en Android Studio.
2. Usar una versión de Android Studio compatible con **AGP 9.5.0** y el JDK integrado compatible con el proyecto.
3. Instalar Android SDK **API 37** desde SDK Manager y aceptar sus licencias.
4. Sincronizar Gradle. Las dependencias se administran en gradle/libs.versions.toml.
5. Seleccionar el módulo app y un teléfono o emulador Android **API 26 o superior**.
6. Configurar y ejecutar el backend de prueba según `backend/README.md` y pulsar Run.
7. Abrir “Ingresar como docente”; el registro y el ingreso actuales requieren conexión con Spring. La sincronización autenticada de cursos, estudiantes, actividades y resultados aún está pendiente.

Para cámara y galería, probar también en un teléfono físico. La captura pide permiso de cámara porque la app lo declara; el selector de galería concede acceso al archivo elegido sin requerir lectura de toda la biblioteca.

## Cuenta y actividades de demostración

| Dato | Valor |
| --- | --- |
| Correo | milo@gmail.com |
| Clave inicial de instalación nueva | Alegria2002 |
| Curso inicial si no existe ninguno | 3.º Básico A |
| Actividades | 10 por asignatura; 40 preguntas originales con explicación y pista específica |
| Modalidad de las actividades predeterminadas | Práctica, hasta tres intentos |

La carga no modifica la contraseña de una cuenta Milo existente. Si ya tiene cursos, se utiliza el primero por ID. Las preguntas se agregan solo cuando no existe una actividad con el mismo curso, asignatura y título; no se borran actividades, estudiantes ni resultados.

Son credenciales ficticias de demostración para datos locales anteriores: no crean una cuenta en Spring y no permiten por sí solas ingresar al formulario conectado. Para recuperar esos datos se necesita una cuenta registrada en Spring y confirmar las credenciales del perfil anterior. El docente configura el RUT y PIN de cada estudiante; los perfiles anteriores quedan pendientes de configurar y conservan sus avances. El estudiante accede con RUT y PIN, que puede mostrar u ocultar.

El banco es contenido original orientado al nivel escolar. El docente puede revisar su pertinencia; no se presenta como material certificado por MINEDUC.

## Reglas de negocio

- Cada curso pertenece a un docente; las consultas de gestión comprueban esa relación.
- Un estudiante responde actividades de su propio curso.
- Una práctica termina al acertar o consumir tres intentos. Una evaluación termina con el primer envío.
- Una respuesta intermedia incorrecta conserva sus oportunidades al salir y volver a entrar.
- La respuesta correcta y la explicación se muestran al finalizar.
- Se conserva el historial de intentos; el informe usa el último estado.
- Los envíos repetidos con el mismo número esperado no consumen otra oportunidad.
- Se requieren cuatro alternativas distintas y una respuesta correcta válida.
- Las fotografías importadas tienen un límite de 10 MB y se comprueba que tengan dimensiones de imagen válidas.
- La sesión docente autenticada se mantiene en memoria y requiere un nuevo acceso tras recrear el proceso; las contraseñas no se guardan en SavedStateHandle.
- El perfil estudiantil seleccionado y el borrador de actividades se restauran con SavedStateHandle; la base de datos conserva las respuestas.

## Arquitectura

| Capa | Responsabilidad |
| --- | --- |
| ui/screens y ui/components | Presentación declarativa, accesibilidad y callbacks |
| ui/viewmodel | Estado reactivo, acciones y coordinación mediante corrutinas |
| model y validation | Datos de UI y validación desacoplada de Compose |
| data/repository | Operaciones de datos y reglas de acceso |
| data/local | Entidades, DAOs, Room, migraciones y carga predeterminada |
| data/media | Importación privada y archivos temporales de imágenes |
| navigation | Rutas reutilizables y NavHost |

Room usa actualmente el esquema 16 con migraciones explícitas; la migración 15→16 conserva los datos y añade la asociación entre catálogo, cuenta docente del servidor y perfil local. El primer ingreso crea un perfil de apoyo sin credencial local y no reclama perfiles anteriores por correo. Si el correo ya existe en el dispositivo, la recuperación exige confirmar las credenciales de ese perfil y una sesión del servidor. Los cursos todavía no se sincronizan mediante la API autenticada; la migración 14→15 registra las copias entre cursos sin borrar actividades ni respuestas; la migración 13→14 agrega el estado de retiro del estudiante sin borrar perfiles ni avances; la migración 12→13 agrega un registro de preguntas retiradas sin borrar actividades ni respuestas; la migración 9→10 agrega mensajes docentes sin borrar los datos existentes; la migración 8→9 conserva los perfiles y avances existentes y deja pendiente la configuración de RUT y PIN. El RUT se guarda localmente y el PIN se almacena con hash y salt; este mecanismo local no equivale a autenticación remota segura. Después de cinco intentos incorrectos se bloquea el acceso durante un minuto, o el docente puede restablecerlo. Además, no se borra la base de datos como mecanismo de actualización. La migración 7→8 agrega pistas sin borrar preguntas ni intentos: usa ayudas específicas para el banco conocido y estrategias generales por asignatura para preguntas personalizadas existentes, revisables por el docente. DataStore guarda la preferencia de lectura y la apariencia del docente por cuenta local, separadas de las entidades académicas. Los datos se guardan en este dispositivo; no hay sincronización entre teléfonos.

## Pruebas

En la comprobación del 24 de noviembre de 2026 se usó un teléfono conectado y Spring con el perfil `aula-autenticada` y un catálogo H2 de prueba separado. Se comprobó desde MainActivity el acceso de una cuenta ficticia, el rechazo de una contraseña incorrecta, la recuperación explícita de un perfil anterior con un curso y la vuelta al panel. También se comprobó que, después de cerrar sesión y recrear la Activity, la cuenta vuelve a abrir su curso guardado; al ingresar con otra cuenta ficticia, esta mostró cero cursos y no mostró la cuenta anterior.

La primera prueba de MainActivity no encontraba la jerarquía Compose con el teléfono en reposo. Con el teléfono activo, Logcat mostró que MainActivity se iniciaba y Compose estaba presente; otra ejecución dejó ver que el teclado cubría parcialmente el botón y el segundo ingreso no se había enviado. La prueba cierra el teclado y desplaza la lista hasta «Cerrar sesión». No se observó una excepción fatal de la app en esas ejecuciones. Esto no demuestra que todas las posibles causas de ausencia de jerarquía estén resueltas.

Las pruebas crearon perfiles y cursos ficticios en el teléfono y un catálogo aislado en `backend/build/prueba_identidad_20261124`; no se eliminaron después.

En PowerShell desde la raíz:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:connectedDebugAndroidTest
```

El segundo comando requiere un dispositivo conectado y disponible. Las pruebas utilizan bases de datos y preferencias de prueba; no borran los cursos del usuario.

Cobertura y ejecución detalladas en [docs/testing.md](docs/testing.md). Las vistas previas de InicioAventuraPreview incluyen teléfono, ventana mediana, expandida, horizontal, tema oscuro y texto ampliado.

## Compilar APK de Producción (Release)

Para compilar el archivo APK de versión de producción (Release) firmado y listo para evaluación o instalación:

```bash
./gradlew assembleRelease
```

El APK firmado se generará en:
`app/build/outputs/apk/release/app-release.apk`

El APK de release usa `https://mpaz-pro.onrender.com/` por defecto. Puedes elegir otro servidor HTTPS durante la compilación.

```bash
./gradlew assembleRelease -PmpazServidorUrl=https://tu-servidor-produccion.com/
```

### Firma de Release
* Por defecto, si no se especifican variables de entorno personalizadas, el proceso de compilación asigna una firma de release automáticamente para permitir la instalación directa del APK.
* Para utilizar una firma de producción específica en entornos CI/CD, exporta las variables de entorno:
  * `MPAZ_FIRMA_ARCHIVO`
  * `MPAZ_FIRMA_ALMACEN`
  * `MPAZ_FIRMA_ALIAS`
  * `MPAZ_FIRMA_CLAVE`

## Preparar la entrega

- Confirmar nombres completos, grupo y enlace del tablero.
- Adjuntar capturas auténticas de cámara, galería, formularios y tres tamaños de ventana.
- Confirmar acceso del docente y del equipo al repositorio y al tablero.
- Confirmar que GitHub y el archivo entregado en AVA contienen la misma versión, incluido el esquema Room.
- Respetar el cierre de entrega y no publicar cambios posteriores si la pauta ya está en ese período.
