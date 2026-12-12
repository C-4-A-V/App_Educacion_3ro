# Aula en línea y traslado del historial

El APK de release incluye por defecto el acceso «Ingresar al aula en línea». Al compilar, indica la URL del backend mediante `-PmpazServidorUrl=https://mpaz-pro.onrender.com/`. Ambos teléfonos deben usar la misma URL HTTPS de Spring y el código personal del mismo alumno. La app recupera los intentos desde PostgreSQL cada vez que abre una pregunta. Si otro teléfono respondió al mismo tiempo, vuelve a consultar el estado confirmado.

## Habilitación

En Render, el perfil `supabase` activa la API docente y el aula sincronizada. El perfil público utiliza códigos aleatorios individuales. Los PIN locales del prototipo siguen fuera de este flujo.

Con el docente autenticado y el curso previamente creado en Spring, genera un código por alumno desde una carpeta privada que esté fuera del repositorio:

```powershell
python backend/tools/generar_codigo_alumno.py https://TU_BACKEND ID_CURSO C:/ruta-privada/alumno.json
```

El archivo contiene el código de acceso y la identidad remota. Comparte el código solo con quien deba responder como ese alumno. Usa la identidad, nunca el código, en las asociaciones de migración.

## Importación

En la instalación Android que conserva las respuestas, entra como docente y guarda el historial de cada pregunta con intentos mediante «Guardar historial de intentos». Guarda los archivos con el nombre que propone la app, en una carpeta privada.

Prepara un JSON de asociaciones con el siguiente formato. Usa un UUID distinto por instalación de origen. Conserva el mismo archivo para reintentar la importación.

```json
{
  "origen": "bbfdb414-5c89-4b01-8edd-84f298a2cf75",
  "cursos": { "1": 3 },
  "alumnos": { "1": { "2": "4cab6169-ce73-4a71-95d2-2406b71a762e" } }
}
```

La clave en `cursos` es el ID de Room y su valor es el ID de Spring. En `alumnos`, la primera clave es el curso de origen, la segunda es el alumno de Room y el valor es su identidad confirmada en Spring. Confirma las asociaciones usando el teléfono de origen antes de importar. El servidor nunca recibe nombres, RUT ni PIN por esta vía.

```powershell
python backend/tools/importar_intentos.py C:/ruta-privada/respaldos C:/ruta-privada/asociaciones.json
python backend/tools/importar_intentos.py C:/ruta-privada/respaldos C:/ruta-privada/asociaciones.json --url https://TU_BACKEND
```

La primera ejecución valida sin subir datos. La segunda publica una copia de cada actividad respaldada y transfiere los intentos. Un reintento con las mismas asociaciones conserva la clave de publicación y no duplica intentos. Si Spring detecta un intento contradictorio, detiene esa importación. Conserva los archivos originales hasta comparar los intentos en ambos teléfonos.
