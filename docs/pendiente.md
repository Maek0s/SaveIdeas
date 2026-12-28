# Pendiente

## Verificación local de la reorganización

Las pruebas, el APK de pruebas y el instalador de Windows ya se han ejecutado en un equipo local. Falta completar la comprobación a mano.

### Pruebas

- [x] `.\gradlew.bat :notebook:desktopTest`
- [x] `.\gradlew.bat :androidApp:testDebugUnitTest`
- [x] `.\gradlew.bat :androidApp:assembleDebug`
- [x] `.\gradlew.bat :notebook:packageMsi`

### Comprobación a mano, en Windows y en Android

Instala encima de la versión anterior, sin desinstalarla, y con una copia del cuaderno si es posible.

- [x] Las ideas, categorías y proyectos anteriores siguen ahí.
- [ ] Crear, editar y eliminar una idea, también descartando cambios.
- [ ] Buscar y filtrar por favoritas, categoría, proyecto y **Por terminar**.
- [ ] En el editor, cambiar estado, proyecto y categorías, y abrir sus administradores.
- [ ] Completar una idea y recuperarla con **Marcar como pendiente**.
- [ ] Poner un recordatorio y recibir el aviso.
- [ ] Android: con las notificaciones desactivadas, dejar vencer un recordatorio, pulsar **Activar** y recibirlo.
- [ ] Android: sin el permiso de alarmas, pulsar **Permitir alarmas**, activarlo y recibir un recordatorio a su hora.
- [ ] Con un recordatorio vencido y el móvil sin conexión, abrir Windows, volver a conectar el móvil y recibir también ahí el aviso.
- [ ] Android: capturar una idea desde el widget.
- [ ] Android: dictar varias ideas con voz real, con pausas y nombrando un proyecto, desde la lista, el editor y el widget.
- [ ] Android: enviar una idea a desarrollo, confirmar un segundo envío y ver la conversación.
- [ ] Android: con la app cerrada, recibir el aviso de una idea enviada y el resumen de las 9:00.
- [ ] Marcar las pruebas de una idea en Windows y verlas marcadas en Android.
