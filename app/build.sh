#!/bin/bash
# Builds build/lampa-native.apk with plain SDK tools (no Gradle).
# Optional, in the environment or app/local.env (not in git):
#   UPDATE_REPO=owner/name  whose GitHub releases Settings → Update offers: only for a build signed with those releases'
#                           key (release.yml sets it; a rebuild to compare with a release needs the same). Without it the
#                           app never asks GitHub and has no Update row.
#   KEYSTORE, KS_PASS, KEY_ALIAS   release signing; else the local debug key (made when missing).
#   GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET   the app's Google client ("TVs and Limited Input devices") for the sync
#                           through the user's Google Drive (Drive); without them the app has no Drive row.
# CRONET=1: the APK for Android 9 to 13, with Cronet inside (tools/cronet.sh), since kinobox and Alloha's CDN cut off
#           any handshake but Chromium's and those Androids have none of their own; written to
#           build/lampa-native-cronet.apk. Android 14 has Cronet in the platform and takes the plain APK.
# LEGACY=1: the cronet APK for Android 6 to 8 (minSdk 23): d8 rewrites the Java library calls those lack onto
#           desugar_jdk_libs (tools/desugar.sh), added as classes2.dex; written to build/lampa-native-legacy.apk.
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
MIN=28
DESUGAR=()
if [ "${LEGACY:-}" = 1 ]; then
    CRONET=1 # Android 6 to 8 have no Cronet of their own either
    MIN=23
    ../tools/desugar.sh
    DESUGAR=(--desugared-lib ../tools/lib/desugar/desugar.json)
fi
if [ "${CRONET:-}" = 1 ]; then
    ../tools/cronet.sh
    for j in ../tools/lib/cronet/jars/*.jar; do LIBS_CP="$LIBS_CP:$j"; D8_LIBS+=("$j"); done
    SRC+=(cronet/local/lampanative/*.java cronet/androidx/core/os/*.java)
    OUT=lampa-native-cronet
fi
if [ "${LEGACY:-}" = 1 ]; then OUT=lampa-native-legacy; fi
UPDATE_REPO=${UPDATE_REPO:-}
if [ -n "$UPDATE_REPO" ] && [[ ! $UPDATE_REPO =~ ^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$ ]]; then
    echo "UPDATE_REPO must be owner/name" >&2
    exit 1
fi

rm -rf build && mkdir -p build/classes build/gen
cp -R res build/gen/res
sed -e "s|android:name=\"update_repo\" android:value=\"\"|android:name=\"update_repo\" android:value=\"$UPDATE_REPO\"|" \
    -e "s|android:name=\"google_client_id\" android:value=\"\"|android:name=\"google_client_id\" android:value=\"${GOOGLE_CLIENT_ID:-}\"|" \
    -e "s|android:name=\"google_client_secret\" android:value=\"\"|android:name=\"google_client_secret\" android:value=\"${GOOGLE_CLIENT_SECRET:-}\"|" \
    -e "s|android:minSdkVersion=\"28\"|android:minSdkVersion=\"$MIN\"|" AndroidManifest.xml > build/gen/AndroidManifest.xml
# Version: minutes since 2020 at the commit (its committer time: a commit dated before the last release's would
# not update it), and its tag or hash.
DEBUG=()
if [ "${DEBUGGABLE:-}" = 1 ]; then DEBUG=(--debug-mode); fi
at=$(git log -1 --format=%ct 2>/dev/null || date +%s)
"$BT/aapt2" compile --dir build/gen/res -o build/res.zip
"$BT/aapt2" link -o build/unsigned.apk -I "$JAR" --manifest build/gen/AndroidManifest.xml -R build/res.zip -A assets \
    --target-sdk-version 30 --replace-version --version-code $(((at - 1577836800) / 60)) \
    --version-name "$(git describe --tags --always 2>/dev/null || echo dev)" ${DEBUG[@]+"${DEBUG[@]}"}
javac -encoding UTF-8 --release 21 -classpath "$LIBS_CP" -d build/classes "${SRC[@]}"
DEX=(build/classes/local/lampanative/*.class)
if [ "${CRONET:-}" = 1 ]; then DEX+=(build/classes/androidx/core/os/*.class); fi
"$BT/d8" --release --min-api "$MIN" --lib "$JAR" ${DESUGAR[@]+"${DESUGAR[@]}" --desugared-lib-pg-conf-output build/l8.pro} \
    --output build "${D8_LIBS[@]}" "${DEX[@]}"
DEXES=(classes.dex)
if [ "${LEGACY:-}" = 1 ]; then # the library, shrunk by L8 to what d8 says the app calls
    [ ! -f build/classes2.dex ] || { echo "d8 wrote classes2.dex: the library would need classes3.dex" >&2; exit 1; }
    mkdir -p build/l8
    java -cp "$BT/lib/d8.jar" com.android.tools.r8.L8 --release --min-api "$MIN" "${DESUGAR[@]}" --lib "$JAR" \
        --pg-conf build/l8.pro --output build/l8 ../tools/lib/desugar/desugar_jdk_libs_nio.jar \
        ../tools/lib/desugar/desugar_jdk_libs_configuration_nio.jar
    mv build/l8/classes.dex build/classes2.dex
    DEXES+=(classes2.dex)
    python3 -I ../tools/legacy-api.py "$BT/dexdump" "$SDK/platforms/android-36/data/api-versions.xml" build/classes.dex build/classes2.dex
fi
# The same commit gives the same APK: classes.dex dated at the commit, no extra file attributes, no v1 signature
# (its entries carry the signing time). TZ: zip stores local time.
stamp=$(date -u -r "$at" +%Y%m%d%H%M.%S 2>/dev/null || date -u -d "@$at" +%Y%m%d%H%M.%S)
(cd build && TZ=UTC touch -t "$stamp" "${DEXES[@]}" && TZ=UTC zip -qX unsigned.apk "${DEXES[@]}")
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
V1=false
if [ "${LEGACY:-}" = 1 ]; then V1=true; fi # Android 6 reads only v1 (v2 came with 7): that APK is not byte-identical per commit
"$BT/apksigner" sign "${sign[@]}" --v1-signing-enabled "$V1" --v4-signing-enabled false \
    --out "build/$OUT.apk" build/aligned.apk
echo "Built build/$OUT.apk"
