<p align="center">
  <img src="notebook/src/desktopMain/resources/saveideas.png" width="72" alt="Logo de SaveIdeas">
</p>

# SaveIdeas

[![Última versión](https://img.shields.io/github/v/release/Maek0s/SaveIdeas?style=flat-square&label=release&color=26272B&logo=github)](https://github.com/Maek0s/SaveIdeas/releases/latest)
[![Kotlin 2.3.0](https://img.shields.io/badge/Kotlin-2.3.0-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Compose Multiplatform 1.10.3](https://img.shields.io/badge/Compose%20Multiplatform-1.10.3-3957B5?style=flat-square&logo=jetpackcompose&logoColor=white)](https://kotlinlang.org/docs/multiplatform/compose-multiplatform.html)
[![Android APK](https://img.shields.io/badge/Android-APK-236649?style=flat-square&logo=android&logoColor=white)](#descargar)
[![Windows x64 MSI](https://img.shields.io/badge/Windows%20x64-MSI-26272B?style=flat-square)](#descargar)

SaveIdeas es un cuaderno para personas que crean. Apunta una idea cuando aparece y retómala después con sus detalles, sus categorías y el contexto que necesitas para desarrollarla.

## Descargar

| Plataforma | Descarga |
| --- | --- |
| Android | [APK de pruebas v1.3.0](https://github.com/Maek0s/SaveIdeas/releases/download/v1.3.0/SaveIdeas-v1.3.0-Android-debug.apk) para instalación directa en Android 7.0 o posterior |
| Windows | [Instalador MSI v1.3.0](https://github.com/Maek0s/SaveIdeas/releases/download/v1.3.0/SaveIdeas-v1.3.0-Windows-x64.msi) para Windows x64, con Java incluido |

[Ver las notas de versión y todas las descargas](https://github.com/Maek0s/SaveIdeas/releases).

## Próximas plataformas

- **iOS.** Una versión para iPhone con la interfaz compartida de Compose Multiplatform. [Soporte oficial de iOS](https://kotlinlang.org/docs/multiplatform/supported-platforms.html).
- **Linux.** Una versión de escritorio con Compose Desktop, que admite instaladores `.deb` y `.rpm`. [Empaquetado oficial para Linux](https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html).

macOS sigue previsto para una fase posterior.

## Tu cuaderno

- **Captura.** Pulsa **Nueva idea** y escribe un título. Puedes añadir detalles y marcar varias categorías en el mismo editor.
- **Dicta.** En Android, pulsa el micrófono de la lista, del editor o del widget y cuenta tu idea; puedes hacer pausas. Al pulsar **Listo**, lo que has dicho pasa a los detalles y solo te queda escribir el título. Si nombras uno de tus proyectos, queda elegido. Revísala y guárdala tú: nada se guarda ni se envía solo.
- **Estructura.** Escribe los detalles como una nota o divídelos en **Secciones** con los dos iconos que hay bajo el texto. Tú pones el título de cada sección; si repites algunos, guárdalos en **Ajustes → Secciones sugeridas** y los tendrás a un toque. Con los iconos de lista y de casilla creas listas, que continúan al pulsar Intro.
- **Déjala a medias.** Pulsa **Preparada**, arriba en el editor, para cambiar la idea a **Por terminar** y recupérala con el filtro del mismo nombre cuando quieras acabarla o refinarla.
- **Agrupa en proyectos.** Cada idea puede pertenecer a un proyecto. Elige uno o crea uno nuevo desde el editor o el widget, que te propone como nombre el título de la idea sin su número de serie, y filtra por él en el cuaderno para ver solo sus ideas. Cada proyecto tiene su color, que asoma como una pestaña sobre sus ideas. Al crearlo o editarlo puedes elegir ese color y uno de los 12 iconos. Al eliminar un proyecto, sus ideas se conservan sin proyecto.
- **Recuérdala más tarde.** En el editor o el widget, pulsa la campana para recibir un aviso con el plazo por defecto (1 día al empezar). Al pulsarlo se despliegan los demás plazos, de 30 minutos a 3 días, y puedes usar siempre el que elijas. En Android el aviso llega aunque la app esté cerrada; en Windows, mientras SaveIdeas está abierto. Si Android tiene desactivadas las notificaciones de SaveIdeas, la lista te lo dice, y los recordatorios que venzan te esperan hasta que las actives. También te lo dice si puede retrasar los recordatorios porque falta el permiso de alarmas. Con la [sincronización](#sincronizar-el-móvil-y-el-pc), que Windows avise primero no quita el aviso de Android.
- **Ordena por proyecto.** El botón de carpeta, a la izquierda del de filtros, divide la lista en proyectos, cada uno con sus ideas, y las que no tienen proyecto al final.
- **Organiza.** Abre los filtros y pulsa el lápiz de **Categoría** o de **Proyecto** para crear, renombrar y eliminar. Al eliminar una categoría, SaveIdeas retira esa asignación de las ideas asociadas.
- **Títulos en serie.** Si repites un título, las ideas se numeran solas: la primera pasa a ser «Mejoras 1#», la nueva «Mejoras 2#», y así con las siguientes. Al borrar una, las demás conservan su número.
- **Se clasifica por el título.** Si el título comparte una palabra con un proyecto o una categoría, se asigna al terminar de escribirlo o al guardar.
- **Repasa lo que ha pasado.** **Ver registro**, al final de una idea, muestra cuándo se guardó, se envió, respondió Claude y se completó.
- **Guarda solo lo que escribes.** En una idea ya guardada, **Guardar** aparece cuando cambias el título o el texto. El estado, el proyecto, las categorías y el recordatorio se guardan al tocarlos.
- **Clara u oscura.** En **Ajustes → Apariencia** eliges cómo se ve la app, o dejas que cambie con el sistema.
- **Encuentra.** Busca por título o contenido y marca con una estrella las ideas que quieras tener a mano. El botón de filtros, junto al buscador, reúne favoritas, por terminar, proyecto y categoría.
- **Completa.** Abre una idea terminada y pulsa **Completar idea**: se quita su recordatorio y pasa a **Completadas**, al final de la lista. Para recuperarla, ábrela y pulsa **Marcar como pendiente**. Funciona en Android y Windows.
- **Anota desde Android.** Añade el widget **Capturar idea** desde el selector de widgets de la pantalla de inicio. Toca **Nueva idea** en el widget para escribir, elegir o crear su proyecto y guardar directamente en el cuaderno. Si tienes la conexión con Claude, al guardar una idea preparada te ofrece enviarla a desarrollo.
- **Con compañía.** [Doblez](docs/mascota.md), una hoja con la esquina doblada, te espera en el cuaderno vacío y cuenta con gestos cómo va cada idea enviada: la lanza como un avión de papel, teclea, la revisa con lupa o celebra que está completada.
- **Envía a desarrollo.** En Android, al guardar como **Preparada** una idea nueva o que estaba **Por terminar** puedes enviarla para que Claude empiece a trabajar en ella en la nube, o dejarlo para más tarde y pulsar el avión de papel de la lista. Después, la lista la marca como **En desarrollo** y ese mismo botón lleva a **Ver en Claude**, que abre la conversación. Necesitas una suscripción a Claude con tareas en la nube y una [tarea de Claude Code](https://code.claude.com/docs/en/routines) propia con activación por API; pega su dirección y su clave en **Ajustes → Conexión**.
- **Sigue lo que has enviado.** En Android, SaveIdeas puede mirar en GitHub cómo va cada idea enviada, avisarte cuando te necesita, guardar la lista de lo que tienes que probar y completarla al terminar. Es opcional y [se configura una vez](#seguir-las-ideas-enviadas).

## Seguir las ideas enviadas

Cada idea enviada muestra en la lista en qué punto está:

| Estado | Qué significa |
| --- | --- |
| **En desarrollo** | Claude trabaja en ella y aún no hay cambios en GitHub |
| **Comprobando** | Hay una propuesta de cambios abierta |
| **Necesita tu atención** | Claude te pide algo, la propuesta lleva 2 horas sin avanzar o han pasado 3 horas sin cambios |
| **Por probar** | Los cambios están aplicados y quedan pruebas que solo puedes hacer tú |

Pulsa el botón de la idea para abrir su pantalla, con el detalle y lo que te falta probar. Al marcar lo último, la idea pasa a **Completadas**. El filtro **Enviadas** las reúne, con las que te esperan primero.

Android te avisa cuando una idea empieza a necesitarte. Además, a las 9:00 envía un resumen de lo pendiente, solo si hay algo. Cada aviso tiene su canal, así que puedes silenciarlos por separado en los ajustes de Android. En Windows ves los mismos estados si usas la [sincronización](#sincronizar-el-móvil-y-el-pc), sin avisos.

La consulta a GitHub solo ocurre en Android. Mientras tengas alguna idea enviada sin completar, SaveIdeas consulta en GitHub las propuestas de cambios (*pull requests*) al abrir la app o volver a ella y, mientras Claude trabaja, cada minuto con la app a la vista. También al guardar el token y, si usas la sincronización, al deslizar la lista hacia abajo. Con la app cerrada consulta cada 15 minutos, o más tarde si Android ahorra batería, durante los 3 días siguientes al envío. Solo mira los repositorios que son tuyos, no los de organizaciones ni los que otras personas comparten contigo.

Una idea enviada se completa cuando has aceptado una propuesta suya después del último envío y no le queda ninguna abierta ni nada por probar. Si la recuperas con **Marcar como pendiente**, solo la completa otra propuesta que aceptes más tarde.

1. En GitHub, abre **Settings → Developer settings → Personal access tokens → Fine-grained tokens** y crea un [token de acceso detallado](https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/managing-your-personal-access-tokens). Elige **All repositories** y un único permiso: **Pull requests**, de lectura. GitHub añade **Metadata**, también de lectura.
2. En SaveIdeas, abre **Ajustes → Conexión** y pega el token en **GitHub (opcional)**.
3. En las instrucciones de tu tarea de Claude, añade esta norma: «En la descripción de cada propuesta de cambios, escribe `[idea:<ID>]` en una línea propia, con el ID de la idea que has recibido».
4. Para que te diga qué probar y cuándo te necesita, añade también: «Si queda algo que solo pueda probar yo, escríbelo en la propuesta en un apartado `## Probar a mano`, con una casilla `- [ ]` por línea. Si no puedes seguir sin mí, explica qué falta en un apartado `## Necesita al propietario`».

SaveIdeas reconoce las propuestas por esa línea. Si falta, la idea se queda en la lista y puedes completarla a mano. Haz lo mismo con las ideas enviadas que no vayan a tener una propuesta con esa línea: mientras están pendientes, cada consulta tiene que leer más repositorios.

Un proyecto nuevo no necesita propuesta. Si su repositorio es tuyo y su descripción termina en `[idea:<ID>]`, la idea pasa a **Por probar** cuando el repositorio tiene código, y se completa cuando marques que has probado la primera versión.

5. Para que Claude pueda contestarte, añade: «Si la idea me hace preguntas o pide opciones, contéstalas en la propuesta en un apartado `## Respuesta de Claude`. Si no hay nada que contestar, no lo pongas». SaveIdeas te avisa, muestra la respuesta y **Responder en Claude** abre la conversación para seguir.

El token no permite cambiar nada en GitHub, pero sí leer las propuestas de todos tus repositorios, también de los privados, con el código que modifican. Si pierdes el móvil o dejas de usarlo, elimina el token en esa misma página de GitHub. Para quitarlo solo de SaveIdeas, pulsa **Borrar token** en **Ajustes → Conexión**. Si el token caduca o lo eliminas en GitHub, la lista te avisa en la siguiente consulta.

## Sincronizar el móvil y el PC

Con la sincronización, el cuaderno es el mismo en Android y en Windows: entras con Google en los dos y los cambios pasan solos de uno a otro mientras usas la app, también los que hiciste sin conexión. En Android, desliza la lista hacia abajo para sincronizar al momento. Si cambias el mismo texto en los dos sitios, se conservan las dos versiones. Una idea que eliminas en un dispositivo se elimina también en el otro, salvo que allí la hayas editado.

**Las descargas de esta página no la incluyen.** Necesitas un proyecto propio de [Supabase](https://supabase.com/) y compilar la app con sus datos:

1. Crea un proyecto en Supabase y ejecuta en su editor de SQL el archivo de [`supabase/migrations`](supabase/migrations).
2. Activa el [acceso con Google](https://supabase.com/docs/guides/auth/social-login/auth-google) en Supabase.
3. En las direcciones de redirección permitidas de Supabase, añade `saveideas://auth-callback` y `http://127.0.0.1:*/auth-callback/*`.
4. Copia `sync.properties.example` como `sync.properties` y escribe la dirección de tu proyecto y su clave pública, nunca la secreta. Git ignora ese archivo.
5. [Compila la app](#compilar-y-ejecutar) para cada dispositivo con `-PpersonalSync=true`:

   ```powershell
   # Android
   .\gradlew.bat :androidApp:assembleDebug -PpersonalSync=true

   # Windows
   .\gradlew.bat :notebook:packageMsi -PpersonalSync=true
   ```

6. Instala las dos. Si ya tenías una descarga de esta página, lee antes [cómo cambiarla](#cambiar-una-descarga-por-tu-compilación). Después, abre **Ajustes → Conexión** y pulsa **Entrar con Google** en cada dispositivo, con la misma cuenta.
7. Después de crear así tu cuenta, desactiva en Supabase el registro de usuarios nuevos para que nadie más pueda entrar.

Al cerrar sesión, las ideas se quedan en el dispositivo.

### Cambiar una descarga por tu compilación

- **Android. Desinstalar SaveIdeas borra las ideas de ese móvil y no se pueden recuperar.** Tu compilación lleva tu propia firma, distinta de la de las descargas, así que Android no deja instalar una encima de la otra: habría que desinstalar antes, y la app no tiene forma de exportar las ideas. Si las tienes en la app descargada, no la desinstales salvo que ya no las necesites. Lo mismo ocurre al volver de tu compilación a una descarga; en ese caso, las ideas ya sincronizadas siguen en tu Supabase y en el PC.
- **Windows.** Windows no instala tu compilación encima de una descarga de la misma versión, ni al revés. Desinstala primero la que tengas: tu cuaderno se queda en `%LOCALAPPDATA%\SaveIdeas` y la otra lo abre. Con una descarga, las ideas dejan de sincronizarse.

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

SaveIdeas funciona sin conexión. Cada instalación mantiene su propio cuaderno, salvo que compiles la app con [sincronización](#sincronizar-el-móvil-y-el-pc).

| Plataforma | Ubicación |
| --- | --- |
| Android | Almacenamiento privado de la aplicación |
| Windows | `%LOCALAPPDATA%\SaveIdeas\notebook.json` |

Las descargas de esta página solo usan internet en Android y para tres cosas:

- **Enviar a desarrollo** manda a Claude el identificador interno, el título, los detalles, las categorías y el proyecto de esa idea, sin sus recordatorios ni las demás ideas.
- **Seguir las ideas enviadas**, si guardas un token, lee la lista de tus repositorios y sus propuestas de cambios. No envía a GitHub nada de tus ideas.
- **Dictar** usa el reconocimiento de voz de tu móvil, que suele ser el de Google y puede enviarle el audio y los nombres de tus proyectos para reconocerlos mejor. SaveIdeas no guarda el audio y solo escucha mientras se ve **Te escucho**.

La clave de Claude y el token de GitHub se guardan cifrados en el móvil, cada uno por separado.

Con la sincronización, Android y Windows también se conectan a tu proyecto de Supabase, donde queda una copia de tus ideas, proyectos y categorías. Viajan cifradas, pero **no hay cifrado de extremo a extremo**: quien administre ese proyecto puede leerlas. La sesión se guarda cifrada en cada dispositivo. La clave de Claude y el token de GitHub nunca se envían a Supabase.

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

## Documentación

| Documento | Contenido |
| --- | --- |
| [Arquitectura](docs/arquitectura.md) | Módulos, capas, contratos y reglas que conviene conservar |
| [Cómo contribuir](CONTRIBUTING.md) | Flujo de trabajo, estilo y publicación de versiones |
| [Registro de cambios](CHANGELOG.md) | Qué cambia en cada versión |
| [Pendiente](docs/pendiente.md) | Verificaciones que quedan por hacer |
