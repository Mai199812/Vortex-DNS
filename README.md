# VortexDNS — Proyecto Android (Moto G34 5G)

Proyecto Android en Kotlin + Jetpack Compose con un túnel VPN local que reenvía consultas DNS IPv4/UDP a uno de **57 proveedores**. La consola muestra eventos de conexión y errores; no registra los dominios consultados.

## Perfil de dispositivo
- **Dispositivo**: Motorola Moto G34 5G (Snapdragon 695 5G · `arm64-v8a`)
- **Android**: 14 / 15 (My UX)
- **Paquete (`applicationId`)**: `com.vortexdns.app`
- **Versión**: `1.0.0` (`versionCode = 1`)

El filtro **Sin filtros conocidos** prioriza proveedores que, según los metadatos incluidos, no bloquean anuncios, malware ni contenido adulto. Las políticas y disponibilidad dependen del proveedor; VortexDNS no puede garantizar que un resolver sea totalmente sin filtros. El túnel maneja consultas DNS IPv4 por UDP; no inspecciona el tráfico web ni ofrece proxy TCP.

## Cómo obtener el APK

En GitHub, abre **Actions → Build VortexDNS APK → Run workflow**. Al terminar, descarga el artefacto `VortexDNS-v1.0.0-MotoG34-5G`.

Sin los secretos de firma, el APK se firma con la clave debug de GitHub Actions y sirve para instalar y probar, pero no para publicar ni actualizar una instalación firmada con otra clave. Para firmarlo como release, agrega estos secretos del repositorio:

- `VORTEX_KEYSTORE_BASE64`: contenido de `vortexdns-release.jks` codificado en Base64.
- `VORTEX_STORE_PASSWORD`: contraseña del keystore.
- `VORTEX_KEY_PASSWORD`: contraseña de la clave `vortexdns_release`.

No subas el keystore ni sus contraseñas al repositorio.

## Actualizar sin perder datos
Mantén idénticos `applicationId`, el archivo `vortexdns-release.jks` y el alias `vortexdns_release`. Sube `versionCode` en `app/build.gradle.kts` para cada actualización.
