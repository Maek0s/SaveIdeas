<p align="center">
  <img src="notebook/src/desktopMain/resources/saveideas.png" width="72" alt="Logo de SaveIdeas">
</p>

# SaveIdeas

[![Última versión](https://img.shields.io/github/v/release/Maek0s/SaveIdeas?style=flat-square&label=release&color=234CB5&logo=github)](https://github.com/Maek0s/SaveIdeas/releases/latest)
[![Kotlin 2.3.0](https://img.shields.io/badge/Kotlin-2.3.0-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Compose Multiplatform 1.10.3](https://img.shields.io/badge/Compose%20Multiplatform-1.10.3-3957B5?style=flat-square&logo=jetpackcompose&logoColor=white)](https://kotlinlang.org/docs/multiplatform/compose-multiplatform.html)
[![Android APK](https://img.shields.io/badge/Android-APK-236649?style=flat-square&logo=android&logoColor=white)](#descargar)
[![Windows x64 MSI](https://img.shields.io/badge/Windows%20x64-MSI-234CB5?style=flat-square)](#descargar)

SaveIdeas es un cuaderno para personas que crean. Apunta una idea cuando aparece y retómala después con sus detalles, sus categorías y el contexto que necesitas para desarrollarla.

## Descargar

| Plataforma | Descarga |
| --- | --- |
| Android | [APK de pruebas v1.1.0](https://github.com/Maek0s/SaveIdeas/releases/download/v1.1.0/SaveIdeas-v1.1.0-Android-debug.apk) para instalación directa en Android 7.0 o posterior |
| Windows | [Instalador MSI v1.1.0](https://github.com/Maek0s/SaveIdeas/releases/download/v1.1.0/SaveIdeas-v1.1.0-Windows-x64.msi) para Windows x64, con Java incluido |

[Ver las notas de versión y todas las descargas](https://github.com/Maek0s/SaveIdeas/releases).

## Próximas plataformas

- **iOS.** Una versión para iPhone con la interfaz compartida de Compose Multiplatform. [Soporte oficial de iOS](https://kotlinlang.org/docs/multiplatform/supported-platforms.html).
- **Linux.** Una versión de escritorio con Compose Desktop, que admite instaladores `.deb` y `.rpm`. [Empaquetado oficial para Linux](https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html).

macOS sigue previsto para una fase posterior.

## Tu cuaderno

- **Captura.** Pulsa **Nueva idea** y escribe un título. Puedes añadir detalles y marcar varias categorías en el mismo editor.
- **Agrupa en proyectos.** Cada idea puede pertenecer a un proyecto. Elige uno o crea uno nuevo desde el editor o el widget, y pulsa **Proyectos** en el cuaderno para ver solo sus ideas. Al eliminar un proyecto, sus ideas se conservan sin proyecto.
- **Recuérdala más tarde.** En el editor o el widget, pulsa **Recordar en…** para recibir un aviso con el plazo por defecto (1 día al empezar). Con **Otro plazo** eliges entre 30 minutos y 1 mes, y puedes guardar el plazo elegido como nuevo valor por defecto. En Android el aviso llega aunque la app esté cerrada; en Windows, mientras SaveIdeas está abierto.
- **Organiza.** Desde **Administrar categorías** puedes crear, renombrar y eliminar categorías reutilizables. Al eliminar una, SaveIdeas retira esa asignación de las ideas asociadas.
- **Encuentra.** Busca por título o contenido, usa **Categorías** para filtrar y marca con una estrella las ideas que quieras tener a mano.
- **Completa.** Abre una idea terminada y pulsa **Completar idea**: se quita su recordatorio y pasa a **Completadas**, al final de la lista. Para recuperarla, ábrela y pulsa **Volver a ideas**. Funciona en Android y Windows; todavía no está en la versión 1.1.0.
- **Anota desde Android.** Añade el widget **Capturar idea** desde el selector de widgets de la pantalla de inicio. Toca **Nueva idea** en el widget para escribir, elegir o crear su proyecto y guardar directamente en el cuaderno.
- **Envía a desarrollo.** En Android, pulsa **Enviar a desarrollo** en una idea para que Claude empiece a trabajar en ella en la nube. Después, la lista la marca como **En desarrollo** y **Ver en Claude** abre la conversación. Necesitas una suscripción a Claude con tareas en la nube y una [tarea de Claude Code](https://code.claude.com/docs/en/routines) propia con activación por API; pega su dirección y su clave en **Conexión**.

## Ideas de ejemplo

1. **Proyecto de código · Gestor de tareas por proyecto.** Crear una app local con un tablero Kanban, filtros por prioridad y guardado automático.
2. **Vídeo · Serie documental.** Grabar cómo cambia el barrio a lo largo del día y preparar una entrevista.
3. **Diseño · Identidad de un estudio creativo.** Reunir referencias visuales y definir el tono de la marca.

<p>
  <img src="docs/screenshots/android-notebook.png" width="245" alt="Cuaderno de SaveIdeas con un gestor de tareas por proyecto como primera idea">
  <img src="docs/screenshots/android-editor.png" width="245" alt="Editor con los detalles del gestor de tareas y las categorías Desarrollo y Productividad">
  <img src="docs/screenshots/android-categories.png" width="245" alt="Administrador de categorías con controles para crear, renombrar y eliminar">
</p>

## Dónde se guardan las ideas

SaveIdeas funciona sin conexión. Cada instalación mantiene su propio cuaderno.

| Plataforma | Ubicación |
| --- | --- |
| Android | Almacenamiento privado de la aplicación |
| Windows | `%LOCALAPPDATA%\SaveIdeas\notebook.json` |

Solo **Enviar a desarrollo** usa internet: manda a Claude el identificador interno, el título, los detalles, las categorías y el proyecto de esa idea, sin sus recordatorios ni las demás ideas. La clave de la conexión se guarda cifrada en el móvil.

## Compilar y ejecutar

Usa **JDK 21**. Para Android, instala **Android SDK Platform 36** y deja que Android Studio configure la ruta del SDK o define `ANDROID_HOME`. El repositorio incluye el Gradle Wrapper.

```powershell
git clone https://github.com/Maek0s/SaveIdeas.git
cd SaveIdeas

# Abrir la app de escritorio
.\gradlew.bat :notebook:run

# Ejecutar las pruebas compartidas
.\gradlew.bat :notebook:desktopTest

# Ejecutar las pruebas de Android
.\gradlew.bat :androidApp:testDebugUnitTest

# Generar el APK de pruebas
.\gradlew.bat :androidApp:assembleDebug

# Generar el instalador de escritorio desde Windows
.\gradlew.bat :notebook:packageMsi
```

El APK se genera en `androidApp/build/outputs/apk/debug/` y el MSI en `notebook/build/compose/binaries/main/msi/`.

## Estructura del proyecto

| Ruta | Responsabilidad |
| --- | --- |
| [`notebook/src/commonMain`](notebook/src/commonMain) | Dominio, casos de uso, almacenamiento JSON e interfaz compartida con Kotlin y Compose Multiplatform |
| [`androidApp`](androidApp) | Actividades Android con Jetpack Compose, widget de pantalla de inicio y envío de ideas a Claude |
| [`notebook/src/desktopMain`](notebook/src/desktopMain) | Entrada y empaquetado para Windows con Compose Desktop |
| [`notebook/src/commonTest`](notebook/src/commonTest) | Pruebas de persistencia, compatibilidad de datos, búsqueda y categorías |
| [`androidApp/src/test`](androidApp/src/test) | Pruebas de la conexión con Claude y del envío |

El cuaderno se guarda en un JSON versionado que se reemplaza de forma atómica. `IdeaConnector` es el contrato del envío y su implementación está en `androidApp`.
