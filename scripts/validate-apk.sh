#!/usr/bin/env sh
set -eu
APK=build-outputs/app-debug.apk
if [ ! -f "$APK" ]; then echo "FAILURE: $APK not found"; exit 1; fi
SIZE=$(wc -c < "$APK" | tr -d ' ')
if [ "$SIZE" -le 0 ]; then echo "FAILURE: APK is empty"; exit 1; fi
echo "SUCCESS: $APK exists and is $SIZE bytes"
