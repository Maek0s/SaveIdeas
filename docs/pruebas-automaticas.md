# Pruebas sin hacerlas a mano

## Qué se ejecuta en cada propuesta

El flujo **Verificar** de GitHub Actions tiene tres trabajos:

| Trabajo | Qué comprueba |
| --- | --- |
| Pruebas de Windows | La lógica y las pantallas compartidas |
| Pruebas y APK de Android | Las pruebas de Android sin dispositivo y que el APK compila |
| Pruebas en un emulador de Android | La app real en un emulador ([`NotebookFlowsTest`](../androidApp/src/androidTest/kotlin/com/maek0s/saveideas/NotebookFlowsTest.kt)) |

El emulador comprueba: numerar un título repetido, elegir el icono y el color de un proyecto, elegir proyecto por el título (al guardar y al salir del campo), marcar como pendiente una idea completada, ofrecer el envío al pasar a **Preparada** y el aviso de una respuesta de Claude. No envía nada ni usa claves reales. Si falla, la ejecución guarda el informe en **informe-emulador**.

Con un dispositivo o emulador conectado, las mismas pruebas se ejecutan en tu equipo. **Vacían el cuaderno de la app instalada**, así que usa solo un emulador o un dispositivo sin ideas:

```powershell
.\gradlew.bat :androidApp:connectedDebugAndroidTest
```

## Qué tienes que activar para que Claude pruebe en la nube

El entorno de la nube bloquea `dl.google.com`, de donde salen el SDK de Android y las librerías de Google que usa el proyecto.

1. En [claude.ai/code](https://claude.ai/code), abre el selector de entornos, debajo de la caja de mensaje.
2. Pulsa el icono de ajustes del entorno que usa la tarea de desarrollo.
3. En **Network access**, elige **Limited** y deja marcado **Allow package managers**.
4. En **Allowed domains**, añade `dl.google.com` y pulsa **Save changes**.

Las tareas programadas usan ese mismo ajuste ([documentación](https://code.claude.com/docs/en/cloud-environments)).

Después, pide a Claude:

> Comprueba que puedes descargar el SDK de Android, compila SaveIdeas, ejecuta sus pruebas y abre la app de escritorio en una pantalla virtual para hacer capturas. Cuenta qué ha funcionado.

Todavía no se ha comprobado que con ese dominio baste. El entorno de la nube no tiene virtualización, así que el emulador se queda en GitHub Actions.

## Qué sigue siendo manual

- Dictar con voz real.
- El widget en la pantalla de inicio.
- Recordatorios y avisos con la app cerrada.
- Sincronizar entre el móvil y el PC con tu Supabase.
