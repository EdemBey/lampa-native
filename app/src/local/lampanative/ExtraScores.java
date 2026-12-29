package local.lampanative;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.util.Log;
import android.view.View;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.view.Gravity;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The scores next to TMDB's: КП and IMDb (KpRatings, with the key of the "kp_key" setting: none, no КП/IMDb) and, for
 * anime, Shikimori. Asked lazily for a film that is on the screen, on the pool, KP two at a time, Shikimori one request
 * per Shikimori.GAP; answers kept on the stick (KP a day, Shikimori a week).
 */
final class ExtraScores extends Main.Part {
    private static final String KP_KEY = "kp_rating", SHIKI_KEY = "shikimori_rating", KEY_SETTING = "kp_key";
    private static final int PARALLEL = 2, QUEUE = 8;
    private Map<String, ScoreCache.Entry> kp, shiki; // UI thread only; null until first used
    private final Set<String> asked = new HashSet<>(); // this run: a failed one is not asked again
    private final ArrayDeque<Runnable> queue = new ArrayDeque<>(); // Shikimori's requests
    private final KpKeyLoader kpKeyLoader = new KpKeyLoader(m); // the plugin's own key, when "kp_key" is unset
    private boolean busy;
    private long lastEnd;
    private int active;

    // The Kinopoisk ids learned (cache and answers), readable from a provider's worker thread.
    private final Map<String, Integer> kpIds = new java.util.concurrent.ConcurrentHashMap<>();

    ExtraScores(Main m) {
        super(m);
        SearchTitles.fetch = url -> get(url, null, 10000);
        OnlineSkips.yaniFetch = YaniScreen::read;
        OnlineSkips.outside = () -> PluginStore.skippers(m);
        SearchTitles.sink = line -> Log.i(Main.TAG, line);
        // similarTitles' storage: the titles chosen from a source's list, per card, source and level
        Similar.store = new Similar.Store() {
            @Override
            public String get(String slot) {
                return m.kept("similar").getString(slot, null);
            }

            @Override
            public void put(String slot, String key) {
                if (key == null) m.kept("similar").edit().remove(slot).apply();
                else m.kept("similar").edit().putString(slot, key).apply();
            }
        };
        KpId.source = new KpId.Source() {
            @Override
            public int cached(String type, int id) {
                return kpIds.getOrDefault(type + "_" + id, 0);
            }

            @Override
            public int resolve(String type, int id, String title, String original, int year, String imdb) {
                return resolveKp(type, id, title, original, year, imdb);
            }

            @Override
            public void forget(String type, int id) {
                String k = type + "_" + id;
                kpIds.remove(k);
                m.ui.post(() -> {
                    if (kp().remove(k) != null) save(KP_KEY, kp()); // its kept id is the chosen title's
                });
            }
        };
    }

    // For a worker thread: the film's Kinopoisk id, from what is known else asked now (the route of want()'s КП call,
    // which stores the ratings it brings too); 0: none, no key or no answer.
    private int resolveKp(String type, int id, String title, String original, int year, String imdb) {
        String k = type + "_" + id;
        int known = kpIds.getOrDefault(k, 0);
        if (known > 0) return known;
        Online.leave(Similar.KP, null); // the list of an older lookup on this thread is not this one's
        String explicitKey = m.settings().getString(KEY_SETTING, "");
        String key = explicitKey.isEmpty() ? kpKeyLoader.await() : explicitKey;
        if (key == null || key.isEmpty() || (title.isEmpty() && imdb.isEmpty())) return 0;
        try {
            // online_mod.js find(): the Russian title is the query, every alternative title and the originals are matched
            SearchTitles.Titles t = SearchTitles.of(type, id, title, original);
            String picked = Similar.saved(k, Similar.KP, "find"); // the title the user chose: its key is the Kinopoisk id
            KpRatings.Decision d = picked != null && picked.matches("[1-9]\\d{0,8}")
                ? new KpRatings.Decision(Integer.parseInt(picked), List.of())
                // a title typed by the user (Similar.clarified: a negative id) is of either kind, as in the plugin
                : findKpId(key, t.shown(), t.originals(), year, imdb, true, id < 0 ? "" : type, "tv".equals(type) || "movie".equals(type) ? id : 0);
            int kpId = d.id();
            if (kpId == 0 && !d.left().isEmpty()) {
                // similars(): the title chosen before is taken among the candidates, else they are the list to choose from
                Online.Candidate hit = Similar.match(d.left(), Similar.saved(k, Similar.KP, "find"));
                if (hit != null) kpId = (Integer) hit.data();
                else Online.leave(Similar.KP, new Online.Similars(d.left(), null));
            }
            if (kpId > 0) kpIds.put(k, kpId); // the id stands even when the ratings below can't be had
            Log.i(Main.TAG, "kp id " + k + " -> " + kpId);
            if (kpId > 0) {
                try {
                    ScoreCache.Entry e = rate(key, kpId);
                    m.ui.post(() -> {
                        kp().put(k, e);
                        save(KP_KEY, kp());
                    });
                } catch (IOException e) {
                    Log.w(Main.TAG, "kp rating " + kpId, e);
                }
            }
            return kpId;
        } catch (Net.Status e) {
            if ((e.code == 401 || e.code == 403) && explicitKey.isEmpty()) kpKeyLoader.invalidate();
            return 0;
        } catch (Exception e) {
            Log.w(Main.TAG, "kp id " + k, e);
            return 0;
        }
    }

