package local.lampanative;

import static local.lampanative.Net.*;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.http.HttpResponseCache;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.json.JSONException;

/**
 * Home screen: Lampa's TMDB rows from /home, drawn with plain views. Memory rules from docs/design.md:
 * only pictures near the viewport of the level shown hold a bitmap, and none do while the app is in the background.
 */
@SuppressWarnings("this-escape") // the screens' parts (ux, filmPage, ...) are made with the activity and only keep it
public class Main extends Activity {
    static final String TAG = "LampaNative";
    static final String POSTER = "https://image.tmdb.org/t/p/w300"; // 300×450 = the card at density 2, no scaling
    // w780 looked soft on the 1080p screen; w1280 costs +6 MB and +20-40 ms CPU per page, original 2× the memory
    static final String BACKDROP = "https://image.tmdb.org/t/p/w1280";
    static final String STILL = "https://image.tmdb.org/t/p/w300"; // an episode's 300×169 = 150×84 dp at density 2
    static final String TILE = "https://image.tmdb.org/t/p/w780"; // a Continue tile: decoded at half size, 390×219
    static final int SURFACE = Theme.bg(); // the screens' ground: picture corners and the backdrop's fades go to it
    static final int[] FOCUSED = {android.R.attr.state_focused};

    final ExecutorService pool = Executors.newFixedThreadPool(3); // one core left for the UI thread
    // Lookups that can wait on a slow server (the billboard's card, ratings, badges: lookup(), lookupLoad()): their own two
    // threads, so poster decoding on the pool never queues behind them.
    // The user's plugins are waited for here: one that hangs holds none of the pool's threads. No thread while none is asked.
    private final ExecutorService plugins = Executors.newCachedThreadPool();
    final ExecutorService lookups = Executors.newFixedThreadPool(2, r -> {
        Thread th = new Thread(r, "lookup");
        th.setPriority(Thread.NORM_PRIORITY - 1);
        return th;
    });
    // Backdrop preloads go one at a time on a low-priority thread, so posters coming on screen aren't stuck behind a
    // 300 KB download.
    final ExecutorService background = Executors.newSingleThreadExecutor(r -> {
        Thread th = new Thread(r, "preload");
        th.setPriority(Thread.MIN_PRIORITY);
        return th;
    });
    final Handler ui = new Handler(Looper.getMainLooper());
    final History historyScreen = new History(this); // Continue browsing's History tile and the History page
    final SourcesSettings sourcesSettings = new SourcesSettings(this);
    final InterfaceSettings interfaceSettings = new InterfaceSettings(this);
    final Settings settingsScreen = new Settings(this); // the Settings tab, its sheets and the stats meter
    final Updater updater = new Updater(this); // Settings' Update row: GitHub's latest release, downloaded and installed
    final SourcesScreen sourcesScreen = new SourcesScreen(this); // a film's or episode's source list
    final FilmPage filmPage = new FilmPage(this); // the film page, an actor's, marks and grades
    final Playback playback = new Playback(this); // OK on a source: the link, DDD, its answer
    final Posters pix = new Posters(this); // pictures: window, load, drop, Pic
    final SeasonBadges seasons = new SeasonBadges(this); // a series poster's "S2 5/10"
    final ExtraScores extra = new ExtraScores(this); // КП / IMDb / Shiki beside TMDB's score
    final Ui ux = new Ui(this); // widgets: text, buttons, rows, sheets, tiles
    final Snow snow = new Snow(this); // falling snow, and caps on the posters (plugin/snow.js)
    final Hero hero = new Hero(this); // billboard over Home's rows (preset full)
    final MenuScreens menus = new MenuScreens(this); // the side menu's Favorites, Persons and Filter
    final List<ImageView> posters = new ArrayList<>(); // Home's
    List<ImageView> pictures = List.of(); // the page's top level's: its poster, photos, collection posters
    // Bumped when another level is shown: a load queued for one not shown any more skips its download.
    volatile int shown;
    final int[] at = new int[2];
    ScrollView scroll;
    LinearLayout rows;
    // Your rows (/mine) above the TMDB ones; their posters (in posters too) and the answer they show ("" none)
    LinearLayout mine;
    final List<ImageView> minePosters = new ArrayList<>();
    String mineShown = "";
    Cub.Mine cub = Cub.Mine.NONE; // what /mine says: marks, grades, time left, Coming up, My list, follows, What's new
    TextView bellTab; // Home's "New 3"
    View firstCard; // the card Home focuses at start: still focused when /mine comes, it moves into your rows
    // A card-sized stand-in while a picture isn't loaded (Pic draws it gray in its own shape): a 300×450 poster then
    // replaces a 300×450 drawable, so loading or dropping one doesn't make the ImageView request a layout pass (it
    // does from or to null).
    GradientDrawable empty;
    final Paint gray = new Paint(Paint.ANTI_ALIAS_FLAG);
    Typeface medium; // titles, buttons: the system's sans-serif-medium, no font file
    FrameLayout page; // the open film page, null on Home
    private boolean sourcesOnly; // started by LampaX Mobile for one source list (sourcesFromIntent)
    View pageTop, from; // the page's current level and the card it was opened from
    ImageView pageBackdrop;
    String pageBackdropPath;
    // Levels under the current one (film → episodes → sources, or film → a film of its collection → …), each with
    // its focused child, its backdrop ("" for a list) and its pictures.
    record Level(View view, View focus, String backdrop, List<ImageView> pictures) {}
    final ArrayDeque<Level> levels = new ArrayDeque<>();
    Future<?> preload; // the open film's first sources going into the disk cache (UI thread only)
    // A side sheet or the grade bar over the screen (showOverlay), the focus under it when it opened, the screen's
    // own focusability, and what runs when it closes (the language picker reloads the sources)
    View overlay, overlayFrom;
    int overlayWas;
    Runnable overlayClosed;
    Runnable overlayBack; // Back on a sheet opened from another (Settings → Profile): that one again
    Runnable prefetch;
    // The process ends behind DDD (onStop): the state is saved, the "playing" file is on disk
    // (Progress's report of a pause or onStop still being sent, or a broadcast for it maybe queued behind this on the
    // main thread: 1 s later, so the position isn't lost with the process)
    final Runnable endBehindPlayer = () -> {
        if (!this.stopped || this.playing == null) return;
        if (PlayService.on) return; // the player reads through PlayProxy (Alloha, Turbo): the stream dies with the process
        if (Timeline.waitsForReport(Progress.SENDING.get(), this.ui.getLooper().getQueue().isIdle())) {
            this.ui.postDelayed(this.endBehindPlayer, 1000);
        }
        else Process.killProcess(Process.myPid());
    };
    Runnable prefetchBackdrop; // 1.5 s of rest on the same card
    boolean backdropPending; // prefetchBackdrop posted, not run yet: Handler.hasCallbacks is API 29, Android 9 boxes are 28
    String prefetched; // the film (its /card URL) whose page was last preloaded or opened
    volatile boolean stopped;
    Timeline.Playing playing; // the playback DDD will answer about
    boolean soft; // Settings → Drawing: Software (pictures made their shown size: fit)
    TextView comingTab; // "Coming up 2": episodes out with your audio (told in the app, no Telegram)
    final Map<String, TextView> homeTabs = new HashMap<>(); // Home's own: Back from a tab lands on its one
    boolean asking; // a /play under way (UI thread)
    boolean restoring; // a restored film page waits for its /card to open its source list again (≡ waits too)
    // Episodes' resume points (Timeline.marks: hash → {time, duration, percent}) for the seasons' and episodes'
    // marks: from /timeline when a series' seasons open, and from DDD's answers (UI thread)
    final Map<String, Timeline.Point> marks = new HashMap<>();
    final Set<String> played = new HashSet<>(); // keys DDD answered about this session: newer than /timeline's
    String updateRepo; // the build's UPDATE_REPO, "owner/name" ("" made by hand): whose releases Settings → Update offers
    Optional<Cub.Account> cubAccount; // account(): null until files/cub is read
    long startedAt;
    float dp;
    int cardW, cardH, gap;
    // The focus halo: a 3 dp ring 3 dp out from the picture, inside the 16 dp between cards
    int halo;
    float pill; // a radius big enough to round a button's ends

    // A screen of Main kept in its own file (Discover, Episodes, SearchScreen, SignIn): m is the activity, its views,
    // pools and helpers. Set by this constructor, so it is there for the part's own field initializers, run after it.
    abstract static class Part {
        final Main m;

        Part(Main m) {
            this.m = m;
        }
    }

    // Every task of the pool goes through here. A task that throws more than the IOException it catches (a decoder's
    // RuntimeException, an out-of-memory) would end its pool thread with an uncaught exception, which ends the app: it
    // is logged and the screen keeps what it has. After onDestroy (the pool is shut down) a running task's late post
    // can still reach a loader (loadMine after a grade saved): nothing is asked then.
    void async(Runnable task) {
        run(pool, task);
    }

    private void mirrors(TmdbProxy.Mirrors of, String pref, boolean now) {
        of.install(Net::loads, settings().getString(pref, ""), v -> settings().edit().putString(pref, v).apply(), now);
    }

    // async() for a lookup: on the lookups' threads, not the posters'.
    void lookup(Runnable task) {
        run(lookups, task);
    }

    private void run(ExecutorService on, Runnable task) {
        if (pool.isShutdown()) return;
        on.execute(() -> {
            try {
                task.run();
            } catch (Throwable t) { // NOPMD: the point
                Log.w(TAG, "task failed", t);
            }
        });
    }

