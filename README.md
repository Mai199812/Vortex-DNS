# VortexDNS — Proyecto Android (Moto G34 5G)

Proyecto completo en Kotlin + Jetpack Compose con integración **Shizuku / ShizukuNext** y **VpnService** local, precargado con **57 proveedores DNS**.

## Perfil de dispositivo
- **Dispositivo**: Motorola Moto G34 5G (Snapdragon 695 5G · `arm64-v8a`)
- **Android**: 14 / 15 (My UX)
- **Paquete (`applicationId`)**: `com.vortexdns.app`
- **Versión**: `1.0.0` (`versionCode = 1`)

## Cómo obtener tu APK real firmado
1. **Con GitHub Actions (sin instalar Android Studio)**: sube este proyecto a un repositorio **privado** de GitHub, agrega tus Secrets del keystore y ejecuta el workflow `Compilar VortexDNS APK`.
2. **Con Android Studio**: abre esta carpeta, ejecuta `scripts/generar-keystore.sh` (solo la primera vez) y usa **Build → Generate Signed Bundle / APK → APK**.

## Actualizar sin perder datos
Mantén idénticos `applicationId`, el archivo `vortexdns-release.jks` y el alias `vortexdns_release`. Sube únicamente `versionCode` en `app/build.gradle.kts`.
