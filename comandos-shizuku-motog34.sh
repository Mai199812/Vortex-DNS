#!/usr/bin/env bash
# Comandos rápidos para Motorola Moto G34 5G (Android 14/15) via ADB o ShizukuNext
adb shell settings put global private_dns_mode hostname
adb shell settings put global private_dns_specifier dns.adguard-dns.com
adb shell dumpsys deviceidle whitelist +com.vortexdns.app
echo "DNS Privado y exclusión de batería aplicados para com.vortexdns.app"
