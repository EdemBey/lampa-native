package local.lampanative;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * What the app does for its plugins (Plugin.App), the part of a source that can't come in a plugin's jar: the Chromium network
 * stack (ChromeNet), the websocket (okhttp, in the APK), kinobox's players list with its pause, the quality the user chose and
 * the local server's address. A source split this way (Alloha) is repaired by its plugin's update; these stay with the APK.
 */
final class PluginHost implements Plugin.App {
    private static final int LONGEST = 60_000; // a read a plugin may wait for
    // One client for every socket; idle between a player's reports, so it has no read timeout.
    private static final OkHttpClient WS = LegacyTls.okhttp(new OkHttpClient.Builder())
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .build();
    private static final Pattern PLAYERS = Pattern.compile("kinopoisk=\\d{1,10}|imdb=tt\\d{1,10}"); // AllohaApi.query's two forms
    private final SharedPreferences online; // Settings → Player → Default video quality (the Filter's too): "" unset

    PluginHost(Context c) {
        online = c.getApplicationContext().getSharedPreferences("online", Context.MODE_PRIVATE);
    }

    @Override
    public Plugin.Answer ask(String method, String url, Map<String, String> headers, byte[] body, int readMs, boolean browser) throws IOException {
        Map<String, String> h = browser ? ChromeNet.hints() : new java.util.LinkedHashMap<>();
        if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) if (e.getKey() != null && e.getValue() != null) h.put(e.getKey(), e.getValue());
        int wait = Math.max(1000, Math.min(readMs, LONGEST));
        Upstream u = browser ? ChromeNet.open(method, url, h, body, wait) : Upstream.plain(method, url, h, body, wait);
        try {
            int code = u.code();
            Map<String, String> answer = u.headers();
            return new Plugin.Answer(code, answer, new FilterInputStream(u.body()) {
                @Override
                public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        u.close();
                    }
                }
            });
        } catch (IOException | RuntimeException e) {
            u.close();
            throw e;
        }
    }

    // The plugin's handle of an okhttp socket; ws is set before any callback reaches the plugin.
    private static final class Wire implements Plugin.Socket {
        volatile WebSocket ws;

        @Override
        public boolean send(String text) {
            WebSocket w = ws;
            return w != null && w.send(text);
        }

        @Override
        public void close() {
            WebSocket w = ws;
            if (w == null) return;
            try {
                w.close(1000, null);
            } catch (RuntimeException e) {
                w.cancel();
            }
        }

        @Override
        public void cancel() {
            WebSocket w = ws;
            if (w != null) w.cancel();
        }
    }

    private interface Heard {
        void run();
    }

    // The plugin's code on okhttp's thread: whatever it throws ends here, or the app would close.
    private static void tell(Heard h) {
        try {
            h.run();
        } catch (Throwable t) { // NOPMD: someone else's code, an Error too
            Log.w(Main.TAG, "plugin socket: " + t.getClass().getSimpleName());
        }
    }

    @Override
    public Plugin.Socket socket(String url, Map<String, String> headers, Plugin.Heard to) {
        Request.Builder b;
        try {
            b = new Request.Builder().url(url);
        } catch (IllegalArgumentException e) {
            return null; // not an address (never logged: it carries the session's id)
        }
        boolean agent = false;
        if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            boolean ua = e.getKey().equalsIgnoreCase("User-Agent");
            agent |= ua;
            b.header(e.getKey(), ua ? ChromeNet.userAgent() : e.getValue()); // as the http requests say: the two must agree
        }
        if (!agent) b.header("User-Agent", ChromeNet.userAgent());
        Wire wire = new Wire();
        // onClosing is left alone, as it was when the socket was Alloha's own: a peer that closes is noticed by the next send.
        wire.ws = WS.newWebSocket(b.build(), new WebSocketListener() {
            @Override
            public void onOpen(WebSocket webSocket, Response response) {
                wire.ws = webSocket;
                tell(() -> to.opened(wire));
            }

            @Override
            public void onMessage(WebSocket webSocket, String text) {
                wire.ws = webSocket;
                tell(() -> to.text(wire, text));
            }

            @Override
            public void onClosed(WebSocket webSocket, int code, String reason) {
                tell(() -> to.closed(wire, code));
            }

            @Override
            public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                String why = t.getClass().getSimpleName() + (response == null ? "" : " HTTP " + response.code());
                tell(() -> to.failed(wire, why));
            }
        });
        return wire;
    }

    @Override
    public String players(String query) {
        return query != null && PLAYERS.matcher(query).matches() ? Alloha.players(query) : "";
    }

    @Override
    public String quality(String source, Collection<String> labels) {
        return labels == null ? null : OnlineList.defaultQuality(labels, online.getString("quality", ""), OnlineList.unset(source, Build.VERSION.SDK_INT));
    }

    @Override
    public String local(String plugin, String path) {
        String base = PlayProxy.address();
        if (base == null || path == null || !path.startsWith("/")) return null;
        PluginSource s = Online.plugin(plugin);
        return base + PluginSource.at(plugin, path, s != null && s.ours);
    }
}
