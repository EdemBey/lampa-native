# Setting up LampaX

## You need

- An Android TV device with Android 11 or later (a Fire TV on Fire OS 8, such as the 2023 Fire TV Stick 4K, a Chromecast with Google TV, …) and
  [adb](https://developer.android.com/tools/adb) on a computer, with ADB debugging on in the TV's developer options.
- [DDD player](https://github.com/usmanec/dddplayer/releases) on the TV.
- A [TorBox](https://torbox.app) account (paid) and a [TMDB API key](https://www.themoviedb.org/settings/api) (free).
- The address of a Torrentio-style [Stremio addon](https://github.com/Stremio/stremio-addon-sdk) (its stream titles
  carry 👤 seeders, 💾 size and language flags).
- A free [Cloudflare](https://dash.cloudflare.com/sign-up) account and Node.js 22+ for the worker.
- Optional: a [CUB](https://cub.red) account (Lampa's sync: history, My list, marks, grades shared with Lampa) and an
  [MDBList](https://mdblist.com) key (more scores).

## Setup

1. **The worker.** In `worker/`: `npx wrangler@4 login`, then `./setup.sh` (it makes the KV namespace, the D1
   database and its tables, and deploys; `NAME=<name>` to call it something else than `lampa-native`). Then its
   secrets, as setup.sh lists them (on a Mac the two key scripts read the clipboard, so copy the key first; elsewhere
   they ask):

   ```sh
   ./set-tmdb-key.sh                          # TMDB (checked before it's stored)
   ./set-torbox-key.sh                        # TorBox (checked before it's stored)
   npx wrangler@4 secret put STREAM_ADDON     # the streams addon's address, without /manifest.json and no key in it
   npx wrangler@4 secret put MDBLIST_API_KEY  # optional
   ```

2. **The app.** Download the APK from [Releases](https://github.com/EdemBey/lampa-native/releases) or build it ([CONTRIBUTING.md](../CONTRIBUTING.md)), then
   `adb connect <tv ip>:5555` and `adb -s <tv ip>:5555 install lampa-native-*.apk`.

3. **Connect the TV to the worker**, from the repository's root:

   ```sh
   WORKER=https://lampa-native.<account>.workers.dev STICK=<tv ip>:5555 tools/connect.sh
   ```

   This makes a play token (kept in `~/.config/lampa-native/play_token`), stores it in the worker, hands the
   worker's address and the token to the app over adb, and prints the app's answer: `setup: connected to …`. The app
   takes them together and only while it has neither, so another app can't point it elsewhere; if one did first,
   the answer says `setup: kept <its worker>`. To connect again: `adb shell pm clear local.lampanative` first.
   Every request the app makes to the worker carries the token. Playing, sources, resume points, voice and TorBox's
   account need it, and the film page (it spends the MDBList key); the TMDB screens (home, seasons, person,
   search, genres, discover, kids) also need the token (the worker answers 403 without it), and are cached at
   Cloudflare's edge.

4. **Optional:**
   - CUB: Settings → CUB account shows a code to confirm at cub.red. The worker serves only the CUB accounts you list:
     run `npx wrangler@4 tail` in `worker/`, open Home, and it logs `CUB account <id> isn't in CUB_ACCOUNTS`;
     then `npx wrangler@4 secret put CUB_ACCOUNTS` with that id (comma-separated for several).
   - Voice search: `adb shell pm grant local.lampanative android.permission.RECORD_AUDIO`. Fire OS takes it back
     at every boot and at its daily config sync (it revokes the microphone from apps outside Amazon's allowlist); on a
     rooted stick `tools/stick/grant-mic.sh` (a Magisk `service.d` script, 755) watches for that and grants it again
     within seconds, logging to `/data/adb/grant-mic.log`.
   - Extensions: another worker of yours, bound as `EXT_<NAME>` in `wrangler.toml` (`[[services]]`, see
     `wrangler.example.toml`), is reached at `/ext/<name>/…` for the TV only, so the TV holds no token for it. With
     `EXT_LEARN` the film page shows the extension's estimate of how comfortably you'd watch the film, on a line of its own
     (`estimate: {band, to_next}` in `/learn/status`: Hard, Weak, Good or Comfortable and the words to the next band; the
     page asks for one with `POST /learn/estimate`, which answers like the status), and `/mine` carries `learned` from its
     `/learn/progress`. Its Learn button (`/learn/status`, `/learn/queue`) is hidden for now: `LEARN_BUTTON` in
     `FilmPage.java`. No extension, no line.
   - Skip times: `worker/set-theintrodb-key.sh` (TheIntroDB, more requests a day).
   - A home server: `worker/home-server/` has Claude Code for voice search, Story so far (`voice-claude.py`), a film's notes
     (`film_notes.py`, beside it) and Ask about this moment (`ask.py`; needs `ffmpeg` for the frame and
     `~/.lampa-intros/worker`; an OpenSubtitles API key in `~/.lampa-intros/opensubtitles_key`, optional, for files without
     text subtitles to read), an intro finder by sound (`intro-detect.py`) and the weekly episode ratings
     (`imdb-ratings.py`), for a Mac at home; the plists say where the files go (the play
     token in `~/.lampa-intros/play_token`, the worker's address in `~/.lampa-intros/worker`). Voice search there
     runs Claude Code under your own sign-in, so check your plan allows it. Build the app with
     `HOME_SERVER=<ip>:8790` (in `app/local.env`): it then talks plain http to that address, besides the local-network and Filmix hosts listed in `app/res/xml/net.xml`, signing each request
     (time and body) with a key made from the play token, so a copy sniffed on the network can't be sent again. The
     server listens on the Mac's home-network address only (with a VPN owning the Mac's default route, set
     `LAMPA_BIND` to the `HOME_SERVER` address in `voice-claude.plist`).

5. **Updating** to a newer release: `git pull`, run `./setup.sh` again in `worker/` (it adds new bindings, tables
   and columns, then deploys; a plain `wrangler deploy` doesn't), then update the app. With an APK from Releases
   (the first after v0.2.0 or later), Settings shows an **Update** row ("0.2.1 is out", with the notes, and whether the
   worker needs `./setup.sh` first) when there is a newer one: OK downloads it from GitHub, checks its size, checksum
   and signature, and Fire TV asks to install it. Your settings and history stay; the app closes, open it again. The
   first time, LampaX has to be allowed to install apps: Settings > My Fire TV > Developer options > Install
   unknown apps (some Fire OS 8 builds leave apps off that list: `adb shell appops set local.lampanative
   REQUEST_INSTALL_PACKAGES allow`). Or `adb install -r` the new APK. An APK you built yourself has no Update row:
   build the new one and `tools/install.sh` it. The two are signed with different keys, so Android refuses one over
   the other. Switching between the two kinds needs `adb uninstall local.lampanative` first, and then step 3 again.

The app shows the worker it uses and TMDB's notice under Settings → Worker and About. If you also use the
[Lampa TorBox plugin](https://github.com/fedossayenko/lampa-torbox-en), the worker can be its CORS proxy too:
`PASS_THROUGH = "1"` under `[vars]` in `worker/wrangler.toml` (off by default: `?url=` and `/mdblist` are open to
anyone and spend your MDBList key).

## DDD player

The app hands the film to `top.rootu.dddplayer` with the resume point and gets the position back when you leave the
player. A [fork](https://github.com/fedossayenko/dddplayer/tree/feat/audio-lang-extra) adds what the app sends
on top: the audio language and tracks you picked last time, skip intro/recap/credits, a next-episode card, the
position every 30 seconds (so a power cut loses nothing), Ask about this moment on the paused screen, and Kids mode's time left (`stop_after_ms`: it closes by itself
when that has played). Stock DDD ignores those and plays all the same: Kids mode then counts when the player closes (with
pauses, when it can't tell them apart), and the limit shows only there.

## What the app talks to

The worker merges each screen into one small JSON answer and holds the API keys (TMDB, TorBox, MDBList) for the screens
that use it. Without a worker the app asks TMDB directly (Workerless) with the
TMDB key Lampa's own app carries, fetched at run time like the others (the last good one stays if the fetch fails). Keys that the source plugins' own services
need are fetched at run time and kept in the app's preferences, and the Filmix token is kept there too. Everything
is yours: you deploy the worker to your own Cloudflare account. Besides it, the app talks to TMDB (api and image
servers) and tmdb.cub.best, CUB (cub.red, cub.best: sign-in, sync, reactions), the streams addon directly when the
addon refuses the worker (so its address must carry no key), the home server if your build has one, Cloudflare's
speed test server when you run Settings → Speed test, GitHub (api.github.com for an APK from Releases only: the latest
release, asked when Settings opens at most every four hours, and its APK when you press OK on Update), and whatever
app opens YouTube links for trailers. The source plugins add their own hosts: rezka.ag, filmix.gg and
filmixapp.cyou (Filmix's app API, plain http), kodik-api.com, obrut.show, Alloha and its CDN, plapi.cdnvideohub.com,
api.anilibria.app, api.yani.tv, shikimori.io, kinopoiskapiunofficial.tech and rating.kinopoisk.ru, nb557.github.io,
edembey.github.io, en.wikipedia.org, arm.haglund.dev and onomovie.ru.
