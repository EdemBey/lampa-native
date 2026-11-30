package local.lampanative;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * The owner's garland.js, natively: a string of coloured bulbs under the head bar. One thin view at the top of the page,
 * not focusable. The wire and sockets are drawn once into a bitmap the size of the band; the bulbs are 14 small sprites
 * (a halo baked in, no blur at draw time). Every GarlandMath.TICK_MS one message invalidates this view only; the message is
 * posted only while the garland is on, attached, shown, the window has focus and the screen is on, so off or hidden the app
 * is idle (no message, no frame). Under a sheet or the menu it draws nothing but keeps polling, as the plugin does.
 */
final class GarlandView extends View {
    private final SharedPreferences prefs;
    private final BooleanSupplier covered;
    private final float d; // density
    private final int screenW;
    private GarlandMath.Config cfg = new GarlandMath.Config(false, 0, 0);
    private GarlandMath.Look look;
    private Bitmap layer;
    private final Bitmap[] halo = new Bitmap[GarlandMath.COLORS.length], plain = new Bitmap[GarlandMath.COLORS.length];
    private float[] xs = new float[0], ys = new float[0];
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private boolean pending, under, focused, screenOn = true;
    private final Runnable tick = this::onTick;
    // held here: the store keeps its listeners weakly
    private final SharedPreferences.OnSharedPreferenceChangeListener watch = (p, key) -> {
        if (key == null || key.startsWith("garlandfx_")) reload();
    };

