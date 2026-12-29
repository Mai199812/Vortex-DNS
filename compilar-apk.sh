#!/usr/bin/env bash
set -e
./gradlew assembleRelease
echo "APK generado en app/build/outputs/apk/release/"
