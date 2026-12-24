#!/bin/bash
# Android Lint: API-level checks against the stick's Android 11, TV manifest rules, Android correctness;
# warnings count as errors. Needs the classes from app/build.sh. About 3 s; runs before pushes.
set -euo pipefail
cd "$(dirname "$0")/../app"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
# stderr only carries JVM warnings from lint's bundled IntelliJ core, so it goes to a file
if ! ANDROID_HOME="$SDK" lint --sdk-home "$SDK" --compile-sdk-version 36 --sources src --classpath build/classes --libraries "$SDK/platforms/android-36/android.jar" \
    --config lint.xml -Werror --exitcode --quiet --text stdout . 2> build/lint.log; then
    echo "Android Lint failed (JVM output: app/build/lint.log)"
    exit 1
fi
# Again as the legacy APK (minSdk 23, app/build.sh LEGACY=1): Android's own APIs newer than Android 6 need a version
# check. Its java.* hits are dropped: d8 rewrites those onto desugar_jdk_libs, and tools/legacy-api.py checks the dex
# for what it leaves out.
l=build/lint-legacy
rm -rf "$l" && mkdir -p "$l"
ln -s ../../src ../../res ../../lint.xml ../classes "$l/"
sed 's/android:minSdkVersion="28"/android:minSdkVersion="23"/' AndroidManifest.xml > "$l/AndroidManifest.xml"
(cd "$l" && ANDROID_HOME="$SDK" lint --sdk-home "$SDK" --compile-sdk-version 36 --sources src --classpath classes \
    --libraries "$SDK/platforms/android-36/android.jar" --config lint.xml --check NewApi,InlinedApi --quiet --text stdout . \
    2> lint.log) > "$l/out.txt" || true
if grep -E 'Error: .*\[(NewApi|InlinedApi)\]' "$l/out.txt" | grep -vE '`?java\.|Cast from (LocalDate|ZoneOffset)|(Integer::sum|Boolean::logicalOr|::accept) \[' ; then
    echo "Android Lint (minSdk 23, the legacy APK): the calls above need a Build.VERSION check"
    exit 1
fi
