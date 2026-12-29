#!/usr/bin/env bash
# The second recognizer for a trial build (-Ptinyasr): tinyasr, built from source, and its models: Hebrew, and Russian with English. Needs Rust.
# GPL-3.0-or-later, code and model: an APK built with it may be given to others only under the GPL. The normal build has none of it.
set -euo pipefail
cd "$(dirname "$0")/.."

COMMIT=39021c5
SRC=third_party/tinyasr-src
OUT=third_party/tinyasr

[ -d $SRC ] || git clone -q --filter=blob:none --no-checkout https://github.com/dkaraush/tinyasr $SRC
git -C $SRC sparse-checkout set --no-cone /src /include /Cargo.toml /README.md /LICENSE /models/he.tzf.gz /models/en-ru-uk.tzf.gz /models/tinylid.bin.gz
git -C $SRC checkout -q $COMMIT
rustup target add aarch64-linux-android
# a static library needs no Android linker: CMake links it into libtinyasr_jni.so
(cd $SRC && cargo rustc --lib --release --features c-api --target aarch64-linux-android --crate-type staticlib)

mkdir -p $OUT/lib $OUT/include $OUT/assets/tinyasr
cp $SRC/target/aarch64-linux-android/release/libtinyasr.a $OUT/lib/
cp $SRC/include/*.h $OUT/include/
cp $SRC/LICENSE $OUT/assets/tinyasr/LICENSE
gunzip -c $SRC/models/he.tzf.gz > $OUT/assets/tinyasr/he.tzf
gunzip -c $SRC/models/en-ru-uk.tzf.gz > $OUT/assets/tinyasr/en-ru-uk.tzf
gunzip -c $SRC/models/tinylid.bin.gz > $OUT/assets/tinyasr/tinylid.bin
echo "tinyasr ok"
