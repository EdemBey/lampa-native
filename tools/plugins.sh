#!/bin/bash
# Copies the app's own plugins into app/assets/plugins, for the APK: the signed plugins.json and the newest jar of each plugin
# whose src/<id>/plugin.json says "bundled". PLUGINS: the lampax-plugins checkout, built (default beside this one).
set -euo pipefail
cd "$(dirname "$0")/.."
PLUGINS="${PLUGINS:-../lampax-plugins}"
to=app/assets/plugins
[ -f "$PLUGINS/plugins.json" ] || { echo "no plugins.json in $PLUGINS: set PLUGINS" >&2; exit 1; }
rm -rf "$to" && mkdir -p "$to"
cp "$PLUGINS/plugins.json" "$to/"
python3 -I - "$PLUGINS" <<'PY' | while IFS= read -r jar; do cp "$PLUGINS/plugins/$jar" "$to/"; done
import glob, json, os, sys
for f in sorted(glob.glob(os.path.join(sys.argv[1], "src", "*", "plugin.json"))):
    m = json.load(open(f, encoding="utf-8"))
    if m.get("bundled"):
        print("{}-{}.jar".format(m["id"], m["version"]))
PY
ls "$to"
