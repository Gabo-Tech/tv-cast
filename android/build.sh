#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Build and sign the TV Cast Android remote app.
#
# Needs: Android SDK (build-tools and one platform) and a JDK (javac, keytool).
# Environment overrides:
#   ANDROID_HOME  SDK folder (default: ~/Android/Sdk)
#   PLATFORM      platform folder (default: android-34)
#   BUILD_TOOLS   build-tools version (default: newest installed)
#   KEYSTORE      signing keystore (default: build/debug.keystore, created on
#                 first run with the standard Android debug password)
#   OUT_DIR       output folder (default: android/build)
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
PLATFORM="${PLATFORM:-android-34}"
ANDROID_JAR="$SDK/platforms/$PLATFORM/android.jar"
if [ -z "${BUILD_TOOLS:-}" ]; then
  BUILD_TOOLS="$(ls "$SDK/build-tools" | sort -V | tail -1)"
fi
BT="$SDK/build-tools/$BUILD_TOOLS"
OUT="${OUT_DIR:-$HERE/build}"

if [ ! -f "$ANDROID_JAR" ]; then
  echo "Android platform not found: $ANDROID_JAR (set PLATFORM or install it)" >&2
  exit 1
fi
for tool in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner"; do
  [ -x "$tool" ] || { echo "Missing build tool: $tool" >&2; exit 1; }
done

rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/gen"
cd "$HERE"

echo "[1/6] Compile resources"
"$BT/aapt2" compile --dir res -o "$OUT/res.zip"

echo "[2/6] Link manifest and resources"
"$BT/aapt2" link -I "$ANDROID_JAR" --manifest AndroidManifest.xml \
  --min-sdk-version 24 --target-sdk-version 34 \
  -o "$OUT/base.apk" "$OUT/res.zip" --java "$OUT/gen"

echo "[3/6] Compile Java"
javac -source 8 -target 8 -Xlint:-options -bootclasspath "$ANDROID_JAR" \
  -d "$OUT/classes" $(find java -name '*.java')

echo "[4/6] Convert to DEX"
"$BT/d8" --lib "$ANDROID_JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')

echo "[5/6] Add DEX and align"
cp "$OUT/base.apk" "$OUT/app-unsigned.apk"
(cd "$OUT/dex" && zip -q -j "$OUT/app-unsigned.apk" classes.dex)
"$BT/zipalign" -f 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"

echo "[6/6] Sign"
KEYSTORE="${KEYSTORE:-$OUT/debug.keystore}"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/tvcast.apk" "$OUT/app-aligned.apk"
"$BT/apksigner" verify "$OUT/tvcast.apk"
echo "Built $OUT/tvcast.apk"