    private Map<String, ScoreCache.Entry> kp() {
        if (kp == null) {
            kp = new HashMap<>(ScoreCache.parse(BigCache.read(m, KP_KEY), now(), KpRatings.TTL, KpRatings.MAX));
            kp.forEach((k, e) -> {
                if (e.kp() > 0) kpIds.put(k, e.kp());
            });
        }
        return kp;
    }

    private Map<String, ScoreCache.Entry> shiki() {
        if (shiki == null) shiki = new HashMap<>(ScoreCache.parse(BigCache.read(m, SHIKI_KEY), now(), Shikimori.TTL, Shikimori.MAX));
        return shiki;
    }

    private static long now() {
        return System.currentTimeMillis();
    }

    private void save(String key, Map<String, ScoreCache.Entry> map) {
        BigCache.write(m, key, ScoreCache.json(map));
    }

    // The scores known now, in Lampa's order: КП, IMDb, SHIKI; empty ones left out.
    List<Film.Score> known(String type, int id) {
        String k = type + "_" + id;
        List<Film.Score> out = new ArrayList<>();
        ScoreCache.Entry e = kp().get(k), s = shiki().get(k);
        if (e != null && PluginStore.on(m, InterfaceParts.KP)) {
            add(out, "КП", e.a());
            add(out, "IMDb", e.b());
        }
        if (s != null && PluginStore.on(m, InterfaceParts.SHIKI)) add(out, "SHIKI", s.a());
        List<List<Film.Score>> plugged = new ArrayList<>();
        for (RatingRunner r : runners()) {
            RatingCache.Entry a = answers(r.id).get(k);
            if (a != null) plugged.add(a.scores());
        }
        out.addAll(Ratings.combine(plugged)); // the plugins' after the app's own, by id
        return out;
    }

    private static void add(List<Film.Score> out, String label, double v) {
        if (v > 0) out.add(new Film.Score(label, ScoreCache.text(v), (int) Math.round(v * 10)));
    }

