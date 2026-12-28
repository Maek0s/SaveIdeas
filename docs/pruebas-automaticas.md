# Opciones para probar sin hacerlo a mano

Hoy **Verificar** ejecuta las pruebas de lógica y compila el APK; lo que se ve y se toca se prueba a mano. Estas son las opciones, de menor a mayor esfuerzo.

| Opción | Qué cubre | Coste | Límites |
| --- | --- | --- | --- |
| **Más pruebas de interfaz en escritorio** con [Compose UI Test](https://kotlinlang.org/docs/multiplatform/compose-test.html) | Pulsar botones, escribir y comprobar lo que aparece en las pantallas compartidas | Una dependencia de pruebas; se ejecutan en la comprobación actual | No cubre lo propio de Android: avisos, widget ni dictado |
| **Capturas en cada propuesta**: guardar imágenes de las pantallas desde las pruebas de escritorio y subirlas como artefacto | Revisar el aspecto de un vistazo, sin instalar nada | Poco; un paso más en el flujo | Hay que mirarlas |
| **Emulador de Android en GitHub Actions** ([android-emulator-runner](https://github.com/ReactiveCircus/android-emulator-runner)) con pruebas instrumentadas | Avisos, permisos, widget y arranque real | Unos minutos más por propuesta | Más lento y a veces inestable; la voz no se puede probar |
| **Recorridos con [Maestro](https://maestro.mobile.dev/)** sobre ese emulador | Flujos completos escritos en pocas líneas, con capturas y vídeo | Instalar Maestro en el flujo y mantener los recorridos | Los mismos del emulador |
| **Permitir `dl.google.com` en el entorno de la nube de Claude** | Claude compila y ejecuta las pruebas antes de proponer, y puede abrir la app de escritorio y hacer capturas | Un ajuste de red del entorno | No sustituye a las pruebas automáticas |

Recomendación: permitir `dl.google.com` y añadir pruebas de interfaz en escritorio; el emulador, solo para avisos y widget.
