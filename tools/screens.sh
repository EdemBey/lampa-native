#!/bin/bash
# Installs one APK on one emulator, switches it to Russian and walks the main screens. Every step waits for the
# Russian text that screen must show, saves a screenshot and the UI dump, and says PASS or FAIL; English words left
# on a screen are listed as warnings. Emulators only: it takes over the screen it drives.
# usage: tools/screens.sh <emulator-serial> <apk> <out-dir>
# e.g.   tools/screens.sh emulator-5556 app/build/lampa-native.apk screens-test/a09-plain
set -u
export ANDROID_SERIAL="$1"
APK="$2"
OUT="$3"
case "$ANDROID_SERIAL" in emulator-*) ;; *) echo "refusing $ANDROID_SERIAL: emulators only"; exit 1 ;; esac
mkdir -p "$OUT"
PKG=local.lampax
FAILS=0
RESTARTS=0

k() { for c in "$@"; do adb shell input keyevent "$c"; sleep 0.4; done; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
front() { adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp" | grep -q "$PKG"; }

# waits up to $2 seconds for text $1 on screen; an ANR or crash dialog ends the wait at once
wait_text() {
  local i
  for ((i = 0; i < $2; i += 2)); do
    UI=$(dump)
    case "$UI" in *"isn't responding"*|*"has stopped"*|*"keeps stopping"*) return 1 ;; esac
    case "$UI" in *"$1"*) return 0 ;; esac
    sleep 2
  done
  return 1
}

# step <name> <text it must show> <seconds> [text it must not show]
step() {
  local ok=1
  wait_text "$2" "$3" || ok=0
  [ -n "${4:-}" ] && case "$UI" in *"$4"*) ok=0 ;; esac
  front || ok=0
  adb exec-out screencap -p > "$OUT/$1.png"
  printf '%s\n' "$UI" > "$OUT/$1.xml"
  local en
  en=$(printf '%s' "$UI" | grep -oE 'text="[^"]*"' | grep -E '"[^"а-яА-ЯёЁ]*[A-Za-z]{3,}[^"а-яА-ЯёЁ]*"' \
    | grep -vE 'TMDB|CUB|HDrezka|Filmix|Kodik|Collaps|Alloha|Turbo|TorBox|FanCDN|FanSerials|CDNVideoHub|AniLibria|Naruto|IMDb|KinoPoisk|Kinopoisk|DDD|LampaX|Lampa|START|Start|Premier|YummyAnime|GPU|KION|Okko|Wink|IVI|DASH|HDR|AVC|HEVC|AV1|FHD|UHD|[0-9]{3,4}p' \
    | grep -vE 'text="[0-9]{1,2}:[0-9]{2} ' | sort -u | head -8 | tr '\n' ' ')
  if [ $ok = 1 ]; then echo "PASS $1${en:+   (English? $en)}"; else echo "FAIL $1: no «$2»${4:+ or «$4» shown}${en:+   (English? $en)}"; FAILS=$((FAILS + 1)); fi
}