    private GarlandView(Context c, SharedPreferences prefs, BooleanSupplier covered) {
        super(c);
        this.prefs = prefs;
        this.covered = covered;
        d = c.getResources().getDisplayMetrics().density;
        screenW = c.getResources().getDisplayMetrics().widthPixels;
        setFocusable(false);
        setClickable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Hero.buildHead's one hook: a garland beside the bar for as long as the bar is on a page. */
    static void follow(Main m, View bar) {
        GarlandView[] mine = new GarlandView[1];
        bar.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                v.post(() -> { // not inside the parent's own attach
                    if (mine[0] != null || !v.isAttachedToWindow() || !(v.getParent() instanceof FrameLayout page)) return;
                    mine[0] = new GarlandView(m, m.settings(), () -> m.overlay != null);
                    page.addView(mine[0], new FrameLayout.LayoutParams(-1, 1));
                });
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                v.post(() -> {
                    if (v.isAttachedToWindow() || mine[0] == null) return;
                    if (mine[0].getParent() instanceof ViewGroup g) g.removeView(mine[0]);
                    mine[0] = null;
                });
            }
        });
    }

    private void reload() {
        Map<String, ?> all = prefs.getAll();
        GarlandMath.Config c = GarlandMath.config(all.get("garlandfx_enabled"), all.get("garlandfx_mode"),
            all.get("garlandfx_quality"));
        if (!Theme.hero()) c = new GarlandMath.Config(false, c.mode(), c.quality());
        boolean was = cfg.on();
        cfg = c;
        if (c.on()) {
            GarlandMath.Look l = GarlandMath.look(c, screenW / d);
            if (!l.equals(look)) build(l);
        } else {
            release();
        }
        if (was || c.on()) invalidate();
        sync();
    }

    private void release() {
        look = null;
        layer = null;
        java.util.Arrays.fill(halo, null);
        java.util.Arrays.fill(plain, null);
        ViewGroup.LayoutParams lp = getLayoutParams();
        if (lp != null && lp.height != 1) {
            lp.height = 1;
            setLayoutParams(lp);
        }
    }

    private void build(GarlandMath.Look l) {
        look = l;
        int band = l.band(d);
        ViewGroup.LayoutParams lp = getLayoutParams();
        if (lp != null && lp.height != band) {
            lp.height = band;
            setLayoutParams(lp);
        }
        layer = Bitmap.createBitmap(screenW, band, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(layer);
        c.scale(d, d);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);
        p.setColor(0x66000000); // garland.js:815: rgba(0,0,0,.40)
        float w = screenW / d;
        Path wire = new Path();
        for (int i = 0; i < l.count(); i++) { // garland.js:819-838: quadratic hops through the bulbs' wire points
            float x = l.t(i) * w, y = l.wireAt(i);
            if (i == 0) {
                wire.moveTo(x, y);
            } else {
                float px = l.t(i - 1) * w, py = l.wireAt(i - 1);
                wire.quadTo(px, py, (px + x) / 2, (py + y) / 2);
                if (i == l.count() - 1) wire.quadTo(x, y, x, y);
            }
        }
        c.drawPath(wire, p);
        p.setStrokeWidth(1.3f);
        p.setColor(0x8c000000); // garland.js:868: rgba(0,0,0,.55)
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(0xd9141414); // garland.js:875: rgba(20,20,20,.85)
        RectF r = new RectF();
        for (int i = 0; i < l.count(); i++) {
            float x = l.t(i) * w, top = l.socketTop(i);
            c.drawLine(x, l.wireAt(i) - 2, x, top, p);
            r.set(x - l.size() * 0.75f, top, x + l.size() * 0.75f, top + l.size() * 0.9f);
            c.drawRoundRect(r, 3, 3, fill);
        }
        xs = new float[l.count()];
        ys = new float[l.count()];
        for (int i = 0; i < l.count(); i++) {
            xs[i] = l.t(i) * screenW;
            ys[i] = l.bulbY(i) * d;
        }
        for (int i = 0; i < halo.length; i++) {
            halo[i] = sprite(GarlandMath.COLORS[i], l.size() * d, l.glow(), l.sprite(d));
            plain[i] = sprite(GarlandMath.COLORS[i], l.size() * d, 0, l.sprite(d));
        }
    }

    // garland.js:701-724: the halo (radial gradient: white, then the colour, then nothing) behind the bulb and its glint.
    private static Bitmap sprite(int color, float size, float glow, int s) {
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float cx = s / 2f, cy = s / 2f + size * 0.10f;
        if (glow > 0) {
            float r = size * 1.6f;
            int rgb = color & 0xffffff;
            // canvas gradients start at radius .2 size: those are the first stop (0, .25 of the way, 1)
            float s0 = 0.2f / 1.6f, s1 = (0.2f + 0.25f * 1.4f) / 1.6f;
            p.setShader(new RadialGradient(cx, cy, r, new int[] {
                (Math.round(0.08f * glow * 255) << 24) | 0xffffff,
                (Math.round(0.30f * glow * 255) << 24) | rgb, rgb}, new float[] {s0, s1, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, p);
            p.setShader(null);
        }
        p.setColor(color);
        c.drawOval(cx - size * 0.9f, cy - size * 1.18f, cx + size * 0.9f, cy + size * 1.18f, p);
        p.setColor(0x33ffffff);
        c.save();
        c.rotate(-0.2f * 57.29578f, cx - size * 0.18f, cy - size * 0.15f);
        float gx = cx - size * 0.18f, gy = cy - size * 0.15f;
        c.drawOval(gx - size * 0.2f, gy - size * 0.32f, gx + size * 0.2f, gy + size * 0.32f, p);
        c.restore();
        return b;
    }

    @Override
    protected void onDraw(Canvas c) {
        if (layer == null || !cfg.on() || under) return;
        c.drawBitmap(layer, 0, 0, null);
        long now = SystemClock.uptimeMillis();
        for (int i = 0; i < xs.length; i++) {
            float p = GarlandMath.phase(now, i);
            Bitmap s = GarlandMath.glow(p) > 0.05f ? halo[i % halo.length] : plain[i % halo.length];
            paint.setAlpha((int) (GarlandMath.alpha(p) * 255));
            c.drawBitmap(s, xs[i] - s.getWidth() / 2f, ys[i] - s.getHeight() / 2f, paint);
        }
    }

    private void onTick() {
        pending = false;
        boolean now = covered.getAsBoolean();
        boolean flip = now != under;
        under = now;
        if (flip && !now) reload(); // a sheet closes: Settings may have changed it
        sync();
        if (cfg.on() && (!under || flip)) invalidate(); // ours only; once more to clear when a sheet covers
    }

    // Starts or stops the message loop to match whether anyone sees the garland.
    private void sync() {
        boolean run = GarlandMath.ticks(cfg.on(), isAttachedToWindow(), isShown(), focused, screenOn);
        if (run && !pending) {
            pending = true;
            postDelayed(tick, GarlandMath.TICK_MS);
        } else if (!run && pending) {
            pending = false;
            removeCallbacks(tick);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        focused = hasWindowFocus();
        under = covered.getAsBoolean();
        prefs.registerOnSharedPreferenceChangeListener(watch);
        reload();
    }

    @Override
    protected void onDetachedFromWindow() {
        prefs.unregisterOnSharedPreferenceChangeListener(watch);
        pending = false;
        removeCallbacks(tick);
        release();
        super.onDetachedFromWindow();
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        focused = has;
        sync();
    }

    @Override
    protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (isAttachedToWindow()) sync();
    }

    @Override
    public void onScreenStateChanged(int state) {
        super.onScreenStateChanged(state);
        screenOn = state != SCREEN_STATE_OFF;
        sync();
    }
}
