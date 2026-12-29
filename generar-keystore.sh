#!/usr/bin/env bash
set -euo pipefail
mkdir -p "$(dirname "$0")/keystore"
cd "$(dirname "$0")/keystore"
keytool -genkeypair -v -keystore vortexdns-release.jks -keyalg RSA -keysize 2048 -validity 9125 -alias vortexdns_release
