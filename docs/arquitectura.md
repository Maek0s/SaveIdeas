# Arquitectura

SaveIdeas es una aplicación de Kotlin y Compose Multiplatform para Android y Windows. Comparte el dominio, los casos de uso, el almacenamiento y la interfaz; cada plataforma añade su arranque y sus integraciones.

## Módulos

| Módulo | Contenido |
| --- | --- |
| [`notebook`](../notebook) | Biblioteca compartida (Android y escritorio) y aplicación de Windows |
| [`androidApp`](../androidApp) | Aplicación de Android: actividades, widget, recordatorios y conexiones con Claude y GitHub |

`androidApp` depende de `notebook`, nunca al revés.

## Capas de `notebook`

Todas están en `notebook/src/commonMain/kotlin/com/maek0s/saveideas`.

| Paquete | Responsabilidad | Puede usar |
| --- | --- | --- |
| `domain` | Ideas, categorías, proyectos, recordatorios, texto de los detalles y filtros | Nada de la app |
| `application` | Casos de uso y contratos con el exterior | `domain` |
| `infrastructure` | Guardado del cuaderno en JSON | `application`, `domain` |
| `ui` | Pantallas y componentes de Compose | `application`, `domain` |

La entrada de Windows está en `notebook/src/desktopMain`.

## Contratos

| Contrato | Para qué sirve | Implementación |
| --- | --- | --- |
| `IdeaRepository` | Leer y reemplazar el cuaderno | `JsonIdeaRepository` |
| `IdeaConnector` | Enviar una idea a desarrollo | `ClaudeRoutine` |
| `ConnectorSettings` | Guardar la conexión con Claude | `ClaudeConnection` |
| `ProposalSource` | Consultar propuestas de cambios | `GitHubProposals` |
| `ProposalSettings` | Guardar el token de GitHub | `GitHubKey` |

`SaveIdeasApplication` crea y conecta las implementaciones en Android; `Main.kt`, en Windows.

## Estado y guardado

- `IdeaNotebook` es la única vía para cambiar el cuaderno. Ejecuta los cambios de uno en uno y publica el resultado en `contents`.
- `NotebookModel` traduce esos cambios al estado de la interfaz (ocupado y mensaje de error).
- El cuaderno es un JSON versionado que se escribe en un archivo temporal y reemplaza al anterior de forma atómica.

## Interfaz

| Archivo | Contenido |
| --- | --- |
| `SaveIdeasApp.kt` | Estado de la pantalla principal y navegación |
| `IdeaListHeader.kt`, `IdeaRows.kt` | Búsqueda, filtros, encabezado y filas de la lista |
| `IdeaEditor.kt` | Estado del editor, guardado y envío |
| `EditorSections.kt`, `EditorConfirmation.kt` | Bloques del editor y confirmaciones |
| `NotebookTheme.kt`, `NotebookControls.kt`, `NotebookIcons.kt` | Colores, texto, controles e iconos |

## Reglas que conviene conservar

- **Compatibilidad del cuaderno.** Un cambio de formato no puede perder datos de cuadernos ya guardados. El esquema 6 solo se escribe cuando hay ideas por terminar; en otro caso se mantiene el 5.
- **Claves.** La clave de Claude y el token de GitHub se cifran con Android Keystore y quedan fuera de las copias de seguridad. No cambies los alias de `KeyCipher.kt`.
- **Envíos.** Un envío sin resultado conocido no se repite sin confirmación.
- **Privacidad.** Los fallos en segundo plano no se registran, porque el mensaje puede incluir el texto de las ideas.
