# LampaX: guide for contributors and coding agents

Read this before changing anything. It is the short version of what the code, [docs/design.md](docs/design.md) and
[CONTRIBUTING.md](CONTRIBUTING.md) say at length.

## What the app is

A native Android TV app (Java, platform Views) that does what the owner's **Lampa web app with his plugins** does,
without the web engine: Lampa costs ~400 MB on a Fire TV Stick 4K, this app ≤ 80 MB. Package `local.lampax` (the Java package stays `local.lampanative`),
shown as **LampaX**.

**The reference is the owner's Lampa, not an idea of a better one.** The UI, the texts, the numbers, the requests and
the order of steps come from the reference sources, ported line by line into Java:

- [EdemBey/lampa-torbox](https://github.com/EdemBey/lampa-torbox): Lampa plus the plugins in `plugin/`:
  `online_mod.js` (the balancers, "Where to watch", the hand-over to the player), `torbox-lampa-plugin.js` (TorBox
  sources, filter and sort), `theme.js` (the look: billboard, cards, buttons), `seasons.js`, `shikimori.js`,
  `yummyani.js`, `snow.js`, `garland.js`, `buttons_fix.js`, `lang_menu.js`; the helper server in `server/`
  (`alloha.mjs`, `alloha-sign.mjs`, `turbo.mjs`).
- Lampa's own core (`app.min.js`, `interaction/…`) for everything the plugins leave to it (menus, Reactions, the menu
  editor, CUB's device sign-in).

Rules that follow from it:

1. Port what the reference shows and does. Add nothing it doesn't have: no menu items, pauses, caches, messages or
   "improvements" of your own. The exception is a feature the owner asks for himself (the owner's call, 2026-12-16):
   build it even if the reference doesn't have it.
2. Where the app's logic differs from the plugin (search, title match, episode mapping, what goes to the player), the
   app is wrong. Fix it the plugin's way; don't list it as an option.
3. If something can't be ported one to one, stop and say what is missing. Don't invent a substitute.
4. Cite the source in a comment where you port it: `online_mod.js kodik(), lines 15076-16077`, `theme.js
   .full-start-new`. Plugin line numbers drift: find the function by name first.
5. Texts come from the plugin's strings or Lampa's sources, never written fresh.
6. No WebView and no JavaScript runtime in the product. A plugin's JavaScript is read and rewritten in Java.

## Hard limits (each one measured; numbers in docs/design.md)

- **Device:** Fire TV Stick 4K, Android 11 (API 30, `targetSdk` 30; `minSdk` 28 so Android 9 boxes install it too; 23 in the legacy APK), 1.7 GB RAM, 4 slow cores,
  PowerVR GE9215, 1920×1080 at density 2.0. Every API you call must exist on API 28: Android Lint fails the push
  otherwise (`Url` and `Body` exist because of that, and so does the regex counting in HDrezka's plugin).
- **Budgets:** ≤ 80 MB in menus, ≤ 40 MB in the background while DDD plays, ~0 % CPU idle, < 5 % dropped frames.
- **No libraries** beyond okhttp 3.12.13 and okio 1.17.5 (for Alloha's player socket). No Kotlin, Compose,
  androidx, Gradle. `app/build.sh` builds with plain SDK tools. One exception, the owner's call (2026-12-04): a
  second APK, `CRONET=1 app/build.sh` → `lampa-native-*-cronet.apk`, carries cronet-embedded 119 and
  protobuf-javalite (`tools/cronet.sh`, `app/cronet/`) for Android 9–13, because kinobox and Alloha's CDN cut off any
  handshake but Chromium's and only Android 14 has Cronet built in. A third, the owner's call (2026-12-07):
  `LEGACY=1 app/build.sh` → `lampa-native-*-legacy.apk`, the cronet APK at `minSdk` 23 for Android 6–8, with
  desugar_jdk_libs (`tools/desugar.sh`) for the Java APIs those lack; `tools/legacy-api.py` and `tools/lint.sh`'s
  second pass keep it from calling what Android 6 hasn't. The plain APK stays library-free.
- **No animations, no blur.** Rows jump by whole cards; focus is a white halo. The seasonal snow and garland are the
  owner's plugins, ported, and the only moving things.
- **Pictures are the main cost:** sized exactly (TMDB `w300` posters, `w1280` backdrops), loaded near the viewport
  and dropped when they leave it (`Posters`), all of them dropped in `onStop`.
- **One process, one foreground service** (`PlayService`, only while the player plays through `PlayProxy`), no
  timers.

## Layout

```
app/AndroidManifest.xml, res/   the manifest, three drawables, the network security config
app/src/local/lampanative/      every class, one package (package-private access is used on purpose)
app/test/local/lampanative/     host tests: plain Java with -ea, run by tools/TestRunner.java
app/build.sh                    the APK (aapt2, javac, d8, apksigner)
app/assets/plugins/             the app's own source plugins: the signed list and the jars (tools/plugins.sh)
tools/                          check.sh, lint.sh, install.sh, measure.sh, emulator.sh, plugins.sh, hooks installer
docs/                           design.md (budgets, rules), setup.md, measurements.md, screenshots
```

## Architecture

**Screens.** `Main` is the single Activity: the head bar, Home's rows and the shared helpers (thread pool `async`,
`Ui` widgets, `Theme`). Every other screen is a `Main.Part` in its own file and gets the activity as `m`:
`FilmPage`, `Episodes` ("Choose player"), `WhereScreen` ("Where to watch"), `OnlinePicker` (a balancer's page, "Online
Mod"), `SourcesScreen` (TorBox), `Settings`, `SearchScreen`, `Discover`, `Section`, `History`,
`YaniScreen`, `MenuScreens`, `SignIn`. A file stays under 2000 lines; when one
grows, a screen moves out into its own Part.

**Pure logic vs view glue.** Logic lives in classes that import nothing from `android.*` and are tested on the host
JVM: `Home`, `Film`, `Sources`, `Timeline`, `Search`, `Where`, `EpisodePlan`, `Layout`, `WatchPlace*`, `WatchOwn`…
Each source's own code lives in its plugin (`lampax-plugins`, `src/<id>`), with its pure part and test beside the network
part (for example `src/turbo`: `Turbo`, `Rows`, `Approval`, `TurboTest`); the app keeps only what a jar can't bring
(`TurboCheck`, the human-check screen and the only WebView). New logic goes into the pure class, with its test first.

**Data.** LampaX is for ordinary users: nothing may need a server of ours (the owner's call, 2026-12-08). The TV asks
the services itself and draws one small JSON per screen:

- `Workerless` builds `/home`, `/card` and `/search` on the device from TMDB, `LocalMine`/`LocalStore` keep your data
  in preferences, and `TorBoxDirect` answers the TorBox routes (`/streams`, `/play`, `/torbox`) with the user's own
  key. `Net` answers those relative paths itself, so screens don't know where an answer came from.
- Your data on all your devices through your own Google Drive (`Drive`, `DriveRows`, `DriveSignIn`; the owner's call,
  2026-12-09, in place of Simkl): a code on the TV, one `lampax.json` in the user's Drive (scope `drive.file`: TV sign-in refuses `drive.appdata`), merged
  three ways with the last sync's copy. The app's Google client comes from the build (`GOOGLE_CLIENT_ID`,
  `GOOGLE_CLIENT_SECRET` in `app/local.env` or the release's secrets), never from the repository.
  The merge is `DriveRows.merge`; the app's own sync plugin (part `sync`, `SyncPlugin`, run by `SyncRunner`) may answer in its place,
  so a fault in it is mended by an update (the owner's call, 2027-01-02). `SyncGuard` takes its answer only if nothing was lost or
  made up; otherwise `DriveRows.merge` answers. Keep the plugin's copy of the rules (lampax-plugins `src/sync`) the same: its `SyncTest` says when they part.
- CUB (Lampa's account: history, bookmarks, marks) through `Cub`, signed in the way Lampa signs in a device
  (`SignIn`). Resume points are keyed and counted as Lampa does (`Timeline`), so Lampa and the app share them.

**Online sources (balancers).** Each is an `Online.Provider`: `find(film, card, season, episode)` returns `Online.Row`s
(a voice and quality each), `link(row)` resolves one to a URL when OK is pressed, and optional hooks give the
player its `qualities`, `subtitles`, `skips`, `voiceoverPath` and `itemKey`. `Online.all()` orders them as the plugin
does (`Online.ORDER`). `OnlinePicker` draws one balancer's list; `WhereScreen` asks all of them at once.
`WatchPlace*` places a source's own season and episode numbers onto TMDB's, as the plugin's `watch` blocks do (a plugin
asks through `Plugin.Title.place`, with `WatchOwn` doing Naruto Based's arm lookups and Kodik's merged parts); a plugin's
`Parts` joins a franchise's parts. `SearchTitles`, `KpId` and `Similar` are the plugin's title search and match:
by Kinopoisk or IMDb id, the original title and year, never by title alone.

**Source plugins** (the owner's calls, 2026-12-26: every source moves out into one: Alloha, Collaps, CDNVideoHub, FanSerials, AniLibria.top,
FanCDN, Filmix, HDrezka, Kodik, Naruto Based, Turbo, TorBox, Torrents). A plugin is a jar with a
`classes.dex` against `Plugin`, from a repository's signed `plugins.json` (`PluginIndex`, pure); `PluginStore` loads it, `PluginSource`
makes an `Online.Provider` of it. The app's own come inside the APK (`app/assets/plugins`, copied by `tools/plugins.sh` from
[lampax-plugins](https://github.com/EdemBey/lampax-plugins)), update by themselves, and are only turned off, never deleted. A plugin
built for an older `Plugin.API` must go on working: add to `Plugin`, never change it. Of Alloha the app keeps what a jar can't bring or others
use: `PlayProxy` and `PlayService`, the Chromium stack and the socket (`PluginHost`), kinobox and the Kinopoisk ids (`Alloha`, `AllohaApi`).

**Playback.** The app never plays video itself. `Playback` and `OnlinePicker` hand the link to **DDD player**
(`top.rootu.dddplayer`) by intent with the resume point, and read the position back when the player returns.
`DddExtras` builds the plugin's `X-DDD-*` headers (qualities, other episodes' qualities, item keys and positions,
skip segments, voiceover path). The owner's
[DDD fork](https://github.com/EdemBey/dddplayer) reads them; stock DDD ignores them
and still plays. Alloha's CDN needs every request signed, so its HLS goes through `PlayProxy` on 127.0.0.1, whose
paths its plugin answers (`Plugin.serve`; `ChromeNet` for a Chrome-like TLS handshake) while `PlayService` keeps the process alive. The
helper routes (`/sub.vtt`, `/voiceovers`, `/turbo/…`…) that `server/` serves for the web Lampa are the plugins' (`Plugin.serve`, `Plugin.serveAll`).

**The launcher.** `Channels` (+ `ChannelRows`, pure) writes LAMPA's nine Android TV channels and Later into Watch Next,
each time the app leaves the screen (`Main.onStop`; the owner's call, 2026-12-25: no 15-minute job as LAMPA has).

**Keys.** Third-party keys that the reference plugins carry (Kodik, Kinopoisk ratings…) are not ours. They are never
written into the repository, tests, logs or files: `PluginKeys` and `KpKeyLoader` fetch them at run time from the
same public plugin URL Lampa loads; `Plugin.appKey` gives the Kodik token only to the app's own signed plugins.

## How online_mod.js is laid out

The plugin is ~24,000 lines. Where things are (approximate; search by name):

| Lines | What |
|---|---|
| 1–1200 | the hand-over to DDD (`X-DDD-*`, qualities, playlist); TMDB episode mapping: `watchIndex`, `watchProofs`, `watchRules`, `watchStores` |
| 1200–2190 | `watchTimeline`, `watchResume` ("Continue"), `watchMenu`, `similarTitles`, `animeSkip`, `startPlayer` |
| 2190–4000 | helpers, hosts, proxies, `Utils`, the Kinopoisk id search (`KP`), lumex |
| 4000–6290 | HDrezka (`rezka2`), sign-in, the Anubis check |
| 6290–8900 | kinobase, collaps, cdnmovies, filmix |
| 8900–11390 | zetflix, fancdn, fanserials |
| 11390–14030 | videoseed, vibix, redheadsound, cdnvideohub, anilibria |
| 14030–16800 | anilibria2, animelib, kodik, alloha |
| 16800–19530 | turbo, kinopub, narutobased; the balancer list and order (~19254–19483) |
| 19530–21930 | a source's page (`component`), the localized strings, templates |
| 21930–23960 | "Where to watch" (`variantsScreen`), the card's buttons, settings (`initSettings`), Trakt |

Ported: Alloha, Kodik, HDrezka, Collaps, Collaps (DASH), Filmix, FanCDN, FanSerials, CDNVideoHub, AniLibria.top,
Naruto Based, Turbo. The plugin's disabled balancers (lumex, kinobase, cdnmovies, zetflix, videoseed, vibix,
redheadsound, animelib, kinopub…) are not ported.

What the player gets, plugin → app:

| Header / extra | Plugin | App |
|---|---|---|
| `X-DDD-Quality`, `X-DDD-Quality-Sources` | `getDefaultQuality`, ~94, ~340 | `DddExtras.headers`, `Provider.qualities` |
| `X-DDD-Item-Keys`, `X-DDD-Positions` | ~387 | `DddExtras`, `Provider.itemKey`, `Timeline` |
| `X-DDD-Segments` (intro, recap, credits) | `animeSkip` ~1717, ~2091 | `OnlineSkips`, `Provider.skips` |
| `X-DDD-Voiceover-Path` (voices as audio: Turbo, Alloha) | ~2118 | `Provider.voiceoverPath`, `Plugin.Stream.voices`, `PlayProxy` |
| subtitles | each balancer's `subtitles:` | `Provider.subtitles`, `Playback.startPlayer` |

## Working on it

```sh
tools/install-hooks.sh   # once per clone: check.sh before each commit; build and lint before each push
tools/check.sh           # shellcheck, javac -Xlint:all -Werror, host tests (seconds)
app/build.sh             # app/build/lampa-native.apk
tools/lint.sh            # Android Lint, warnings as errors
tools/emulator.sh        # an Android TV emulator shaped like the stick, for looking at screens
ANDROID_SERIAL=<tv>:5555 tools/measure.sh local.lampax   # memory, CPU, frames on the real stick
```

- **Test first.** A change to logic comes with a failing test in `app/test` that it
  makes pass. View glue in the Parts is exempt.
- **Java 21 at compile time** (records, sealed types, pattern `switch`, text blocks): d8 desugars them for API 28.
- **The emulator is for looks; numbers come from the stick.** The emulator's GPU is the Mac's. A change that can
  cost memory or frames is measured with `tools/measure.sh` and logged in `docs/measurements.md`.
- **Comments say why**, in plain sentences, with the reference line where a port came from. Don't restate the code.
- **Releases:** a `v*` tag on `lampax` builds the signed APK and publishes it (`.github/workflows/release.yml`);
  Settings → Update finds it.
- The Cloudflare worker and the Mac home server are gone from the app (2026-12-08): no code path, setting or text
  talks to them. A feature that only they answered (kids mode, voice search, Ask about this moment, film notes,
  Learn, Your year, episode ratings, grades, follows) was removed with them.

## Never

- Commit keys, tokens, cookies, passwords or personal paths. `app/local.env` is
  git-ignored for that reason.
- Add a dependency, an animation, a background timer or a second service.
- Call an API newer than 28 without a fallback (newer than 23 for Android's own APIs: the legacy APK).
- Ship a feature the reference doesn't have unless the owner asked for it, or drop one it has.
- Drive someone's TV over adb without asking: it takes over their screen.
