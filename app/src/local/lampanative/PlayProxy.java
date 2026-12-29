package local.lampanative;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

/**
 * PlayProxy: the HLS the player is handed, served from 127.0.0.1 so that every segment goes through Alloha's signing
 * headers and its recovery ladder. Alloha signs the episode once and gives the player this address; the playlist's
 * URIs come back here, and each segment is asked at the CDN with the guard and edge hash the session holds at that
 * moment. The port is the one the system picks at start, so a sibling build on the same box cannot take it. Nothing on the local network can reach it.
 */
final class PlayProxy {
    private static final String HOST = "127.0.0.1";
    private static final int BACKLOG = 16;
    private static final int TIMEOUT_MS = 20000;
    private static final int HEAD_MAX = 16 * 1024;
    private static final int HEAD_MS = 5000; // the whole request head, not per byte: a slow client holds no thread
    private static final int CONNECTIONS = 32; // the player needs 2-4
    private static final String HLS = "application/vnd.apple.mpegurl";
    // alloha.mjs /play.m3u8: the .m3u8 is what tells the player it is HLS. DDD's quality switch reloads the item with
    // the new address and no type, so ExoPlayer guesses it from the path; a bare /hls was opened as a file and failed.
    private static final String PLAYLIST = "/play.m3u8";
    private static final String TEXT = "text/plain; charset=utf-8";
    private static final String BYTES = "application/octet-stream";

    private static final Semaphore SLOTS = new Semaphore(CONNECTIONS);

    private static volatile boolean started;
    // Set once the socket is bound, so hls() never names a port that is not ours.
    private static volatile String base;

