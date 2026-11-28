# Web a APK

App Android que genera APKs de aplicaciones web (WebView) en el propio teléfono.

- `app/`: generador (interfaz en `ui/`, Material UI).
- `template/`: app WebView base que se personaliza con nombre y link.
- `app/src/.../ApkBuilder.java`: edita el manifest, empaqueta y firma (APK v2).

Compilar en Ubuntu:

    sudo apt install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23 zip
    ./build.sh

La primera compilación crea `keystore/webaapk.keystore`. Conservalo: sin la misma
clave no se puede actualizar la app instalada.
