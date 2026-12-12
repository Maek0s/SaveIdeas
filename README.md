# SaveIdeas

Cuaderno creativo para capturar una idea en el momento en que aparece y recuperar sus detalles cuando llegue el momento de trabajar en ella.

## Descargar v1.0.0

La primera distribución incluye un APK de prueba para Android y un instalador MSI para Windows x64. La descarga está disponible en [GitHub Releases](https://github.com/Maek0s/SaveIdeas/releases/tag/v1.0.0).

## Qué puedes hacer

- Capturar una idea con un título, detalles y etiquetas. Basta con el título si quieres apuntarla rápido.
- Editar y eliminar ideas, marcar favoritas y buscar por título, detalles o etiquetas.
- Trabajar sin conexión. Cada dispositivo guarda su propio cuaderno y no hay sincronización entre instalaciones.

En Windows el cuaderno se guarda en `%LOCALAPPDATA%\SaveIdeas\notebook.json`. En Android se guarda en el almacenamiento privado de la aplicación.

## Desarrollo

Requiere JDK 21 y Android SDK Platform 36 para compilar Android. Puedes configurar el SDK en Android Studio o mediante `ANDROID_HOME`. El repositorio incluye el Gradle Wrapper.

```powershell
# Ejecutar Windows en modo desarrollo
.\gradlew.bat :notebook:run

# Ejecutar las pruebas compartidas
.\gradlew.bat :notebook:desktopTest

# Compilar el APK de pruebas
.\gradlew.bat :androidApp:assembleDebug

# Crear los paquetes de Windows desde Windows
.\gradlew.bat :notebook:createDistributable :notebook:packageMsi
```

El APK se genera en `androidApp/build/outputs/apk/debug/`. Los paquetes de Windows se generan en `notebook/build/compose/binaries/main/`.

## Arquitectura

`notebook/src/commonMain` contiene la interfaz de Compose Multiplatform, el dominio y los casos de uso. La persistencia implementa el contrato `IdeaRepository` con un archivo JSON versionado que se reemplaza de forma atómica.

`androidApp` abre la interfaz compartida mediante Jetpack Compose y `notebook/src/desktopMain` contiene el punto de entrada de Compose Desktop para Windows. iOS y macOS quedan para futuras versiones.

El contrato `IdeaConnector` define los datos que podrá recibir una futura integración con IA. En la primera versión el contrato queda sin proveedor ni envío de datos.

## Versionado

La versión inicial es `v1.0.0`. `version.txt` alimenta la versión de Android y Windows. Los tags de Git llevan el prefijo `v`.

| Cambio | Comando | Ejemplo |
| --- | --- | --- |
| Actualización habitual | `./scripts/update-version.ps1 -Level update` | `v1.0.0` → `v1.0.1` |
| Funcionalidad grande | `./scripts/update-version.ps1 -Level feature` | `v1.0.1` → `v1.1.0` |

Tras actualizar la versión, incluye `version.txt` en el commit, ejecuta las pruebas y compila ambos paquetes. Crea un tag anotado en ese commit con la versión que se vaya a publicar y adjunta los binarios a la release correspondiente.
