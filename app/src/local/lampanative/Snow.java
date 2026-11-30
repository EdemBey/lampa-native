package local.lampanative;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * plugin/snow.js, natively: falling snow over the screen (SnowView, one overlay), and the snow that settles on the
 * top of posters, which the focus shakes off. A cap is an 8-bit mask the poster's own view draws over its picture
 * (Posters.Pic.onDraw), so it moves with the poster at no layout cost and a scroll never has to hide it. This class is
 * the policy: the settings, when it runs, which posters catch snow, the piles and their shake-off.
 */
final class Snow extends Main.Part implements SnowModel.Sink {
    static final Paint WHITE = new Paint(Paint.FILTER_BITMAP_FLAG); // masks are drawn white; their alpha is the snow

    static {
        WHITE.setColor(0xffffffff);
    }
    private static final int SURFACES = 40; // 1179: at most this many posters catch snow at once
    private static final long REBUILD_MS = 120, TICK_MS = 1000; // 1457: after a scroll; the 500 ms probe of 1495, slower
    private static final long SAVE_MS = 10_000; // 884

    SnowModel.Config cfg;
    SnowView view;
    private boolean running;
    private final SnowModel.Rng rng = new SnowModel.Rng(0x5eed);
    private final SnowModel.Surfaces surf = new SnowModel.Surfaces(SURFACES);
    private final Posters.Pic[] surfPic = new Posters.Pic[SURFACES];
    private final float[] surfLeft = new float[SURFACES];
    private float ui = 1, settleMul = 1, screenW, screenH; // the window in dp (CSS px), as the plugin counts
    private boolean dirty;
    // A cap is a mutable bitmap the GPU window draws: each change is a whole new upload, and a flake lands every ~100 ms
    // somewhere. So landed grains wait and enter the masks together, a pile at most every CAP_MS, never while the focus moves.
    private static final long CAP_MS = 4000, QUIET_MS = 800;
    private long builtAt, lastDrop, lastMove;
    private boolean saveQueued;
    private final int[] at = new int[2];
    private final Map<Posters.Pic, Pile> piles = new IdentityHashMap<>();
    private Map<String, Integer> counts; // card key -> grains, kept on the stick (snowfx_piles_v1)
    final List<Layer> layers = new ArrayList<>(); // shaken-off caps falling (SnowView draws them)
    private final Runnable save = this::flush;

    // The grains of one poster's cap, with the mask they are drawn in. g: x, y, r, alpha of each.
    private static final class Pile {
        final String key; // null: a poster with no card (the film page's)
        final int seed, h; // h: the mask's height in dp
        final float w, ui;
        int n, drawn; // drawn: the grains already in the mask (a live one waits for flushCaps)
        long appliedAt;
        float[] g = new float[64];
        Bitmap mask;
        Canvas cv;

        Pile(String key, float w, int h, float ui) {
            this.key = key;
            this.w = w;
            this.h = h;
            this.ui = ui;
            seed = SnowModel.seedOf(key == null ? "x" : key);
        }
    }

    // A cap falling: its mask, where it began, and the fall's numbers (SnowModel.fallY).
    static final class Layer {
        volatile Bitmap mask; // null while the pool still draws it
        float x, y, dist, vy, t0, drift; // dp
        long start;
    }

    Snow(Main m) {
        super(m);
    }

    private final Paint grainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private SnowModel.Prefs prefs() {
        var sp = m.settings();
        return new SnowModel.Prefs() {
            @Override
            public boolean flag(String key, boolean def) {
                return sp.getBoolean(key, def);
            }

            @Override
            public int number(String key, int def) {
                return sp.getInt(key, def);
            }
        };
    }

    // From onCreate, once the window has its content: the focus listener and the first look at the settings.
    void start() {
        m.getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener((o, n) -> {
            lastMove = SystemClock.uptimeMillis();
            if (n != null && !piles.isEmpty()) shakeFocused(n);
        });
        refresh();
    }