    /**
     * The extra scores of a film: shown(known scores) runs on the UI thread at once for what is stored and again as each
     * source answers (only with something to show). type "movie"/"tv"; anime: Shikimori.isAnime of the TMDB film;
     * year 0 unknown; imdb "" unknown.
     */
    void want(String type, int id, String title, String original, int year, String imdb, boolean anime,
              Consumer<List<Film.Score>> shown) {
        String k = type + "_" + id;
        List<Film.Score> now = known(type, id);
        if (!now.isEmpty()) shown.accept(now);
        String explicitKey = m.settings().getString(KEY_SETTING, "");
        String key = explicitKey.isEmpty() ? kpKeyLoader.get() : explicitKey;
        boolean tv = "tv".equals(type);
        if (key != null && !key.isEmpty() && PluginStore.on(m, InterfaceParts.KP) && !kp().containsKey(k) && (!title.isEmpty() || !imdb.isEmpty()) && active < PARALLEL
            && asked.add("kp" + k)) {
            active++;
            m.lookup(() -> {
                ScoreCache.Entry r = null;
                boolean denied = false;
                try {
                    r = askKp(key, title, original, year, imdb, type);
                } catch (Net.Status e) {
                    denied = e.code == 401 || e.code == 403;
                    Log.w(Main.TAG, "kp " + k, e);
                } catch (Exception e) {
                    Log.w(Main.TAG, "kp " + k, e);
                }
                ScoreCache.Entry got = r;
                boolean deniedF = denied;
                m.ui.post(() -> {
                    active--;
                    if (deniedF && explicitKey.isEmpty()) kpKeyLoader.invalidate(); // the plugin's key, not the user's
                    if (got == null) {
                        if (KpRetry.silent(System.currentTimeMillis())) asked.remove("kp" + k); // asked again once it answers
                        return;
                    }
                    kp().put(k, got);
                    if (got.kp() > 0) kpIds.put(k, got.kp());
                    save(KP_KEY, kp());
                    shown.accept(known(type, id));
                });
            });
        }
        ask(type, id, title, original, year, imdb, () -> shown.accept(known(type, id)));
        if ((anime || animeCards.contains(k)) && PluginStore.on(m, InterfaceParts.SHIKI) && !shiki().containsKey(k) && queue.size() < QUEUE && asked.add("sh" + k)) {
            shikiAsk(k, Shikimori.names(original, title), 0, tv, year, () -> shown.accept(known(type, id)));
        }
    }

    // ---- the ratings of plugins (RatingPlugin) ----

    private final Map<String, Map<String, RatingCache.Entry>> byPlugin = new HashMap<>(); // by plugin id, then title; UI thread only

    private Map<String, RatingCache.Entry> answers(String id) {
        return byPlugin.computeIfAbsent(id, i -> new HashMap<>(RatingCache.parse(BigCache.read(m, "rate_" + i), now(), RatingCache.TTL, RatingCache.MAX)));
    }

    // The plugins that are on, by id.
    private List<RatingRunner> runners() {
        Set<String> off = PluginStore.off(m);
        List<RatingRunner> out = new ArrayList<>();
        for (RatingRunner r : new TreeMap<>(PluginStore.RATINGS).values()) if (InterfaceParts.on(off, r.id)) out.add(r);
        return out;
    }

    // Each plugin that has no answer for the title yet is asked, on its own thread; what it answers is kept (a day), a failure is not.
    private void ask(String type, int id, String title, String original, int year, String imdb, Runnable changed) {
        String k = type + "_" + id;
        for (RatingRunner r : runners()) {
            String once = "rt:" + r.id + ":" + k; // an id has no colon
            if (answers(r.id).containsKey(k) || !asked.add(once)) continue;
            Plugin.Title t = new Plugin.Title(type, id, imdb, year == 0 ? "" : String.valueOf(year), 0, 0, title, "", 0,
                () -> SearchTitles.of(type, id, title, original), () -> KpId.resolve(type, id, title, original, year, imdb), 0, null);
            boolean taken = r.rate(t, got -> m.ui.post(() -> {
                Map<String, RatingCache.Entry> all = answers(r.id);
                all.put(k, new RatingCache.Entry(now(), got));
                BigCache.write(m, "rate_" + r.id, RatingCache.json(all));
                changed.run();
            }));
            if (!taken) asked.remove(once); // 8 are waiting: asked again at a later look
        }
    }

    // A plugin's texts changed, or it was removed: what it answered is not what it would say now.
    void forget(String id) {
        byPlugin.put(id, new HashMap<>());
        BigCache.write(m, "rate_" + id, "{}");
        asked.removeIf(s -> s.startsWith("rt:" + id + ":"));
        RatingRunner r = PluginStore.RATINGS.get(id);
        if (r != null) r.reset();
    }

    // One name after another, each a queued request; a hit or the last miss is stored, an error is not.
    private void shikiAsk(String k, List<String> names, int i, boolean tv, int year, Runnable done) {
        if (i >= names.size()) {
            store(k, 0, done);
            return;
        }
        queue.add(() -> m.lookup(() -> {
            double score = -2;
            try {
                score = Shikimori.pick(new JSONArray(get(Shikimori.searchUrl(names.get(i), tv), null, 15000)), year, names.get(i));
            } catch (Exception e) {
                Log.w(Main.TAG, "shikimori " + k, e);
            }
            double s = score;
            m.ui.post(() -> {
                busy = false;
                lastEnd = now();
                if (s == -1) shikiAsk(k, names, i + 1, tv, year, done);
                else if (s >= 0) store(k, s, done);
                next();
            });
        }));
        next();
    }

