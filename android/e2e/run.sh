#!/usr/bin/env bash
# Installs the app and its tests in the emulator, runs them and brings the screenshots.
set -uo pipefail
app=$1 tests=$2 out=$3 before=$4
adb install "$app" && adb install "$tests" || exit 1
adb push "$out/files/." /sdcard/Download/ && adb push "$before" /data/local/tmp/before.apk || exit 1
adb logcat -c
adb shell am instrument -w io.creies.keel.e2e/androidx.test.runner.AndroidJUnitRunner | tee "$out/result.txt"
adb logcat -d -s KeelE2E AndroidRuntime:E > "$out/log.txt"
grep -h "Recording took\|Cold start" "$out/log.txt"
grep -A25 "FATAL EXCEPTION" "$out/log.txt"
adb pull /sdcard/Pictures/keel "$out/screenshots" > /dev/null
# The instrumentation ends well even if a test fails.
grep -q "^OK (" "$out/result.txt"
