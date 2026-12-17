#!/usr/bin/env bash
# Compila Mi Bóveda a APK debug sin Gradle (el proxy del entorno bloquea
# la resolución de dependencias de Gradle; el proyecto Gradle queda igual
# para compilar en Android Studio). Usa aapt2 + kotlinc + d8 + apksigner.
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="$PWD/tools/jdk"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="$PWD/tools/android-sdk"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
OUT="$PWD/build-manual"
rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== Recursos =="
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res/res.zip"
sed 's|<manifest |<manifest package="com.mileardo.miboveda" |' \
  app/src/main/AndroidManifest.xml > "$OUT/AndroidManifest.xml"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" \
  --manifest "$OUT/AndroidManifest.xml" \
  --java "$OUT/gen" --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 1 --version-name 1.0 \
  "$OUT/res/res.zip"

echo "== Kotlin =="
"$PWD/tools/kotlinc/bin/kotlinc" \
  -classpath "$ANDROID_JAR:$PWD/tools/kotlinc/lib/kotlin-stdlib.jar" \
  -jvm-target 17 -no-stdlib -no-reflect \
  -d "$OUT/classes" \
  app/src/main/java/com/mileardo/miboveda/*.kt \
  "$OUT/gen/com/mileardo/miboveda/R.java"
javac -cp "$ANDROID_JAR" -d "$OUT/classes" "$OUT/gen/com/mileardo/miboveda/R.java"

echo "== DEX =="
"$BT/d8" --release --min-api 26 --lib "$ANDROID_JAR" \
  --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class') \
  "$PWD/tools/kotlinc/lib/kotlin-stdlib.jar"

echo "== Empaquetar y firmar (debug) =="
cp "$OUT/base.apk" "$OUT/mi-boveda-unsigned.apk"
(cd "$OUT/dex" && zip -q "$OUT/mi-boveda-unsigned.apk" classes.dex)
"$BT/zipalign" -f 4 "$OUT/mi-boveda-unsigned.apk" "$OUT/mi-boveda-aligned.apk"
if [ ! -f "$OUT/debug.keystore" ]; then
  keytool -genkeypair -keystore "$OUT/debug.keystore" -storepass android \
    -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 \
    -validity 10000 -dname "CN=Android Debug,O=Mi Boveda,C=MX" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$OUT/debug.keystore" --ks-pass pass:android \
  --key-pass pass:android --out "$OUT/mi-boveda.apk" "$OUT/mi-boveda-aligned.apk"
"$BT/apksigner" verify --verbose "$OUT/mi-boveda.apk" | head -3
ls -lh "$OUT/mi-boveda.apk"
