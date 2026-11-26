#!/bin/bash
# Build MyLG Remote: a signed, installable APK with no Gradle / external deps.
set -euo pipefail

SDK=/home/amit/Android/Sdk
PLATFORM=$SDK/platforms/android-34/android.jar
BT=$SDK/build-tools/34.0.0
D8=$SDK/build-tools/37.0.0/d8
PROJECT=/home/amit/Desktop/LGRemote
BUILD=$PROJECT/build
OUT=$PROJECT/mylg-remote.apk

rm -rf "$BUILD"
mkdir -p "$BUILD/classes"

echo "[1/7] Compiling Java sources..."
javac -encoding UTF-8 --release 8 \
      -cp "$PLATFORM" -d "$BUILD/classes" $(find "$PROJECT/src" -name '*.java')

echo "[2/7] Creating DEX..."
( cd "$BUILD/classes" && "$D8" --min-api 24 --lib "$PLATFORM" \
    --output "$BUILD" $(find . -name '*.class') )

echo "[3/7] Packaging manifest + launcher icons..."
"$BT/aapt" package -f -M "$PROJECT/AndroidManifest.xml" -I "$PLATFORM" \
    -S "$PROJECT/res" -F "$BUILD/base.apk"

echo "[4/7] Adding classes.dex..."
cp "$BUILD/base.apk" "$BUILD/final.apk"
( cd "$BUILD" && zip -q -u final.apk classes.dex )

echo "[5/7] Aligning..."
"$BT/zipalign" -f 4 "$BUILD/final.apk" "$BUILD/aligned.apk"

echo "[6/7] Signing..."
"$BT/apksigner" sign --ks /home/amit/.android/debug.keystore \
    --ks-pass pass:android --key-pass pass:android \
    --out "$OUT" "$BUILD/aligned.apk"

echo "[7/7] Verifying..."
"$BT/apksigner" verify --verbose "$OUT"
"$BT/aapt" dump badging "$OUT" | grep -E "^package:|^application-label:|^launchable-activity:|^application-icon-480:"
ls -lh "$OUT"
echo "DONE: $OUT"
