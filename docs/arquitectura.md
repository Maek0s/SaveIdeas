# Arquitectura

SaveIdeas es una aplicación de Kotlin y Compose Multiplatform para Android y Windows. Comparte el dominio, los casos de uso, el almacenamiento y la interfaz; cada plataforma añade su arranque y sus integraciones.

## Módulos

| Módulo | Contenido |
| --- | --- |
| [`notebook`](../notebook) | Biblioteca compartida (Android y escritorio) y aplicación de Windows |
| [`androidApp`](../androidApp) | Aplicación de Android: actividades, widget, recordatorios, avisos del desarrollo, dictado y conexiones con Claude y GitHub |

`androidApp` depende de `notebook`, nunca al revés.

## Capas de `notebook`

Todas están en `notebook/src/commonMain/kotlin/com/maek0s/saveideas`.

| Paquete | Responsabilidad | Puede usar |
| --- | --- | --- |
| `domain` | Ideas, categorías, proyectos, recordatorios, texto de los detalles y filtros | Nada de la app |
| `application` | Casos de uso y contratos con el exterior | `domain` |
| `application/sync` | Mezcla de cuadernos y rondas de sincronización | `application`, `domain` |
| `infrastructure` | Guardado en JSON del cuaderno, los borrados y el estado de la sincronización | `application`, `domain` |
| `ui` | Pantallas y componentes de Compose | `application`, `domain` |

La entrada de Windows está en `notebook/src/desktopMain`. La conexión con Supabase, que comparten Android y Windows, está en `notebook/src/jvmCommonMain`; su base de datos y las pruebas de esta, en [`supabase`](../supabase).

## Contratos

| Contrato | Para qué sirve | Implementación |
| --- | --- | --- |
| `IdeaRepository` | Leer y reemplazar el cuaderno | `JsonIdeaRepository` |
| `IdeaConnector` | Enviar una idea a desarrollo | `ClaudeRoutine` |
| `ConnectorSettings` | Guardar la conexión con Claude | `ClaudeConnection` |
| `ProposalSource` | Consultar propuestas de cambios | `GitHubProposals` |
| `ProposalSettings` | Guardar el token de GitHub | `GitHubKey` |
| `Dictation` | Escuchar una idea y pasarla a texto | `SpeechDictation` |
| `SyncServer`, `SyncAccount` | Intercambiar cambios y mantener la sesión | Paquete `supabase` |
| `SyncStore`, `RemovalLog` | Recordar lo sincronizado y lo borrado | `JsonSyncStore`, `JsonRemovalLog` |

`SaveIdeasApplication` crea y conecta las implementaciones en Android, salvo `SpeechDictation`, que crea cada actividad; `Main.kt`, en Windows.

## Estado y guardado

- `IdeaNotebook` es la única vía para cambiar el cuaderno. Ejecuta los cambios de uno en uno y publica el resultado en `contents`.
- `NotebookModel` traduce esos cambios al estado de la interfaz (ocupado y mensaje de error).
- El cuaderno es un JSON versionado que se escribe en un archivo temporal y reemplaza al anterior de forma atómica.

## Interfaz

| Archivo | Contenido |
| --- | --- |
| `SaveIdeasApp.kt` | Estado de la pantalla principal y navegación |
| `IdeaFilters.kt`, `IdeaRows.kt` | Filtros y tarjetas de la lista |
| `IdeaEditor.kt` | Estado del editor, guardado y confirmaciones |
| `DetailsEditor.kt`, `ReminderPanel.kt` | Texto con secciones y opciones del recordatorio |
| `Mascot.kt` | Dibujo y animaciones de la mascota, y qué hace según el estado de la idea |
| `DictationDialog.kt` | Texto que se va oyendo al dictar |
| `Development.kt` | Pantalla del desarrollo de una idea, su estado y sus pruebas a mano, y recuadro común de los avisos |
| `SettingsScreen.kt`, `ConnectionScreen.kt`, `SyncSection.kt` | Ajustes, conexiones y sincronización |
| `NotebookTheme.kt`, `NotebookControls.kt`, `Chips.kt`, `NotebookIcons.kt` | Colores, texto, controles e iconos |

## Reglas que conviene conservar

- **Compatibilidad del cuaderno.** Un cambio de formato no puede perder datos de cuadernos ya guardados. El esquema 9 solo se escribe cuando una idea tiene una respuesta de Claude; el 8, cuando se sabe algo del desarrollo de una idea; el 7, cuando hay secciones sugeridas o una apariencia elegida; el 6, cuando hay ideas por terminar; en otro caso se mantiene el 5.
- **Sincronización.** Solo existe en las compilaciones con `-PpersonalSync=true`. La configuración está en `sync.properties`, que Git ignora.
- **Guardar.** En una idea guardada, solo el título y el texto esperan a **Guardar**; lo demás se guarda al tocarlo.
- **Claves.** La clave de Claude y el token de GitHub se cifran con Android Keystore y quedan fuera de las copias de seguridad. No cambies los alias de `KeyCipher.kt`.
- **Envíos.** Un envío sin resultado conocido no se repite sin confirmación.
- **Consultas a GitHub.** `ProposalCheck.keepChecking` pregunta cada minuto mientras la app está a la vista y alguna idea sigue en manos de Claude; `ProposalJob`, cada 15 minutos con la app cerrada.
- **Seguimiento.** `IdeaFollowing.kt` decide el estado de una idea enviada a partir de todas sus propuestas. `ProposalNotes.kt` lee los apartados «Probar a mano», «Necesita al propietario» y «Respuesta de Claude»; si cambian sus títulos, cambia también las instrucciones de la tarea de Claude.
- **Dictado.** El reconocedor de Android se detiene en cada pausa, y `SpeechDictation` lo reinicia hasta pulsar **Listo**, pasar 20 segundos sin voz o llegar a 5 minutos. Lo dictado va siempre a los detalles; el título se escribe a mano. Sin reconocedor en el dispositivo, el micrófono no aparece.
- **Recordatorios en Android.** Mientras el sistema no deja mostrar notificaciones, un recordatorio vencido sigue pendiente; `MainActivity` lo vuelve a programar cuando se activan. Sin el permiso de alarmas exactas, Android puede retrasarlos, y la lista lo dice.
- **Recordatorios sincronizados.** El primer dispositivo que avisa quita el recordatorio en todos. Si una sincronización quita uno que ya había vencido en Android, `IdeaNotebook` lo entrega por `onDeliveredElsewhere` y Android lo muestra igualmente.
- **Privacidad.** Los fallos en segundo plano no se registran, porque el mensaje puede incluir el texto de las ideas.
