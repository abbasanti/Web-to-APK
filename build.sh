#!/usr/bin/env bash
# Compila la plantilla y la app generadora.
# Requisitos (Ubuntu): aapt apksigner zipalign dalvik-exchange android-sdk-platform-23, JDK 17+ y npm.
set -euo pipefail
cd "$(dirname "$0")"
ANDROID_JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
DX=${DX:-dalvik-exchange}
KEYSTORE=${KEYSTORE:-keystore/webaapk.keystore}
OUT=build
rm -rf "$OUT"; mkdir -p "$OUT"

if [ ! -f "$KEYSTORE" ]; then
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android -alias app \
    -keyalg RSA -keysize 2048 -validity 14600 -dname "CN=Web a APK"
fi

# compile <dir> <assets> <salida sin firmar>
compile() {
  local dir=$1 assets=$2 apk=$3 work="$OUT/$1"
  mkdir -p "$work/classes"
  aapt2 compile --dir "$dir/res" -o "$work/res.zip"
  aapt2 link -I "$ANDROID_JAR" --manifest "$dir/AndroidManifest.xml" \
    --min-sdk-version 24 --target-sdk-version 34 -A "$assets" -o "$apk" "$work/res.zip"
  javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" \
    -d "$work/classes" $(find "$dir/src" -name '*.java')
  "$DX" --dex --min-sdk-version=24 --output="$work/classes.dex" "$work/classes"
  (cd "$work" && zip -q "../../$apk" classes.dex)
}

mkdir -p "$OUT/empty" "$OUT/assets/ui"
compile template "$OUT/empty" "$OUT/template.apk"

(cd ui && { [ -d node_modules ] || npm install --silent; } && npm run --silent build)
cp ui/index.html ui/dist/app.js "$OUT/assets/ui/"
cp "$OUT/template.apk" "$OUT/assets/template.apk"
compile app "$OUT/assets" "$OUT/app-unsigned.apk"

zipalign -f 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"
apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/WebAApk.apk" "$OUT/app-aligned.apk"
apksigner verify "$OUT/WebAApk.apk"
echo "Listo: $OUT/WebAApk.apk"
