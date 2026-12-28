# Pendiente

## APK firmada desde GitHub

Para actualizar el móvil sin cables y sin perder las ideas, la APK que genere GitHub necesita la misma firma que la app instalada.

- [ ] Decidir si la APK se publica en este repositorio, que es público y deja descargarla a cualquiera con cuenta de GitHub, o en uno privado. Lleva dentro la dirección y la clave pública de Supabase.
- [ ] Guardar como secretos del repositorio el `debug.keystore` del PC donde se compila y los datos de `sync.properties`, sin escribirlos en ningún chat ni archivo del repositorio.
- [ ] Pedir a Claude que el flujo firme la APK con esos secretos y la deje para descargar.
- [ ] Antes de instalar la primera, comprobar que las ideas están sincronizadas.

## Verificación local de la reorganización

Las pruebas y el APK de pruebas ya se han ejecutado en un equipo local. Falta generar el instalador de Windows y completar la comprobación a mano.

### Pruebas

- [x] `.\gradlew.bat :notebook:desktopTest`
- [x] `.\gradlew.bat :androidApp:testDebugUnitTest`
- [x] `.\gradlew.bat :androidApp:assembleDebug`
- [ ] `.\gradlew.bat :notebook:packageMsi`

### Comprobación a mano, en Windows y en Android

Instala encima de la versión anterior, sin desinstalarla, y con una copia del cuaderno si es posible.

- [ ] Las ideas, categorías y proyectos anteriores siguen ahí.
- [ ] Crear, editar y eliminar una idea, también descartando cambios.
- [ ] Buscar y filtrar por favoritas, categoría, proyecto y **Por terminar**.
- [ ] En el editor, cambiar estado, proyecto y categorías, y abrir sus administradores.
- [ ] Completar una idea y recuperarla con **Marcar como pendiente**.
- [ ] Poner un recordatorio y recibir el aviso.
- [ ] Android: con las notificaciones desactivadas, dejar vencer un recordatorio, pulsar **Activar** y recibirlo.
- [ ] Android: capturar una idea desde el widget.
- [ ] Android: dictar varias ideas con voz real, con pausas y nombrando un proyecto, desde la lista, el editor y el widget.
- [ ] Android: enviar una idea a desarrollo, confirmar un segundo envío y ver la conversación.
- [ ] Android: con la app cerrada, recibir el aviso de una idea enviada y el resumen de las 9:00.
- [ ] Marcar las pruebas de una idea en Windows y verlas marcadas en Android.
