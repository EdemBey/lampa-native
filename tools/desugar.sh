#!/bin/bash
# desugar_jdk_libs (nio) 2.1.5 for the "legacy" APK (Android 6 to 8, app/build.sh LEGACY=1): Java's streams, java.time,
# java.nio.file and the Map/Collection defaults the app uses arrive only in Android 7 and 8, and d8 rewrites them onto
# this library (L8 shrinks it to what the app calls). Google's Maven, pinned by checksum, into tools/lib/desugar
# (git-ignored): the two jars and the configuration's desugar.json. The owner's call (2026-12-07): the plain and cronet
# APKs never carry it. Called by app/build.sh; does nothing when they are already there. nio: Files and Path are used.
set -euo pipefail
cd "$(dirname "$0")/.."
V=2.1.5
OUT=tools/lib/desugar
[ -f "$OUT/$V" ] && exit 0
rm -rf "$OUT" && mkdir -p "$OUT"
for a in desugar_jdk_libs_nio:d8044befae095781b9a80bf1faa92edc30382d75d437476784c1bf991598a976 \
         desugar_jdk_libs_configuration_nio:7db51661cd07d1fd5cf12769a75ba201910624bb3801c09363dd3cb28e31c51b; do
    IFS=: read -r name sha <<<"$a"
    curl -sSfL --retry 3 -o "$OUT/$name.jar" "https://dl.google.com/android/maven2/com/android/tools/$name/$V/$name-$V.jar"
    echo "$sha  $OUT/$name.jar" | shasum -a 256 -c --quiet
done
unzip -qjo "$OUT/desugar_jdk_libs_configuration_nio.jar" META-INF/desugar/d8/desugar.json -d "$OUT"
touch "$OUT/$V"
