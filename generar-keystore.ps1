Set-Location "$PSScriptRoot\..\keystore"
keytool -genkeypair -v -keystore vortexdns-release.jks -keyalg RSA -keysize 2048 -validity 9125 -alias vortexdns_release