    // The settings changed (a row of Settings), or the first time: keep the overlay or drop it.
    void refresh() {
        SnowModel.Config old = cfg;
        cfg = SnowModel.Config.of(prefs(), Theme.hero());
        if (!cfg.enabled()) { // off: nothing attached, and the remembered snow goes (removePiles, 1155)
            if (old != null && old.enabled()) wipe();
            if (view != null) {
                view.stop();
                ((ViewGroup) view.getParent()).removeView(view);
                view = null;
            }
            running = false;
            return;
        }
        if (old != null && old.enabled() && !cfg.settle()) wipe(); // 2221: settling turned off takes the piles
        if (view == null) {
            view = new SnowView(m, this);
            ((ViewGroup) m.getWindow().getDecorView()).addView(view, new FrameLayout.LayoutParams(-1, -1));
        }
        if (old != null && (old.style() != cfg.style() || old.size() != cfg.size())) view.refill();
        view.config(cfg);
        evaluate();
    }

    // The posters moved or the layout changed (Posters.updateWindow): settle on where they are now.
    void moved() {
        dirty = true;
        if (view != null && view.running() != wanted()) evaluate();
    }

    private boolean wanted() {
        boolean sheet = m.overlay != null || m.settingsScreen.settingsList != null
            && m.settingsScreen.settingsList.isAttachedToWindow();
        return SnowModel.shouldRun(cfg.enabled(), view != null && view.shown(), sheet, m.page != null, cfg.inCard());
    }

    // Start or stop the loop: it is registered only while the answer is yes (snow.js's shouldRunNow).
    void evaluate() {
        if (view == null) return;
        boolean want = wanted();
        if (want == view.running()) return;
        if (want) view.start();
        else view.stop();
        running = want;
    }

    // --- surfaces and piles ---

    // Called by the view each frame: the posters' rects, at most every REBUILD_MS after a move and every TICK_MS.
    void tick(long now) {
        flushCaps(now);
        if (builtAt != 0 && (!dirty || now - builtAt < REBUILD_MS) && now - builtAt < TICK_MS) return;
        builtAt = now;
        dirty = false;
        evaluate();
        if (!view.running()) return;
        build();
    }

    // buildSurfaces (1172): posters on the screen that a flake can land on. The focused one sheds its snow instead.
    private void build() {
        surf.n = 0;
        if (!cfg.settle()) return;
        float dp = m.dp;
        screenW = view.getWidth() / dp;
        screenH = view.getHeight() / dp;
        ui = SnowModel.pileUi(screenW);
        settleMul = SnowModel.settleMul(cfg.density(), cfg.flakes(), screenW, screenH, ui);
        View focus = m.getWindow().getDecorView().findFocus();
        float scrollTop = -1e9f;
        if (m.page == null && m.scroll != null) {
            m.scroll.getLocationOnScreen(at);
            scrollTop = at[1] / dp;
        }
        for (ImageView v : m.page == null ? m.posters : m.pictures) {
            if (!(v instanceof Posters.Pic p) || p.radius < 0 || p.onRow || !p.isShown()) continue;
            float pw = p.getWidth() / dp, ph = p.getHeight() / dp;
            if (pw < 90 || ph < 90) continue; // looksLikePoster (777)
            p.getLocationOnScreen(at);
            float left = at[0] / dp, top = at[1] / dp;
            if (top + ph < 0 || top > screenH || pw > screenW * 0.82f || ph > screenH * 0.95f) continue;
            if (top + 2 < 0 || top + 2 > screenH) continue;
            // a row scrolled up under the billboard keeps an on-screen rect but is clipped (1212)
            if (top < scrollTop && Ui.inside(p, m.scroll)) continue;
            if (pw - 20 < 60) continue;
            Pile pile = piles.get(p);
            if (pile == null && counts().containsKey(keyOf(p))) pile = pile(p);
            if (focus != null && isAncestor(focus, p)) { // a focused card collects none
                if (pile != null && pile.n > 0) shake(p, pile, left, top);
                continue;
            }
            if (surf.n >= SURFACES) break;
            surf.x1[surf.n] = left + 10;
            surf.x2[surf.n] = left + pw - 10;
            surf.y[surf.n] = top + 2;
            surfPic[surf.n] = p;
            surfLeft[surf.n] = left;
            surf.n++;
        }
        forget();
    }