    // The player asks for a segment at a time per rendition and each one waits on the CDN: fixed threads would queue.
    private static final ExecutorService WORKERS = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "playproxy-worker");
        t.setDaemon(true);
        return t;
    });

    private PlayProxy() {}

    // Once per process, from Main.onCreate: an Activity made again only finds it running.
    static synchronized void start(Context context) {
        ChromeNet.attach(context); // Alloha's requests build the engine with it, on their first use
        if (started) return;
        ServerSocket server;
        SharedPreferences prefs = context.getSharedPreferences("playproxy", Context.MODE_PRIVATE);
        try {
            // The port the last run had, so a player that outlived the process finds the new one at the address it holds
            // (the pages persist, Alloha.remember); taken by a sibling build, or never had: the system's pick (port 0).
            server = bind(prefs.getInt("port", 0));
        } catch (IOException e) {
            // A failed bind is no reason to crash: the player just gets no link.
            Log.w(Main.TAG, "playproxy not started: " + e.getMessage());
            return;
        }
        base = "http://" + HOST + ":" + server.getLocalPort();
        prefs.edit().putInt("port", server.getLocalPort()).apply();
        started = true;
        Log.i(Main.TAG, "playproxy on " + base);
        Thread t = new Thread(() -> serve(server), "playproxy");
        t.setDaemon(true);
        t.start();
    }

    private static ServerSocket bind(int port) throws IOException {
        InetAddress host = InetAddress.getByName(HOST);
        try {
            return new ServerSocket(port, BACKLOG, host);
        } catch (IOException e) {
            if (port == 0) throw e;
            return new ServerSocket(0, BACKLOG, host);
        }
    }

    // Whether the player is being handed one of our own addresses.
    static boolean owns(String url) {
        String base = PlayProxy.base;
        return base != null && url != null && url.startsWith(base + "/");
    }

    // The address the player is given for one episode: the quality it holds or the best the episode lists.
    // Null while the proxy is not running.
    static String hls(String key, String quality) {
        return hls(key, quality, "");
    }

    // The same for another voice of the episode (the voice the player switched to: /voiceovers lists these).
    static String hls(String key, String quality, String audio) {
        String base = PlayProxy.base;
        if (base == null) return null;
        return base + PLAYLIST + "?k=" + HlsRewrite.encode(key) + "&q=" + HlsRewrite.encode(quality == null ? "" : quality)
            + (audio == null || audio.isEmpty() ? "" : "&a=" + HlsRewrite.encode(audio));
    }

    // turbo.mjs /turbo/stream.m3u8: the CDN playlist of obrut's stream link u (e: its embed page; s, ep: the episode's
    // place in it, from 0, -1 for a film), served from here so the player asks this address's /turbo/voiceovers, which
    // re-reads the embed from these parameters alone (the helper's tail). Null while the proxy is not running.
    static String turbo(String u, String embed, int s, int ep) {
        String base = PlayProxy.base;
        if (base == null) return null;
        return base + "/turbo/stream.m3u8?u=" + HlsRewrite.encode(u) + "&e=" + HlsRewrite.encode(embed)
            + (s < 0 || ep < 0 ? "" : "&s=" + s + "&ep=" + ep);
    }

    private static void serve(ServerSocket server) {
        try (server) {
            while (!server.isClosed()) {
                Socket client;
                try {
                    client = server.accept();
                } catch (IOException e) {
                    if (server.isClosed()) return;
                    continue;
                }
                if (!SLOTS.tryAcquire()) {
                    close(client);
                    continue;
                }
                try {
                    WORKERS.execute(() -> {
                        try {
                            handle(client);
                        } finally {
                            SLOTS.release();
                        }
                    });
                } catch (Exception e) {
                    SLOTS.release();
                    close(client);
                }
            }
        } catch (IOException e) {
            Log.w(Main.TAG, "playproxy: stopped, " + e.getMessage());
        } finally {
            base = null;
            started = false;
        }
    }

    private static void handle(Socket client) {
        try {
            client.setSoTimeout(HEAD_MS);
            InputStream in = new BufferedInputStream(client.getInputStream());
            OutputStream out = new BufferedOutputStream(client.getOutputStream(), 64 * 1024);
            Request request;
            try {
                request = read(in);
            } catch (IOException e) {
                reply(out, 400, TEXT, Map.of(), "bad request".getBytes(StandardCharsets.UTF_8));
                return;
            }
            client.setSoTimeout(TIMEOUT_MS);
            String target = request.target();
            String path = target.substring(0, target.indexOf('?') < 0 ? target.length() : target.indexOf('?'));
            Map<String, String> query = query(target);
            if ("OPTIONS".equals(request.method())) {
                // alloha.mjs: Chrome asks before a public page (Lampa in LampaX Mobile's WebView) may call a local address.
                String asked = request.headers().get("access-control-request-headers");
                head(out, 204, Map.of("Access-Control-Allow-Methods", "GET, POST, OPTIONS",
                    "Access-Control-Allow-Headers", asked == null ? "*" : asked.replaceAll("[\\r\\n]", "")));
                out.flush();
            } else if (PLAYLIST.equals(path) || "/stream.m3u8".equals(path) || "/seg".equals(path)) {
                if (!"GET".equals(request.method())) {
                    reply(out, 405, TEXT, Map.of("Allow", "GET"), "only GET".getBytes(StandardCharsets.UTF_8));
                } else if (!"/seg".equals(path)) {
                    playlist(out, query);
                } else {
                    segment(out, query, request.headers().get("range"));
                }
            } else {
                helper(client, out, in, request); // answers 404 itself
            }
        } catch (Exception e) {
            // One bad request must not end the server.
            Log.w(Main.TAG, "playproxy: request failed, " + e.getMessage());
        } finally {
            close(client);
        }
    }

    // Of the Node helper's routes the app serves /sub.vtt, /skips, /voiceovers (Alloha) and /turbo/stream.m3u8, /turbo/voiceovers;
    // and its own /torbox/<hash>/<file> (TorBoxRoute: a release playlist's lazy TorBox links).
    private static void helper(Socket client, OutputStream out, InputStream in, Request request) throws IOException {
        HelperHttp.Reply w = new HelperHttp.Reply(out);
        String target = request.target();
        String path = Web.pathname(target);
        if (path == null) {
            w.text(400, "bad path");
            return;
        }
        String search = Web.search(target);
        HelperHttp.Req req = new HelperHttp.Req(request.method(), target, path, search, Web.params(search),
            request.headers(), HelperHttp.base(request.headers().get("host"), client.getLocalPort()), in);
        try {
            if (!AllohaRoute.info(req, w) && !TurboRoute.info(req, w) && !TorBoxRoute.info(req, w)) w.text(404, "not found");
        } catch (Exception e) {
            // The query string carries the iframe token: only the path is logged, and the caller gets no message.
            Log.w(Main.TAG, "playproxy: " + path + " " + e.getClass().getSimpleName());
            if (!w.started()) w.text(502, "failed");
        }
    }

    // The helper's own address for whoever configures a Lampa plugin to use it; null while it is not running.
    static String address() {
        return base;
    }

    // The playlist: what Alloha signs, its URIs sent back here (a segment carrying the second it starts at).
    private static void playlist(OutputStream out, Map<String, String> query) throws IOException {
        String key = query.getOrDefault("k", "");
        String audio = query.get("a");
        // alloha.mjs /play.m3u8 and /stream.m3u8: the plugin in Lampa (LampaX Mobile) names the episode by its iframe
        // url, the voice in its &audio=; the app's own links name it by key.
        String src = query.get("url");
        if (src != null) {
            if (!AllohaApi.isAllowedIframe(src)) {
                reply(out, 400, TEXT, Map.of(), "bad url".getBytes(StandardCharsets.UTF_8));
                return;
            }
            key = Alloha.key(src);
            audio = AllohaSign.param(src, "audio");
        }
        try {
            byte[] body = Alloha.playlist(key, query.getOrDefault("q", ""), audio);
            reply(out, 200, HLS, Map.of("Content-Length", String.valueOf(body.length)), body);
        } catch (Exception e) {
            // 503: hls.js asks again where a 500 makes it give up.
            Log.w(Main.TAG, "playproxy: playlist " + e.getMessage());
            reply(out, 503, TEXT, Map.of(), "playlist not ready".getBytes(StandardCharsets.UTF_8));
        }
    }

    // The segment: the CDN's bytes with this session's headers, the player's Range passed on and the answer's back.
    private static void segment(OutputStream out, Map<String, String> query, String range) throws IOException {
        String key = query.getOrDefault("k", "");
        String asked = query.getOrDefault("u", ""), url = Alloha.relocate(key, asked);
        if (!Alloha.cdn(url)) {
            reply(out, 403, TEXT, Map.of(), "not a cdn address".getBytes(StandardCharsets.UTF_8));
            return;
        }
        try {
            Alloha.revive(key);
        } catch (Exception e) {
            Log.w(Main.TAG, "playproxy: segment not asked, " + e.getMessage());
            reply(out, 503, TEXT, Map.of(), "session blocked".getBytes(StandardCharsets.UTF_8));
            return;
        }
        url = Alloha.relocate(key, asked);
        // A closed range is a picture for seeking (DDD), maybe of the voice just left: refused, it opens no new session, or the
        // video would lose its own. The video's segments are asked whole, or from a byte on.
        boolean picture = range != null && !range.isEmpty() && !range.endsWith("-");
        for (int attempt = 0; ; attempt++) {
            Upstream c = open(url, Alloha.headersFor(key), range);
            try {
                int code = c.code();
                String vd = c.header("x-vd");
                if (attempt == 0 && !picture && (code == 401 || code == 403 || code == 410)) {
                    Log.w(Main.TAG, "playproxy: segment " + code + " " + vd + ", recovering");
                    c.close();
                    if (Alloha.blocked(vd) || !Alloha.follow(key, asked)) Alloha.recover(key, Alloha.blocked(vd));
                    url = Alloha.relocate(key, asked); // the refresh may have moved the file
                    continue;
                }
                if (code >= 300 && code < 400) {
                    // Signed headers must never travel to another address: an answer the player retries is right.
                    c.close();
                    Log.w(Main.TAG, "playproxy: segment redirect " + code + ", not followed");
                    reply(out, 502, TEXT, Map.of(), "redirect".getBytes(StandardCharsets.UTF_8));
                    return;
                }
                if (code >= 400) {
                    c.close();
                    Log.w(Main.TAG, "playproxy: segment HTTP " + code + " " + c.header("x-vd"));
                    reply(out, code, TEXT, Map.of(), ("segment HTTP " + code).getBytes(StandardCharsets.UTF_8));
                    return;
                }
                Alloha.seen(key, query.get("n"), query.get("t"), c.header("Content-Length"));
                relay(out, c, code);
                return;
            } catch (Exception e) {
                c.close();
                Log.w(Main.TAG, "playproxy: segment failed, " + e.getMessage());
                reply(out, 502, TEXT, Map.of(), "segment failed".getBytes(StandardCharsets.UTF_8));
                return;
            }
        }
    }

    private static Upstream open(String url, Map<String, String> headers, String range) throws IOException {
        return open(url, headers, range, 20000);
    }

    static Upstream open(String url, Map<String, String> headers, String range, int readTimeout) throws IOException {
        Map<String, String> h = new LinkedHashMap<>(headers);
        if (range != null && !range.isEmpty()) h.put("Range", range);
        return ChromeNet.open("GET", url, h, null, readTimeout);
    }

    // The CDN's answer streamed as it comes: the headers a player reads, the body through one buffer.
    private static void relay(OutputStream out, Upstream c, int code) throws IOException {
        Map<String, String> headers = new LinkedHashMap<>();
        copy(c, headers, "Content-Type", BYTES);
        copy(c, headers, "Content-Length", null);
        copy(c, headers, "Content-Range", null);
        copy(c, headers, "Accept-Ranges", null);
        head(out, code, headers);
        // The head is out: a failure now can only end the connection, a second response would land in the bytes.
        try (InputStream in = c.body()) {
            Body.copy(in, out);
            out.flush();
        } catch (IOException e) {
            Log.w(Main.TAG, "playproxy: segment cut, " + e.getMessage());
        } finally {
            c.close();
        }
    }

    private static void copy(Upstream c, Map<String, String> to, String name, String fallback) throws IOException {
        String v = c.header(name);
        if (v == null || v.isEmpty()) v = fallback;
        if (v != null && !v.isEmpty()) to.put(name, v);
    }

    private record Request(String method, String target, Map<String, String> headers) {}

    // A request's head: the request line and the headers, lower-cased by name.
    private static Request read(InputStream in) throws IOException {
        String[] lines = head(in).split("\r\n");
        String line = lines.length == 0 ? "" : lines[0];
        int first = line.indexOf(' ');
        int last = line.lastIndexOf(' ');
        if (first <= 0 || last <= first) throw new IOException("bad request line");
        Map<String, String> headers = new HashMap<>();
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon <= 0) continue;
            headers.put(lines[i].substring(0, colon).trim().toLowerCase(Locale.ROOT),
                lines[i].substring(colon + 1).trim());
        }
        return new Request(line.substring(0, first), line.substring(first + 1, last), headers);
    }

    // A request's head, up to its empty line, as the helper reads it: one byte at a time, ISO-8859-1.
    private static String head(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(512);
        long deadline = System.nanoTime() + HEAD_MS * 1_000_000L;
        int state = 0;
        while (true) {
            int b = in.read();
            if (b < 0) throw new IOException("no request");
            out.write(b);
            if (out.size() > HEAD_MAX) throw new IOException("request too long");
            if (System.nanoTime() > deadline) throw new IOException("request too slow");
            if (b == '\r' && (state == 0 || state == 2)) state++;
            else if (b == '\n' && (state == 1 || state == 3)) state++;
            else state = 0;
            if (state == 4) return new String(out.toByteArray(), StandardCharsets.ISO_8859_1);
        }
    }

    private static Map<String, String> query(String target) {
        int at = target.indexOf('?');
        if (at < 0) return Map.of();
        Map<String, String> q = new HashMap<>();
        for (String pair : target.substring(at + 1).split("&")) {
            if (pair.isEmpty()) continue;
            int eq = pair.indexOf('=');
            q.put(decode(eq < 0 ? pair : pair.substring(0, eq)), eq < 0 ? "" : decode(pair.substring(eq + 1)));
        }
        return q;
    }

    private static void reply(OutputStream out, int status, String type, Map<String, String> headers, byte[] body)
        throws IOException {
        Map<String, String> h = new LinkedHashMap<>(headers);
        h.putIfAbsent("Content-Type", type);
        h.putIfAbsent("Content-Length", String.valueOf(body.length));
        head(out, status, h);
        out.write(body);
        out.flush();
    }

    private static void head(OutputStream out, int status, Map<String, String> headers) throws IOException {
        HelperHttp.head(out, status, headers, List.of(), true);
    }

    private static void close(Socket client) {
        try {
            client.close();
        } catch (IOException ignored) {
            // already gone
        }
    }

    private static String decode(String s) {
        try {
            return Url.dec(s);
        } catch (IllegalArgumentException e) {
            return s;
        }
    }
}
