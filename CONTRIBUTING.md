# Contributing

Needs JDK 21, Node 22.8+, Python 3, [shellcheck](https://www.shellcheck.net), and the Android SDK (`ANDROID_HOME`:
build-tools 36.1.0, platform 36, and `cmdline-tools/latest/bin` on the PATH for `lint`).

```sh
app/build.sh                # app/build/lampa-native.apk (SDK build-tools 36.1.0, platform 36, JDK 21; ANDROID_HOME)
tools/check.sh              # shellcheck, javac -Xlint:all -Werror, the app's host tests and the worker's
tools/lint.sh               # Android Lint, warnings as errors (after build.sh)
tools/install-hooks.sh      # once per clone: check.sh before each commit, + build and lint before each push
ANDROID_SERIAL=<tv>:5555 tools/install.sh   # install and compile ahead of time (rooted: also deletes older installs' compiled code)
ANDROID_SERIAL=<tv>:5555 tools/measure.sh local.lampanative   # memory, CPU and frames over 39 presses
```

- Logic lives in classes that import nothing from `android.*` and is tested on the computer's JVM first
  (`app/test`, `tools/TestRunner.java`); `Main.java` and its screens (`FilmPage`, `SourcesScreen`, `Settings`,
  `History`, `VoiceSearch`, `Year`, `Playback`, `Posters`, `Discover`, `Episodes`, `RatingsScreen`, `SearchScreen`, `SignIn`, `KidsScreen`, each a `Main.Part`; `AskActivity`, over the player) are the view glue, `Net.java` the HTTP.
- Every change keeps to the [budgets and design rules](docs/design.md) (no libraries beyond okhttp and okio, no animations, nothing kept in
  memory while the player plays) and is measured on a real stick. [docs/measurements.md](docs/measurements.md) is the log of every measurement.
- The worker: `worker/cloudflare-worker.js`, tests in `worker/native.test.js` (`node --test`, fetch mocked).
- `tools/emulator.sh` runs an Android TV emulator shaped like the stick, for looking at screens.

Pull requests are welcome; please run `tools/check.sh` first. Security problems: please report them privately
through GitHub's security advisories, not in an issue.
