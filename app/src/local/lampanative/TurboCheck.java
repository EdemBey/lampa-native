package local.lampanative;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.net.http.SslCertificate;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayInputStream;
import java.net.HttpURLConnection;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Obrut's "confirm you are human" check, passed by a person with the remote. The check is a JavaScript page that can
 * be shown no other way, so this screen (and only this one) holds a WebView: full screen, with a cursor the app draws
 * on top. The d-pad moves the cursor, OK taps once where it is (a real touch down and up sent to the WebView), Back
 * closes. The app never clicks, scripts or reads the page: it only fetches the embed again with the WebView's own
 * cookies (as turbo.mjs does) to see whether the player page now comes, then keeps those cookies and the user agent.
 */
public class TurboCheck extends Activity {
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final int POLL_MS = 2500;
    private static Runnable done; // the sources page's search again (UI thread), run once the check is passed

    private FrameLayout root;
    private WebView web;
    private Cursor cursor;
    private String url, referer, ua;
    private boolean test, passed;
    private final AtomicBoolean asking = new AtomicBoolean();

    static void open(Activity from, Online.Check check, Runnable then) {
        done = then;
        from.startActivity(new Intent(from, TurboCheck.class).putExtra("url", check.url()).putExtra("referer", check.referer()));
    }

    // Debuggable builds only: `am start -n local.lampanative/.Main --ez turbo_check_test true` opens the screen on a
    // harmless page of our own (a button whose tap changes the text), to see the cursor's tap land without the site.
    static void debug(Activity from, Intent i) {
        if ((from.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0 || !i.getBooleanExtra("turbo_check_test", false)) return;
        done = null;
        from.startActivity(new Intent(from, TurboCheck.class).putExtra("test", true));
    }

    @SuppressLint("SetJavaScriptEnabled") // the site's check is a JavaScript page: it cannot be shown without it
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Lang.code = getSharedPreferences("settings", MODE_PRIVATE).getString("language", Lang.code); // after process death Main hasn't run
        Intent i = getIntent();
        test = i.getBooleanExtra("test", false) && (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        url = i.getStringExtra("url");
        referer = i.getStringExtra("referer");
        if (!test && (url == null || !TurboRows.trusted(url) || referer == null || !referer.startsWith("https://"))) {
            finish();
            return;
        }
        float dp = getResources().getDisplayMetrics().density;
        root = new FrameLayout(this);
        root.setBackgroundColor(0xff111111);
        web = new WebView(this);
        web.setFocusable(false); // keys go to the cursor, never into the page
        web.setFocusableInTouchMode(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setGeolocationEnabled(false);
        s.setSupportMultipleWindows(false);
        ua = s.getUserAgentString();
        // No addJavascriptInterface: the page reaches nothing of the app. Fresh cookies, as turbo.mjs drops wd_approval.
        CookieManager cm = CookieManager.getInstance();
        cm.removeAllCookies(null);
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true); // the check's own frames sit on other obrut hosts
        web.setWebViewClient(new WebViewClient() {
            // The page itself stays on obrut; its frames and scripts load as the page asks.
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return r.isForMainFrame() && !inside(r.getUrl());
            }

            // Android 6 to 7.0: the WebView knows no Let's Encrypt root, and obrut's pages are signed by it. Proceed only
            // when the app's own check (LegacyTls: the system's roots plus ISRG X1) passes for this certificate and host.
            @Override
            @SuppressLint("WebViewClientOnReceivedSslError") // proceeds only after LegacyTls.webTrusts
            public void onReceivedSslError(WebView v, SslErrorHandler handler, SslError error) {
                byte[] der = SslCertificate.saveState(error.getCertificate()).getByteArray("x509-certificate");
                X509Certificate site = null;
                try {
                    if (der != null) site = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(der));
                } catch (CertificateException e) {
                    // refused below
                }
                if (LegacyTls.webTrusts(site, Uri.parse(error.getUrl()).getHost())) handler.proceed();
                else handler.cancel();
            }

            @Override
            public void onPageFinished(WebView v, String at) {
                probe();
            }

            @Override
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                Log.w(Main.TAG, "turbo check: the page's process went");
                finish();
                return true;
            }
        });
        root.addView(web, -1, -1);
        cursor = new Cursor(this, dp);
        root.addView(cursor, -1, -1);
        TextView hint = new TextView(this);
        hint.setText(test ? "Test page: move the cursor onto the button and press OK"
            : Lang.t("Move the cursor with the remote and press OK on the checkbox. Back closes."));
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(16);
        hint.setBackgroundColor(0xcc000000);
        hint.setPadding((int) (16 * dp), (int) (8 * dp), (int) (16 * dp), (int) (8 * dp));
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        at.bottomMargin = (int) (16 * dp);
        root.addView(hint, at);
        setContentView(root);
        if (test) {
            web.loadDataWithBaseURL("https://obrut.show/", "<body style='margin:0;background:#fff;color:#000;font:48px sans-serif'>"
                + "<p id=t style='padding:40px'>Not tapped yet</p>"
                + "<button style='margin:40px;width:600px;height:200px;font-size:48px' onclick=\"document.getElementById('t').textContent='Tapped by the cursor'\">Tap me</button>",
                "text/html", "utf-8", null);
        } else {
            // A HashMap, not Map.of: Android 6's WebView removes from the headers it is given (immutable: a crash)
            Map<String, String> h = new HashMap<>();
            h.put("Referer", referer);
            web.loadUrl(url, h);
            UI.postDelayed(this::poll, POLL_MS);
        }
    }

    // The check can pass without the page reloading: ask again now and then, as the plugin polled /turbo/status.
    private void poll() {
        if (passed || isFinishing()) return;
        probe();
        UI.postDelayed(this::poll, POLL_MS);
    }

    private static boolean inside(Uri u) {
        String host = u.getHost();
        return "https".equals(u.getScheme()) && host != null && TurboRows.obrut(host.toLowerCase(java.util.Locale.ROOT));
    }

    // turbo.mjs's signal: the embed page now holds the player. Read natively with the WebView's cookies and agent;
    // nothing is injected into the page and nothing of it is touched.
    private void probe() {
        if (test || passed || !asking.compareAndSet(false, true)) return;
        String cookies = CookieManager.getInstance().getCookie(url);
        new Thread(() -> {
            boolean player = false;
            try {
                HttpURLConnection c = Net.open(url, 20000);
                c.setRequestProperty("User-Agent", ua);
                c.setRequestProperty("Referer", referer);
                if (cookies != null) {
                    c.setRequestProperty("Cookie", cookies);
                    c.setInstanceFollowRedirects(false); // a redirect would carry the cookie to another host
                }
                Net.Answer a = Net.send(c, null, null);
                // obrut has no such title: past the check its embed answers 404, not the player (turbo.mjs approves that too)
                player = TurboApproval.isPlayer(a.body()) || a.code() == 404 && TurboApproval.hasApproval(cookies);
            } catch (Exception e) {
                Log.w(Main.TAG, "turbo check: probe", e);
            }
            boolean got = player;
            UI.post(() -> {
                asking.set(false);
                if (got) approved(cookies);
            });
        }, "turbo-check").start();
    }

    private void approved(String cookies) {
        if (passed || isDestroyed()) return;
        TurboApproval.Approval a = TurboApproval.make(TurboRows.host(java.net.URI.create(url)), cookies, ua, System.currentTimeMillis());
        if (a == null) return;
        passed = true;
        Turbo.approve(a);
        CookieManager.getInstance().flush();
        Log.i(Main.TAG, "turbo check: passed");
        Toast.makeText(this, Lang.t("Turbo: done"), Toast.LENGTH_SHORT).show();
        Runnable then = done;
        done = null;
        finish();
        if (then != null) then.run();
    }

    // One tap at the cursor: a real touch down and up on the WebView, 70 ms apart (a tap, not a press).
    private void tap() {
        float x = cursor.x, y = cursor.y;
        long t = SystemClock.uptimeMillis();
        send(MotionEvent.ACTION_DOWN, t, t, x, y);
        UI.postDelayed(() -> {
            if (web != null) send(MotionEvent.ACTION_UP, t, SystemClock.uptimeMillis(), x, y);
        }, 70);
        cursor.pulse();
    }

    private void send(int action, long down, long now, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, now, action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        web.dispatchTouchEvent(e);
        e.recycle();
    }

    @Override
    public boolean onKeyDown(int key, KeyEvent e) {
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_LEFT: cursor.move(-1, 0, e.getRepeatCount()); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: cursor.move(1, 0, e.getRepeatCount()); return true;
            case KeyEvent.KEYCODE_DPAD_UP: cursor.move(0, -1, e.getRepeatCount()); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: cursor.move(0, 1, e.getRepeatCount()); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (e.getRepeatCount() == 0) tap();
                return true;
            default: return super.onKeyDown(key, e);
        }
    }

    @Override
    protected void onDestroy() {
        UI.removeCallbacksAndMessages(null);
        if (!passed) done = null;
        if (web != null) { // the product has no other WebView: nothing of it stays
            root.removeView(web);
            web.stopLoading();
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    // The old commit's ring (80d00ab): 28 px, a white 3 px stroke over a dark 2 px edge, so it shows on light pages and
    // dark; filled half-white for 200 ms on a tap. Speed: the old step was 4 % of the shorter side, here 2 % (the box is
    // small on a full screen), up to 5 times that while a key is held.
    private static final class Cursor extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float dp;
        float x, y;
        private boolean pulse, placed;

        Cursor(Context c, float dp) {
            super(c);
            this.dp = dp;
            setFocusable(false);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            if (!placed) { // the centre once, then where the person put it
                x = w / 2f;
                y = h / 2f;
                placed = true;
            }
        }

        void move(int dx, int dy, int held) {
            float step = Math.max(12 * dp / 2, Math.min(getWidth(), getHeight()) * 0.02f) * (1 + Math.min(held, 12) / 3f);
            x = Math.max(0, Math.min(getWidth() - 1, x + dx * step));
            y = Math.max(0, Math.min(getHeight() - 1, y + dy * step));
            invalidate();
        }

        void pulse() {
            pulse = true;
            invalidate();
            UI.postDelayed(() -> {
                pulse = false;
                invalidate();
            }, 200);
        }

        @Override
        protected void onDraw(Canvas c) {
            float r = 14 * dp;
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0x99000000);
            paint.setStrokeWidth(7 * dp);
            c.drawCircle(x, y, r, paint);
            paint.setColor(Color.WHITE);
            paint.setStrokeWidth(3 * dp);
            c.drawCircle(x, y, r, paint);
            if (pulse) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0x80ffffff);
                c.drawCircle(x, y, r, paint);
            }
        }
    }
}
