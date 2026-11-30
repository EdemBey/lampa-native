package local.lampanative;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

/**
 * The falling snow: one overlay above the window, not focusable and not clickable. It is a SurfaceView with its own
 * small buffer (one pixel to the dp, as the plugin's canvas on a TV: dpr 1), so a flake never makes the window redraw: software drawing would otherwise
 * repaint the whole 1080p window on each step. Nothing is registered with the Choreographer unless the snow is
 * running; paused or off, the app is idle again. The drawing (lock, clear, 240 flakes, post) is on its own thread at the screen's rate: the UI
 * thread only steps the model (24 a second) and publishes it; falling caps are timed by the drawer's own clock. Flakes are primitive arrays (SnowModel.Flakes), drawn with one call
 * each into the surface the compositor scales up.
 */
final class SnowView extends SurfaceView implements SurfaceHolder.Callback, Choreographer.FrameCallback {
    private final Snow snow;
    private final SnowModel.Flakes flakes = new SnowModel.Flakes(new SnowModel.Rng(0x51de));
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect(0, 0, 64, 64);
    private final RectF dst = new RectF(), pos = new RectF();
    private final Bitmap[] sprites = new Bitmap[3]; // the 6-armed flakes, 8-bit masks drawn white
    private final Bitmap strip = Bitmap.createBitmap(1920, SnowModel.STRIP_H, Bitmap.Config.ALPHA_8); // dp wide: plenty
    private final Canvas stripCanvas = new Canvas(strip);
    private final Paint stripPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean stripUsed;
    private SnowModel.Config cfg;
    private boolean running, windowShown, windowFocused;
    private long lastDrawn;
    // The last step, published for the drawer thread (guarded by lock); the drawer copies it into the d* arrays.
    private static final int MAX = SnowModel.Flakes.MAX;
    private static final long DRAW_MS = 33; // 30 fps (the plugin steps at 24); positions are extrapolated by time, so motion stays even
    private final Object lock = new Object();
    private final float[] px = new float[MAX], py = new float[MAX]; // positions before the step (UI thread)
    private final float[] sx = new float[MAX], sy = new float[MAX], svx = new float[MAX], svy = new float[MAX],
        sr = new float[MAX], sa = new float[MAX]; // svx, svy: dp per ms of the step
    private final byte[] sk = new byte[MAX];
    private Snow.Layer[] lLayer = new Snow.Layer[16];
    private int snapN, snapL;
    private long snapAt;
    private float snapW = 1, snapH = 1;
    private boolean ready, quit;
    private Thread drawer; // UI thread only
    private final float[] dx = new float[MAX], dy = new float[MAX], dvx = new float[MAX], dvy = new float[MAX],
        dr = new float[MAX], da = new float[MAX]; // the drawer's copy
    private final byte[] dk = new byte[MAX];
    private Snow.Layer[] dLayer = new Snow.Layer[16];
    private int dN, dL;
    private long dAt;
    private float dW = 1, dH = 1;

    SnowView(Context c, Snow snow) {
        super(c);
        this.snow = snow;
        setFocusable(false);
        setClickable(false);
        setZOrderOnTop(true);
        getHolder().setFormat(PixelFormat.TRANSLUCENT);
        getHolder().addCallback(this);
        setVisibility(INVISIBLE); // no surface until it runs
        windowShown = true;
        windowFocused = true;
    }

    void config(SnowModel.Config c) {
        float ratio = cfg == null ? 1 : c.fallMult() / cfg.fallMult(); // a new fall speed rescales the flakes' own (2248)
        cfg = c;
        flakes.fill(c.flakes(), c, w(), h());
        if (ratio != 1) for (int i = 0; i < flakes.n; i++) flakes.vy[i] *= ratio;
    }

    void refill() {
        if (cfg != null) flakes.refill(cfg, w(), h());
    }

    // The window in dp: the plugin's CSS px, which is what its numbers are in.
    private float w() {
        return Math.max(1, getWidth() / getResources().getDisplayMetrics().density);
    }

    private float h() {
        return Math.max(1, getHeight() / getResources().getDisplayMetrics().density);
    }

    boolean running() {
        return running;
    }

