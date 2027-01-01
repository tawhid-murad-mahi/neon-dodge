#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK}"
BT="$ANDROID_HOME/build-tools/34.0.0"
AJAR="$ANDROID_HOME/platforms/android-34/android.jar"
rm -rf build && mkdir -p build/res build/classes build/dex
"$BT/aapt2" compile --dir app/src/main/res -o build/res.zip
"$BT/aapt2" link -o build/unsigned.apk -I "$AJAR" --manifest app/src/main/AndroidManifest.xml -R build/res.zip --auto-add-overlay --min-sdk-version 23 --target-sdk-version 34 --version-code 1 --version-name 1.0
javac -source 8 -target 8 -bootclasspath "$AJAR" -d build/classes $(find app/src/main/java -name '*.java')
"$BT/d8" --min-api 23 --lib "$AJAR" --output build/dex $(find build/classes -name '*.class')
python3 - <<'PY'
import zipfile
with zipfile.ZipFile('build/unsigned.apk', 'a', zipfile.ZIP_DEFLATED) as z:
    z.write('build/dex/classes.dex', 'classes.dex')
PY
keytool -genkeypair -keystore build/debug.keystore -storepass android -keypass android -alias androiddebugkey -dname "CN=Neon Dodge" -keyalg RSA -keysize 2048 -validity 10000 2>/dev/null
"$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk
"$BT/apksigner" sign --ks build/debug.keystore --ks-pass pass:android --key-pass pass:android --out NeonDodge.apk build/aligned.apk
