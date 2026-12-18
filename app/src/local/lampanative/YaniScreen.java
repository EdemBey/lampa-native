package local.lampanative;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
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
import java.util.Queue;
import java.util.Set;

/**
 * The left menu's YummyAnime (plugin/yummyani.js): a poster row for each section of api.yani.tv, each anime shown as
 * its TMDB title (Yani finds it) under the plugin's own name, year and grade. Rows are built top down as focus nears
 * them; a row asks TMDB for its first FIRST anime and for STEP more as focus nears its end, at most PARALLEL at a time
 * on the pool, the stick's kept finds (Yani.STORE) first, so scrolling never waits. An anime with no TMDB title has no
 * card here and is left out (the plugin shows it with its own page).
 */
final class YaniScreen extends Main.Part {
    private static final int FIRST = 8, STEP = 8, PARALLEL = 2;
    private static final long TTL = 10 * 60_000; // an answer of yani is kept this long, as the plugin keeps its get() ones
    private record Cached(long at, String body) {}
    private static final Map<String, Cached> SESSION = new HashMap<>();

    private Map<String, Yani.Hit> hits;
    private ScrollView sv;
    private View level; // what pushLevel got: the scroll, or the billboard frame around it
    private Billboard board; // Full only: follows the focused card
    private LinearLayout column;
    private final List<ImageView> pics = new ArrayList<>();
    private final List<Sec> secs = new ArrayList<>();
    private final Queue<Runnable> jobs = new ArrayDeque<>();
    private int active, rowFocus, cardsAll;
    private final Yani.Section only; // a section's whole list as a grid (a row's More tile); null: the rows
    private final Runnable save = () -> {
        try {
            BigCache.write(m, Yani.STORE, Yani.encode(hits));
        } catch (org.json.JSONException e) {
            Log.w(Main.TAG, "yani save", e);
        }
    };

    YaniScreen(Main m) {
        this(m, null);
    }

    YaniScreen(Main m, Yani.Section only) {
        super(m);
        this.only = only;
    }

    // One section's row: the answers of yani, then each anime's find in order, as far as limit says.
    private final class Sec {
        final Yani.Section def;
        final int at;
        String q;
        final List<Yani.Item> items = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        final Map<Integer, Yani.Hit> done = new HashMap<>(); // item index → its find (null: none), once known
        int page = 1, limit = FIRST, queued, shown, cards, skipped, failed;
        boolean started, loading, last, firstDone;
        LinearLayout line;
        View tile; // the row's More tile, always its last card

        Sec(Yani.Section def, int at) {
            this.def = def;
            this.at = at;
            q = def.q();
        }
    }

    void show() {
        hits = Yani.decode(BigCache.read(m, Yani.STORE));
        if (only == null && Theme.billboard()) { // theme.js: the billboard is on a 'category' page, which YummyAnime registers
            Section.Frame f = Section.frame(m, "yummyani", "YummyAnime", pics);
            board = f.board();
            sv = f.sv();
            column = f.column();
            level = f.root();
        } else {
            LinearLayout[] c = new LinearLayout[1];
            sv = m.menus.page(only == null ? "yummyani" : "yummyani " + only.title(), only == null ? "YummyAnime" : only.title(), c);
            column = c[0];
            m.pushLevel(sv, "", pics, false);
            level = sv;
        }
        if (only != null) {
            Sec s = new Sec(only, 0);
            s.limit = 3 * perRow();
            secs.add(s);
        } else {
            for (int i = 0; i < Yani.SECTIONS.size(); i++) secs.add(new Sec(Yani.SECTIONS.get(i), i));
        }
        tryStart();
    }

    // Rows start in order, the next when the one above has its first cards, and not past the one under focus (a row
    // is only read as it comes near); until a card is on the screen, they go on to find one.
    private void tryStart() {
        for (int i = 0; i < secs.size(); i++) {
            Sec s = secs.get(i);
            if (s.started) continue;
            if (i > 0 && (!secs.get(i - 1).firstDone || (cardsAll > 0 && i > rowFocus + 1))) return;
            start(s);
        }
    }

