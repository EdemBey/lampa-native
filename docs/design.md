# Design: budgets and rules

A Lampa-like app for the Fire TV stick that does what Lampa + the TorBox plugin do for us, natively,
with as little RAM and CPU as possible. Lampa stays installed as the fallback (with its own sources when TorBox is down)
and shares history with this app through the same CUB account. Everything is in English: UI, film names and
descriptions (TMDB `en-US`). Sources show every audio language until Settings → Audio languages picks some.

## The rule for every change

Investigate the lightest way → build it → measure on the stick with `tools/measure.sh <package>` → write the
numbers in the log ([measurements.md](measurements.md)) → only then the next change. A change over budget gets fixed before moving on.

## The stick

1.7 GB RAM, 4 × ARMv8 2.0 GHz with 32-bit userland, PowerVR GE9215, UI 1920×1080 at density 2.0
(1 dp = 2 px), 60 Hz, Java heap limit 192 MB. ADB over Wi-Fi on port 5555.

## Budgets

| State | Lampa today | Budget |
|---|---|---|
| Menus (home, scrolling, film page, sources), RAM | ~290 MB (app ~170 + web engine ~120) | ≤ 80 MB (was 100; aim 75) |
| In background while DDD plays | 131 MB (app 72 + web engine 59) | ≤ 40 MB |
| CPU idle on a screen | see measurements | ~0 % |
| CPU while scrolling | see measurements | ≤ half of Lampa |
| Dropped frames while scrolling | see measurements | < 5 % |
| Cold start to posters on screen | see measurements | < 2 s |

Why not 50 MB in menus (measured 2026-10-31): any app drawing a 1080p window costs ~21 MB (lampa-home, text only:
GPU 10.8, native 1.7). Our fresh Home is 51 MB: GPU 17, native 20 (24 MB allocated, only 3.4 free), code 10. Going
lower means fewer posters kept near the screen, i.e. decoding again on every scroll: CPU for memory (and too
small a margin shows: ¼ screen down made posters blink in moving down, measurements). For 75: Home under a film page
keeps only the posters on the screen (to measure). Background (DDD playing) matters more: aim ≤ 35 MB (measured).

## Design rules (each one from a measurement or a check)

1. **Java + platform Views, no Kotlin, no Compose, no libraries beyond okhttp and okio.** Same as lampa-home (24 MB on the stick),
   built with plain SDK tools (`build.sh`, no Gradle). okhttp and okio (Apache-2.0) are the two exceptions, for the
   player's edge socket (Alloha). Every library adds dex, heap and class-loading CPU.
   If rows need view recycling, write a small one instead of pulling in androidx RecyclerView.
2. **Images are the main cost, so size them exactly.** Cards are 150×225 dp = 300×450 px → TMDB `w300`
   posters (34 KB, no scaling needed). GPU drawing decodes as HARDWARE (the picture only in the GPU: Home
   70 → 55 MB, the film page 100 → 58 counted with the GPU's own memory, measurements); software drawing as RGB_565
   (half of ARGB_8888). TMDB returns WebP when asked
   (`Accept: image/webp`, half the bytes) but it decodes 40 % slower on the stick, so posters stay JPEG.
   Film page backdrop `w1280`: `w780` looks soft at 1080p, `original` doubles the page's RAM (measurements).
   The page's poster is the card's own bitmap. Disk cache: platform `HttpResponseCache`. In memory only the
   posters near the viewport; no `LruCache` (the budget was met without one).
3. **No blur, no animations, no backdrop on Home**: a white halo marks focus, rows jump by whole cards
   (one redraw per press, not a 15-frame scroll animation). (Lampa's CSS has 20 backdrop-filter blurs,
   18 blur filters, 42 keyframe animations, 324 transitions, and it draws a blurred background on a canvas.)
   Measured on the film page too: a 200 ms backdrop fade doubles GPU time per frame and only gets ~5 frames.
4. **Nothing left in RAM while DDD plays.** `onStop` drops every poster bitmap, the film page's pictures and
   its backdrop; `onStart` reloads them from the disk cache. That is how the background budget is met.
5. **The stick does as little as possible; the worker does the rest.** A Cloudflare worker
   (not in this repository: fedossayenko/lampa-native) holds the TMDB key and returns one small JSON per screen
   with only the fields we draw: home rows merged into one response, the film page into one ~1 KB answer;
   Torrentio search + TorBox cached check merged into one `/streams` response. Check the Workers CPU limit
   (free plan: 10 ms per request; trimming JSON is far below that).
6. **AOT-compile after install** (`cmd package compile -m speed -f <pkg>`) so there is no JIT warm-up CPU.
   Measure against the default.
7. **One process, one foreground service, no timers.** PlayService only runs while DDD plays through PlayProxy (a cached process is frozen otherwise). Sync with CUB only on events (leaving the player, bookmarking).
8. **A poster carries at most one badge a corner** (2026-11-01). A card is 150 dp, about a tenth of the
   screen's width; 15 sp is the smallest text read from the sofa, so a fourth badge would cover the picture. Top left:
   New · S3 E5, else a voice match's %, else your grade (Lampa's tag); top right: a started film's time left; bottom
   right: the score. A badge only says what changes the choice of what to watch; what is the same for a whole row
   ("4K" in New in 4K) or already under the poster (year) stays off it, and series get no time left (which episode?).
