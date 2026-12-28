#!/usr/bin/env bash
# Compila la plantilla y la app generadora.
# Requisitos (Ubuntu): aapt apksigner zipalign dalvik-exchange android-sdk-platform-23, JDK 17+ y npm.
set -euo pipefail
cd "$(dirname "$0")"
ANDROID_JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
DX=${DX:-dalvik-exchange}
KEYSTORE=${KEYSTORE:-keystore/webaapk.keystore}
# Cada versión nueva necesita un VERSION_CODE mayor para actualizar la anterior.
VERSION_CODE=${VERSION_CODE:-4}
VERSION_NAME=${VERSION_NAME:-1.2.0}
# Repositorio de GitHub (usuario/nombre) donde la app busca actualizaciones.
UPDATE_REPO=${UPDATE_REPO:-}
OUT=build
rm -rf "$OUT"; mkdir -p "$OUT"

if [ ! -f "$KEYSTORE" ]; then
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android -alias app \
    -keyalg RSA -keysize 2048 -validity 14600 -dname "CN=Web a APK"
fi

# compile <dir> <assets> <salida sin firmar> [opciones de aapt2]
compile() {
  local dir=$1 assets=$2 apk=$3 work="$OUT/$(basename "$3" .apk)-obj"
  local manifest=${MANIFEST:-$dir/AndroidManifest.xml}
  shift 3
  mkdir -p "$work/classes"
  aapt2 compile --dir "$dir/res" -o "$work/res.zip"
  aapt2 link -I "$ANDROID_JAR" --manifest "$manifest" \
    --min-sdk-version 24 --target-sdk-version 34 -A "$assets" -o "$apk" "$@" "$work/res.zip"
  javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" \
    -d "$work/classes" $(find "$dir/src" -name '*.java')
  "$DX" --dex --min-sdk-version=24 --output="$work/classes.dex" "$work/classes"
  zip -qj "$apk" "$work/classes.dex"
}

mkdir -p "$OUT/empty" "$OUT/assets/ui"
compile template template/assets "$OUT/template.apk"
MANIFEST=template/AndroidManifest-tv.xml compile template template/assets "$OUT/template-tv.apk"

(cd ui && { [ -d node_modules ] || npm install --silent; } && npm run --silent build)
cp ui/index.html ui/dist/app.js "$OUT/assets/ui/"
cp "$OUT/template.apk" "$OUT/template-tv.apk" "$OUT/assets/"
if [ -n "$UPDATE_REPO" ]; then
  printf '{"repo":"%s"}' "$UPDATE_REPO" > "$OUT/assets/update.json"
fi
compile app "$OUT/assets" "$OUT/app-unsigned.apk" \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME"

zipalign -f 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"
apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/WebAApk.apk" "$OUT/app-aligned.apk"
apksigner verify "$OUT/WebAApk.apk"
echo "Listo: $OUT/WebAApk.apk"