    // Posters of screens that went (a closed film page) must not stay reachable from here: each holds its whole page's
    // views. Run after every drop (Posters.collect), not only while snow is drawing.
    void forget() {
        piles.keySet().removeIf(p -> !p.isAttachedToWindow());
        for (int i = surf.n; i < surfPic.length; i++) surfPic[i] = null;
    }

    private static boolean isAncestor(View a, View v) {
        for (View p = v; p != null; p = p.getParent() instanceof View x ? x : null) if (p == a) return true;
        return false;
    }

    private Map<String, Integer> counts() {
        if (counts == null) counts = SnowModel.parseCounts(m.settings().getString("snow_piles", ""));
        return counts;
    }

    // plugin pileKey (874): "tv:123" of the card a poster is on, null without one.
    private static String keyOf(View p) {
        for (int i = 0; i < 5 && p != null; i++) {
            if (p.getTag() instanceof Home.Card c) return c.type() + ":" + c.id();
            p = p.getParent() instanceof View v ? v : null;
        }
        return null;
    }

    // pileOf (956): a poster's pile, made (and redrawn from the remembered count) the first time.
    private Pile pile(Posters.Pic p) {
        float w = p.getWidth() / m.dp;
        Pile pl = piles.get(p);
        if (pl != null && Math.abs(pl.w - w) < 1) return pl;
        if (ui == 1 && screenW == 0) ui = SnowModel.pileUi(m.getResources().getDisplayMetrics().widthPixels / m.dp);
        pl = new Pile(keyOf(p), w, SnowModel.pileHeight(ui), ui);
        piles.put(p, pl);
        mask(pl, p);
        Integer cnt = pl.key == null ? null : counts().get(pl.key);
        float[] out = new float[4];
        for (int i = 0; cnt != null && i < Math.min(cnt, SnowModel.PILE_MAX); i++) {
            SnowModel.restoreGrain(pl.seed, i, pl.w, pl.ui, cfg.sizeMult(), cfg.pileMult(), out);
            add(pl, p, out[0], out[1], out[2], out[3], false);
        }
        pl.appliedAt = SystemClock.uptimeMillis();
        if (pl.n > 0) p.invalidate();
        return pl;
    }

    // The mask is in pixels, drawn in dp: the grains come out as sharp as the screen is.
    private void mask(Pile pl, Posters.Pic p) {
        float dp = m.dp;
        pl.mask = Bitmap.createBitmap(Math.max(1, Math.round(pl.w * dp)), Math.max(1, Math.round(pl.h * dp)), Bitmap.Config.ALPHA_8);
        pl.cv = new Canvas(pl.mask);
        pl.cv.scale(dp, dp);
        Path clip = new Path(); // the poster's rounded corners
        float r = p.radius / dp;
        clip.addRoundRect(0, 0, pl.w, pl.h + r, r, r, Path.Direction.CW);
        pl.cv.clipPath(clip);
        p.cap = pl.mask;
    }

    // One grain into the pile and its mask. dirty: the poster draws it at its next frame.
    private void add(Pile pl, Posters.Pic p, float x, float y, float r, float a, boolean live) {
        if (pl.n * 4 + 4 > pl.g.length) pl.g = java.util.Arrays.copyOf(pl.g, pl.g.length * 2);
        int i = pl.n++ * 4;
        pl.g[i] = x;
        pl.g[i + 1] = y;
        pl.g[i + 2] = r;
        pl.g[i + 3] = a;
        if (live) return; // flushCaps draws it
        drawGrain(pl.cv, grainPaint, x, y, r, a, pl.ui, pl.h);
        pl.drawn = pl.n;
    }

