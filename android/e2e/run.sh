#!/usr/bin/env bash
# Runs a group of tests of the app in the emulator and brings the screenshots. What fails is run once more, alone and from scratch.
# run.sh GROUP APP TESTS BEFORE KEEL OUT, where GROUP is a class (CardsTest) or one of its tests (ThemesTest#c_pastel).
set -uo pipefail
group=$1 app=$2 tests=$3 before=$4 keel=$5 out=$6
package=io.creies.keel.e2e
server=

stop() {
  [ -z "$server" ] || { kill "$server"; wait "$server"; } 2> /dev/null
  server=
}
trap stop EXIT

# A new Keel with the made-up data, and the phone as if the app had never been there.
fresh() {
  stop
  node android/e2e/server.ts "$keel" > "$out/$1-server.txt" 2>&1 &
  server=$!
  timeout 60 sh -c "until grep -q SEEDED '$out/$1-server.txt'; do sleep 1; done" || { cat "$out/$1-server.txt"; return 1; }
  adb uninstall io.creies.keel.prueba > /dev/null 2>&1
  adb uninstall "$package" > /dev/null 2>&1
  # On a slow emulator, the launcher may stop responding and cover the app with its warning.
  adb shell "settings put global hide_error_dialogs 1; settings put global animator_duration_scale 0; cmd uimode night no; cmd connectivity airplane-mode disable; cmd statusbar collapse; am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS" > /dev/null
  # The tests read what is on the screen, in Spanish.
  adb install "$app" && adb install "$tests" && adb shell cmd locale set-app-locales io.creies.keel.prueba --user 0 --locales es-CO
}

# run NAME WHAT: the instrumentation ends well even if a test fails, or if there was none.
run() {
  adb shell am instrument -w -e class "$package.$2" "$package/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r' | tee "$out/$1.txt"
  grep -q "^OK ([1-9]" "$out/$1.txt"
}

mkdir -p "$out"
adb push "$before" /data/local/tmp/before.apk || exit 1
adb logcat -G 16M
adb logcat -c
fresh result || exit 1
# Android takes a moment more to open its shared folders.
timeout 60 sh -c "until adb push '$out/files/.' /sdcard/Download/ 2> /dev/null; do sleep 2; done" || exit 1
ok=0
if ! run result "$group"; then
  ok=1
  failed=$(sed -nE "s/^[0-9]+\) ([A-Za-z0-9_]+)\(io\.creies\.keel\.e2e\.([A-Za-z]+)\).*/\2#\1/p" "$out/result.txt" | sort -u)
  # With many, it is not bad luck.
  if [ -n "$failed" ] && [ "$(wc -l <<< "$failed")" -le 2 ]; then
    adb pull /sdcard/Pictures/keel "$out/first-time" > /dev/null
    ok=0
    for one in $failed; do
      name=again-${one#*#}
      if fresh "$name" && run "$name" "$one"; then echo "::warning::$one failed, and passed the second time"; else ok=1; fi
    done
  fi
fi
adb logcat -d -s KeelE2E AndroidRuntime:E > "$out/log.txt"
grep -hE "Recording took|Cold start| took [0-9]+ s" "$out/log.txt"
grep -A25 "FATAL EXCEPTION" "$out/log.txt"
adb pull /sdcard/Pictures/keel "$out/screenshots" > /dev/null
exit $ok
