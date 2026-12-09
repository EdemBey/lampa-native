#!/bin/bash
# Writes the keys in app/keys.env (git-ignored) into LampaX on an emulator: its "settings" and "turbo" preferences,
# as Settings would. Emulators only (ANDROID_SERIAL or the first emulator-*): never a TV. Needs root (google_apis
# images: adb root) or a DEBUGGABLE=1 build (run-as). The app is stopped first and picks them up when it starts.
set -euo pipefail
cd "$(dirname "$0")/.."
[ -f app/keys.env ] || { echo "app/keys.env is missing" >&2; exit 1; }
# shellcheck source=/dev/null
. app/keys.env
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
adb() { "$SDK/platform-tools/adb" "$@"; }
E=${ANDROID_SERIAL:-$(adb devices | grep -o '^emulator-[0-9]*' | head -1 || true)}
[[ $E == emulator-* ]] || { echo "no emulator (only emulators: a TV is never written to)" >&2; exit 1; }
export ANDROID_SERIAL=$E
P=${PACKAGE:-local.lampax} # PACKAGE=local.lampax.mobile: LampaX Mobile
DIR=/data/data/$P/shared_prefs
if grep -qE 'restarting|already running as root' < <(adb root 2>/dev/null); then
    adb wait-for-device
    sh() { adb shell "$1"; }
else
    sh() { adb shell "run-as $P sh -c '$1'"; } # a DEBUGGABLE=1 build
fi
adb shell am force-stop "$P"
tmp=$(mktemp -d)
for f in settings turbo; do sh "cat $DIR/$f.xml 2>/dev/null" > "$tmp/$f.xml" || true; done
ALLOHA_TOKEN=$ALLOHA_TOKEN TORBOX_KEY=$TORBOX_KEY FILMIX_TOKEN=$FILMIX_TOKEN FANSERIALS_COOKIE=$FANSERIALS_COOKIE \
TURBO_DOMAIN=$TURBO_DOMAIN TURBO_ID=$TURBO_ID KP_KEY=$KP_KEY REZKA_COOKIES=$REZKA_COOKIES \
python3 -I - "$tmp" <<'EOF'
import os, sys, xml.etree.ElementTree as ET
d = sys.argv[1]
# preference file, its key, the variable in keys.env
keys = [("settings", "alloha_token", "ALLOHA_TOKEN"), ("settings", "torbox_key", "TORBOX_KEY"),
        ("settings", "filmix_token", "FILMIX_TOKEN"), ("settings", "fancdn_cookie", "FANSERIALS_COOKIE"),
        ("settings", "kp_key", "KP_KEY"), ("settings", "rezka_cookies", "REZKA_COOKIES"),
        ("turbo", "own_domain", "TURBO_DOMAIN"), ("turbo", "own_id", "TURBO_ID")]
for f in ("settings", "turbo"):
    path = f"{d}/{f}.xml"
    raw = open(path, encoding="utf-8").read().strip()
    root = ET.fromstring(raw) if raw.startswith("<?xml") or raw.startswith("<map") else ET.Element("map")
    changed = []
    for file, key, var in keys:
        v = os.environ.get(var, "").strip()
        if file != f or not v:
            continue
        for e in root.findall(f"string[@name='{key}']"):
            root.remove(e)
        ET.SubElement(root, "string", name=key).text = v
        changed.append(key)
    ET.ElementTree(root).write(path, encoding="utf-8", xml_declaration=True)
    print(f"{f}: {', '.join(changed) or 'nothing set'}")  # names only, never the values
EOF
for f in settings turbo; do
    adb push "$tmp/$f.xml" "/data/local/tmp/$f.xml" > /dev/null
    sh "cat /data/local/tmp/$f.xml > $DIR/$f.xml"
    adb shell rm "/data/local/tmp/$f.xml"
done
uid=$(adb shell "stat -c %u /data/data/$P" 2>/dev/null | tr -d '\r' || true)
# A file root made carries root's SELinux label: the app may not open it until restorecon
if [ -n "$uid" ]; then
    sh "chown $uid:$uid $DIR/settings.xml $DIR/turbo.xml; chmod 660 $DIR/settings.xml $DIR/turbo.xml; restorecon $DIR/settings.xml $DIR/turbo.xml" 2>/dev/null || true
fi
rm -rf "$tmp"
echo "Keys written on $E; start LampaX."