    // Work off the UI thread and its answer on it, for a screen: work runs on the pool; what it returns goes to ok on the
    // UI thread, while the level that asked (a page's top, a sheet's panel's screen) is still on the page; null: always.
    // If work throws, `what` and the exception are logged and fail runs, under the same check. Every loader wrote this
    // try, post and alive() again.
    <T> void load(View level, String what, Callable<T> work, Consumer<T> ok, Runnable fail) {
        load(pool, level, what, work, ok, fail);
    }

    // async() and load() for what asks a source.
    void async(Online.Provider p, Runnable task) {
        run(p instanceof PluginSource ? plugins : pool, task);
    }

    <T> void load(Online.Provider p, View level, String what, Callable<T> work, Consumer<T> ok, Runnable fail) {
        load(p instanceof PluginSource ? plugins : pool, level, what, work, ok, fail);
    }

    // load() on the lookups' threads.
    <T> void lookupLoad(View level, String what, Callable<T> work, Consumer<T> ok, Runnable fail) {
        load(lookups, level, what, work, ok, fail);
    }

    private <T> void load(ExecutorService on, View level, String what, Callable<T> work, Consumer<T> ok, Runnable fail) {
        run(on, () -> {
            T got;
            try {
                got = work.call();
            } catch (Throwable e) { // NOPMD: an Error must still reach fail (asking flags clear there)
                Log.w(TAG, what, e);
                ui.post(() -> {
                    if (level == null || alive(level)) fail.run();
                });
                return;
            }
            ui.post(() -> {
                if (level == null || alive(level)) ok.accept(got);
            });
        });
    }

    // A thread of our own, with async()'s guard: what its body throws is logged, not an uncaught exception, which ends
    // the app.
    static void thread(String name, Runnable body) {
        new Thread(() -> {
            try {
                body.run();
            } catch (Throwable t) { // NOPMD: the point
                Log.w(TAG, name + " failed", t);
            }
        }, name).start();
    }

    // dp to whole pixels: (int) (v * dp)
    int dp(float v) {
        return (int) (v * dp);
    }

    // Every dp and sp by the screen's width and Settings → Interface size, as Lampa sizes its page (Layout.density): a box
    // at density 1.0 drew the stick's picture at half its size.
    @Override
    protected void attachBaseContext(Context base) {
        var screen = base.getResources().getDisplayMetrics();
        String size = base.getSharedPreferences("settings", MODE_PRIVATE).getString("interface_size", "normal");
        android.content.res.Configuration c = new android.content.res.Configuration(base.getResources().getConfiguration());
        c.densityDpi = Math.round(Layout.density(screen.widthPixels, screen.heightPixels, size) * 160);
        super.attachBaseContext(base.createConfigurationContext(c));
    }

    @Override
    protected void onCreate(Bundle saved) {
        LegacyTls.install(); // before any request: Android 6 needs Let's Encrypt's root
        // The manifest draws in software; the GPU (the default since 2026-11-30) is switched on here unless Settings
        // chose software (Android can switch a window's GPU on, never off). On the owner's box (Amlogic, 4 cores):
        // software takes ~90% of a core on the UI thread, a frame every ~300 ms; GPU ~10% and 33 ms. Software keeps
        // about a third of the memory (PSS 74 MB GPU).
        soft = software();
        if (!soft) {
            getWindow().setFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
        }
        // Software drawing into a 16-bit window: its pictures are 16-bit already (RGB_565), and each frame fills half the
        // bytes. Measured over 39 presses: the UI thread 42 → 21 ms a press, the window's 3 buffers 24 → 12 MB,
        // still composed by the display hardware. (The GPU renderer keeps 32-bit surfaces whatever is asked: the log.)
        if (soft) getWindow().setFormat(PixelFormat.RGB_565);
        super.onCreate(saved);
        // A title picked on the launcher (Channels) leaves its intent as the task's, so the app's icon may no longer
        // match it and Android put a second Main over the running one (Android 13's ActivityStarter reads so; not seen on
        // 14): that one goes, the running one shows
        if (saved == null && !isTaskRoot() && Intent.ACTION_MAIN.equals(getIntent().getAction())) {
            finish();
            return;
        }
        Theme.load(this);
        Prefs.install((k, d) -> settings().getBoolean(k, d), k -> settings().getString(k, null)); // before loadHome: its rows read the country
        // Lampa reads Storage 'language' once at start (app.js loadLang) and sets tmdb_lang with it (services/settings.js)
        Lang.code = settings().getString("language", Lang.code);
        Workerless.LANG = Lang.en() ? "en-US" : Lang.code;
        // The ground is the window's, once: Home's own was a second full-screen fill under the backdrop (GPU drawing).
        if (!soft) getWindow().setBackgroundDrawable(Theme.hero() ? ground() : new ColorDrawable(Theme.bg()));
        TurboCheck.debug(this, getIntent()); // debuggable builds only: the Turbo check screen on a page of our own
        server(this);
        Film.country = country();
        updateRepo = meta(this, "update_repo");
        // killed while DDD played: its answer comes to this restored one (the file is the one Progress reads; it is
        // cleared when the answer is in, so a fresh start never finds a playback that ended some other way)
        playing = saved == null ? null
            : Timeline.Playing.fromJson(getSharedPreferences("playing", MODE_PRIVATE).getString("now", ""));
        startedAt = System.currentTimeMillis();
        try {
            HttpResponseCache.install(new File(getCacheDir(), "http"), 50L << 20);
        } catch (IOException e) {
            Log.w(TAG, "no HTTP cache", e);
        }
        dp = getResources().getDisplayMetrics().density;
        cardW = dp(Theme.hero() ? 100 : 150);
        cardH = dp(Theme.hero() ? 150 : 225);
        gap = dp(Theme.hero() ? 11 : 16);
        halo = dp(Theme.hero() ? 5 : 6);
        // Settings → Cards in a row: that many posters across, from the rows' left edge (dp 40), each with its gap; 2:3
        int perRow = settings().getInt("cards_per_row", 0);
        if (perRow > 0) { // the billboard gives up height when they don't fit under it (Hero, Section: rowsTop)
            cardW = Layout.cardW(getResources().getDisplayMetrics().widthPixels, dp(40), gap, perRow);
            cardH = cardW * 3 / 2;
        }
        pill = 999 * dp;
        empty = new GradientDrawable(); // no color: draws nothing
        empty.setSize(cardW, cardH);
        gray.setColor(0xff2a2c2e);
        medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);

        scroll = new ScrollView(this);
        if (Theme.hero()) scroll.setBackground(ground()); // the theme's ground, not a flat black
        else scroll.setBackgroundColor(SURFACE);
        scroll.setSmoothScrollingEnabled(false);
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        // a halo less on the left: the rows' titles take it back, their first card's halo shows (strip())
        rows.setPadding(dp(40) - halo, dp(24), 0, dp(40));
        scroll.addView(rows);
        if (Theme.hero()) {
            hero.add();
        } else {
            // Above the rows (up from the first one), centered: the tabs, Home lit
            View bar = tabBar("Home");
            bar.setPadding(0, 0, dp(40) - halo, 0); // the rows' left padding: centered on the screen
            rows.addView(bar);
            bellTab = (TextView) ((ViewGroup) bar).getChildAt(1);
            comingTab = homeTabs.get("Coming up");
        }
        mine = new LinearLayout(this);
        mine.setOrientation(LinearLayout.VERTICAL);
        rows.addView(mine);
        setContentView(homeView());
        // On the window's root (attached whenever the window shows, whatever content it holds), not on Home's
        // scroll: a view not yet attached holds its listeners until it is, and a restore (killed behind DDD) opens
        // the film page before Home ever is (setContentView(page)), so the page's photos and posters never loaded
        // until Home came back.
        View root = getWindow().getDecorView();
        root.getViewTreeObserver().addOnScrollChangedListener(pix::updateWindow);
        root.getViewTreeObserver().addOnGlobalLayoutListener(pix::updateWindow);
        // Nothing here is needed by the first poster: the providers and the player's proxy wait for the first frame (a
        // provider is first used when its sources open, the proxy at Play). Pre-draw, not OnDraw: before Android 8 a view
        // not yet attached drops its OnDraw listeners (Alloha, HDrezka and Turbo never registered on Android 6); posted
        // from the pre-draw, the work still runs after that first frame.
        root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            boolean posted;