    private void start(Sec s) {
        s.started = true;
        s.loading = true;
        record First(String q, List<Yani.Item> items) {}
        m.load(level, "yani " + s.def.title(), () -> {
            if (s.def.feed()) {
                Yani.Feed f = Yani.feed(read(Yani.feedUrl(), false));
                return f == null ? new First(s.q, List.of()) : new First(f.q(), f.items());
            }
            return new First(s.q, Yani.list(read(Yani.categoryUrl(s.q), s.def.random())));
        }, f -> {
            s.loading = false;
            s.q = f.q();
            take(s, f.items());
            s.last = !s.def.feed() && Yani.lastPage(f.items().size(), 1, s.q); // the season's carousel is not a full page: its next page is asked all the same (l.531, 563)
            pull(s);
        }, () -> {
            s.loading = false;
            s.last = true;
            s.firstDone = true;
            tryStart();
        });
    }

    private void take(Sec s, List<Yani.Item> list) {
        int before = s.items.size();
        for (Yani.Item it : list) if (s.seen.add(it.url())) s.items.add(it);
        if (s.items.size() == before && before > 0) s.last = true; // a page of nothing new: no more to ask
    }

    // The next page of a row, as focus nears its end (the plugin's list, l.557)
    private void more(Sec s) {
        s.loading = true;
        int page = s.page + 1;
        m.load(level, "yani " + s.def.title() + " " + page, () -> Yani.list(read(Yani.pageUrl(s.q, page), Yani.random(s.q))), list -> {
            s.loading = false;
            s.page = page;
            s.last = Yani.lastPage(list.size(), page, s.q);
            take(s, list);
            pull(s);
        }, () -> {
            s.loading = false;
            s.last = true;
            drain(s);
        });
    }

    // Finds for the anime up to the row's limit: the kept ones at once, the rest on the pool
    private void pull(Sec s) {
        for (; s.queued < Math.min(s.limit, s.items.size()); s.queued++) {
            int i = s.queued;
            Yani.Item it = s.items.get(i);
            if (hits.containsKey(it.url())) s.done.put(i, hits.get(it.url()));
            else jobs.add(() -> find(s, i, it));
        }
        pump();
        drain(s);
        if (only != null && s.limit > s.items.size() && !s.last && !s.loading) more(s); // a row is its first page: the next ones are the More grid's
    }

    private void pump() {
        if (!m.alive(level)) {
            jobs.clear();
            return;
        }
        while (active < PARALLEL && !jobs.isEmpty()) {
            active++;
            jobs.poll().run();
        }
    }

    private void find(Sec s, int i, Yani.Item it) {
        m.async(() -> {
            Yani.Hit h = null;
            boolean known = true;
            try {
                h = Yani.find(it, YaniScreen::read);
            } catch (IOException e) {
                known = false; // not known: nothing is kept, asked again next time
                Log.w(Main.TAG, "yani find " + it.url(), e);
            }
            Yani.Hit got = h;
            boolean ok = known;
            m.ui.post(() -> {
                active--;
                if (ok) {
                    keep(it, got);
                } else {
                    s.failed++;
                }
                s.done.put(i, got);
                drain(s);
                pump();
            });
        });
    }

    private void keep(Yani.Item it, Yani.Hit h) {
        Yani.remember(hits, java.util.Collections.singletonMap(it.url(), h));
        m.ui.removeCallbacks(save);
        m.ui.postDelayed(save, 2500);
    }

    // The finds in order become cards; an anime with no TMDB title with a picture is left out
    private void drain(Sec s) {
        while (s.done.containsKey(s.shown)) {
            Yani.Item it = s.items.get(s.shown);
            Home.Card card = Yani.card(it, s.done.get(s.shown));
            if (card != null) add(s, card, it, s.done.get(s.shown));
            else s.skipped++;
            s.shown++;
        }
        if (!s.firstDone && s.shown >= Math.min(FIRST, s.items.size()) && !s.loading) {
            s.firstDone = true;
            Log.i(Main.TAG, "yani row '" + s.def.title() + "' cards " + s.cards + " skipped " + s.skipped + " (not known " + s.failed + ")");
            if (secs.stream().allMatch(x -> x.firstDone) && cardsAll == 0) {
                TextView none = m.ux.text("YummyAnime didn't answer. Back, and open it again.", 18, 0xff9a9a9a);
                none.setPadding(m.halo, m.dp(20), 0, 0);
                column.addView(none);
            }
            tryStart();
        }
    }

    // Cards of a grid's line, as Discover's
    private int perRow() {
        return Math.max(5, (m.getResources().getDisplayMetrics().widthPixels - m.dp(120)) / (m.cardW + m.gap)); // the page's 60 dp margins
    }

