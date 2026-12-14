# Reconstrucción parcial del Piloto 1.4.1

Esta rama se basa en `09debc5`. El instalador publicado de la 1.4.1 sirvió para identificar los contratos de Supabase. El checkout original y el commit `3274e60` siguen pendientes de recuperación.

## Abrir y ejecutar

1. Abre la raíz del repositorio en Android Studio, donde está `settings.gradle.kts`.
2. Sincroniza Gradle con el SDK de Android 37. Selecciona `app` en modo debug y un emulador.
3. Para habilitar los recorridos recuperados de Supabase, agrega a tu archivo personal `~/.gradle/gradle.properties` la propiedad `mpazSupabasePublishableKey=sb_publishable_…` con la clave pública del proyecto MPAZ PRO. Usa la clave publicable de Supabase. El proyecto compila sin esa propiedad y muestra el estado de configuración pendiente en esas pantallas.
4. Ejecuta la app. La variante debug tiene el identificador `com.example.mpazpro.reconstruccion` y puede convivir con la APK Piloto instalada.

## Flujos disponibles en el código

- Navegación y recorridos existentes de docente y estudiante, incluidos Actividades y Resultados de la revisión base.
- Entradas de Supabase para iniciar sesión, registrar cuentas, solicitar recuperación e introducir un código de recuperación. El envío y el formato del mensaje dependen de la configuración de Auth.
- Listado de alumnos para Vincular apoderados, generación y revocación de invitaciones. El servidor valida la sesión y el rol. El administrador recibe el listado global y un docente recibe sus alumnos según la función instalada en Supabase.
- Panel de apoderado con canje de código y resumen por estudiante vinculado.

Esta rama requiere las funciones ya instaladas en el proyecto Supabase de MPAZ PRO. No incluye un entorno Supabase nuevo ni una reproducción íntegra del APK original. Falta recuperar o reimplementar el espacio docente Supabase completo, la administración general de cuentas y el aula estudiantil remota del piloto. Los recorridos docentes de la revisión base siguen usando su integración original. Verifica con cuentas de prueba antes de usar esta versión para una defensa.
