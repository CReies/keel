#!/bin/sh
# The Rust of Keel as a library of the app, for phones and for the emulator. It needs the NDK in ANDROID_NDK_HOME.
set -eu
cd "$(dirname "$0")/.."
API=35
tools="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
for pair in arm64-v8a:aarch64-linux-android x86_64:x86_64-linux-android; do
  abi=${pair%%:*} target=${pair#*:}
  name=$(echo "$target" | tr - _)
  upper=$(echo "$name" | tr a-z A-Z)
  rustup target add "$target"
  # Some phones have pages of 16 KB.
  env "CC_$name=$tools/$target$API-clang" "AR_$name=$tools/llvm-ar" \
    "CARGO_TARGET_${upper}_LINKER=$tools/$target$API-clang" \
    "CARGO_TARGET_${upper}_RUSTFLAGS=-Clink-arg=-Wl,-z,max-page-size=16384" \
    cargo build --release --locked -p keel-phone --target "$target"
  mkdir -p "android/app/src/main/jniLibs/$abi"
  cp "target/$target/release/libkeel_phone.so" "android/app/src/main/jniLibs/$abi/"
done
ls -l android/app/src/main/jniLibs/*/
