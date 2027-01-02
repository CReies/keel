#!/bin/sh
# Opens the screen of the proof in the emulator and waits for what it measured. Without it, it fails.
set -eu
adb install "$1"
adb logcat -c
adb shell am start -W -n io.creies.keel.prueba/io.creies.keel.proof.ProofActivity --ez measure true
for _ in $(seq 60); do
  said=$(adb logcat -d -s KeelProof)
  case "$said" in
    *"Rust: abrir"*) echo "$said"; exit 0 ;;
    *"Falló"*) break ;;
  esac
  sleep 2
done
adb logcat -d -s KeelProof AndroidRuntime
exit 1