    // The waiting grains into their masks, one upload for the whole batch (see CAP_MS).
    private void flushCaps(long now) {
        if (now - lastMove < QUIET_MS) return;
        for (Map.Entry<Posters.Pic, Pile> e : piles.entrySet()) {
            Pile pl = e.getValue();
            if (pl.drawn < pl.n && now - pl.appliedAt >= CAP_MS) apply(pl, e.getKey(), now);
        }
    }

    private void apply(Pile pl, Posters.Pic p, long now) {
        if (pl.mask == null) return;
        for (int i = pl.drawn; i < pl.n; i++) {
            drawGrain(pl.cv, grainPaint, pl.g[i * 4], pl.g[i * 4 + 1], pl.g[i * 4 + 2], pl.g[i * 4 + 3], pl.ui, pl.h);
        }
        pl.drawn = pl.n;
        pl.appliedAt = now;
        p.invalidate();
    }

    // drawGrain (912): the dot sprite scaled to the grain's side (a circle of 12.4/16 of it) at x, y.
    private static void drawGrain(Canvas c, Paint grainPaint, float x, float y, float r, float a, float gui, int ph) {
        float s = SnowModel.grainSide(r, y, gui, ph);
        grainPaint.setColor(((int) (a * 255) << 24) | 0xffffff);
        c.drawCircle(x + s / 2, y + s / 2, s * SnowModel.DOT_K / 2, grainPaint);
    }

    // The flake that lands on poster j (depositOnCard, 1008).
    @Override
    public void grain(int j, float x, float a) {
        Posters.Pic p = surfPic[j];
        if (p == null || !p.isAttachedToWindow()) return;
        Pile pl = pile(p);
        if (pl.n >= SnowModel.PILE_MAX) return;
        float r = SnowModel.grainR(rng.next(), cfg.sizeMult(), cfg.pileMult());
        add(pl, p, x - surfLeft[j], rng.next() * SnowModel.depth(pl.n, pl.ui), r, a, true);
        if (pl.key != null) {
            Map<String, Integer> c = counts();
            if (!c.containsKey(pl.key) && c.size() >= SnowModel.KEYS_MAX) c.remove(c.keySet().iterator().next());
            c.put(pl.key, pl.n);
            if (!saveQueued) {
                saveQueued = true;
                m.ui.postDelayed(save, SAVE_MS);
            }
        }
    }

    @Override
    public void bottom(float x, float r, float a) {
        view.stripDot(x, r, a);
    }

    private void flush() {
        saveQueued = false;
        if (counts != null) m.settings().edit().putString("snow_piles", SnowModel.formatCounts(counts)).apply();
    }

    // Snow off, or settling off: every pile goes, remembered ones too (1155).
    private void wipe() {
        for (Map.Entry<Posters.Pic, Pile> e : piles.entrySet()) {
            e.getKey().cap = null;
            e.getKey().invalidate();
        }
        piles.clear();
        layers.clear();
        surf.n = 0;
        counts().clear();
        flush();
    }

    // --- the shake-off ---

    // The focus moved to n: the cap of the poster it is on (or in) falls (hover:focus, 1472).
    private void shakeFocused(View n) {
        for (Map.Entry<Posters.Pic, Pile> e : piles.entrySet()) {
            Posters.Pic p = e.getKey();
            if (e.getValue().n == 0 || !isAncestor(n, p)) continue;
            p.getLocationOnScreen(at);
            shake(p, e.getValue(), at[0] / m.dp, at[1] / m.dp);
            return;
        }
    }