launch() { adb shell am force-stop $PKG; adb shell am start -n $PKG/local.lampanative.Main >/dev/null; }
# starts the app and waits for home ($1: its title); if the app died on the way, says so and starts it once more
start() {
  launch
  wait_text "${1:-Главная}" 60 && return 0
  echo "WARN app gone at start: $(adb logcat -d | grep -E "Fatal signal.*$PKG|Process: $PKG|ANR in $PKG" | tail -1 | cut -c33-)"
  RESTARTS=$((RESTARTS + 1)); launch; wait_text "${1:-Главная}" 60
}
head_bar() { k 19 19 19; }
# the texts inside the focused view
focused() {
  dump | python3 -c '
import sys, xml.etree.ElementTree as E
try: r = E.fromstring(sys.stdin.read())
except Exception: sys.exit()
for n in r.iter("node"):
    if n.get("focused") == "true": print("|".join(c.get("text") for c in n.iter("node") if c.get("text")))'
}
# moves the focus up, then down, until the focused item holds text $1, then OK; a direction ends where the focus
# stops moving or leaves the list
down_to() {
  local i key f last
  for key in 19 20; do
    last=""
    for ((i = 0; i < 30; i++)); do
      f=$(focused)
      case "|$f|" in *"|$1|"*) k 23; return 0 ;; esac
      [ -n "$last" ] && [ "$f" = "$last" ] && break
      last=$f
      k $key
    done
  done
  return 1
}
# Light (the default on Android 6 to 8) has tabs instead of the billboard: Settings is a tab, the side menu opens
# with Left at a row's first card
light() { case "$(dump)" in *'text="Settings"'*|*'text="Настройки"'*) return 0 ;; *) return 1 ;; esac; }
settings_tab() { if [ $LIGHT = 1 ]; then k 19 19 19 22 22 23; else head_bar; k 22 22 22 22 23; fi; }
search_tab() { if [ $LIGHT = 1 ]; then k 19 19 19 22 23; else head_bar; k 23; fi; }
side_menu() { if [ $LIGHT = 1 ]; then k 20 21; else head_bar; k 21 21 21 21 21 21; fi; }

adb uninstall $PKG >/dev/null 2>&1
adb install -r "$APK" > "$OUT/install.txt" 2>&1 || { echo "FAIL install: $(tail -1 "$OUT/install.txt")"; exit 1; }
adb logcat -c

start Home || { echo "FAIL first start: no home screen"; adb exec-out screencap -p > "$OUT/00-start.png"; exit 1; }
LIGHT=0; light && LIGHT=1 && echo "note: Light preset (tabs, no billboard)"
# Settings → (Interface →) Interface language → Русский; the app starts again in it
settings_tab
if [ $LIGHT = 1 ]; then wait_text "Interface language" 15 && down_to "Interface language"
else wait_text "Interface" 15 && k 23; wait_text "Interface language" 15 && k 23; fi
wait_text "Choose your language" 15 && k 19 23
step 01-home "Главная" 60

side_menu
step 02-menu "Релизы" 10
down_to "Подборки"
step 03-collections "Подборки" 30 "не ответил"

start; side_menu; wait_text "Релизы" 10
down_to "Русское"
step 04-rus "Русские фильмы" 15
k 23
# Light shows no title over a section: its grid has the tabs and not the list it was opened from
if [ $LIGHT = 1 ]; then step 05-rus-grid "Поиск" 30 "Русские сериалы"; else step 05-rus-grid "Русские фильмы" 30 "не ответил"; fi

start; k 23
step 06-film "Играть" 30
k 23
step 07-watch "Где смотреть" 40

start; search_tab
step 08-search "Жанры" 15

start; settings_tab
if [ $LIGHT = 1 ]; then # one flat list: the language, the look, then the sources' rows
  step 09-settings "Язык интерфейса" 15
  step 11-sources "HDrezka" 5 # a source's link; its settings are on its own page
else
  step 09-settings "Настройки" 15
  k 23
  step 10-interface "Язык интерфейса" 15
  k 4 20 20 23
  step 11-sources "Источники" 15
fi

adb logcat -d | grep -E "AndroidRuntime|Fatal signal|ANR in|LampaNative|DEBUG.*lampanative" | grep -v "^\s*at " > "$OUT/log.txt"
grep -q "Process: $PKG" "$OUT/log.txt" && { echo "FAIL Java crash: see $OUT/log.txt"; FAILS=$((FAILS + 1)); }
grep -q "ANR in $PKG" "$OUT/log.txt" && { echo "FAIL not responding: see $OUT/log.txt"; FAILS=$((FAILS + 1)); }
grep -q "Fatal signal" "$OUT/log.txt" && echo "WARN native crash ($RESTARTS restarts): see $OUT/log.txt"
echo "$FAILS failed"
[ $FAILS = 0 ]