    private void add(Sec s, Home.Card c, Yani.Item it, Yani.Hit hit) {
        if (only != null) {
            addGrid(s, c, it, hit);
            return;
        }
        if (s.line == null) {
            TextView title = m.ux.text(s.def.title(), 22, Color.WHITE);
            s.line = m.ux.strip(column, title, m.cardW + m.gap, board != null); // Home's look under a billboard
            s.line.setTag(title);
            if (s.def.random()) s.line.addView(dice());
            if (!s.def.random()) { // the section's whole list; the random row has none
                s.tile = m.ux.moreTile(v -> new YaniScreen(m, s.def).show());
                s.tile.setOnFocusChangeListener((v, on) -> {
                    if (!on) return;
                    sv.scrollTo(0, column.indexOfChild(title) <= 1 ? 0 : title.getTop());
                    rowFocus = s.at; // the rows under it start as they do from a card
                    tryStart();
                });
                s.line.addView(s.tile);
            }
        }
        View card = m.filmPage.filmCard(c, pics, it, hit);
        card.setOnFocusChangeListener((v, on) -> {
            if (!on) return;
            TextView title = (TextView) s.line.getTag();
            sv.scrollTo(0, column.indexOfChild(title) <= 1 ? 0 : title.getTop());
            rowFocus = s.at;
            if (board != null) board.focused(c);
            tryStart();
            if (s.line.indexOfChild(v) >= s.line.getChildCount() - 4 && s.limit < s.shown + STEP) {
                s.limit = s.shown + STEP;
                pull(s);
            }
        });
        s.line.addView(card, s.line.getChildCount() - (s.tile != null ? 1 : 0)); // before the More tile
        s.cards++;
        if (cardsAll++ == 0) {
            if (board != null) board.showFirst(c);
            if (sv.findFocus() == null) card.requestFocus();
        }
    }

    // The whole list: lines of perRow cards, the next anime found as focus nears the last two lines
    private void addGrid(Sec s, Home.Card c, Yani.Item it, Yani.Hit hit) {
        if (s.line == null || s.line.getChildCount() == perRow()) {
            s.line = m.ux.line();
            s.line.setClipChildren(false);
            s.line.setClipToPadding(false); // the focused card's grown ring reaches into the padding (Discover.line)
            s.line.setPadding(0, m.dp(8), 0, m.dp(8));
            column.addView(s.line);
        }
        LinearLayout in = s.line;
        View card = m.filmPage.filmCard(c, pics, it, hit);
        card.setOnFocusChangeListener((v, on) -> {
            if (on && column.indexOfChild(in) >= column.getChildCount() - 2 && s.limit < s.shown + 2 * STEP) {
                s.limit = s.shown + 2 * STEP;
                pull(s);
            }
        });
        in.addView(card);
        s.cards++;
        if (cardsAll++ == 0 && sv.findFocus() == null) card.requestFocus();
    }

    // ---- the dice card (l.491, 607-614) ----

    private View dice() {
        ImageView pic = new ImageView(m);
        pic.setImageDrawable(new Dice());
        View card = m.cardView(new Home.Card(-1, "tv", Lang.t("Random anime"), "", "", 0, ""), pic);
        card.setOnClickListener(v -> random(3));
        return card;
    }

    // A random anime, again up to 3 times when it has no TMDB title
    private void random(int tries) {
        m.load(level, "yani random", () -> Yani.list(read(Yani.RANDOM_ONE, true)).get(0), it -> {
            if (hits.containsKey(it.url())) {
                open(it, hits.get(it.url()), tries);
                return;
            }
            m.load(level, "yani random find", () -> new Yani.Hit[] {Yani.find(it, YaniScreen::read)}, h -> {
                keep(it, h[0]);
                open(it, h[0], tries);
            }, () -> Toast.makeText(m, Lang.t("YummyAnime: failed to load data"), Toast.LENGTH_SHORT).show());
        }, () -> Toast.makeText(m, Lang.t("YummyAnime: failed to load data"), Toast.LENGTH_SHORT).show());
    }

    private void open(Yani.Item it, Yani.Hit h, int tries) {
        Home.Card card = Yani.card(it, h);
        if (card != null) m.filmPage.openYani(card, it, h);
        else if (tries > 1) random(tries - 1);
        else Toast.makeText(m, "YummyAnime: «" + it.title() + "» " + Lang.t("not found on TMDB"), Toast.LENGTH_SHORT).show();
    }