9. **Left and Right stay in their row** (2026-11-01: at a row's end focus "went on" in the next row). Android
   picks the nearest focusable further left or right anywhere, cards of other rows included, even off the screen in
   a row scrolled sideways; rows and a film's buttons (`line()`) keep it, so at their ends a press does nothing.
   Search's results aren't one: Left from the first result goes back to the keyboard.

## Development (every change)

- **TDD.** Logic lives in classes that import nothing from `android.*` (`Home`, `Layout`, …): write the failing
  test in `app/test` first, then the code. Those tests run on the Mac's JVM in milliseconds
  (`tools/TestRunner.java`; `org.json` pinned by checksum). `Main.java` (1.3k lines; the screens are `Main.Part` classes beside it, 2000 lines a file at most) is the view glue and the
  code that outgrows that: logic found in it moves out to a tested class when the code around it is changed.
- **Java 21**: records, sealed types, pattern `switch`, text blocks. Checked through d8 on the stick
  (2026-10-31). It is compile-time only, so it adds no library and no runtime cost.
- **Every commit** (`.githooks/pre-commit` → `tools/check.sh`, a few seconds), run on the staged files, not the
  working folder: shellcheck, `javac -Xlint:all -Werror`, host tests.
- **Every push** (`.githooks/pre-push`, ~30 s), run on the files of each pushed branch's newest commit: the same, plus the APK build and
  Android Lint with warnings as errors (API levels against minSdk 28, which stays in the manifest for that; TV
  manifest rules). Verified: lint rejects an API 31 call. Then lint again at minSdk 23 for Android's own APIs, and the
  legacy APK, whose build fails on a java.* call Android 6 lacks that desugar_jdk_libs doesn't cover (`tools/legacy-api.py`).
- **Releases**: a tag `v*` builds the APK signed with the release key from the repo's secrets
  (`.github/workflows/release.yml`) into a draft release: write its notes ("## New" bullets: Settings → Update reads them
  and keeps them for hours), then `gh release edit <tag> --draft=false`. The key, made once and kept safe (lost = every user reinstalls):
  `keytool -genkeypair -keystore release.jks -alias lampa-native -keyalg RSA -keysize 4096 -validity 36500`, then
  `base64 -i release.jks | gh secret set KEYSTORE_BASE64`, `gh secret set KS_PASS`, `gh secret set KEY_ALIAS`.
  The stick's own builds stay on the debug key (`tools/install.sh`): a release APK can't update them in place, so they have no Update row.
- Hooks: run `tools/install-hooks.sh` once per clone. It links them into `.git/hooks`; core.hooksPath is not used.
- **On the stick: performance only** (`tools/measure.sh`), by hand when the TV is free. Never from a hook, because
  it takes over the screen.
- **Emulator for looking, the stick for measuring** (2026-10-31). `tools/emulator.sh` runs the app on an
  Android TV emulator made like the stick (1920×1080 at density 320, 1792 MB, 4 cores, 192 MB heap; Android 12,
  as no arm64 Android 11 TV image exists), signed in with the stick's CUB sign-in. 5.4 GB of SDK (emulator +
  image) plus the AVD; its GPU is the Mac's, so frame times and memory say nothing about the stick.


## Alternatives (checked 2026-10-31)

Keep plain Java Views. A web engine alone is 59 MB in the background; Compose, Flutter and Leanback pay the same
~43 MB GPU and window-surface floor plus more code and runtime; an NDK UI keeps that floor and needs its own text
shaping; custom-drawn rows would only save Java heap, which is 3–6 MB (measurements rows 7, 51).
