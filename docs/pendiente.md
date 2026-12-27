# Pendiente

## Verificación local de la reorganización

La reorganización del código y de la configuración de Gradle no se ha ejecutado en un equipo local ni en un dispositivo. Las comprobaciones de GitHub cubren las pruebas y el APK de pruebas, pero no la interfaz en uso ni el instalador de Windows.

### Pruebas

- [ ] `.\gradlew.bat :notebook:desktopTest`
- [ ] `.\gradlew.bat :androidApp:testDebugUnitTest`
- [ ] `.\gradlew.bat :androidApp:assembleDebug`
- [ ] `.\gradlew.bat :notebook:packageMsi`

### Comprobación a mano, en Windows y en Android

Instala encima de la versión anterior, sin desinstalarla, y con una copia del cuaderno si es posible.

- [ ] Las ideas, categorías y proyectos anteriores siguen ahí.
- [ ] Crear, editar y eliminar una idea, también descartando cambios.
- [ ] Buscar y filtrar por favoritas, categoría, proyecto y **Por terminar**.
- [ ] En el editor, cambiar estado, proyecto y categorías, y abrir sus administradores.
- [ ] Completar una idea y recuperarla con **Volver a ideas**.
- [ ] Poner un recordatorio y recibir el aviso.
- [ ] Android: capturar una idea desde el widget.
- [ ] Android: enviar una idea a desarrollo, confirmar un segundo envío y ver la conversación.