    // The window is shown, has the focus and this view is in it: the screen is on, no other app is on top.
    boolean shown() {
        return isAttachedToWindow() && windowShown && windowFocused;
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        windowShown = visibility == VISIBLE;
        snow.evaluate();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        windowFocused = hasFocus;
        snow.evaluate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        snow.evaluate();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    void start() {
        if (running) return;
        running = true;
        lastDrawn = 0;
        stripCanvas.drawColor(0, PorterDuff.Mode.CLEAR); // a new start has no snow on the screen's foot (resize, 684)
        stripUsed = false;
        flakes.refill(cfg, w(), h());
        setVisibility(VISIBLE);
        if (getHolder().getSurface().isValid()) startDrawer(); // else surfaceCreated does
        Choreographer.getInstance().postFrameCallback(this);
    }

    void stop() {
        if (!running) return;
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
        stopDrawer();
        snow.onSurfaceLost();
        setVisibility(INVISIBLE);
    }

    // A flake at the screen's foot (drawAccDot, 825): a dot in the strip's top, kept until the next start.
    void stripDot(float x, float r, float a) {
        int s = (int) (r * 2);
        stripPaint.setColor(((int) (a * 255) << 24) | 0xffffff);
        stripCanvas.drawCircle(x + s / 2f, 2 + s / 2f, s * SnowModel.DOT_K / 2, stripPaint);
        stripUsed = true;
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        holder.setFixedSize(Math.max(1, (int) w()), Math.max(1, (int) h()));
        if (running) startDrawer();
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
        // sizes follow the view: the next frame draws into it
    }

    // No draw after this returns: the drawer is joined (it is at most one frame's work from done).
    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        stopDrawer();
    }

    // loop (1384): one model step when the interval has passed (the plugin's 24 frames a second), then the next callback.
    // The step stays here (it touches the posters' views); the drawer thread draws at DRAW_MS from the last step's
    // positions and speeds, so the snow and the falling caps move at the screen's rate whatever the UI thread is doing.
    @Override
    public void doFrame(long nanos) {
        if (!running) return;
        long now = SystemClock.uptimeMillis();
        float interval = 1000f / SnowModel.FPS;
        float dt = lastDrawn == 0 ? interval : now - lastDrawn;
        if (dt >= interval - 4) {
            lastDrawn = now;
            frame(Math.min(dt, 100), now);
        }
        if (running) Choreographer.getInstance().postFrameCallbackDelayed(this, (long) interval - 6);
    }

    private void frame(float dt, long now) {
        snow.tick(now);
        if (!running) return;
        float w = w(), h = h();
        System.arraycopy(flakes.x, 0, px, 0, flakes.n);
        System.arraycopy(flakes.y, 0, py, 0, flakes.n);
        flakes.step(dt, w, h, snow.surfaces(), cfg.settleIntensity(), snow.settleMul(), snow);
        if (!getHolder().getSurface().isValid()) return;
        snow.fall(now);
        synchronized (lock) {
            snapW = w;
            snapH = h;
            snapN = flakes.n;
            snapAt = now;
            for (int i = 0; i < snapN; i++) {
                float dx = flakes.x[i] - px[i], dy = flakes.y[i] - py[i];
                boolean jumped = Math.abs(dx) > 40 || Math.abs(dy) > 40; // recycled to the top: no speed to carry on with
                sx[i] = flakes.x[i];
                sy[i] = flakes.y[i];
                svx[i] = jumped ? 0 : dx / dt;
                svy[i] = jumped ? 0 : dy / dt;
            }
            System.arraycopy(flakes.r, 0, sr, 0, snapN);
            System.arraycopy(flakes.a, 0, sa, 0, snapN);
            System.arraycopy(flakes.k, 0, sk, 0, snapN);
            publishLayers();
            ready = true;
            lock.notifyAll();
        }
    }

    // A cap began to fall (Snow.shake): the drawer must see it now, not at the next model step.
    void kick() {
        synchronized (lock) {
            publishLayers();
        }
    }

    private void publishLayers() { // under lock, UI thread
        snapL = snow.layers.size();
        if (snapL > lLayer.length) lLayer = new Snow.Layer[snapL];
        for (int i = 0; i < snapL; i++) lLayer[i] = snow.layers.get(i); // a layer is never changed once made
    }

    // The drawer's thread: one frame every DRAW_MS from the published step, until it is stopped with the surface.
    private void startDrawer() {
        if (drawer != null) return;
        quit = false;
        drawer = new Thread(this::drawLoop, "snow");
        drawer.start();
    }

