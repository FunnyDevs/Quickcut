#!/bin/bash
# Creates the release key the first time, then builds the signed APK into dist/.
set -euo pipefail
cd "$(dirname "$0")"

export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
SDK="$(sed -n 's/^sdk.dir=//p' local.properties)"

# Keystore settings live in .env (git-ignored); see .env.example.
if [ -f .env ]; then set -a; . ./.env; set +a; fi
KEYSTORE="${QUICKCUT_KEYSTORE_FILE:-keystore/quickcut.jks}"
KEY_ALIAS="${QUICKCUT_KEY_ALIAS:?Set QUICKCUT_KEY_ALIAS in .env (see .env.example)}"
VERSION="$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)"

if [ ! -f "$KEYSTORE" ]; then
    unset QUICKCUT_STORE_PASSWORD
    echo "Creating the keystore. Pick a password of at least 6 characters and keep it: without it you can no longer update the app."
    read -rsp "Password: " QUICKCUT_STORE_PASSWORD; echo
    read -rsp "Repeat the password: " AGAIN; echo
    [ "$QUICKCUT_STORE_PASSWORD" = "$AGAIN" ] || { echo "The passwords do not match."; exit 1; }
    [ "${#QUICKCUT_STORE_PASSWORD}" -ge 6 ] || { echo "Password too short."; exit 1; }
    export QUICKCUT_STORE_PASSWORD
    mkdir -p keystore
    "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KEYSTORE" -alias "$KEY_ALIAS" -keyalg RSA -keysize 4096 \
        -validity 10000 -dname "CN=Quickcut" \
        -storepass:env QUICKCUT_STORE_PASSWORD -keypass:env QUICKCUT_STORE_PASSWORD
    chmod 600 "$KEYSTORE"
else
    if [ -z "${QUICKCUT_STORE_PASSWORD:-}" ]; then
        read -rsp "Keystore password: " QUICKCUT_STORE_PASSWORD; echo
    fi
    export QUICKCUT_STORE_PASSWORD
fi

./gradlew :app:assembleRelease :app:assembleDebug --no-daemon -q

mkdir -p dist
cp app/build/outputs/apk/release/app-release.apk "dist/quickcut-$VERSION.apk"
# A debuggable copy with the same signature, used once to carry the data over from the test version.
APKSIGNER="$(ls "$SDK"/build-tools/*/apksigner | sort -V | tail -1)"
"$APKSIGNER" sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" --ks-pass env:QUICKCUT_STORE_PASSWORD \
    --out "dist/quickcut-$VERSION-migrazione.apk" app/build/outputs/apk/debug/app-debug.apk
"$APKSIGNER" verify "dist/quickcut-$VERSION.apk"
rm -f dist/*.idsig
echo "Done: dist/quickcut-$VERSION.apk"