    // The plugin's DICE (l.12-15): 200 x 300, a rounded square with three dots on a diagonal
    private static final class Dice extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        @Override
        public void draw(Canvas c) {
            float w = getBounds().width() / 200f, h = getBounds().height() / 300f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xff26282b);
            c.drawRect(getBounds(), p);
            p.setColor(Color.WHITE);
            for (int i = 0; i < 3; i++) c.drawCircle((75 + 25 * i) * w, (125 + 25 * i) * h, 10 * w, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(8 * w);
            c.drawRoundRect(new RectF(45 * w, 95 * h, 155 * w, 205 * h), 18 * w, 18 * w, p);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}

        @Override
        @SuppressWarnings("deprecation")
        public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    // ---- the network ----

    // A url's body: yani's with the interface language (Lang: en/ru; without it the API guesses, l.40) and kept 10 minutes
    // unless fresh; arm's and TMDB's as the app reads them. Logged, one line a request.
    static String read(String url, boolean fresh) throws IOException {
        boolean yani = url.startsWith(Yani.API);
        String lang = Lang.code;
        String key = lang + "\n" + url;
        long now = System.currentTimeMillis();
        if (yani && !fresh) {
            synchronized (SESSION) {
                Cached c = SESSION.get(key);
                if (c != null && now - c.at() < TTL) return c.body();
            }
        }
        if (yani && lang.equals("ru")) {
            String body = mirror(url.substring(Yani.API.length()), now);
            if (body != null) {
                if (!fresh) {
                    synchronized (SESSION) {
                        if (SESSION.size() > 100) SESSION.clear();
                        SESSION.put(key, new Cached(now, body));
                    }
                }
                return body;
            }
        }
        Log.i(Main.TAG, "yani GET " + url.replaceAll("api_key=[0-9a-f]+", "api_key=.."));
        if (!yani) return new String(Net.read(url), StandardCharsets.UTF_8);
        HttpURLConnection c = Net.open(url, 20000);
        c.setRequestProperty("Lang", lang);
        try {
            int code = c.getResponseCode();
            if (code >= 400) throw new Net.Status(code);
            String body;
            try (InputStream in = c.getInputStream()) {
                body = new String(Body.read(in, c.getContentLength()), StandardCharsets.UTF_8);
            }
            if (!fresh) {
                synchronized (SESSION) {
                    if (SESSION.size() > 100) SESSION.clear(); // l.35
                    SESSION.put(key, new Cached(now, body));
                }
            }
            return body;
        } finally {
            c.disconnect();
        }
    }

    static String read(String url) throws IOException {
        return read(url, false);
    }

    // ---- the static mirror (plugin/yummyani.js mirrorGet; the mirror is crawled with Lang: ru, so only for Russian) ----

    private record MFile(long at, String text) {} // text null: the mirror has no such file
    private static final Map<String, MFile> MIRROR = new HashMap<>();

    // A mirror file's text (kept YaniMirror.TTL, 60 files), null when it is missing or the mirror is unreachable.
    private static String mirrorFile(String file, long now) {
        synchronized (MIRROR) {
            MFile e = MIRROR.get(file);
            if (e != null && now - e.at() < YaniMirror.TTL) return e.text();
        }
        String text = null;
        try {
            text = new String(Net.read(YaniMirror.URL + file), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            Log.i(Main.TAG, "yani mirror " + file + " miss");
        }
        synchronized (MIRROR) {
            if (MIRROR.size() > 60) MIRROR.clear();
            MIRROR.put(file, new MFile(now, text));
        }
        return text;
    }

    // The body {"response": ...} of an api.yani.tv path from the mirror, or null: the live API answers (never an error).
    private static String mirror(String path, long now) {
        YaniMirror.Plan p = YaniMirror.plan(path);
        if (p == null) return null;
        long sec = now / 1000;
        String manifest = mirrorFile("manifest.json", now);
        if (manifest == null || !YaniMirror.manifestFresh(manifest, sec)) return null;
        String text = mirrorFile(p.file(), now);
        if (text == null) return null;
        String out;
        try {
            if (p.kind().equals("index")) {
                String url = YaniMirror.indexUrl(p, text);
                String rec = url == null ? null : mirror("/anime/" + url + "?need_videos=false", now);
                return rec == null ? null : "{\"response\":[" + new org.json.JSONObject(rec).get("response") + "]}";
            }
            out = YaniMirror.answer(p, text, sec, new java.util.Random());
        } catch (Exception e) {
            return null;
        }
        if (out == null) return null;
        Log.i(Main.TAG, "yani mirror " + path);
        return "{\"response\":" + out + "}";
    }
}
