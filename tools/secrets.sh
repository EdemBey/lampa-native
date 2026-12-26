#!/bin/bash
# No value of app/keys.env or app/local.env may stand in a tracked file (a real Alloha token stood in a test as its sample, 2026-12-04).
# Says the key's name and the file, never the value. Those files are git-ignored, so on CI there is nothing to look for.
set -euo pipefail
cd "$(dirname "$0")/.."
main=$(dirname "$(git rev-parse --path-format=absolute --git-common-dir 2>/dev/null)") || exit 0 # a worktree has no keys of its own
[ -d "$main/app" ] || exit 0
bad=0
for env in "$main/app/keys.env" "$main/app/local.env"; do
    [ -f "$env" ] || continue
    from=${env##*/}
    while IFS='=' read -r name value; do
        name=${name#export }
        value=${value%\"} && value=${value#\"} && value=${value%\'} && value=${value#\'}
        if [[ ! $name =~ ^[A-Z_]+$ ]] || [ ${#value} -lt 6 ]; then continue; fi
        if files=$(git grep -lF -e "$value" -- .); then
            echo "$name of $from stands in: $files" >&2
            bad=1
        fi
    done < "$env"
done
exit $bad
