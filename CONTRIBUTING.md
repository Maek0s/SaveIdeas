# Cómo contribuir

## Preparar el entorno

Sigue [Compilar y ejecutar](README.md#compilar-y-ejecutar). Antes de cambiar código, lee la [arquitectura](docs/arquitectura.md).

## Flujo de trabajo

1. Crea una rama desde `main`; no subas cambios directamente a `main`.
2. Haz commits pequeños, con un mensaje en español que diga qué cambia.
3. Ejecuta las pruebas:

   ```powershell
   .\gradlew.bat :notebook:desktopTest :androidApp:testDebugUnitTest :androidApp:assembleDebug
   ```

4. Abre una propuesta de cambios. La comprobación **Verificar** ejecuta las pruebas en Windows, compila el APK en Linux y [prueba la app en un emulador](docs/pruebas-automaticas.md).

## Estilo

- Kotlin con el estilo oficial; [`.editorconfig`](.editorconfig) fija la sangría y el ancho de línea.
- El código y sus comentarios, en inglés; los textos de la app y la documentación, en español.
- Las versiones de plugins y bibliotecas van en [`gradle/libs.versions.toml`](gradle/libs.versions.toml).
- Añade pruebas cuando cambies la lógica.
- No incluyas claves, tokens ni archivos de firma.

## Publicar una versión

1. Actualiza `saveIdeasVersion` en `gradle.properties` y el [registro de cambios](CHANGELOG.md).
2. Repasa los [pendientes](docs/pendiente.md).
3. Genera el APK y, desde Windows, el MSI.
4. Crea la versión en GitHub con ambos archivos y actualiza los enlaces del README.