    private void store(String k, double score, Runnable done) {
        shiki().put(k, new ScoreCache.Entry(now(), score, 0));
        save(SHIKI_KEY, shiki());
        done.run();
    }

    private void next() {
        if (busy || queue.isEmpty()) return;
        busy = true;
        m.ui.postDelayed(() -> queue.poll().run(), Shikimori.delay(lastEnd, now()));
    }

    // The plugin's route: search (imdb id, then title), choose, the xml, else the API's film. A miss is an entry of 0s.
    private static ScoreCache.Entry askKp(String key, String title, String original, int year, String imdb, String type) throws IOException {
        int id = findKpId(key, title, original.isEmpty() ? List.of() : List.of(original), year, imdb, false, type, 0).id(); // rating.js: one original
        return id == 0 ? new ScoreCache.Entry(now(), 0, 0) : rate(key, id);
    }

    // online_mod.js find() (line ~19890): the imdb id's search, then the title's when it gave nothing; a balancer's id wants
    // lenient: an imdb search that fails goes on to the title's (vcdn_search_imdb, line 20086), as the plugin does.
    private static KpRatings.Decision findKpId(String key, String title, List<String> originals, int year, String imdb, boolean lenient, String type, int tmdb) throws IOException {
        JSONArray items = new JSONArray();
        int known = byTable(imdb);
        if (known > 0) return new KpRatings.Decision(known, List.of());
        // online_mod.js kpByHelper: what the table lacks (new titles) Alloha knows, before the unofficial API
        Alloha.Named alloha = lenient ? Alloha.named(title, imdb, tmdb, year, type) : null;
        if (alloha != null) {
            KpRatings.Decision d = alloha.id() > 0 ? new KpRatings.Decision(alloha.id(), List.of())
                : KpRatings.decide(alloha.titles(), imdb, originals, title, year, type);
            if (d.id() > 0) {
                Log.i(Main.TAG, "kp id: alloha has \"" + title + "\" as " + d.id());
                return d;
            }
        }
        if (!imdb.isEmpty()) {
            try {
                items = KpRatings.items(obj(get(KpRatings.byImdbUrl(imdb), key, 15000)));
            } catch (IOException e) {
                if (!lenient || title.isEmpty()) throw e;
                Log.w(Main.TAG, "kp imdb search", e);
            }
        }
        if (items.length() == 0 && !title.isEmpty()) {
            IOException failed = null;
            try {
                items = KpRatings.items(obj(get(KpRatings.byTitleUrl(title), key, 15000)));
            } catch (IOException e) {
                if (!lenient) throw e;
                failed = e;
            }
            if (alloha != null && items.length() == 0) items = alloha.titles(); // none is sure: the list to choose from
            if (failed != null && items.length() == 0) throw failed; // a refused key is told by it (resolveKp)
        }
        KpRatings.Decision d = KpRatings.decide(items, imdb, originals, title, year, type);
        Log.i(Main.TAG, "kp id: searched \"" + title + "\" (imdb " + imdb + "), " + items.length() + " candidates, matched against " + originals.size() + " titles -> " + (d.id() > 0 ? "picked " + d.id() : "none"));
        return d;
    }

    // Seven sources ask for the same title at once: one request for all, and none waits longer than 6 s (a connect tries
    // every address of the host in turn). The answer, none too, stands for the run; without one the table is not asked for
    // two minutes, as the API (KpRetry).
    private static final Map<String, java.util.concurrent.FutureTask<Integer>> TABLE = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile long tableDown;