    private void stopDrawer() {
        Thread t = drawer;
        if (t == null) return;
        drawer = null;
        synchronized (lock) {
            quit = true;
            ready = false;
            lock.notifyAll();
        }
        try {
            t.join(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void drawLoop() {
        long next = SystemClock.uptimeMillis();
        while (true) {
            synchronized (lock) {
                while (!ready && !quit) {
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                if (quit) return;
                dN = snapN;
                dAt = snapAt;
                dW = snapW;
                dH = snapH;
                System.arraycopy(sx, 0, dx, 0, dN);
                System.arraycopy(sy, 0, dy, 0, dN);
                System.arraycopy(svx, 0, dvx, 0, dN);
                System.arraycopy(svy, 0, dvy, 0, dN);
                System.arraycopy(sr, 0, dr, 0, dN);
                System.arraycopy(sa, 0, da, 0, dN);
                System.arraycopy(sk, 0, dk, 0, dN);
                dL = snapL;
                if (dL > dLayer.length) dLayer = new Snow.Layer[dL];
                System.arraycopy(lLayer, 0, dLayer, 0, dL);
            }
            draw(SystemClock.uptimeMillis());
            next += DRAW_MS;
            long wait = next - SystemClock.uptimeMillis();
            if (wait > 0) {
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException e) {
                    return;
                }
            } else {
                next = SystemClock.uptimeMillis(); // late: no catching up with a burst
            }
        }
    }

    private void draw(long now) {
        SurfaceHolder holder = getHolder();
        Canvas c;
        try {
            if (!holder.getSurface().isValid()) return;
            c = holder.lockCanvas();
        } catch (IllegalStateException | IllegalArgumentException e) {
            return; // the surface went between the check and the lock
        }
        if (c == null) return;
        try {
            c.drawColor(0, PorterDuff.Mode.CLEAR);
            c.scale(holder.getSurfaceFrame().width() / dW, holder.getSurfaceFrame().height() / dH); // 1 if dp-sized
            if (stripUsed) { // written by the UI thread's steps: a torn dot at worst
                paint.setColor(0xffffffff);
                paint.setAlpha(255);
                c.drawBitmap(strip, 0, dH - SnowModel.STRIP_H, paint);
            }
            drawFlakes(c, Math.min(now - dAt, 100));
            float dpi = getResources().getDisplayMetrics().density;
            for (int i = 0; i < dL; i++) {
                Snow.Layer l = dLayer[i];
                if ((now - l.start) / SnowModel.FRAME_MS >= l.t0) continue; // landed: Snow.fall removes it at its next step
                Bitmap mask = l.mask;
                if (mask == null) continue; // the pool is still drawing it
                Snow.where(l, now, pos);
                paint.setAlpha(255);
                dst.set(pos.left, pos.top, pos.left + mask.getWidth() / dpi, pos.top + mask.getHeight() / dpi);
                c.drawBitmap(mask, null, dst, paint);
            }
        } finally {
            holder.unlockCanvasAndPost(c);
        }
    }

    // ahead: ms since the step the positions are from; a flake goes on at the speed it had in that step.
    private void drawFlakes(Canvas c, float ahead) {
        paint.setColor(0xffffffff);
        for (int i = 0; i < dN; i++) {
            int size = (int) (dr[i] * 2);
            float x = dx[i] + dvx[i] * ahead, y = dy[i] + dvy[i] * ahead;
            if (y + size < 0) continue; // still above the screen: a fall's first seconds
            paint.setAlpha((int) (da[i] * 255));
            int k = dk[i];
            if (k == 0) {
                c.drawCircle(x + size / 2f, y + size / 2f, size * SnowModel.DOT_K / 2, paint);
            } else {
                dst.set(x, y, x + size, y + size);
                c.drawBitmap(sprite(k - 1), src, dst, paint);
            }
        }
    }

    // makeSnowflakeSprite (539): 6 spokes with side branches, the line wider for the richer variants.
    private Bitmap sprite(int v) {
        if (sprites[v] != null) return sprites[v];
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ALPHA_8);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xffffffff);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(new float[] {3.0f, 3.8f, 4.6f}[v]);
        float cx = 32, cy = 32, rr = 22;
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            c.drawLine(cx, cy, cx + ca * rr, cy + sa * rr, p);
            float bx = cx + ca * rr * 0.55f, by = cy + sa * rr * 0.55f, br = rr * 0.22f;
            for (int s = -1; s <= 1; s += 2) {
                double aa = a + s * Math.PI / 6;
                c.drawLine(bx, by, bx + (float) Math.cos(aa) * br, by + (float) Math.sin(aa) * br, p);
                if (v >= 1) {
                    float b2x = cx + ca * rr * 0.78f, b2y = cy + sa * rr * 0.78f, b2r = rr * 0.18f;
                    c.drawLine(b2x, b2y, b2x + (float) Math.cos(aa) * b2r, b2y + (float) Math.sin(aa) * b2r, p);
                }
            }
            if (v == 2) {
                float tx = cx + ca * rr, ty = cy + sa * rr;
                c.drawLine(tx + sa * 2.2f, ty - ca * 2.2f, tx - sa * 2.2f, ty + ca * 2.2f, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, v == 0 ? 2.2f : 2.6f, p);
        sprites[v] = b;
        return b;
    }
}
