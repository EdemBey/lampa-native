# Setting up LampaX

## You need

- An Android TV device with Android 9 or later (Android 6 to 8: the `-legacy` APK) (a Fire TV on Fire OS 8, such as the 2023 Fire TV Stick 4K, a Chromecast with Google TV, …) and
  [adb](https://developer.android.com/tools/adb) on a computer, with ADB debugging on in the TV's developer options.
- [DDD Player Plus](https://github.com/EdemBey/dddplayer/releases) 1.11.0 or later on the TV: required, it plays
  everything. Torrents without a TorBox key stream in its built-in torrent engine.
- Optional: a [TorBox](https://torbox.app) account (paid) for cached torrents, and a [CUB](https://cub.red) account (Lampa's
  sync: history, My list, marks, grades shared with Lampa).

## Setup

1. **The app.** Download the APK from [Releases](https://github.com/EdemBey/lampa-native/releases) or build it ([CONTRIBUTING.md](../CONTRIBUTING.md)), then
   `adb connect <tv ip>:5555` and `adb -s <tv ip>:5555 install lampa-native-*.apk`.

2. **Optional:**
   - CUB: Settings → CUB account shows a code to confirm at cub.red.
   - TorBox: Settings → TorBox key; torrents then play straight from Torrentio and TorBox.

3. **Updating** to a newer release: with an APK from Releases (the first after v0.2.0 or later), Settings shows an
   **Update** row ("0.2.1 is out", with the notes) when there is a newer one: OK downloads it from GitHub, checks its
   size, checksum and signature, and Fire TV asks to install it. Your settings and history stay; the app closes, open
   it again. The first time, LampaX has to be allowed to install apps: Settings > My Fire TV > Developer options >
   Install unknown apps (some Fire OS 8 builds leave apps off that list: `adb shell appops set local.lampax
   REQUEST_INSTALL_PACKAGES allow`). Or `adb install -r` the new APK. An APK you built yourself has no Update row:
   build the new one and `tools/install.sh` it. The two are signed with different keys, so Android refuses one over
   the other. Switching between the two kinds needs `adb uninstall local.lampax` first.

   v1.0.0 and earlier were `local.lampanative`: the app id changed so it differs from the original project's. Android
   sees the new one as another app, so the old one's Update row can't install it ("That isn't LampaX"): install the
   new APK by hand, sign in to CUB and TorBox again (history and My list come back from CUB), then
   `adb uninstall local.lampanative`.

## DDD player

The app hands the film to DDD Player Plus (`io.github.edembey.dddplayer`, 1.12.1 and later) or DDD (`top.rootu.dddplayer`)
with the resume point and gets the position back when you leave the
player. A [fork](https://github.com/fedossayenko/dddplayer/tree/feat/audio-lang-extra) adds what the app sends
on top: the audio language and tracks you picked last time, skip intro/recap/credits, a next-episode card, the
position every 30 seconds (so a power cut loses nothing), Ask about this moment on the paused screen, and Kids mode's time left (`stop_after_ms`: it closes by itself
when that has played). Stock DDD ignores those and plays all the same: Kids mode then counts when the player closes (with
pauses, when it can't tell them apart), and the limit shows only there.
With other video players installed (Vimu, VLC…), Play asks which one plays (Choose player, with the apps' icons);
Set as default (the switch at its top) keeps the pick, and Settings → Player → Reset default player forgets it. Another player gets the
link alone (no resume, qualities, skips or position back); picking it says so and, when DDD Player Plus isn't installed,
offers to download its latest release from GitHub and install it.

## What the app talks to

The app asks TMDB directly with the TMDB key Lampa's own app carries, fetched at run time like the others (the last
good one stays if the fetch fails). Keys that the source plugins' own services need are fetched at run time and kept in
the app's preferences, and the Filmix token is kept there too. Besides, the app talks to TMDB (api and image servers)
and tmdb.cub.best, CUB (cub.red, cub.best: sign-in, sync, reactions), Torrentio and TorBox with your TorBox key,
Cloudflare's speed test server when you run Settings → Speed test, GitHub (api.github.com for an APK from Releases
only: the latest release, asked when Settings opens at most every four hours, and its APK when you press OK on
Update), and whatever app opens YouTube links for trailers. The source plugins add their own hosts: rezka.ag, filmix.gg and
filmixapp.cyou (Filmix's app API, plain http), kodik-api.com, obrut.show, Alloha and its CDN, plapi.cdnvideohub.com,
api.anilibria.app, api.yani.tv, shikimori.io, kinopoiskapiunofficial.tech and rating.kinopoisk.ru, nb557.github.io,
edembey.github.io, en.wikipedia.org, arm.haglund.dev and onomovie.ru.
