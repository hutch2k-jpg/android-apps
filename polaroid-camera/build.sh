#!/usr/bin/env bash
# Manual Android build (no Gradle): aapt2 -> javac -> d8 -> zipalign -> apksigner
# Reuses the toolchain downloaded for Binaural Beats (../binaural-beats-android/tools).
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$PWD"
TOOLS_ROOT="$ROOT/../binaural-beats-android"

JDK_DIR="$(ls -d "$TOOLS_ROOT"/tools/jdk-*/ | head -1)"
export JAVA_HOME="${JDK_DIR%/}"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="$TOOLS_ROOT/tools/android-sdk"
BUILD_TOOLS="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"

OUT="$ROOT/build"
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/apk"

echo "== aapt2 compile resources"
"$BUILD_TOOLS/aapt2" compile --dir res -o "$OUT/res.zip"

echo "== aapt2 link"
"$BUILD_TOOLS/aapt2" link \
  -o "$OUT/apk/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --java "$OUT/gen" \
  "$OUT/res.zip"

echo "== javac"
find src "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 17 -target 17 -cp "$ANDROID_JAR" -d "$OUT/classes" @"$OUT/sources.txt"

echo "== d8"
"$BUILD_TOOLS/d8" --lib "$ANDROID_JAR" --min-api 23 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

echo "== add classes.dex to apk"
cp "$OUT/apk/unsigned.apk" "$OUT/apk/with-dex.apk"
(cd "$OUT/dex" && zip -q "$OUT/apk/with-dex.apk" classes.dex)

echo "== zipalign"
"$BUILD_TOOLS/zipalign" -f -p 4 "$OUT/apk/with-dex.apk" "$OUT/apk/aligned.apk"

echo "== debug keystore"
KEYSTORE="$ROOT/debug.keystore"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -v -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US"
fi

echo "== apksigner sign (debug signing)"
mkdir -p "$ROOT/../your_files/polaroid-camera"
"$BUILD_TOOLS/apksigner" sign \
  --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$ROOT/../your_files/polaroid-camera/PolaroidCamera.apk" \
  "$OUT/apk/aligned.apk"

echo "== verify"
"$BUILD_TOOLS/apksigner" verify --verbose --print-certs \
  "$ROOT/../your_files/polaroid-camera/PolaroidCamera.apk"
"$BUILD_TOOLS/aapt2" dump badging \
  "$ROOT/../your_files/polaroid-camera/PolaroidCamera.apk"
ls -lh "$ROOT/../your_files/polaroid-camera/PolaroidCamera.apk"
sha256sum "$ROOT/../your_files/polaroid-camera/PolaroidCamera.apk"
