#!/bin/bash
# Compila MatchPing.apk sin Gradle (aapt2 + javac + dx + apksigner).
# Necesita un android.jar de API 33 (ruta en AJAR) y las build-tools 29.
set -e
SDK=/usr/lib/android-sdk
AJAR=${AJAR:-/home/claude/android33.jar}
BT=$SDK/build-tools/29.0.3
cd "$(dirname "$0")"
rm -rf build && mkdir -p build/compiled build/classes

$BT/aapt2 compile --dir res -o build/compiled
$BT/aapt2 link -I "$AJAR" --manifest AndroidManifest.xml \
    --min-sdk-version 26 --target-sdk-version 33 --version-code 22 --version-name 2.20 \
    -A assets -o build/base.apk build/compiled/*.flat

javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$AJAR" \
    -d build/classes src/ec/kalvinbg/matchping/*.java
$BT/dx --dex --output=build/classes.dex build/classes

cp build/base.apk build/unsigned.apk
(cd build && zip -q -j unsigned.apk classes.dex)
$BT/zipalign -f -p 4 build/unsigned.apk build/aligned.apk

# Firma. La oficial usa la clave privada del autor (no está en el repositorio):
#   MATCHPING_KS=/ruta/mando.keystore MATCHPING_KS_PASS=... ./build.sh
# Sin esas variables se firma con una clave de prueba local (APK de prueba, no la oficial).
if [ -n "$MATCHPING_KS_PASS" ]; then
    KS=${MATCHPING_KS:-mando.keystore}; KS_PASS=$MATCHPING_KS_PASS; KS_ALIAS=${MATCHPING_KS_ALIAS:-mando}
else
    KS=debug.keystore; KS_PASS=android; KS_ALIAS=debug
    [ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
        -alias debug -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=MatchPing prueba" >/dev/null 2>&1
    echo "Aviso: firmando con una clave de prueba (no es la APK oficial)."
fi
apksigner sign --ks "$KS" --ks-key-alias "$KS_ALIAS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
    --out MatchPing.apk build/aligned.apk
apksigner verify --verbose MatchPing.apk | head -4
echo "APK listo: MatchPing.apk"
