#!/bin/bash
# Builds build/lampa-native.apk with plain SDK tools (no Gradle).
# Optional, in the environment or app/local.env (not in git):
#   UPDATE_REPO=owner/name  whose GitHub releases Settings → Update offers: only for a build signed with those releases'
#                           key (release.yml sets it; a rebuild to compare with a release needs the same). Without it the
#                           app never asks GitHub and has no Update row.
#   KEYSTORE, KS_PASS, KEY_ALIAS   release signing; else the local debug key (made when missing).
# CRONET=1: the APK for Android 9 to 13, with Cronet inside (tools/cronet.sh), since kinobox and Alloha's CDN cut off
#           any handshake but Chromium's and those Androids have none of their own; written to
#           build/lampa-native-cronet.apk. Android 14 has Cronet in the platform and takes the plain APK.
# DEBUGGABLE=1: for the emulator (tools/emulator.sh), whose user build has no root: run-as copies the sign-in in.
set -euo pipefail
cd "$(dirname "$0")"
# shellcheck source=/dev/null
[ -f local.env ] && . ./local.env
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BT="$SDK/build-tools/36.1.0"
JAR="$SDK/platforms/android-36/android.jar"
# The jars our own code needs on top of the platform's: okhttp for the player's edge socket, and its okio.
for j in okhttp-3.12.13 okio-1.17.5; do
    [ -f "../tools/lib/$j.jar" ] || { echo "tools/lib/$j.jar is missing: run tools/check.sh, it downloads and checks it" >&2; exit 1; }
done
LIBS=(../tools/lib/*.jar)
LIBS_CP="$JAR"
for l in "${LIBS[@]}"; do LIBS_CP="$LIBS_CP:$l"; done
# d8 gets only okhttp and okio: org.json is already in android.jar, a second copy would clash with it.
D8_LIBS=(../tools/lib/okhttp-3.12.13.jar ../tools/lib/okio-1.17.5.jar)
SRC=(src/local/lampanative/*.java)
OUT=lampa-native
if [ "${CRONET:-}" = 1 ]; then
    ../tools/cronet.sh
    for j in ../tools/lib/cronet/jars/*.jar; do LIBS_CP="$LIBS_CP:$j"; D8_LIBS+=("$j"); done
    SRC+=(cronet/local/lampanative/*.java cronet/androidx/core/os/*.java)
    OUT=lampa-native-cronet
fi
UPDATE_REPO=${UPDATE_REPO:-}
if [ -n "$UPDATE_REPO" ] && [[ ! $UPDATE_REPO =~ ^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$ ]]; then
    echo "UPDATE_REPO must be owner/name" >&2
    exit 1
fi

rm -rf build && mkdir -p build/classes build/gen
cp -R res build/gen/res
sed "s|android:name=\"update_repo\" android:value=\"\"|android:name=\"update_repo\" android:value=\"$UPDATE_REPO\"|" \
    AndroidManifest.xml > build/gen/AndroidManifest.xml
# Version: minutes since 2020 at the commit (its committer time: a commit dated before the last release's would
# not update it), and its tag or hash.
DEBUG=()
if [ "${DEBUGGABLE:-}" = 1 ]; then DEBUG=(--debug-mode); fi
at=$(git log -1 --format=%ct 2>/dev/null || date +%s)
"$BT/aapt2" compile --dir build/gen/res -o build/res.zip
"$BT/aapt2" link -o build/unsigned.apk -I "$JAR" --manifest build/gen/AndroidManifest.xml -R build/res.zip \
    --target-sdk-version 30 --replace-version --version-code $(((at - 1577836800) / 60)) \
    --version-name "$(git describe --tags --always 2>/dev/null || echo dev)" ${DEBUG[@]+"${DEBUG[@]}"}
javac -encoding UTF-8 --release 21 -classpath "$LIBS_CP" -d build/classes "${SRC[@]}"
DEX=(build/classes/local/lampanative/*.class)
if [ "${CRONET:-}" = 1 ]; then DEX+=(build/classes/androidx/core/os/*.class); fi
"$BT/d8" --release --min-api 28 --lib "$JAR" --output build "${D8_LIBS[@]}" "${DEX[@]}"
# The same commit gives the same APK: classes.dex dated at the commit, no extra file attributes, no v1 signature
# (its entries carry the signing time). TZ: zip stores local time.
stamp=$(date -u -r "$at" +%Y%m%d%H%M.%S 2>/dev/null || date -u -d "@$at" +%Y%m%d%H%M.%S)
(cd build && TZ=UTC touch -t "$stamp" classes.dex && TZ=UTC zip -qX unsigned.apk classes.dex)
if [ "${CRONET:-}" = 1 ]; then # libcronet as lib/<abi>/, dated at the commit like classes.dex
    rm -rf build/lib && cp -R ../tools/lib/cronet/jni build/lib
    find build/lib -type f -exec env TZ=UTC touch -t "$stamp" {} +
    (cd build && TZ=UTC zip -qXr unsigned.apk lib)
fi
"$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk
if [ -n "${KEYSTORE:-}" ]; then
    sign=(--ks "$KEYSTORE" --ks-pass env:KS_PASS ${KEY_ALIAS:+--ks-key-alias "$KEY_ALIAS"})
else
    debug="$HOME/.android/debug.keystore"
    if [ ! -f "$debug" ]; then # as Android Studio makes it
        mkdir -p "$(dirname "$debug")"
        keytool -genkeypair -keystore "$debug" -storepass android -keypass android -alias androiddebugkey \
            -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US" > /dev/null
    fi
    sign=(--ks "$debug" --ks-pass pass:android)
fi
"$BT/apksigner" sign "${sign[@]}" --v1-signing-enabled false --v4-signing-enabled false \
    --out "build/$OUT.apk" build/aligned.apk
echo "Built build/$OUT.apk"
