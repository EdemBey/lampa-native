package local.lampanative;

import android.os.Looper;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;

/**
 * A key a reference plugin carries inside its own source (PluginKeys), fetched from the same URL the owner's Lampa
 * loads, kept in the app's own preferences a few days so the plugin is not downloaded on every start, and aged
 * the moment the service answers 401/403 with it (then fetched once more, at most once per run; the old one stays
 * as the fallback if that fails). Two of them: the
 * КП/IMDb key of rating.js (the explicit "kp_key" setting of ExtraScores always wins over it) and the Kodik token of
 * online_mod.js. The value is never logged and never leaves the app's preferences.
 */
final class KpKeyLoader extends Main.Part implements Kodik.Keys {
    // One named key: where its plugin is, how big it may be, how the value is read out of the plugin's text.
    record Spec(String label, String url, int maxSize, String keyPref, Function<String, String> extract) {}

    static final String PLUGIN_URL = "https://nb557.github.io/plugins/rating.js";
    static final Spec RATING = new Spec("ratings", PLUGIN_URL, 200 * 1024, "kp_key_plugin", PluginKeys::ratingKpKey); // ~100 KB
    static final Spec KODIK = new Spec("kodik", "https://edembey.github.io/lampa-torbox/plugin/online_mod.js", 2 * 1024 * 1024,
        "kodik_token_plugin", PluginKeys::kodikToken); // ~1 MB
    // The Kinopoisk retry's proxy and second key (KpRetry): "host key" in one value, from the same plugin as KODIK.
    static final Spec KP_RETRY = new Spec("kp retry", KODIK.url(), KODIK.maxSize(), "kp_retry_plugin", PluginKeys::kpRetry);
    // Lampa's published app (the file the web Lampa itself loads; the source repo is not public), ~2.5 MB.
    static final Spec TMDB = new Spec("tmdb", "https://raw.githubusercontent.com/yumata/lampa/main/app.min.js",
        4 * 1024 * 1024, "tmdb_key_plugin", PluginKeys::tmdbKey);
    private static final long TTL = 3L * 24 * 60 * 60 * 1000; // a few days: the plugin's key rarely changes

    private final Spec spec;
    private volatile String key; // null: not loaded yet, "": asked, none found
    private boolean loading; // UI thread only
    private volatile boolean deniedOnce;

    KpKeyLoader(Main m) {
        this(m, RATING);
        // ExtraScores makes this one at start: the Kodik provider (a static, like Online's others) is given its own
        // loader here, as Main is not this file's to edit.
        Kodik.install(new KpKeyLoader(m, KODIK));
        KpRetry.parts = new KpKeyLoader(m, KP_RETRY)::await;
        Workerless.install(new KpKeyLoader(m, TMDB));
        // Posted: this runs in Main's constructor, before its context is attached (settings() threw on a slow box)
        new android.os.Handler(Looper.getMainLooper()).post(() -> m.async(Workerless::key)); // warm: a URL built on the UI thread (a person's page) reads the key from the preferences
    }

    KpKeyLoader(Main m, Spec spec) {
        super(m);
        this.spec = spec;
    }

    // For a worker thread (a balancer's search): the key at once from the preferences, else fetched now; null when the
    // plugin has none or can't be reached.
    @Override
    public String await() {
        if (Looper.myLooper() == Looper.getMainLooper()) return m.settings().getString(spec.keyPref(), "").isEmpty() ? null
            : m.settings().getString(spec.keyPref(), ""); // never a download on the UI thread: what is stored, however old
        // Not under a lock: a download that trickles would hold every caller (two at once may fetch, harmlessly).
        String c = cached();
        if (c != null) return c;
        String got = download();
        if (got != null) {
            store(got);
            return got;
        }
        String last = m.settings().getString(spec.keyPref(), ""); // the last good one outlives its TTL
        return last.isEmpty() ? null : last;
    }

    private String cached() {
        String c = m.settings().getString(spec.keyPref(), "");
        long at = m.settings().getLong(spec.keyPref() + "_at", 0);
        return !c.isEmpty() && System.currentTimeMillis() - at < TTL ? c : null;
    }

    private void store(String k) {
        m.settings().edit().putString(spec.keyPref(), k).putLong(spec.keyPref() + "_at", System.currentTimeMillis()).apply();
    }

    private String download() {
        try {
            return spec.extract().apply(new String(fetch(spec.url(), spec.maxSize()), StandardCharsets.UTF_8));
        } catch (Exception e) {
            Log.w(Main.TAG, spec.label() + " plugin", e);
            return null;
        }
    }

    // The key to use now; null while none is known yet (ask again on the next want(), as a poster retry does).
    String get() {
        if (key == null) load();
        return key == null || key.isEmpty() ? null : key;
    }

    private void load() {
        if (loading) return;
        String cached = cached();
        if (cached != null) {
            key = cached;
            return;
        }
        loading = true;
        m.async(() -> {
            String k = download();
            m.ui.post(() -> {
                loading = false;
                key = k == null ? "" : k;
                if (k != null) {
                    store(k);
                    Log.i(Main.TAG, spec.label() + ": key ready");
                } else {
                    Log.i(Main.TAG, spec.label() + ": no key in the plugin");
                }
            });
        });
    }

    // The service rejected the cached key (401/403): drop it so the next ask fetches again, once per run.
    @Override
    public void invalidate() {
        if (deniedOnce) return;
        deniedOnce = true;
        key = null;
        m.settings().edit().remove(spec.keyPref() + "_at").apply(); // aged, not dropped: kept if the refresh fails
    }

    private static byte[] fetch(String url, int max) throws IOException {
        HttpURLConnection c = Net.open(url, 15000);
        try {
            int code = c.getResponseCode();
            if (code >= 400) throw new Net.Status(code);
            int len = c.getContentLength();
            if (len > max) throw new IOException("plugin too large: " + len);
            try (InputStream in = c.getInputStream()) {
                return readCapped(in, max);
            }
        } finally {
            c.disconnect();
        }
    }

    // Body.read's buffer doubles without limit: here the size is capped instead, since the file comes from the web.
    private static byte[] readCapped(InputStream in, int cap) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(16384);
        byte[] buf = new byte[16384];
        int total = 0, r;
        long end = System.nanoTime() + 20_000_000_000L; // the reads have timeouts, but a trickle would never end
        while ((r = in.read(buf)) >= 0) {
            if (System.nanoTime() > end) throw new IOException("plugin too slow");
            total += r;
            if (total > cap) throw new IOException("plugin too large");
            out.write(buf, 0, r);
        }
        return out.toByteArray();
    }
}