            @Override
            public boolean onPreDraw() {
                if (posted) return true;
                posted = true;
                ui.post(() -> {
                    root.getViewTreeObserver().removeOnPreDrawListener(this);
                    Alloha.install(Main.this);
                    PlayProxy.start(Main.this); // its own port, once per process: the player's segments go through Alloha's signatures
                    thread("plugins", () -> { // sources that are plugins: the app's own and the user's (Manage sources)
                        PluginStore.load(Main.this);
                        TorBoxDirect.ready = true;
                        PluginStore.update(Main.this);
                    });
                    if (!sourcesOnly) updater.check(); // at every start (the owner's call, 2026-12-29); off the UI thread
                });
                return true;
            }
        });
        // the user's own TorBox key: before a restore below opens its source list (after the first draw,
        // a restored TorBox list found no key and opened the online picker, Kodik, in its place)
        TorBoxDirect.install(SettingsPrefs.of(settings()));
        TorBoxDirect.plugins = () -> PluginStore.load(getApplicationContext());
        PluginStore.install(this); // the sources the user removed: before a restore opens a list of them
        TmdbProxy.install(() -> { // vpn task$4: geo.<CUB>, 8 s
            HttpURLConnection c = Net.open(Hosts.CUB_GEO.url(), 8000);
            c.setConnectTimeout(8000);
            try (java.io.InputStream in = c.getInputStream()) {
                return new String(Body.read(in, c.getContentLength()), StandardCharsets.UTF_8);
            } finally {
                c.disconnect();
            }
        });
        mirrors(TmdbProxy.IMAGES, "tmdb_img_mirror", true);
        mirrors(TmdbProxy.APIS, "tmdb_api_mirror", false); // with the first address, which has TMDB's key
        Workerless.attachTorBox(TorBoxDirect::serves, TorBoxDirect::answer);
        snow.start();
        // Killed while DDD played (or in the background): the film again, and its source list if it was open. Home
        // waits for the Back that closes the page: nothing built under it while DDD hands back.
        Home.Card film = saved == null ? Channels.film(getIntent()) : Home.Card.of(saved.getStringArray("film"));
        if (film != null) {
            cub = Cub.Mine.parse(readFile(mineFile())); // Home, which reads your lists, waits: its bookmark and marks as last seen
            filmPage.openFilm(film, null, saved == null ? null : saved.getIntArray("sources"));
        } else if (getIntent() == null || !getIntent().hasExtra("sources")) loadHome();
        // LampaX Mobile's Torrents button: the same list the TV's WhereScreen opens, asked once the page is laid out
        getWindow().getDecorView().post(this::sourcesFromIntent);
    }

    // The WebView (Mobile.java's openSources) hands a card and an episode: the source list of exactly what the TV's
    // "Torrents" button opens — TorBox picked as the balancer, so the torrents come up, not the balancers' chooser.
    private void sourcesFromIntent() {
        String raw = getIntent() == null ? null : getIntent().getStringExtra("sources");
        if (raw == null) return;
        getIntent().removeExtra("sources");
        try {
            org.json.JSONObject j = new org.json.JSONObject(raw);
            String name = j.optString("name");
            Home.Card c = new Home.Card(j.optInt("id"), j.optString("type", "movie"), name, j.optString("year"),
                j.optString("poster"), 0, j.optString("backdrop"));
            org.json.JSONArray oc = j.optJSONArray("origin_country");
            java.util.List<String> countries = new java.util.ArrayList<>();
            for (int k = 0; oc != null && k < oc.length(); k++) countries.add(oc.optString(k));
            KpId.cis(c.type(), c.id(), ParserQuery.cis(countries, j.optString("original_language")));
            KpId.given(c.type(), c.id(), j.optInt("kp")); // the plugin's balancers found it: the Search picker's Kinopoisk row
            Film f = new Film(name, j.optString("original"), "", "", java.util.List.of(), java.util.List.of(),
                j.optString("imdb"), java.util.List.of(), "", java.util.List.of(), "", java.util.List.of());
            kept("online").edit().putString("balancer", OnlinePicker.TORBOX).apply();
            sourcesOnly = true;
            openPage(null); // the list is a level of a page: without one show() had no page to add it to (NPE)
            sourcesScreen.showSources(f, c, j.optInt("season"), j.optInt("episode"), null, false);
        } catch (org.json.JSONException e) {
            Log.w(TAG, "sources: bad json", e);
        }
    }

    // A title of the launcher's channels (Channels) with the app already running: over the page open, as What's new does
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        Home.Card c = Channels.film(intent);
        if (c == null) return;
        closeOverlay();
        if (page != null) {
            filmPage.showFilm(c, null);
            return;
        }
        View focus = homeView().findFocus();
        // never null: Back would take Home for not loaded and draw its rows a second time (its first load may be on its way)
        filmPage.openFilm(c, focus != null ? focus : firstCard != null ? firstCard : homeView(), null);
    }

    // Fallback for a player that went without a result. Not during the launch: Playback.startPlayer runs while this
    // activity is already resumed, so onResume next comes only when we are back in front, with playing already null.
    @Override
    protected void onResume() {
        super.onResume();
        if (playing == null) PlayService.stop(this);
    }

    @Override
    protected void onStart() {
        super.onStart();
        boolean back = stopped; // false the first time: the page (a restored one too) loads its own backdrop
        stopped = false;
        ui.removeCallbacks(endBehindPlayer); // back before it (DDD closed, or Home key): stay
        if (settings().getBoolean("stats", false)) settingsScreen.showMeter(true);
        if (back && playing == null) {
            loadMine(); // Lampa may have played something meanwhile; DDD's: its answer
            Drive.sync(this, null); // and the other devices
        }
        pix.updateWindow();
        if (back && page != null) filmPage.showBackdrop(System.currentTimeMillis());
    }

    // In the background (DDD playing) we keep no bitmaps; the disk cache makes the way back cheap. The GPU context
    // (~22 MB) stays until Android runs short and sends TRIM_MEMORY_COMPLETE (58 → 33 MB, measured): the call
    // that would release it now (WindowManagerGlobal.trimMemory) is a blocked hidden API on Android 11.
    @Override
    protected void onStop() {
        stopped = true;
        settingsScreen.showMeter(false); // back at onStart: no sampling behind DDD
        Net.stopSpeed(); // nor a speed test's downloads (it shows no result)
        for (ImageView p : posters) pix.drop(p, !(p instanceof Billboard.Back));
        for (ImageView p : pictures) p.setImageDrawable(empty);
        for (Level l : levels) for (ImageView p : l.pictures()) p.setImageDrawable(empty); // a film under a list
        if (page != null) {
            var old = pageBackdrop.getDrawable();
            pageBackdrop.setImageDrawable(null);
            Posters.free(old);
        }
        pix.collectSoon();
        // A card rested on just before Play or Home: its preloads not started yet stay unstarted (one already
        // downloading finishes); a backdrop cancelled so is preloaded when the card is rested on after the way back
        if (backdropPending) prefetched = null;
        ui.removeCallbacks(prefetch);
        ui.removeCallbacks(prefetchBackdrop);
        backdropPending = false;
        if (Timeline.endsBehindPlayer(!soft, playing != null, pageTop != null)) {
            ui.postDelayed(endBehindPlayer, Timeline.END_BEHIND_PLAYER_MS);
        }
        Channels.off = playing != null; // not behind DDD: the stream has the network and memory
        if (playing == null && !sourcesOnly) Channels.update(this);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        // Loaders still running post back here when done: with the page closed their checks stop them before they
        // call the shut pool. Pending posts go too.
        closePage();
        ui.removeCallbacksAndMessages(null);
        pool.shutdownNow();
        lookups.shutdownNow();
        plugins.shutdownNow();
        background.shutdownNow();
        super.onDestroy();
    }

    void loadHome() {
        boolean signedIn = account() != null;
        async(() -> {
            try {
                // From the disk even past its hour (≤ a day; measured: first poster 370-410 ms after start instead
                // of 580-700), then a fresh one into the disk for the next start. Your rows as last seen, with it.
                List<Home.Row> data = Home.parse(new String(read(homeUrl(), true), StandardCharsets.UTF_8));
                String saved = signedIn ? readFile(mineFile()) : "";
                ui.post(() -> {
                    if (mineShown.isEmpty()) showMine(saved); // not over a fresh one that came first
                    showRows(data);
                });
                background.execute(() -> {
                    try {
                        cache(homeUrl());
                    } catch (IOException e) {
                        // the next start shows this one again
                    }
                });
            } catch (Exception e) {
                Log.w(TAG, "home failed", e);
                ui.post(this::showError);
            }
        });
        loadMine();
        load(null, "marked series", Workerless::payOwed, any -> {
            if (any) loadMine();
        }, () -> { });
        Runnable judge = () -> load(null, "watched series", Workerless::judge, any -> {
            if (any) loadMine();
        }, () -> { });
        if (Drive.auth(this) == null) judge.run();
        else Drive.sync(this, ok -> { // what the other devices played meanwhile
            if (ok) judge.run();
        });
        airDates();
    }

    // Coming up and What's new (the owner's ask, 2026-12-09): the watched series' air dates, asked of TMDB once a
    // day at a start (their cards, which note them: Workerless.card); the app has no timers.
    private void airDates() {
        airDates(false);
    }

    // fresh: only the series this device knows nothing of yet (Drive's sync brought them: Continue's "up next" needs
    // their seasons), whatever the day
    void airDates(boolean fresh) {
        String today = LocalDate.now().toString();
        if (!fresh && today.equals(settings().getString("air_day", ""))) return;
        load(null, "air dates", () -> {
            for (Home.Card c : Workerless.series()) {
                if (fresh && Workerless.seasonsOf(c.id()) != null) continue;
                try {
                    Film f = Film.parse(new String(read(Film.url(c)), StandardCharsets.UTF_8));
                    Workerless.airEpisodes(c);
                    inVoice(f, c);
                } catch (IOException | org.json.JSONException e) {
                    Log.w(TAG, "air dates of " + c.id(), e); // the dates it had stay
                }
            }
            return fresh ? "" : today;
        }, day -> {
            if (!day.isEmpty()) settings().edit().putString("air_day", day).apply();
            loadMine();
        }, () -> { });
    }

    // A fresh /mine (CUB's, or the device's own rows when none is signed in), drawn when it differs and kept on the stick for the next start.
    void loadMine() {
        Cub.Account a = account();
        load(null, "mine", () -> {
            // lang: Coming up's "out" is out in these audio languages (the app English, the audio Russian)
            HttpURLConnection c = open("/mine?lang=" + langs(), 20000);
            Answer r = send(c, null, null);
            if (r.code() != 200) throw new Status(r.code());
            return r;
        }, r -> {
            if (account() != a) return; // signed out (or in again) meanwhile
            String before = mineShown;
            showMine(r.body());
            if (!Home.keepMine(before, r.body(), mineShown)) return; // the same, or not drawn (not valid)
            try {
                Files.write(mineFile().toPath(), r.body().getBytes(StandardCharsets.UTF_8)); // ~2 KB
            } catch (IOException e) {
                Log.w(TAG, "mine not kept", e);
            }
        }, () -> { }); // the rows shown stay
    }

    // Your rows above the TMDB ones, drawn again only when the answer changed. Focus stays on the same film when it
    // was in them (the card a film page was opened from too), moves into them from the card Home focused at start,
    // and a row below keeps its place at the top.
    private boolean nextUnder; // showMine is drawing Continue browsing: cardView names a series' episode under its poster

    void showMine(String body) {
        if (body.equals(mineShown)) return;
        List<Home.Row> data;
        try {
            data = body.isEmpty() ? List.of() : Home.parse(body);
        } catch (JSONException e) {
            Log.w(TAG, "mine", e);
            return;
        }
        mineShown = body;
        cub = Cub.Mine.parse(body);
        if (comingTab != null) comingTab.setText(comingLabel(cub.comingOut()));
        bell(bellTab);
        View old = page != null ? from : overlay != null ? overlayFrom : homeView().findFocus();
        Object was = old != null && Ui.inside(old, mine) ? old.getTag() : null;
        posters.removeAll(minePosters);
        minePosters.clear();
        // Home's TMDB rows are built once: their badges follow your grades and films started (a film finished
        // mustn't keep its "53m left" for the days the app stays open)
        for (ImageView p : posters) {
            if (!(p instanceof Billboard.Back) && p.getParent() instanceof FrameLayout f
                && Ui.cardOf(p).getTag() instanceof Home.Card c) badges(f, c, null);
        }
        mine.removeAllViews();
        int before = posters.size();
        for (Home.Row row : data) {
            TextView title = ux.text(row.title(), 22, Theme.text());
            // Light preset draws Continue browsing as landscape tiles; full theme keeps portrait posters.
            boolean cont = row.title().equals("Continue browsing");
            boolean tiles = !Theme.hero() && cont;
            LinearLayout line = ux.strip(mine, title, (tiles ? dp(195) : cardW) + gap);
            boolean forYou = row.title().equals("For you");
            if (forYou) { // its why changes with focus: one line, so the rows below never move
                title.setSingleLine();
                title.setEllipsize(TextUtils.TruncateAt.END);
            }
            nextUnder = cont; // only this row is drawn again with /mine: the TMDB rows' cards are made once
            for (Home.Card c : row.cards()) {
                View card = tiles ? continueTile(c, title) : card(c, title);
                String why = forYou ? cub.because().get(Timeline.card(c)) : null;
                if (why != null) because(card, title, why); // one without: the card before it set the title back
                line.addView(card);
            }
            nextUnder = false;
            if (cont) line.addView(historyScreen.historyTile(title));
        }
        minePosters.addAll(posters.subList(before, posters.size()));
        List<Home.Card> tags = new ArrayList<>();
        for (ImageView p : minePosters) tags.add(Ui.cardOf(p).getTag() instanceof Home.Card c ? c : null);
        int at = Home.focusIndex(tags, was, old == null || old == firstCard);
        View target = at < 0 ? null : Ui.cardOf(minePosters.get(at));
        if (History.HISTORY.equals(was)) target = historyScreen.historyTile;
        if (target == null && was != null) target = firstPosterCard();
        if (page != null) {
            if (was != null) from = target; // Back lands there
            else relayout(old); // a row put above it (My list) must not leave Home scrolled to a gap
        } else if (overlay != null) {
            if (target != null) overlayFrom = target; // the sheet's close lands there
            else relayout(old);
        } else if (target != null) {
            target.requestFocus();
        } else if (old != null) { // its row back at the top once laid out (the card's own focus listener)
            scroll.post(() -> {
                if (old.hasFocus() && old.getOnFocusChangeListener() != null) old.getOnFocusChangeListener().onFocusChange(old, true);
            });
        }
    }

    // Home's card `old` (focus is elsewhere, a page or sheet is up) back at the top of Home once laid out: a row above
    // it was drawn, and Home keeps the scroll it had.
    private void relayout(View old) {
        if (old == null || !Ui.inside(old, rows) || old.getOnFocusChangeListener() == null) return;
        scroll.post(() -> old.getOnFocusChangeListener().onFocusChange(old, true));
    }

    File mineFile() {
        return new File(getFilesDir(), "mine.json");
    }

    // A film played here goes to the front of Lampa's history (CUB's, or the device's own), as Lampa puts one
    // there when it plays one: Lampa's Continue browsing and recommendations come from it.
    void addHistory(Home.Card c) {
        Cub.Account a = account();
        async(() -> toHistory(c, a));
    }

    void toHistory(Home.Card c, Cub.Account a) { // off the UI thread
        if (a == null) {
            Workerless.addHistory(c); // kept on the device
            return;
        }
        int code = post("/mine/history/" + c.type() + "/" + c.id(), a, new byte[0], "text/plain");
        if (code != 204) Log.w(TAG, "history: HTTP " + code); // ponytail: lost; Lampa's history misses this one
    }

    // Your data, kept on the device (LocalStore); read once per process, by the screen or by Progress with the app closed.
    static void server(Context c) {
        LocalStore.attach(c);
    }

    // The build's manifest meta-data ("" none).
    static String meta(Context c, String key) {
        try {
            Bundle meta = c.getPackageManager().getApplicationInfo(c.getPackageName(), PackageManager.GET_META_DATA).metaData;
            return meta == null ? "" : meta.getString(key, "");
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    void showError() {
        TextView retry = ux.text("Can't load the home screen. Press OK to try again.", 22, Color.WHITE); // Lang.t in text()
        retry.setPadding(halo, 0, 0, 0);
        retry.setFocusable(true);
        retry.setOnClickListener(v -> {
            rows.removeView(retry);
            loadHome();
        });
        rows.addView(retry);
        retry.requestFocus();
    }

    List<Home.Row> homeRows = List.of(); // the rows Home shows 

    void showRows(List<Home.Row> data) {
        homeRows = data;
        int stride = cardW + gap;
        for (Home.Row row : data) {
            TextView title = ux.text(row.title(), 22, Theme.text());
            LinearLayout line = ux.strip(rows, title, stride);
            for (Home.Card c : row.cards()) line.addView(card(c, title));
            Categories.Cat more = row.cards().isEmpty() ? null : Categories.home(row.title()); // a row that is one TMDB list
            if (more != null) line.addView(ux.moreTile(v -> menus.more(more, row.title(), row.title(), v)));
        }
        firstCard = firstPosterCard();
        if (firstCard != null) firstCard.requestFocus();
    }

    View homeView() {
        return hero.home != null ? hero.home : scroll;
    }

    private View firstPosterCard() {
        for (ImageView p : posters) if (!(p instanceof Billboard.Back)) return Ui.cardOf(p);
        return null;
    }

    // A Home card: Home's poster window loads its poster; focus puts its row at the top.
    View card(Home.Card c, TextView rowTitle) {
        int percent = 0;
        if (Theme.hero()) {
            try {
                percent = Integer.parseInt(cub.percent().getOrDefault(Timeline.card(c), "0"));
            } catch (NumberFormatException e) {
                percent = 0;
            }
        }
        ImageView poster = pix.pic(Theme.CARD * dp, percent);
        poster.setTag(TmdbGuard.has(c.poster()) ? POSTER + c.poster() : null);
        posters.add(poster);
        return homeCard(c, cardView(c, poster), rowTitle);
    }

    // A Continue browsing tile: the backdrop (w780 decoded at half size, 390×219 px, about
    // 170 KB against a poster's 270), how far in as a bar along its bottom, the name, and the time left under it.
    View continueTile(Home.Card c, TextView rowTitle) {
        int w = dp(195), h = dp(110);
        String key = Timeline.card(c);
        int percent;
        try {
            percent = Integer.parseInt(cub.percent().getOrDefault(key, "0"));
        } catch (NumberFormatException e) {
            percent = 0;
        }
        Posters.Pic picture = pix.pic(Theme.CARD * dp, percent);
        picture.setTag(c.backdrop().isEmpty() ? null : TILE + c.backdrop()); // none: the gray stand-in stays
        posters.add(picture);
        FrameLayout frame = new FrameLayout(this);
        frame.addView(picture, w, h);
        String fresh = cub.fresh().get(key);
        if (fresh != null) frame.addView(ux.chip(ux.text(Lang.t("New · ") + fresh, 15, 0xff111111), 0xff21d07a), ux.badge(Gravity.TOP | Gravity.START));
        String left = Timeline.posterLeft(cub.left().get(key)), next = cub.next().get(key); // a series: "S3 E5 · up next"
        return homeCard(c, held(ux.tile(frame, w, h, Theme.CARD * dp, c.name(), next != null ? Timeline.nextShown(next) : left != null ? left : c.year()), c),
            rowTitle);
    }

    // For you: while a card is focused its row says why it is there ("For you · because you loved Up"), the title
    // alone when none is known (or focus left the row).
    void because(View card, TextView rowTitle, String why) {
        View.OnFocusChangeListener was = card.getOnFocusChangeListener();
        card.setOnFocusChangeListener((v, focused) -> {
            rowTitle.setText(Home.forYouTitle(focused ? why : null));
            if (was != null) was.onFocusChange(v, focused);
        });
    }

    // Home's card: focus puts its row at the top; OK opens the film.
    View homeCard(Home.Card c, View card, TextView rowTitle) {
        card.setTag(c); // the same film found again when your rows are drawn again
        card.setOnFocusChangeListener((v, focused) -> {
            if (focused) scroll.scrollTo(0, rowTitle.getTop()); // focused row at the top with its title, like Lampa
            prefetch(c, focused);
        });
        card.setOnClickListener(v -> filmPage.openFilm(c, v, null));
        return card;
    }

    // A film page's Trailer: the YouTube video in SmartTube when installed, else whatever opens YouTube links.
    void playTrailer(String video) {
        String address = Film.trailerUrl(video);
        if (address == null) return;
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(address));
        try {
            startActivity(new Intent(i).setPackage("org.smarttube.stable"));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(i);
            } catch (ActivityNotFoundException none) {
                Toast.makeText(this, Lang.t("No app here plays YouTube videos (SmartTube does)."), Toast.LENGTH_LONG).show();
            }
        }
    }

    // OK held on a title's card: its Favorites and marks (the owner's ask, 2026-12-29).
    private View held(View card, Home.Card c) {
        if (c.id() > 0) card.setOnLongClickListener(v -> { // not YummyAnime's dice
            filmPage.favoritesSheet(c, true);
            return true;
        });
        return card;
    }

    View cardView(Home.Card c, ImageView poster) {
        return cardView(c, poster, null);
    }

    // The poster with the score badge, the name and year under it. Top left, the first there is: "New · S3 E5" when a
    // new episode is out, a voice result's "97%" (how sure it is the one), your grade (Lampa's tag: you watched it).
    // Top right: a started film's time left, a started series' episodes left. One badge a corner (a 150 dp poster: more hides the picture); a graded
    // film has no time left (TMDB's card), so the two top ones rarely meet.
    View cardView(Home.Card c, ImageView poster, String sure) {
        FrameLayout frame = new FrameLayout(this);
        frame.addView(poster, cardW, cardH);
        badges(frame, c, sure);
        String next = nextUnder ? cub.next().get(Timeline.card(c)) : null; // Continue's series: "S1 E4 · 12m left"
        View tile = ux.tile(frame, cardW, cardH, Theme.CARD * dp, c.name(), next != null ? Timeline.nextShown(next) : c.year());
        if (next == null) {
            ((ViewGroup) tile).getChildAt(2).setTag(YEAR_LINE);
            if (Theme.hero()) seasonChip(frame, c);
        }
        return held(tile, c);
    }

    // A poster's badges (all its frame holds but the picture), again when /mine changes them (showMine): each corner's
    // chip is changed where it sits, so a /mine that changes nothing on a card touches none of its views (taking them
    // all off and making them again laid the whole Home out again, for each of its 160 cards).
    void badges(FrameLayout frame, Home.Card c, String sure) {
        String key = Timeline.card(c);
        String fresh = cub.fresh().get(key);
        String[] grade = fresh == null && sure == null ? Cub.posterGrade(cub.grades().get(key)) : null;
        if (fresh != null) chip(frame, Gravity.TOP | Gravity.START, Lang.t("New · ") + fresh, 0xff111111, 0xff21d07a);
        else if (sure != null) chip(frame, Gravity.TOP | Gravity.START, sure, Color.WHITE, 0xcc000000);
        else if (grade != null) { // GRADES' own colors (CubTest checks each)
            chip(frame, Gravity.TOP | Gravity.START, grade[1], Color.parseColor(grade[2]), 0xcc000000);
        } else chip(frame, Gravity.TOP | Gravity.START, null, 0, 0);
        chip(frame, Gravity.TOP | Gravity.END, Timeline.posterLeft(cub.left().get(key)), Color.WHITE, 0xcc000000);
        int score = c.score();
        if (Theme.hero()) {
            CharSequence vote = null;
            if (score > 0) {
                SpannableStringBuilder sb = new SpannableStringBuilder("★ ");
                sb.setSpan(new ForegroundColorSpan(Theme.accent()), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.append(Home.voteText(score));
                vote = sb;
            }
            chip(frame, Gravity.BOTTOM | Gravity.END, vote, Home.voteColor(score), 0xd105060a);
        } else {
            chip(frame, Gravity.BOTTOM | Gravity.END, score > 0 ? String.valueOf(score) : null, Home.scoreColor(score),
                0xcc000000);
        }
        if (Theme.hero()) {
            extra.posterChip(frame, c);
        }
    }

    // A series' season (seasons.js "S2 5/10" amber, "S1 ✓" teal) in the line under its name, after the year, once
    // known: the owner's choice, on the poster it covered the score. Continue's "S1 E4 · 12m left" line keeps its own.
    void seasonChip(FrameLayout frame, Home.Card c) {
        if (!(frame.getParent() instanceof View ring) || !(ring.getParent() instanceof ViewGroup tile)) return;
        // CUB's rows are Russian in any interface language (Lampa hides its Anime menu for that): TMDB's name in it
        String name = seasons.name(c);
        if (name != null && tile.getChildAt(1) instanceof TextView title && !TextUtils.equals(title.getText(), name)) title.setText(name);
        if (!(tile.getChildAt(2) instanceof TextView sub) || sub.getTag() != YEAR_LINE) return;
        String label = seasons.label(c);
        if (label == null) return;
        SpannableStringBuilder line = new SpannableStringBuilder(c.year().isEmpty() ? "" : c.year() + " · ");
        int from = line.length();
        line.append(label);
        int color = label.endsWith("\u2713") ? 0xff3da18d : 0xffffc107;
        line.setSpan(new ForegroundColorSpan(color), from, line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (!TextUtils.equals(sub.getText(), line)) sub.setText(line);
    }

    static final Object YEAR_LINE = new Object(); // the tag of a card's year line, the one a season joins

    // The chip in one corner of a frame: text null takes it off, else it is made or changed in place (its background's
    // color is its tag).
    void chip(FrameLayout frame, int gravity, CharSequence text, int color, int background) {
        TextView chip = null;
        for (int i = 1; i < frame.getChildCount() && chip == null; i++) {
            View v = frame.getChildAt(i);
            if (((FrameLayout.LayoutParams) v.getLayoutParams()).gravity == gravity) chip = (TextView) v;
        }
        if (text == null) {
            if (chip != null) frame.removeView(chip);
            return;
        }
        if (chip == null) {
            TextView t = ux.text(text, Theme.hero() ? 11 : 15, color);
            if (Theme.hero()) t.setTypeface(Typeface.DEFAULT_BOLD);
            chip = ux.chip(t, background);
            chip.setTag(background);
            frame.addView(chip, ux.badge(gravity));
            return;
        }
        if (!TextUtils.equals(chip.getText(), text)) chip.setText(text);
        if (chip.getCurrentTextColor() != color) chip.setTextColor(color);
        if (!Integer.valueOf(background).equals(chip.getTag())) {
            chip.setTag(background);
            ((GradientDrawable) chip.getBackground()).setColor(background);
        }
    }

    // Focus resting on a card (Home's, Search's) for 0.5 s: its /card (~1.5 KB; cold 0.2-0.9 s, from the disk
    // 24-32 ms) goes to the disk cache (bytes only, no decode, no RAM), and after 1 s more of rest its backdrop
    // (~300 KB: TLS, then the cache's write; the preload thread's 2.3 s of 13 s CPU in the log, and most of those films
    // are never opened), so OK shows the whole page at once. A film's /card is in the disk cache a day: a film costs
    // one MDBList lookup a day (1,000 allowed).
    // ponytail: OK pressed mid-download fetches it twice; share the download if that shows up
    void prefetch(Home.Card c, boolean focused) {
        ui.removeCallbacks(prefetch);
        ui.removeCallbacks(prefetchBackdrop);
        backdropPending = false;
        if (!focused || Film.url(c).equals(prefetched)) return; // not again after Back
        prefetch = () -> {
            prefetched = Film.url(c);
            background.execute(() -> {
                try {
                    cache(Film.url(c));
                } catch (IOException e) {
                    // OK will try again
                }
            });
        };
        ui.postDelayed(prefetch, 500);
        if (!TmdbGuard.has(c.backdrop()) || !backdrops()) return;
        prefetchBackdrop = () -> {
            backdropPending = false;
            background.execute(() -> {
                try {
                    cache(BACKDROP + c.backdrop());
                    Log.i(TAG, "preloaded backdrop " + c.backdrop());
                } catch (IOException e) {
                    // OK will try again
                }
            });
        };
        ui.postDelayed(prefetchBackdrop, 1500);
        backdropPending = true;
    }

    // A page (a film, the settings) takes Home's place in the same window. Home's views stay, so Back is instant
    // and lands on from.
    void openPage(View from) {
        pix.trim(posters, false, true);
        page = new FrameLayout(this);
        if (soft || !Theme.hero()) page.setBackgroundColor(SURFACE); // else the window's Ground shows where no backdrop is
        pageBackdrop = new ImageView(this);
        pageBackdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        page.addView(pageBackdrop, -1, -1); // dimmed and faded once when it loads (showBackdrop), no overlay
        this.from = from;
        setContentView(page);
    }

    // Whether this level is still on the page (on top or under it): loaders check it before drawing.
    // A screen of the sources, opened once they are all there: they are plugins, started after the first frame (PluginStore.load).
    void withSources(Runnable open) {
        if (PluginStore.loaded) {
            open.run();
            return;
        }
        if (asking) return;
        asking = true;
        View level = pageTop;
        Toast.makeText(this, Lang.t("Loading…"), Toast.LENGTH_SHORT).show();
        thread("plugins", () -> {
            try {
                PluginStore.load(this);
            } finally {
                ui.post(() -> {
                    asking = false;
                    if (!isDestroyed() && pageTop == level) open.run(); // else the user went elsewhere
                });
            }
        });
    }

    boolean alive(View level) {
        return level == pageTop || levels.stream().anyMatch(l -> l.view() == level);
    }


    // Our DDD fork's report while it plays (return_progress: every 30 s, on pause, when it leaves the screen), saved
    // like its answer above. The answer comes only when DDD closes: the projector powers the stick by USB, and
    // switching it off mid-film lost the whole evening's position. Now 30 s at most.
    // Only the device's own point: Home's rows and marks catch up from /mine when the app is back.
    public static class Progress extends BroadcastReceiver {
        // Reports still being sent (endBehindPlayer waits for them; a receiver of this process, so static)
        static final AtomicInteger SENDING = new AtomicInteger();

        @Override
        public void onReceive(Context context, Intent data) {
            Timeline.Playing started = Timeline.Playing.fromJson(
                context.getSharedPreferences("playing", MODE_PRIVATE).getString("now", ""));
            // Only about the address playing: TorBox's own link is signed, so another app can't know it
            String at = data.getDataString();
            SharedPreferences now = context.getSharedPreferences("playing", MODE_PRIVATE);
            if (started == null || !started.reports(at, now.getString("url", ""))) return;
            Timeline.Playing p = started.at(at);
            long[] t = p.saved(data.getLongExtra("position", 0), data.getLongExtra("duration", 0), false);
            if (t == null) return;
            server(context);
            byte[] json = p.body(t, null).getBytes(StandardCharsets.UTF_8);
            PendingResult done = goAsync(); // ~10 s for the request before Android counts it hung
            SENDING.incrementAndGet(); // endBehindPlayer waits for it
            new Thread(() -> {
                try {
                    HttpURLConnection c = open("/timeline", 8000);
                    c.setConnectTimeout(5000);
                    int code = send(c, json, "application/json").code();
                    if (code != 204) Log.w(TAG, "progress: HTTP " + code);
                } catch (IOException e) {
                    Log.w(TAG, "progress", e); // the next report, 30 s on, tries again
                } finally {
                    SENDING.decrementAndGet();
                    done.finish();
                }
            }).start();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        playback.result(request, result, data);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        // Where the page is: the top film, and its source list when that is above it (levels: top first)
        if (pageTop != null && FilmPage.where(pageTop, out)) return;
        for (Level l : levels) if (FilmPage.where(l.view(), out)) return;
    }

    // A route the app answers itself (Workerless, TorBoxDirect): its status and body. Never cached.
    Answer ask(String path, byte[] json) throws IOException {
        return ask(path, json, "application/json");
    }

    Answer ask(String path, byte[] body, String type) throws IOException {
        return send(open(path, 30000), body, type); // TorBox can take a while
    }

    // A new episode in your voice (the owner's ask, 2026-12-09): the source this series was last played from on
    // this device is asked for the episode, and its voices for the one kept. The device's own, not synced: another
    // device plays another source. A TorBox release has no voice to ask for.
    private void inVoice(Film f, Home.Card c) {
        int[] ep = Workerless.freshEpisode(c);
        Timeline.Last last = Timeline.Last.of(kept("last").getString(Timeline.card(c), ""));
        if (ep == null || last == null || !last.hash().startsWith(Playback.ONLINE)) return;
        String source = last.hash().substring(Playback.ONLINE.length());
        PluginStore.load(this); // it may be a plugin's, and this runs at start
        for (Online.Provider p : Online.all()) {
            if (!p.name().equals(source)) continue;
            Runnable ask = () -> {
                List<String> voices = new ArrayList<>();
                for (Online.Row r : p.find(f, c, ep[0], ep[1])) voices.add(r.voice());
                if (LocalMine.inVoice(voices, last.name())) Workerless.voiced(c, ep[0], ep[1], last.name());
            };
            if (p instanceof PluginSource) async(p, ask); // not waited for on this thread: the mark shows the next time
            else ask.run();
        }
    }

    // Schedule: the month's calendar of the series you watch (Schedule).
    void openComing(View from) {
        Schedule.show(this, from);
    }

    // Search: a keyboard (EN or RU) on the left, the results on the right while typing;
    // /search is asked 0.3 s after the last key, and one letter already finds well-known titles. Before typing, the last
    // searches. OK on a result opens it on top (that search is remembered); Back returns here.
    void openSearch(View from) {
        openPage(from);
        new SearchScreen(this).show();
    }

    // ≡ on a Home poster (fewer presses to play, for no memory): the film's sheet, no page
    // opened, no backdrop. A film: ▶ Play (Play picks' release, Settings), its Sources; a series: its episodes from
    // the one to go on with. Then the page, My list, the grade (the bar under the row), the mark, and Settings. Its
    // /card and first sources mostly come from the disk (the poster's prefetch).
    void quick(Home.Card c, View card) {
        boolean series = c.type().equals("tv");
        String key = Timeline.card(c);
        LinearLayout list = ux.sheet(c.name(), c.year(), null);
        // the subtitle sits in the panel in the hero theme (Ui.sheet), in the list otherwise
        TextView sub = (TextView) (Theme.hero() ? (LinearLayout) list.getParent().getParent() : list).getChildAt(1);
        Film[] film = new Film[1];
        Sources.Source[] best = new Sources.Source[1];
        TextView playLine = null, sourcesLine = null;
        if (series) {
            String next = cub.next().get(key);
            list.addView(ux.sheetRow("▶  Episodes", Timeline.nextShown(next), null, v -> {
                if (film[0] == null) return;
                if (!film[0].watchable(true)) { // no season to open: Episodes shows the first
                    Toast.makeText(this, Lang.t("No episodes out yet."), Toast.LENGTH_SHORT).show();
                    return;
                }
                closeOverlay();
                openPage(card);
                filmPage.loadMarks(film[0]);
                new Episodes(this, film[0], c, Cub.episode(next)).show();
            }));
        } else {
            LinearLayout play = ux.sheetRow("▶  Play", picks() ? "Finding a source…" : "The sources list", null, v -> {
                if (film[0] == null) return;
                closeOverlay();
                if (best[0] != null) {
                    playback.play(film[0], c, 0, 0, best[0].hash(), best[0].fileIdx(), best[0].title(), null);
                } else {
                    openPage(card);
                    sourcesScreen.showSources(film[0], c, 0, 0, null, false);
                }
            });
            LinearLayout sources = ux.sheetRow("Sources", shownLangs(), null, v -> {
                if (film[0] == null) return;
                closeOverlay();
                openPage(card);
                sourcesScreen.showSources(film[0], c, 0, 0, null, false);
            });
            list.addView(play);
            list.addView(sources);
            playLine = (TextView) play.getChildAt(1);
            sourcesLine = (TextView) sources.getChildAt(1);
        }
        list.addView(ux.sheetRow("Film page", null, null, v -> {
            closeOverlay();
            filmPage.openFilm(c, card, null);
        }));
        if (account() != null) {
            list.addView(ux.divider());
            list.addView(ux.sheetRow("Favorites", null, null, v -> { // Lampa's bookmark menu
                filmPage.favoritesSheet(c, false); // Mark is the next row
                overlayBack = () -> quick(c, card);
            }));
            String marked = Cub.markName(cub.marks().get(key));
            list.addView(ux.sheetRow("Mark", null, marked == null ? "None" : marked, v -> {
                filmPage.marksSheet(c, null);
                overlayBack = () -> quick(c, card);
            }));
        }
        list.addView(ux.divider());
        list.addView(ux.sheetRow("⚙  Settings", null, null, v -> {
            settingsScreen.showSettings();
            overlayBack = () -> quick(c, card);
        }));
        View panel = overlay;
        TextView playing = playLine, listing = sourcesLine;
        boolean picks = picks();
        async(() -> {
            try {
                Film f = Film.parse(new String(read(Film.url(c)), StandardCharsets.UTF_8));
                String ends = Film.endsAt(f.runtime(), LocalTime.now());
                ui.post(() -> {
                    if (overlay != panel) return;
                    film[0] = f;
                    sub.setText(series || f.runtime() == 0 ? f.line() : c.year() + " · " + Film.length(f.runtime()) + " · " + ends);
                });
                if (series || f.imdb().isEmpty()) return;
                Sources.Page p = Sources.parse(new String(read(Sources.url(f.imdb(), 0, 0, langs(), 0)),
                    StandardCharsets.UTF_8));
                Sources.Source s = Sources.best(p.streams());
                ui.post(() -> {
                    if (overlay != panel) return;
                    if (picks) {
                        best[0] = s;
                        playing.setText(s != null ? Sources.playsText(s, langs()) : Lang.t("Nothing cached: OK lists the sources"));
                    }
                    listing.setText(Lang.f("{n} found", "n", String.valueOf(p.total())) + " · " + Lang.t(shownLangs()));
                });
            } catch (Exception e) {
                Log.w(TAG, "quick " + c.id(), e);
                ui.post(() -> {
                    if (overlay == panel && playing != null && best[0] == null) playing.setText(Lang.t("The sources list"));
                });
            }
        });
    }

    // The CUB account signed in (files/cub), or null. Read once; signing in or out sets it.
    Cub.Account account() {
        if (cubAccount == null) {
            try {
                cubAccount = Optional.ofNullable(Cub.Account.of(new String(Files.readAllBytes(cubFile().toPath()),
                    StandardCharsets.UTF_8)));
            } catch (IOException e) {
                cubAccount = Optional.empty(); // never signed in
            }
        }
        return cubAccount.orElse(null);
    }

    // The account signed in or switched to a profile: in files/cub (private to the app) and in memory.
    void saveAccount(Cub.Account a) throws IOException {
        Files.write(cubFile().toPath(), a.save().getBytes(StandardCharsets.UTF_8));
        cubAccount = Optional.of(a);
    }

    File cubFile() {
        return new File(getFilesDir(), "cub");
    }

    // Settings → Background: the film's backdrop behind Home's billboard and the film page (on unless turned off).
    boolean backdrops() {
        return settings().getBoolean("background", true);
    }

    // What a row needs under the billboard: its title, the poster and a two-line name with its line under it (~120 dp)
    int rowH() {
        return cardH + dp(120);
    }

    boolean software() {
        return settings().getBoolean("software", false); // GPU unless the user chose software
    }

    // What is kept of the titles played ("last", "tracks").
    SharedPreferences kept(String file) {
        return getSharedPreferences(file, MODE_PRIVATE);
    }

    SharedPreferences settings() {
        return getSharedPreferences("settings", MODE_PRIVATE);
    }

    // Settings → Country (ISO code, "": off): Home's Netflix rows
    String country() {
        return settings().getString("country", "");
    }

    String homeUrl() {
        return Home.url(country());
    }

    String langs() {
        return settings().getString("langs", ""); // "": all languages
    }

    // The audio languages by name, "Russian or Ukrainian" (Coming up); null: any language, or English among them
    String audioNames() {
        List<String> codes = Sources.codes(langs());
        if (codes.isEmpty() || codes.contains("EN")) return null;
        return codes.stream().map(c -> Lang.t(Settings.language(c))).distinct().collect(java.util.stream.Collectors.joining(Lang.t(" or ")));
    }

    // "RU, UA", "all languages"
    String shownLangs() {
        return langs().isEmpty() ? "all languages" : langs().replace(",", ", ");
    }

    // Settings → Play picks: Best cached (true, the default) or Ask each time.
    boolean picks() {
        return settings().getBoolean("picks", true);
    }

    void setLangs(String langs) {
        settings().edit().putString("langs", langs).apply();
        ui.removeCallbacks(langsChanged); // Coming up's "out" follows them: /mine again once the toggling stops
        ui.postDelayed(langsChanged, 2000);
    }

    final Runnable langsChanged = this::loadMine;

    // A new level on the film page: a title over a scrolling list, on the page's plain background.
    LinearLayout pushList(String title) {
        return pushList(title, List.of(), new ScrollView(this));
    }

    // pics: the page's posters, loaded and dropped by the poster window (History's grid); sv: the page's own scroller
    LinearLayout pushList(String title, List<ImageView> pics, ScrollView sv) {
        sv.setSmoothScrollingEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        // a TV's overscan margin; a phone's narrow screen (LampaX Mobile's source list) keeps its width for the rows
        int side = getResources().getConfiguration().screenWidthDp < 600 ? dp(12) : dp(60);
        list.setPadding(side, dp(36), side, dp(36));
        TextView head = ux.text(title, 24, Color.WHITE);
        head.setTypeface(medium);
        head.setPadding(0, 0, 0, dp(12));
        list.addView(head);
        sv.addView(list);
        pushLevel(sv, "", pics, false);
        list.post(() -> {
            if (list.getChildCount() > 1 && list.findFocus() == null) list.getChildAt(1).requestFocus();
        });
        return list;
    }

    // A new level on top of the page; the one shown goes under it with its focus. Only a film shows its backdrop:
    // under another level it is dropped (1.8 MB + its texture). Under a list (Watch) a film keeps the pictures on
    // the screen, so Back shows them at once; under another film it keeps none, so films stacked deep cost views,
    // not bitmaps. Back gets the rest from the disk cache.
    // load: false when a source list covers it at once (a restore): no backdrop downloaded and decoded for nothing.
    void pushLevel(View top, String backdrop, List<ImageView> pics, boolean load) {
        if (pageTop != null) {
            pix.trim(pictures, !pics.isEmpty()); // pictures: a film goes on top
            levels.push(new Level(pageTop, pageTop.findFocus(), pageBackdropPath, pictures));
            page.removeView(pageTop);
        }
        show(top, backdrop, pics);
        if (load) filmPage.showBackdrop(System.currentTimeMillis()); // from the network the first time
    }

    // Back to the level below, with its focus. backdrop: false when another list goes on top at once (no decode
    // for nothing).
    boolean popLevel(boolean backdrop) {
        if (levels.isEmpty()) return false;
        Level below = levels.pop();
        page.removeView(pageTop);
        show(below.view(), below.backdrop(), below.pictures());
        if (backdrop) filmPage.showBackdrop(System.currentTimeMillis()); // from the disk cache
        pix.collectSoon(); // the level left
        // its focus when it went under; else one set on it since (levels pushed in one go: Continue, a restore);
        // else its first row
        View focus = below.focus() != null ? below.focus() : below.view().findFocus();
        (focus != null ? focus : below.view()).requestFocus();
        settingsScreen.settingsAgain(); // back on the Settings tab from signing in
        return true;
    }

    // Back: the level below, else Home.
    void back() {
        if (popLevel(true)) return;
        if (sourcesOnly) { // opened by LampaX Mobile's Torrents button: Back goes back to Lampa, no Home here
            finish();
            return;
        }
        closePage();
        setContentView(homeView());
        if (from != null) {
            from.requestFocus();
            Drive.sync(this, null); // back on Home: what the other devices played meanwhile (loadHome syncs too)
        } else loadHome(); // after a restore: Home now (~0.3 s from the disk cache), its first card focused
    }

    // A side sheet or the grade bar: an opaque panel over the screen shown, which stays as
    // it is under it: no level pushed, nothing dimmed, no backdrop dropped and decoded again on Back. The arrows
    // never leave it (trapped()) and the screen under it takes no focus meanwhile (a source list loading under
    // Settings would). One at a time: a new one replaces it. Back closes it; closed runs then.
    void showOverlay(ViewGroup panel, FrameLayout.LayoutParams lp, Runnable closed) {
        closeOverlay();
        overlayBack = null; // set by its opener after this
        FrameLayout root = findViewById(android.R.id.content);
        ViewGroup under = (ViewGroup) root.getChildAt(0);
        overlayFrom = root.findFocus();
        overlayWas = under.getDescendantFocusability();
        root.addView(panel, lp);
        overlay = panel;
        overlayClosed = closed;
        panel.post(() -> { // after the caller's rows
            if (overlay == panel && !panel.hasFocus()) panel.requestFocus();
        });
        under.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
    }

    // False when none is open.
    boolean closeOverlay() {
        if (overlay == null) return false;
        overlayBack = null; // closed by a pick: no way back
        FrameLayout root = findViewById(android.R.id.content);
        root.removeView(overlay);
        overlay = null;
        ViewGroup under = (ViewGroup) root.getChildAt(0);
        under.setDescendantFocusability(overlayWas);
        if (overlayFrom != null && overlayFrom.isAttachedToWindow()) overlayFrom.requestFocus();
        else under.requestFocus();
        overlayFrom = null;
        Runnable r = overlayClosed;
        overlayClosed = null;
        if (r != null) r.run();
        settingsScreen.settingsAgain(); // a sub-sheet of the Settings tab: a value may have changed
        return true;
    }

    // The level shown; its pictures load as the layout pass after this calls updateWindow.
    void show(View top, String backdrop, List<ImageView> pics) {
        page.addView(top, -1, -1);
        pageTop = top;
        pageBackdropPath = backdrop;
        var old = pageBackdrop.getDrawable(); // the level left: its backdrop's texture goes now
        pageBackdrop.setImageDrawable(null);
        Posters.free(old);
        pictures = pics;
        shown++;
    }

    // The tabs on one glass pill, centered, the one shown lit: on Home, and on top of Search, Coming up and Settings
    // (tabs, not screens over Home). OK on another one switches to it.
    FrameLayout tabBar(String here) {
        LinearLayout tabs = new LinearLayout(this);
        int p4 = dp(4);
        tabs.setPadding(p4, p4, p4, p4);
        tabs.setBackground(Theme.hero() ? ux.shape(Theme.PANEL * dp, 0xa00a0c12, Theme.edge())
            : ux.shape(pill, 0x14ffffff, Theme.edge()));
        for (String name : List.of("Home", "Search", "Settings")) { // no Coming up (the owner's call, 2026-12-08)
            TextView t = ux.tab(name, name.equals(here), v -> goTab(name, v));
            if (name.equals("Coming up")) t.setText(comingLabel(cub.comingOut()));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            if (tabs.getChildCount() > 0) lp.setMarginStart(p4);
            tabs.addView(t, lp);
            if (here.equals("Home")) homeTabs.put(name, t);
            if (name.equals(here)) tabs.setTag(t); // focused when the page has nothing else to focus
            if (name.equals("Search")) tabs.addView(updater.button(), lp);
        }
        // Left and Right stay in the bar (the tabs, then What's new at its right end), as a row's cards (line())
        FrameLayout bar = new FrameLayout(this) {
            @Override
            public View focusSearch(View focused, int direction) {
                View next = super.focusSearch(focused, direction);
                boolean sideways = direction == FOCUS_LEFT || direction == FOCUS_RIGHT;
                return sideways && (next == null || !Ui.inside(next, this)) ? focused : next;
            }
        };
        bar.addView(tabs, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL));
        TextView bell = ux.tab("", false, null);
        bell.setOnClickListener(v -> bellSheet(bell));
        bell.setBackground(ux.glass(pill, 0x14ffffff, 0x26ffffff));
        bell(bell);
        bar.addView(bell, new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL));
        View menuIcon = hero.menuIcon(); // a finger's way to the side menu, as on the billboard's head bar (after the bell: Home finds it as child 1)
        if (menuIcon != null) bar.addView(menuIcon, new FrameLayout.LayoutParams(menuIcon.getLayoutParams().width,
            menuIcon.getLayoutParams().height, Gravity.START | Gravity.CENTER_VERTICAL));
        return bar;
    }

    // What's new's pill: "New  3" with what came since you last looked,
    // "New" with nothing since; gone while there is nothing at all.
    void bell(TextView b) {
        if (b == null) return;
        long seen = settings().getLong("bell_seen", 0);
        long fresh = cub.news().stream().filter(n -> n.t() > seen).count();
        SpannableStringBuilder s = new SpannableStringBuilder(Lang.t("New"));
        if (fresh > 0) {
            s.append("  ");
            int from = s.length();
            s.append(String.valueOf(fresh));
            s.setSpan(new Ui.Tint(Home.GREEN, 0xff0a7d3e), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        b.setText(s);
        b.setVisibility(cub.news().isEmpty() ? View.GONE : View.VISIBLE);
    }

    // What's new: episodes out in your audio languages and films the people you follow announced, newest first; the
    // ones since you last looked over a line, the others dimmed under it. Opening it is looking: the count goes. OK
    // opens the film or series (the list comes with /mine: nothing runs in the background).
    void bellSheet(TextView from) {
        long seen = settings().getLong("bell_seen", 0);
        long fresh = cub.news().stream().filter(n -> n.t() > seen).count();
        LinearLayout list = ux.sheet("What's new", fresh == 0 ? "Nothing since you last looked"
            : Lang.f("{n} since you last looked", "n", String.valueOf(fresh)), null);
        LocalDate today = LocalDate.now();
        ZoneId zone = ZoneId.systemDefault();
        boolean ruled = false;
        for (Cub.News n : cub.news()) {
            boolean old = n.t() <= seen;
            if (old && !ruled && fresh > 0) {
                list.addView(ux.divider());
                ruled = true;
            }
            SpannableStringBuilder end = new SpannableStringBuilder(Cub.ago(LocalDateTime.ofInstant(Instant.ofEpochMilli(n.t()),
                zone), today));
            end.setSpan(new Ui.Tint(0xff9a9a9a, 0xff4a4a4a), 0, end.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            // the device's own head ends with the episode ("Signal · S2 E1"): its letters in the interface language
            int dot = n.head().lastIndexOf(" · ");
            String head = dot < 0 ? n.head() : n.head().substring(0, dot + 3) + Timeline.nextShown(n.head().substring(dot + 3));
            int voice = n.line().indexOf(" · "); // "Out in your voice · LostFilm": the voice's name stays
            String line = voice < 0 ? Lang.t(n.line()) : Lang.t(n.line().substring(0, voice)) + n.line().substring(voice);
            LinearLayout r = ux.sheetRow(head, line, end, v -> {
                closeOverlay();
                if (page == null) filmPage.openFilm(n.card(), from, null);
                else filmPage.showFilm(n.card(), null);
            });
            if (old) r.setAlpha(0.6f);
            list.addView(r);
        }
        settings().edit().putLong("bell_seen", System.currentTimeMillis()).apply();
        bell(from);
        if (from != bellTab) bell(bellTab);
    }

    static CharSequence comingLabel(long out) {
        SpannableStringBuilder coming = new SpannableStringBuilder(Lang.t("Coming up"));
        if (out > 0) {
            coming.append("  ");
            int from = coming.length();
            coming.append(String.valueOf(out));
            coming.setSpan(new Ui.Tint(Home.GREEN, 0xff0a7d3e), from, coming.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return coming;
    }

    // A tab: its page in place of the one shown (Back from it: Home, on that tab). Home's Home: down to the rows.
    void goTab(String name, View tab) {
        if (page == null && name.equals("Home")) {
            View down = tab.focusSearch(View.FOCUS_DOWN);
            if (down != null) down.requestFocus();
            return;
        }
        if (page != null) {
            boolean restored = from == null; // a page restored after process death: no Home under it yet
            closePage();
            setContentView(homeView());
            if (restored) loadHome();
            else Drive.sync(this, null); // back on Home, as back() does
        }
        TextView at = homeTabs.get(name);
        switch (name) {
            case "Search" -> openSearch(at);
            case "Coming up" -> openComing(at);
            case "Settings" -> settingsScreen.openSettings(at);
            default -> at.requestFocus();
        }
    }

    // A tab's page (Search draws its own): the tab bar, then what the tab shows, all scrolling. Nothing to focus in
    // it: the tab.
    LinearLayout tabPage(String here) {
        ScrollView sv = new ScrollView(this);
        sv.setSmoothScrollingEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(60), dp(24), dp(60), dp(36)); // Home's bar's place
        View head = null;
        if (Theme.hero()) { // the head bar carries the title and the way to Search and Settings
            list.setPadding(dp(60), hero.headH() + dp(8), dp(60), dp(36));
            sv.setBackground(hero.ground());
            head = hero.head(sv, here.equals("Coming up") ? "Schedule" : here);
        }
        FrameLayout bar = head == null ? tabBar(here) : null;
        if (bar != null) {
            bar.setPadding(0, 0, 0, dp(24));
            list.addView(bar);
        }
        sv.addView(list);
        pushLevel(sv, "", List.of(), false);
        View fallback = head;
        list.post(() -> {
            if (list.findFocus() == null) (fallback != null ? fallback : (View) bar.getChildAt(0).getTag()).requestFocus();
        });
        return list;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // Light: Up where nothing is above (a list's first row, Where to watch's column) goes to the page's tab pill
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP && !Theme.hero() && page != null && overlay == null) {
            View f = page.findFocus(), bar = hero.bar(pageTop);
            if (f != null && bar instanceof ViewGroup g && !Ui.inside(f, g)) {
                View up = f.focusSearch(View.FOCUS_UP);
                if ((up == null || up == f) && bar.requestFocus()) return true;
            }
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) { // ≡ on the remote: the settings sheet, over whatever is shown
            // not held down, not over a sheet or the grade bar (Settings itself; the language picker's close
            // reloads the sources), not while a link comes (DDD would start over Settings and come back to it)
            if (event.getRepeatCount() == 0 && overlay == null && !asking) {
                View on = page == null ? homeView().findFocus() : page.findFocus(); // ≡ on a Home poster: its own sheet
                if (page == null && on != null && on.getTag() instanceof Home.Card c) quick(c, on);
                else if (on != null && on.getTag() instanceof Cub.Played p) historyScreen.historySheet(p); // on a History row
                else settingsScreen.menu(); // the settings sheet, unless the tab is the screen
            }
            return true;
        }
        Runnable up = overlayBack;
        if (keyCode == KeyEvent.KEYCODE_BACK && event.getRepeatCount() > 0 && overlay != null) return true; // one sheet a press
        if (keyCode == KeyEvent.KEYCODE_BACK && closeOverlay()) {
            if (up != null) up.run();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && event.getRepeatCount() == 0 && page != null && overlay == null
            && hero.leftEdge(page.findFocus())) { // Left at a page's left edge: the side menu (every preset)
            hero.openMenu();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && page == null && Theme.hero()) {
            if (event.getRepeatCount() == 0) hero.exitSheet(true); // held down it would go straight through
            return true;
        }
        if (keyCode != KeyEvent.KEYCODE_BACK || page == null) return super.onKeyDown(keyCode, event);
        back();
        return true;
    }

    // The page, its levels and its backdrop go with these; loaders still running see page != theirs and stop.
    void closePage() {
        page = null;
        restoring = false; // Back during a restore: its /card answer finds no page
        pageTop = null;
        if (pageBackdrop != null) Posters.free(pageBackdrop.getDrawable());
        pageBackdrop = null;
        levels.clear();
        if (preload != null) preload.cancel(true); // not started yet: no Torrentio and TorBox for nothing
        preload = null;
        pictures = List.of();
        shown++;
        pix.collectSoon(); // the page's bitmaps
    }

    // Settings → Background color: the ground picked (Grounds), as a drawable
    Drawable ground() {
        return new Ground(Grounds.of(settings().getString("ground", null)));
    }

    // The ground where no backdrop is (Settings → Background off, a film without one): not a flat black but a dark
    // gradient (the owner's ask, 2026-12-09): the color's glow right of the middle, its second one from the bottom
    // right, bg() on the left and at the bottom, where the backdrops fade to. The window's background, so it costs no
    // layer of its own: baked once at an eighth of the screen, drawn scaled (smooth gradients stay smooth).
    static final class Ground extends Drawable {
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Grounds.Ground colors;
        private Bitmap baked;

        Ground(Grounds.Ground colors) {
            this.colors = colors;
        }

        @Override
        public void onBoundsChange(Rect b) {
            int w = Math.max(1, b.width() / 8), h = Math.max(1, b.height() / 8);
            try {
                Bitmap g = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(g);
                Paint p = new Paint(Paint.DITHER_FLAG);
                c.drawColor(Theme.bg());
                // under the head bar's own dark fade, not in it: a glow at the very top drew an edge where the fade ends
                if (colors.glow() != 0) {
                    p.setShader(new RadialGradient(w * 0.75f, h * 0.38f, w * 0.7f, colors.glow(), Theme.bg() & 0xffffff, Shader.TileMode.CLAMP));
                    c.drawRect(0, 0, w, h, p);
                }
                if (colors.second() != 0) {
                    p.setShader(new RadialGradient(w * 1.0f, h * 0.85f, w * 0.45f, colors.second(), colors.second() & 0xffffff,
                        Shader.TileMode.CLAMP));
                    c.drawRect(0, 0, w, h, p);
                }
                p.setShader(new LinearGradient(0, h, 0, h * 0.55f, Theme.bg(), Theme.bg() & 0xffffff, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
                if (baked != null) baked.recycle();
                baked = g;
            } catch (OutOfMemoryError e) {
                baked = null; // the flat ground below
            }
        }

        @Override
        public void draw(Canvas c) {
            if (baked != null) c.drawBitmap(baked, null, getBounds(), paint);
            else c.drawColor(Theme.bg());
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            paint.setColorFilter(filter);
        }

        @Override
        @SuppressWarnings("deprecation") // Drawable's own: nothing draws through it
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }
}