    // dropLayers + shakeOffPile (1050, 1106): the cap falls from where the poster is, as a few layers (one when
    // shaking fast, and that one is the cap's own mask), then the pile starts again empty.
    private void shake(Posters.Pic p, Pile pl, float left, float top) {
        // A row clips its cards, so the fall ends at its lower edge when that is above the screen's (1052)
        float floor = view.getHeight() / m.dp + 10;
        for (ViewParent v = p.getParent(); v != null; v = v.getParent()) {
            if (v instanceof HorizontalScrollView hs) {
                hs.getLocationOnScreen(at);
                floor = Math.min(floor, (at[1] + hs.getHeight()) / m.dp + 10);
                break;
            }
        }
        float dist = floor - top;
        long now = SystemClock.uptimeMillis();
        if (dist > 0 && layers.size() <= SnowModel.MAX_LAYERS && pl.mask != null) {
            boolean fast = SnowModel.fast(now, lastDrop, cfg.fastLite());
            lastDrop = now;
            if (fast) {
                apply(pl, p, now); // the cap's own shape, with the grains that waited
                layer(pl.mask, left, top, dist, 0, now);
                pl.mask = null; // the pile is gone with its mask
            } else {
                int n = SnowModel.layers(layers.size(), pl.n);
                int w = pl.mask.getWidth(), h = pl.mask.getHeight(), cnt = pl.n;
                float[] g = java.util.Arrays.copyOf(pl.g, cnt * 4); // the pool draws from a copy: the pile starts again now
                float gui = pl.ui;
                int ph = pl.h;
                float dp = m.dp;
                for (int j = 0; j < n; j++) {
                    int part = j;
                    Layer l = layer(null, left, top, dist, 1, now);
                    m.async(() -> { // bitmap work off the UI thread: a focus move must not wait for it
                        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8);
                        Canvas c = new Canvas(b);
                        c.scale(dp, dp);
                        Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
                        for (int i = part; i < cnt; i += n) drawGrain(c, gp, g[i * 4], g[i * 4 + 1], g[i * 4 + 2], g[i * 4 + 3], gui, ph);
                        l.mask = b;
                    });
                }
            }
        }
        pl.n = 0;
        pl.drawn = 0;
        if (pl.mask == null) mask(pl, p);
        else pl.mask.eraseColor(0);
        p.cap = pl.mask;
        p.invalidate();
        if (pl.key != null && counts().remove(pl.key) != null && !saveQueued) {
            saveQueued = true;
            m.ui.postDelayed(save, SAVE_MS);
        }
        if (view != null) view.kick();
    }

    private Layer layer(Bitmap mask, float left, float top, float dist, int drift, long now) {
        Layer l = new Layer();
        l.mask = mask;
        l.x = left;
        l.y = top;
        l.dist = dist;
        l.vy = rng.range(0.3f, 1.6f);
        l.t0 = SnowModel.fallFrames(dist, l.vy);
        l.drift = drift == 0 ? 0 : rng.range(-0.8f, 0.8f) * l.t0;
        l.start = now;
        layers.add(l);
        return l;
    }

    // Layers still falling at now; the finished ones are dropped. True while any remains.
    boolean fall(long now) {
        for (int i = layers.size() - 1; i >= 0; i--) {
            Layer l = layers.get(i);
            float t = (now - l.start) / SnowModel.FRAME_MS;
            if (t >= l.t0) layers.remove(i);
        }
        return !layers.isEmpty();
    }

    // Where a layer is at now (its mask's top left), into out.
    static void where(Layer l, long now, RectF out) {
        float t = Math.min((now - l.start) / SnowModel.FRAME_MS, l.t0);
        float dy = Math.min(SnowModel.fallY(l.vy, t), l.dist);
        out.set(l.x + l.drift * dy / l.dist, l.y + dy, 0, 0);
    }

    void onSurfaceLost() {
        layers.clear();
    }

    float settleMul() {
        return settleMul;
    }

    // The flakes land on these (SnowView.frame).
    SnowModel.Surfaces surfaces() {
        return cfg.settle() ? surf : null;
    }
}
