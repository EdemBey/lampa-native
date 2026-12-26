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
 * PlayProxy: the app's server on 127.0.0.1 for the player (and for Lampa in LampaX Mobile). A source whose stream must be
 * asked request by request has its plugin answer here (Plugin.local, Plugin.serve): Alloha's signs the episode once and gives the
 * player this address; the playlist's URIs come back here, and each segment is asked at the CDN with the guard and edge hash
 * the session holds at that moment. The server, its port and the network stack are the app's; what is asked and how it is
 * signed is the plugin's. The port is the one the system picks at start, so a sibling build on the same box cannot take it.
 * Nothing on the local network can reach it.
 */
final class PlayProxy {
    private static final String HOST = "127.0.0.1";
    private static final int BACKLOG = 16;
    private static final int TIMEOUT_MS = 20000;
    private static final int HEAD_MAX = 16 * 1024;
    private static final int HEAD_MS = 5000; // the whole request head, not per byte: a slow client holds no thread
    private static final int CONNECTIONS = 32; // the player needs 2-4
    private static final String TEXT = "text/plain; charset=utf-8";
    // A plugin's longest silence in one request: Alloha's own longest is a resolve waited for (a minute) and then signed anew
    private static final long PLUGIN_MS = 120_000;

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
        ChromeNet.attach(context); // the requests of Alloha (the app's and its plugin's) build the engine with it, on their first use
        if (started) return;
        ServerSocket server;
        SharedPreferences prefs = context.getSharedPreferences("playproxy", Context.MODE_PRIVATE);
        try {
            // The port the last run had, so a player that outlived the process finds the new one at the address it holds
            // (Alloha's plugin keeps the pages); taken by a sibling build, or never had: the system's pick (port 0).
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

    // turbo.mjs /turbo/stream.m3u8: the CDN playlist of obrut's stream link u (e: its embed page; s, ep: the episode's
    // place in it, from 0, -1 for a film), served from here so the player asks this address's /turbo/voiceovers, which
    // re-reads the embed from these parameters alone (the helper's tail). Null while the proxy is not running.
    static String turbo(String u, String embed, int s, int ep) {
        String base = PlayProxy.base;
        if (base == null) return null;
        return base + "/turbo/stream.m3u8?u=" + encode(u) + "&e=" + encode(embed)
            + (s < 0 || ep < 0 ? "" : "&s=" + s + "&ep=" + ep);
    }

    // encodeURIComponent: a space is %20, not a plus (a '+' in a signed url is its own).
    private static String encode(String s) {
        return Url.enc(s).replace("+", "%20");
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
            String path = Web.pathname(request.target());
            PluginSource.Route plugin = path == null ? null : PluginSource.route(path);
            if ("OPTIONS".equals(request.method())) {
                // alloha.mjs: Chrome asks before a public page (Lampa in LampaX Mobile's WebView) may call a local address.
                String asked = request.headers().get("access-control-request-headers");
                head(out, 204, Map.of("Access-Control-Allow-Methods", "GET, POST, OPTIONS",
                    "Access-Control-Allow-Headers", asked == null ? "*" : asked.replaceAll("[\\r\\n]", "")));
                out.flush();
            } else if (plugin != null) {
                plugin(out, request, plugin);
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

    // A plugin's own path: Alloha's playlists, segments and episode routes (alloha.mjs), or /p/<id>/… of any other. The plugin
    // answers on a worker of its own while this thread watches it (PluginSource.serve): one that hangs or throws costs the
    // request, never the server. One not there (not loaded yet, or stopped) is a 503, which a player asks again.
    private static void plugin(OutputStream out, Request request, PluginSource.Route at) throws IOException {
        PluginSource s = Online.plugin(at.id());
        if (s == null || at.root() && !s.ours) {
            reply(out, 503, TEXT, Map.of(), "not ready".getBytes(StandardCharsets.UTF_8));
            return;
        }
        Map<String, String> query = new LinkedHashMap<>(); // searchParams.get: a parameter's first value
        Web.params(Web.search(request.target())).forEach((k, v) -> query.put(k, v.get(0)));
        s.serve(request.method(), at.path(), query, request.headers(), out, WORKERS, PLUGIN_MS);
    }

    // Of the Node helper's routes the app itself serves /search and /kp (Alloha.route), /turbo/stream.m3u8, /turbo/voiceovers;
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
            if (!Alloha.route(req, w) && !TurboRoute.info(req, w) && !TorBoxRoute.info(req, w)) w.text(404, "not found");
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

    static Upstream open(String url, Map<String, String> headers, String range, int readTimeout) throws IOException {
        Map<String, String> h = new LinkedHashMap<>(headers);
        if (range != null && !range.isEmpty()) h.put("Range", range);
        return ChromeNet.open("GET", url, h, null, readTimeout);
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
}
