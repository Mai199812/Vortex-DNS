#!/usr/bin/env bash
set -euo pipefail
gradle assembleRelease --no-daemon
echo "APK generado en app/build/outputs/apk/release/"