    private static int byTable(String imdb) {
        String url = KpRatings.tableUrl(imdb);
        if (url.isEmpty()) return 0;
        java.util.concurrent.FutureTask<Integer> f = TABLE.get(imdb);
        if (f == null) {
            if (System.currentTimeMillis() < tableDown) return 0;
            java.util.concurrent.FutureTask<Integer> mine =
                new java.util.concurrent.FutureTask<>(() -> KpRatings.inTable(obj(get(url, null, 5000)), imdb));
            f = TABLE.putIfAbsent(imdb, mine);
            if (f == null) {
                f = mine;
                new Thread(mine, "kp table").start();
            }
        }
        try {
            return f.get(6, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            TABLE.remove(imdb, f);
            tableDown = System.currentTimeMillis() + 120_000;
            Log.w(Main.TAG, "kp table: " + e);
            return 0;
        }
    }

    private static ScoreCache.Entry rate(String key, int id) throws IOException {
        double[] r = null;
        try {
            r = KpRatings.xml(get(KpRatings.xmlUrl(id), null, 5000));
        } catch (IOException e) {
            Log.w(Main.TAG, "kp xml " + id, e);
        }
        if (r == null) r = KpRatings.details(obj(get(KpRatings.detailsUrl(id), key, 15000)));
        return new ScoreCache.Entry(now(), r[0], r[1], id);
    }

    private static JSONObject obj(String s) throws IOException {
        try {
            return new JSONObject(s);
        } catch (org.json.JSONException e) {
            throw new IOException("unreadable answer", e);
        }
    }

    // online_mod.js KP get(): a Kinopoisk API request that fails with 429, 451 or a network failure goes once more
    // through the plugin's proxy with its second key (KpRetry); other requests are plain.
    private static String get(String url, String apiKey, int timeout) throws IOException {
        if (!url.startsWith(Hosts.KP_API.url())) return fetch(url, apiKey, timeout);
        if (KpRetry.silent(System.currentTimeMillis())) throw new IOException("Kinopoisk's API is silent, not asked");
        try {
            return ask(url, apiKey, KpRetry.TIMEOUT);
        } catch (java.net.SocketTimeoutException e) {
            KpRetry.timedOut(System.currentTimeMillis());
            throw e;
        }
    }

    private static String ask(String url, String apiKey, int timeout) throws IOException {
        if (apiKey == null || KpRetry.parts == null) return fetch(url, apiKey, timeout);
        String[] proxy = null;
        boolean first = KpRetry.proxyFirst();
        if (first) { // the proxy already answers most requests: the plugin starts there, with the same key
            proxy = KpRetry.split(KpRetry.parts.get());
            first = proxy != null;
        }
        try {
            String r = fetch(first ? KpRetry.url(proxy[0], url) : url, apiKey, timeout);
            if (first) KpRetry.succeeded();
            return r;
        } catch (IOException e) {
            int status = e instanceof Net.Status s ? s.code : 0;
            if (!KpRetry.retry(first, status, e instanceof java.net.SocketTimeoutException)) throw e;
            proxy = KpRetry.split(KpRetry.parts.get());
            if (proxy == null) throw e; // the plugin could not be read: nothing to retry with
            String r = fetch(KpRetry.url(proxy[0], url), proxy[1], timeout);
            KpRetry.succeeded();
            return r;
        }
    }

    private static String fetch(String url, String apiKey, int timeout) throws IOException {
        HttpURLConnection c = Net.open(url, timeout);
        if (apiKey != null) c.setRequestProperty("X-API-KEY", apiKey);
        try {
            int code = c.getResponseCode();
            if (code >= 400) throw new Net.Status(code);
            try (InputStream in = c.getInputStream()) {
                return new String(Body.read(in, c.getContentLength()), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }

    // Tiles of other screens (Discover, a film's rows) whose tag is not the card: they are not Home's cards
    private final Map<View, Home.Card> tracked = new java.util.WeakHashMap<>();

    void track(View tile, Home.Card c) {
        tracked.put(tile, c);
    }

    // A tile's card: Home's carry it as their tag, the others' (a section, a list) were tracked
    Home.Card card(View tile) {
        return tile.getTag() instanceof Home.Card h ? h : tracked.get(tile);
    }

    private final Set<String> animeCards = new HashSet<>(); // cards seen with the anime flag: want() asks Shikimori for them
    private int detailing; // TMDB details being read to learn whether a poster is anime

    // Plugin default mode "shiki": an anime poster's Shikimori score "SH 8.3" takes the TMDB star's place.
    void posterChip(FrameLayout frame, Home.Card c) {
        ScoreCache.Entry s = shiki().get(c.type() + "_" + c.id());
        if (s == null || s.a() <= 0 || !PluginStore.on(m, InterfaceParts.SHIKI)) return;
        SpannableStringBuilder t = new SpannableStringBuilder("SH" + ScoreCache.text(s.a()));
        t.setSpan(new Mark(m.dp(1)), 0, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        m.chip(frame, Gravity.BOTTOM | Gravity.END, t, 0xffffffff, 0xb3000000);
    }

    // shikimori.js .card__shiki span: "SH" at .6 of the score's size in a box of its outline, .3em before the score.
    static final class Mark extends ReplacementSpan {
        final int dp;

        Mark(int dp) {
            this.dp = dp;
        }

        @Override
        public int getSize(Paint p, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            float size = p.getTextSize();
            p.setTextSize(size * .6f);
            float w = p.measureText(text, start, end);
            p.setTextSize(size);
            return Math.round(w + size * .6f * .4f + 2 * dp + size * .3f); // the padding .2em, the border, the gap
        }

        @Override
        public void draw(Canvas c, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint p) {
            float size = p.getTextSize();
            Paint.Style style = p.getStyle();
            float stroke = p.getStrokeWidth();
            p.setTextSize(size * .6f);
            float pad = size * .6f * .2f, w = p.measureText(text, start, end) + 2 * pad + 2 * dp;
            Paint.FontMetrics f = p.getFontMetrics();
            float h = (f.descent - f.ascent) * .8f + 2 * dp;
            float textMid = y - size * .35f; // the score's x-height middle, so the box sits on its line
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp);
            c.drawRoundRect(x + dp / 2f, textMid - h / 2, x + w - dp / 2f, textMid + h / 2, 2 * dp, 2 * dp, p);
            p.setStyle(Paint.Style.FILL);
            c.drawText(text, start, end, x + dp + pad, textMid - (p.ascent() + p.descent()) / 2, p);
            p.setStyle(style);
            p.setStrokeWidth(stroke);
            p.setTextSize(size);
        }
    }

    // A poster on the screen. A card of unknown anime-ness (the worker's) costs one small TMDB read (a non-anime is
    // remembered for the run only); then Shikimori's queue (one at a time, capped).
    void want(ImageView p) {
        ViewParent f = p.getParent(), tile = f == null || f.getParent() == null ? null : f.getParent().getParent();
        if (!(f instanceof FrameLayout frame) || !(tile instanceof View t)
            || card(t) == null) return;
        Home.Card c = card(t);
        String k = c.type() + "_" + c.id();
        if (!PluginStore.on(m, InterfaceParts.SHIKI)) return; // turned off: not even TMDB's details are read for it
        if (Boolean.TRUE.equals(c.anime())) animeCards.add(k); // the billboard (Hero asks with anime false) follows
        if (detailing >= 2 || queue.size() >= QUEUE) return;
        if (shiki().containsKey(k) || !asked.add("po" + k)) return;
        if (c.anime() != null) { // the card knows (TMDB's language and genres): no details read
            if (c.anime()) want(c.type(), c.id(), c.name(), "", Shikimori.yearOf(c.year()), "", true, l -> posterChip(frame, c));
            return;
        }
        detailing++;
        boolean tv = "tv".equals(c.type());
        m.lookup(() -> {
            String original = "";
            boolean anime = false;
            try {
                String o = Shikimori.animeOriginal(obj(get(Workerless.API + c.type() + "/" + c.id() + "?language="
                    + Workerless.LANG + "&api_key=" + Workerless.key(), null, 10000)), tv);
                anime = o != null;
                original = anime ? o : "";
            } catch (Exception e) {
                Log.w(Main.TAG, "poster " + k, e);
                m.ui.post(() -> {
                    detailing--;
                    asked.remove("po" + k); // asked again at a later window update
                });
                return;
            }
            boolean isAnime = anime;
            String orig = original;
            m.ui.post(() -> {
                detailing--;
                if (!isAnime) return; // a miss stays in `asked` for the run: not written to the persisted Shikimori cache
                if (queue.size() >= QUEUE) asked.remove("po" + k); // asked again at a later window update
                else want(c.type(), c.id(), c.name(), orig, Shikimori.yearOf(c.year()), "", true, l -> posterChip(frame, c));
            });
        });
    }
}
