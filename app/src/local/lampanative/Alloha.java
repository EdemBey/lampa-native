package local.lampanative;

import android.content.Context;
import android.util.Log;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Alloha: a balancer whose player signs every request to its CDN three ways — the Borth header from the fingerprint of
 * the page it serves, a guard token from /sarn + /vorf, and an edge hash that only its websocket sends. All three are
 * reproduced here, without a browser. It hands out working tokens to a home address only, which is what the phone's
 * own address is.
 */
final class Alloha implements Online.Provider {

    private static final String PARENT = "https://onomovie.ru";
    private static final String API = PARENT + "/api/players?";
    private static final String LANG = "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7";
    private static final String HTML = "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8";
    private static final String FORM = "application/x-www-form-urlencoded; charset=UTF-8";
    private static final String XHR = "application/json, text/javascript, */*; q=0.01";
    // The player page hides the film's id and its translations in this assignment, and the Borth value in a meta tag.
    private static final Pattern FILE_LIST = Pattern.compile("fileList = JSON\\.parse\\('(\\{.*\\})'\\);");
    private static final Pattern VIEWPORT = Pattern.compile("name=\"viewporti\" content=\"([^\"]+)\"");
    private static final Pattern NUMBER = Pattern.compile("(\\d{3,4})");
    // How long the websocket has to name its edge hash: it arrives in the first message, or it does not come.
    private static final long SOCKET_WAIT = 10;

    // One socket at a time: the edge hash signs every quality of the page, and a second socket is what the CDN
    // blocked the Lampa helper for. An episode is keyed by its own address, answered once however many callers ask
    // at the same moment, and kept while it is used; a refusal keeps the key quiet for a while instead of hammering.
    private static final Map<String, Info> INFOS = new ConcurrentHashMap<>();
    private static final Map<String, FutureTask<Info>> PENDING = new ConcurrentHashMap<>();
    private static final Map<String, Long> FAILURES = new ConcurrentHashMap<>();  // episode key -> quiet until
    private static final Map<String, Long> BLOCKS = new ConcurrentHashMap<>();    // episode key -> quiet until
    private static final Map<String, Long> REFRESHES = new ConcurrentHashMap<>(); // episode key -> last refresh
    // What PlayProxy needs of an episode: the page its key stands for, the quality last asked for, the directory the
    // player's playlist sits in and the one a refresh moved it to, and a recovery arriving while another runs.
    private static final Map<String, String> PAGES = new ConcurrentHashMap<>();    // episode key -> player page
    private static final Map<String, String> WANT = new ConcurrentHashMap<>();     // episode key -> quality asked
    private static final Map<String, String> ORIGINS = new ConcurrentHashMap<>();  // episode key -> playlist's dir
    private static final Map<String, String> MOVES = new ConcurrentHashMap<>();    // episode key -> dir after refresh
    private static final Map<String, Long> RECOVERED = new ConcurrentHashMap<>();  // episode key -> quiet until
    private static final Map<String, FutureTask<Boolean>> RECOVERIES = new ConcurrentHashMap<>();
    private static final Set<String> HOSTS = ConcurrentHashMap.newKeySet();        // the CDN's own hostnames
    private static final Object SOCKET = new Object();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final AtomicBoolean TICKING = new AtomicBoolean();
    private static final long TICK = 30;
    private static final int KEPT = 200; // episodes whose page is remembered
    // How long a finished recovery is remembered before the sweep forgets it.
    private static final long RECOVERED_KEPT = TimeUnit.MINUTES.toMillis(5);
    // A resolve costs four requests and Alloha throttles a repeat of the last one, so a refusal waits long, a plain
    // network failure only a moment, and a session the CDN has stopped serving waits out the block.
    private static final long INFO_TTL = TimeUnit.MINUTES.toMillis(30);
    private static final long SESSION_TTL = TimeUnit.MINUTES.toMillis(10);
    private static final long FAIL_ALLOHA = TimeUnit.SECONDS.toMillis(30);
    private static final long FAIL_NETWORK = TimeUnit.SECONDS.toMillis(2);
    private static final long SESSION_BLOCK = TimeUnit.SECONDS.toMillis(60);
    private static final long REFRESH_EVERY = TimeUnit.MINUTES.toMillis(2);
    // After a recovery that worked, the segments that were refused with the same dead token ask no more of it.
    private static final long RECOVER_QUIET = TimeUnit.SECONDS.toMillis(15);
    // How long a caller waits for a resolve another one started: four requests, the slowest of them twenty seconds.
    private static final long RESOLVE_WAIT = 60;
    // What Alloha says when it throttles a repeated /bnsi or will not hand out a session: another resolve that soon
    // can only fail, and every retry digs deeper.
    private static final Pattern REFUSAL = Pattern.compile("no websocket session|guard:|bnsi: \\d+ without hlsSource");
    private static final OkHttpClient WS = new OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS) // the player's socket is idle between reports
        .build();

    private Alloha() {}

    static void install(Context c) {
        Online.register(new Alloha());
    }

    @Override
    public String name() {
        return "Alloha";
    }

    // A request's answer: its status, its body and its headers, looked up by name without case.
    private record Answer(int code, String body, Map<String, String> headers) {
        String header(String name) {
            return headers.getOrDefault(name.toLowerCase(Locale.ROOT), "");
        }
    }

    // One episode: the film's id on its page, the CDN qualities it lists, the websocket session that signs them and
    // the socket that carries its edge hash. The ids die with their socket, so the whole answer goes when a
    // reconnect fails.
    static final class Info {
        final String src;
        final String origin;
        final String id;
        final String kind;
        final Map<String, String> qualities = new ConcurrentHashMap<>(); // "1080" -> master playlist url
        final String pnr;
        final String pnk;
        volatile String guard;
        volatile String edge;
        volatile WebSocket ws;
        volatile long used;        // when the answer was last handed out, or a segment of it was asked for
        // What the player reports about the episode (alloha.mjs keeps these on its session): the proxy writes pos and
        // bytes, the tick reads them. NaN: no segment has named its second yet.
        final String audio;        // the track's label, for /events
        final Map<String, AllohaSign.Meta> meta = new ConcurrentHashMap<>(); // "1080" -> what its playlists said
        final long playerInitAt = System.currentTimeMillis();
        final String clientSessionId = randomHex();
        volatile String q;         // the quality being played
        volatile double pos = Double.NaN;
        volatile double reportedPos = Double.NaN;
        final AtomicLong bytes = new AtomicLong();
        long bytesReported;        // the tick's alone
        volatile boolean paused;
        volatile boolean viewStarted;
        volatile long lastFlush;
        volatile boolean lost;     // the socket closed on its own: the tick reopens it
        // What the helper's routes read of bnsi (alloha.mjs info.sources, .subtitles, .skips): every track, not only the richest.
        volatile List<AllohaSign.Source> sources = List.of();
        volatile List<AllohaSign.Subtitle> subtitles = List.of();
        volatile Map<String, Object> skips = AllohaSign.skipsOf("");

        Info(String src, String origin, String id, String kind, String pnr, String pnk, String audio) {
            this.audio = audio;
            this.src = src;
            this.origin = origin;
            this.id = id;
            this.kind = kind;
            this.pnr = pnr;
            this.pnk = pnk;
        }
    }

    // The plugin asks by the card's ids, never by a title.
    @Override
    public List<Online.Row> find(String title, int season, int episode) {
        return List.of();
    }

    // The balancer's own list for the film: one row per translation, its page the link is asked of. The Kinopoisk id
    // first, the IMDb id when the answer holds no Alloha player (the plugin's alloha search, online_mod.js ~16113).
    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        String title = film.name();
        List<Online.Row> rows = new ArrayList<>();
        try {
            int year = CdnVideoHubRows.year(card.year());
            int kp = KpId.resolve(card.type(), card.id(), film.name(), film.original(), year, film.imdb());
            String query = AllohaApi.query(kp, film.imdb());
            if (query.isEmpty()) return rows;
            Map<String, String> h = browser("same-origin", "empty", "cors");
            h.put("Accept", "application/json, text/plain, */*");
            h.put("Referer", PARENT + "/");
            Answer a = get(API + query, h);
            if (a.code() != 200) {
                Log.w(Main.TAG, "alloha: search HTTP " + a.code() + " for " + title);
                return rows;
            }
            String again = AllohaApi.hasPlayer(a.body()) ? "" : AllohaApi.again(kp, film.imdb());
            if (!again.isEmpty()) {
                a = get(API + again, h);
                if (a.code() != 200) return rows;
            }
            JSONArray data = new JSONObject(a.body()).optJSONArray("data");
            if (data == null) return rows;
            for (int i = 0; i < data.length(); i++) {
                JSONObject player = data.optJSONObject(i);
                if (player == null || !"Alloha".equals(player.optString("type"))) continue;
                JSONArray translations = player.optJSONArray("translations");
                if (translations == null) continue;
                for (int j = 0; j < translations.length(); j++) {
                    JSONObject t = translations.optJSONObject(j);
                    String page = t == null ? "" : t.optString("iframeUrl");
                    if (!page.startsWith("http")) continue;
                    rows.add(new Online.Row(name(), title, t.optString("name"), t.optString("quality"), "", "",
                        AllohaSign.withEpisode(page, season, episode), Map.of()));
                }
            }
            Log.i(Main.TAG, "alloha: " + rows.size() + " rows for " + title);
        } catch (Exception e) {
            Log.w(Main.TAG, "alloha: find " + title, e);
            rows.clear();
        }
        return rows;
    }

    // The row's link: the episode signed once and handed to the app's own proxy, which signs each segment as it asks
    // for it and walks the recovery ladder when the CDN refuses one. A refusal keeps the episode quiet for a while,
    // which is all the player can be told.
    @Override
    public String link(Online.Row row) {
        String src = row == null ? "" : row.page().isEmpty() ? row.url() : row.page();
        if (!src.startsWith("http")) return null;
        String key = AllohaSign.episodeKey(src);
        long quiet = Math.max(BLOCKS.getOrDefault(key, 0L), FAILURES.getOrDefault(key, 0L));
        if (System.currentTimeMillis() < quiet) {
            Log.w(Main.TAG, "alloha: cooldown " + ((quiet - System.currentTimeMillis()) / 1000 + 1) + "s for "
                + src.replaceAll("\\?.*", "")); // the query carries the tokens
            return null;
        }
        PAGES.put(key, src); // the proxy asks by key alone, and the page is what a re-resolve needs
        try {
            Info info = prepared(src);
            String label = quality(info.qualities);
            if (label == null) {
                IOException none = new IOException("bnsi: 404 without hlsSource");
                cooldown(key, none);
                throw none;
            }
            Log.i(Main.TAG, "alloha: " + label + "p through the proxy");
            return PlayProxy.hls(key, label);
        } catch (Exception e) {
            // The cooldown is set where the resolve or the socket failed, not here: this may be a cooldown's own answer.
            Log.w(Main.TAG, "alloha: no link, " + e.getMessage());
            return null;
        }
    }

    // The player's quality menu: every quality the resolved episode lists, best first, each as the proxy's address for it
    // (link() gave the best one's: the same string, so the player starts on it). Empty before link() or with one quality.
    @Override
    public List<Online.Track> qualities(Online.Row row) {
        String src = row == null ? "" : row.page().isEmpty() ? row.url() : row.page();
        Info info = INFOS.get(AllohaSign.episodeKey(src));
        List<Online.Track> out = new ArrayList<>();
        if (info == null) return out;
        List<String> labels = new ArrayList<>(info.qualities.keySet());
        labels.sort((a, b) -> Integer.compare(digits(b), digits(a)));
        for (String label : labels) {
            String url = PlayProxy.hls(AllohaSign.episodeKey(src), label);
            if (url != null) out.add(new Online.Track(label.matches("\\d+") ? label + "p" : label, url));
        }
        return out;
    }

    // The episode's subtitle tracks through the proxy's own /sub.vtt route (the player runs on this device).
    @Override
    public List<Online.Track> subtitles(Online.Row row) {
        String src = row == null ? "" : row.page().isEmpty() ? row.url() : row.page();
        Info info = INFOS.get(AllohaSign.episodeKey(src));
        String base = PlayProxy.address();
        List<Online.Track> out = new ArrayList<>();
        if (info == null || base == null || !AllohaApi.isAllowedIframe(src)) return out;
        for (AllohaSign.Subtitle t : info.subtitles) {
            out.add(new Online.Track(t.label(), base + "/sub.vtt?url=" + HlsRewrite.encode(src) + "&label="
                + HlsRewrite.encode(t.label())));
        }
        return out;
    }

    private static int digits(String label) {
        Matcher m = NUMBER.matcher(label);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    // A failed resolve keeps the episode quiet: long for a refusal, a moment for a network failure.
    private static void cooldown(String key, Exception e) {
        long pause = REFUSAL.matcher(String.valueOf(e.getMessage())).find() ? FAIL_ALLOHA : FAIL_NETWORK;
        FAILURES.put(key, System.currentTimeMillis() + pause);
        Log.w(Main.TAG, "alloha: cooldown " + pause / 1000 + "s, " + e.getMessage());
    }

    // What the master and its segments need: the page's own origin and the three signatures, as the player sends them.
    static Map<String, String> headersFor(String key) {
        Info info = key == null ? null : INFOS.get(key);
        if (info != null) info.used = System.currentTimeMillis(); // a segment is use, as sessionFor's touch in alloha.mjs
        return info == null || info.guard == null ? Map.of() : Map.copyOf(headersFor(info));
    }

    private static Map<String, String> headersFor(Info info) {
        Map<String, String> h = browser("cross-site", "empty", "cors");
        h.put("Accept", "*/*");
        h.put("Origin", info.origin);
        h.put("Referer", info.origin + "/");
        h.put("Accepts-Controls", info.edge == null ? "" : info.edge);
        h.put("Authorizations", "Bearer " + info.guard);
        return h;
    }

    // The episode, ready to sign: its answer from the cache, and the socket that carries its edge hash while the
    // session lasts. A socket that died is reopened with the ids the answer holds; only when that fails do they go.
    private static Info prepared(String src) throws Exception {
        Info info = info(src);
        // A socket idle for SESSION_TTL is closed by the tick, so here a socket is open or it is not.
        if (info.ws != null && info.edge != null) {
            info.used = System.currentTimeMillis();
            return info;
        }
        synchronized (SOCKET) {
            if (info.ws == null || info.edge == null) {
                close(info); // a half-open socket still there would be a second one on this session id
                only(info); // another episode's socket goes: one at a time is what the CDN tolerates
                try {
                    connect(info);
                } catch (Exception e) {
                    // The session id dies with its socket, so a reconnect that failed needs a fresh /bnsi.
                    INFOS.remove(AllohaSign.episodeKey(src), info);
                    cooldown(AllohaSign.episodeKey(src), e);
                    throw e;
                }
            }
        }
        info.used = System.currentTimeMillis();
        return info;
    }

    // One resolve per episode at a time: whoever asks while another one is asking waits for it instead of spending
    // another /bnsi, which Alloha answers with a 404 once it has served one.
    private static Info info(String src) throws Exception {
        String key = AllohaSign.episodeKey(src);
        long now = System.currentTimeMillis();
        Info hit = INFOS.get(key);
        if (hit != null) {
            if (now - hit.used <= INFO_TTL) {
                hit.used = now;
                return hit;
            }
            if (INFOS.remove(key, hit)) close(hit);
        }
        if (now < FAILURES.getOrDefault(key, 0L)) throw new IOException("resolve cooling down");
        FutureTask<Info> task = new FutureTask<>(() -> {
            Info again = INFOS.get(key); // a resolve that finished between the check above and this one
            if (again != null) return again;
            try {
                Info made = resolveInfo(src);
                // Visible before PENDING goes: a caller arriving between the two must find it, not start a /bnsi.
                made.used = System.currentTimeMillis();
                INFOS.put(key, made);
                FAILURES.remove(key);
                return made;
            } catch (Exception e) {
                cooldown(key, e); // here, so every caller of a resolve gets it, not only link()
                throw e;
            }
        });
        FutureTask<Info> running = PENDING.putIfAbsent(key, task);
        if (running == null) {
            running = task;
            try {
                task.run();
            } finally {
                PENDING.remove(key, task);
            }
        }
        Info info;
        try {
            info = running.get(RESOLVE_WAIT, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw cause instanceof Exception ? (Exception) cause : new IOException(cause);
        }
        info.used = System.currentTimeMillis();
        return info;
    }

    // Closes every episode's socket but keep's (null: all of them). The answers stay: their ids reopen a socket.
    private static void only(Info keep) {
        for (Info info : INFOS.values()) {
            if (info != keep) close(info);
        }
    }

    private static void close(Info info) {
        WebSocket ws = info.ws;
        info.ws = null;
        info.edge = null;
        if (ws != null) {
            try {
                ws.close(1000, null);
            } catch (Exception e) {
                ws.cancel();
            }
        }
    }

    // The episode's playlist for the player: the asked quality (or the best it lists), the master and then its first
    // variant, and every URI made absolute — PlayProxy knows no other address to resolve them against.
    static String playlist(String key, String quality) throws Exception {
        String src = key == null ? null : PAGES.get(key);
        if (src == null) throw new IOException("proxy: unknown episode");
        Info info = prepared(src);
        String label = info.qualities.containsKey(quality) ? quality : quality(info.qualities);
        if (label == null) throw new IOException("bnsi: 404 without hlsSource");
        WANT.put(key, label);
        info.q = label;
        String url = info.qualities.get(label);
        String masterUrl = url;
        Answer a = signed(key, url);
        if (a.code() != 200) throw new IOException("master HTTP " + a.code() + " " + a.header("x-vd"));
        String text = a.body().replace("\r\n", "\n");
        String master = text;
        if (text.contains("#EXT-X-STREAM-INF")) { // the quality is a master: the player is given its first variant
            url = resolve(url, first(text));
            a = signed(key, url);
            if (a.code() != 200) throw new IOException("variant HTTP " + a.code() + " " + a.header("x-vd"));
            text = a.body().replace("\r\n", "\n");
        }
        if (!text.startsWith("#EXTM3U")) throw new IOException("proxy: not a playlist, " + a.header("content-type"));
        ORIGINS.put(key, dir(url));
        MOVES.remove(key); // the playlist the player is given sits where the player will ask for its segments
        info.meta.put(label, AllohaSign.meta(masterUrl, master, text)); // what /events reports of the stream
        return absolute(text, url);
    }

    // A refused signature (401/403/410, or the CDN saying so with x-vd): the ladder runs once, then the answer stands.
    private static Answer signed(String key, String url) throws Exception {
        Answer a = get(url, headersFor(key));
        if (a.code() == 401 || a.code() == 403 || a.code() == 410 || blocked(a)) {
            Log.w(Main.TAG, "alloha: cdn " + a.code() + " " + a.header("x-vd") + ", recovering");
            recover(key, blocked(a));
            a = get(relocate(key, url), headersFor(key));
        }
        return a;
    }

    /**
     * The recovery ladder: new guard, reopened socket, and only then the page resolved again (a refused signature is
     * usually a socket that died, and a /bnsi costs Alloha a throttle). One task per episode however many segments ask
     * at once, and a quarter of a minute of quiet after it worked.
     */
    static void recover(String key, boolean blocked) throws Exception {
        if (key == null || System.currentTimeMillis() < RECOVERED.getOrDefault(key, 0L)) return;
        FutureTask<Boolean> task = new FutureTask<>(() -> {
            try {
                ladder(key, blocked);
            } catch (Exception e) {
                if (blocked) { // a blocked client that cannot get a fresh session is left alone for a while
                    Info dead = INFOS.remove(key);
                    if (dead != null) close(dead);
                    BLOCKS.put(key, System.currentTimeMillis() + SESSION_BLOCK);
                    Log.w(Main.TAG, "alloha: the cdn blocked the session, quiet for " + SESSION_BLOCK / 1000 + "s");
                }
                throw e;
            }
            return true;
        });
        FutureTask<Boolean> running = RECOVERIES.putIfAbsent(key, task);
        if (running == null) {
            running = task;
            try {
                task.run();
            } finally {
                RECOVERIES.remove(key, task);
            }
        }
        try {
            running.get(RESOLVE_WAIT, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw cause instanceof Exception ? (Exception) cause : new IOException(cause);
        }
    }

    // blocked: the CDN said session_blocked or client_blocked, so the cheap step is skipped, it would be refused again.
    private static void ladder(String key, boolean blocked) throws Exception {
        Info info = INFOS.get(key);
        if (!blocked && info != null && info.guard != null) {
            try {
                info.guard = signGuard(info.src, info.origin, info.id);
                synchronized (SOCKET) { // as prepared(): two sockets on one session id is what gets it blocked
                    close(info);
                    only(info);
                    connect(info);
                }
                RECOVERED.put(key, System.currentTimeMillis() + RECOVER_QUIET);
                Log.i(Main.TAG, "alloha: signed again with the ids it had");
                return;
            } catch (Exception e) {
                // The session id dies with its socket: only a fresh /bnsi can sign again.
                Log.w(Main.TAG, "alloha: the old ids are stale, " + e.getMessage());
            }
        }
        long now = System.currentTimeMillis();
        Long at = REFRESHES.get(key);
        if (at != null && now - at < REFRESH_EVERY) throw new IOException("refreshed " + (now - at) / 1000 + "s ago");
        REFRESHES.put(key, now);
        if (info != null) {
            INFOS.remove(key, info);
            close(info);
        }
        String src = PAGES.get(key);
        if (src == null) throw new IOException("proxy: unknown episode");
        Info next = prepared(src); // also opens the socket: without its edge hash the master gets a 401
        String want = WANT.get(key);
        String label = want != null && next.qualities.containsKey(want) ? want : quality(next.qualities);
        next.q = label;
        if (blocked && info != null) { // refreshEpisode in alloha.mjs: the position and bytes carry over to the new session
            next.pos = info.pos;
            next.reportedPos = info.reportedPos;
            next.bytes.set(info.bytes.get());
        }
        String url = label == null ? null : next.qualities.get(label);
        if (url != null) {
            try {
                Answer a = get(url, headersFor(key));
                if (a.code() == 200) {
                    if (a.body().contains("#EXT-X-STREAM-INF")) url = resolve(url, first(a.body()));
                    MOVES.put(key, dir(url)); // the player holds a playlist of the old path: its segments move here
                    AllohaSign.trust(HOSTS, url); // refreshEpisode in alloha.mjs trusts the new path's host
                }
            } catch (IOException e) {
                Log.w(Main.TAG, "alloha: the new path is unknown, " + e.getMessage());
            }
        }
        RECOVERED.put(key, now + RECOVER_QUIET);
        Log.i(Main.TAG, "alloha: episode resolved again");
    }

    // ---- what /sub.vtt (AllohaRoute) asks of the episode ---------------------------------------------------------------

    // The episode's key; its page is remembered, as the recovery needs it by key alone.
    static String key(String src) {
        String key = AllohaSign.episodeKey(src);
        PAGES.put(key, src);
        return key;
    }

    // iframeInfo() of alloha.mjs: the resolved episode (no socket yet), refused while the CDN has the key blocked.
    static Info iframeInfo(String src) throws Exception {
        String key = key(src);
        if (!INFOS.containsKey(key) && System.currentTimeMillis() < BLOCKS.getOrDefault(key, 0L)) {
            throw new IOException("cdn session blocked");
        }
        return info(src);
    }

    // The subtitle file as the player loads it: a plain GET with the page's origin and address, no session headers.
    // Null when the CDN does not answer 2xx (the route says what it was in its log).
    static String subtitle(Info info, String url) throws IOException {
        Map<String, String> h = browser("cross-site", "empty", "cors");
        h.put("Accept", "*/*");
        h.put("Origin", info.origin);
        h.put("Referer", info.src);
        Answer a = get(url, h);
        return a.code() >= 200 && a.code() < 300 ? a.body() : null;
    }

    // A segment of the playlist the player was given: after a refresh the same file sits under a new signed path.
    static String relocate(String key, String url) {
        String from = key == null ? null : ORIGINS.get(key);
        String to = key == null ? null : MOVES.get(key);
        if (from == null || to == null || from.equals(to) || url == null || !url.startsWith(from)) return url;
        return to + url.substring(from.length());
    }

    // A segment's address: https, no port, and a host the playlists have named already (this port is no open proxy).
    static boolean cdn(String url) {
        if (url == null) return false;
        return AllohaSign.cdn(HOSTS, url);
    }

    // Every URI of a playlist as an absolute address, its host remembered as one of the CDN's.
    private static String absolute(String text, String base) {
        StringBuilder out = new StringBuilder(text.length() + 512);
        for (String line : text.split("\n")) {
            String s = line.trim();
            if (s.isEmpty()) continue;
            out.append(s.startsWith("#") ? tags(s, base) : uri(s, base)).append('\n');
        }
        return out.toString();
    }

    private static final Pattern URI_ATTRIBUTE = Pattern.compile("URI=\"([^\"]*)\"");

    private static String uri(String s, String base) {
        if (s.startsWith("https://")) {
            AllohaSign.trust(HOSTS, s);
            return s;
        }
        String abs = resolve(base, s);
        AllohaSign.trust(HOSTS, abs);
        return abs;
    }

    private static String tags(String line, String base) {
        Matcher m = URI_ATTRIBUTE.matcher(line);
        StringBuffer b = new StringBuffer(line.length() + 64); // appendReplacement takes a StringBuilder only from API 34
        while (m.find()) {
            m.appendReplacement(b, Matcher.quoteReplacement("URI=\"" + uri(m.group(1), base) + "\""));
        }
        m.appendTail(b);
        return b.toString();
    }

    private static String resolve(String base, String ref) {
        try {
            return URI.create(base).resolve(ref).toString();
        } catch (IllegalArgumentException e) {
            return ref;
        }
    }

    // The first line that is neither a tag nor blank: a master playlist's first variant.
    private static String first(String text) {
        for (String line : text.split("\n")) {
            String s = line.trim();
            if (!s.isEmpty() && !s.startsWith("#")) return s;
        }
        return "";
    }

    // The directory a playlist sits in: what a refresh rewrites in front of a segment's file name.
    private static String dir(String url) {
        int at = url.lastIndexOf('/');
        return at < 0 ? url : url.substring(0, at + 1);
    }

    // session_blocked and client_blocked: the CDN has stopped serving this client, and a retry digs deeper.
    private static boolean blocked(Answer a) {
        return blocked(a.header("x-vd"));
    }

    static boolean blocked(String vd) {
        return "session_blocked".equals(vd) || "client_blocked".equals(vd);
    }

    // The player page, its signed qualities and the id of the websocket session: four requests, and Alloha throttles
    // repeats of them, so an answer is kept and asked for once per episode.
    private static Info resolveInfo(String src) throws Exception {
        String origin = AllohaSign.originOf(src);
        Map<String, String> pageHeaders = browser("cross-site", "iframe", "navigate");
        pageHeaders.put("Accept", HTML);
        pageHeaders.put("Referer", PARENT + "/");
        Answer page = get(src, pageHeaders);
        String body = page.body().replace("\n", "");
        Matcher list = FILE_LIST.matcher(body);
        Matcher viewport = VIEWPORT.matcher(body);
        if (!list.find() || !viewport.find()) throw new IOException("player page: " + page.code());
        JSONObject fileList;
        try {
            fileList = new JSONObject(list.group(1).replace("\\'", "'"));
        } catch (Exception e) {
            throw new IOException("player page: unreadable fileList");
        }
        // The page turns the asked translation into active.id; id_file is the film's own id, whose answer would be the
        // default track instead of the row's voice.
        JSONObject active = fileList.optJSONObject("active");
        String id = active == null ? "" : active.optString("id");
        if (id.isEmpty() || id.equals("0")) id = active == null ? "" : active.optString("id_file");
        if (id.isEmpty()) throw new IOException("player page: no id");
        String kind = "trailer".equals(fileList.optString("type")) ? "trailers" : "movies";
        Map<String, String> bnsiHeaders = browser("same-origin", "empty", "cors");
        bnsiHeaders.put("Content-Type", FORM);
        bnsiHeaders.put("X-Requested-With", "XMLHttpRequest");
        bnsiHeaders.put("Accept", XHR);
        bnsiHeaders.put("Referer", src);
        bnsiHeaders.put("Origin", origin);
        bnsiHeaders.put("Borth", AllohaSign.borthFor(viewport.group(1)));
        byte[] form = ("token=" + encode(AllohaSign.param(src, "token")) + "&av1=true&autoplay=0&audio=&subtitle=")
            .getBytes(StandardCharsets.UTF_8);
        Answer answer = post(origin + "/bnsi/" + kind + "/" + id, bnsiHeaders, form);
        JSONObject bnsi;
        try {
            bnsi = new JSONObject(answer.body());
        } catch (Exception e) {
            throw new IOException("bnsi HTTP " + answer.code());
        }
        // hlsSource: one entry per audio track, each with its qualities; the row's voice is the page's active one, so
        // the richest entry is its own track and the others are the film's default.
        JSONObject richest = null;
        String audio = null;
        int count = 0;
        JSONArray sources = bnsi.optJSONArray("hlsSource");
        for (int i = 0; sources != null && i < sources.length(); i++) {
            JSONObject source = sources.optJSONObject(i);
            JSONObject qualities = source == null ? null : source.optJSONObject("quality");
            if (qualities != null && qualities.length() > count) {
                richest = qualities;
                audio = source.optString("label", "").isEmpty() ? null : source.optString("label", "");
                count = qualities.length();
            }
        }
        if (richest == null) throw new IOException("bnsi: " + answer.code() + " without hlsSource");
        String pnr = bnsi.optString("pnr");
        String pnk = bnsi.optString("pnk");
        // Without its websocket session Alloha hands out links the CDN will not decrypt.
        if (pnr.isEmpty() || pnk.isEmpty()) throw new IOException("bnsi: no websocket session");
        Info info = new Info(src, origin, id, kind, pnr, pnk, audio);
        for (java.util.Iterator<String> it = richest.keys(); it.hasNext(); ) {
            String label = it.next();
            String url = richest.optString(label, "").split(" or ")[0].trim();
            if (!url.isEmpty()) info.qualities.put(label, url);
        }
        if (info.qualities.isEmpty()) throw new IOException("bnsi: " + answer.code() + " without hlsSource");
        info.sources = AllohaApi.sources(sources);
        info.subtitles = AllohaApi.subtitles(bnsi.optJSONArray("tracks"));
        Object skipTime = bnsi.opt("skipTime"); // String(bnsi.skipTime || '')
        boolean none = skipTime == null || skipTime == JSONObject.NULL || Boolean.FALSE.equals(skipTime)
            || "".equals(skipTime) || Integer.valueOf(0).equals(skipTime);
        info.skips = AllohaSign.skipsOf(none ? "" : String.valueOf(skipTime));
        info.guard = signGuard(src, origin, id);
        info.q = quality(info.qualities); // playlist() names the quality really played; the socket opens before it
        return info;
    }

    // The guard token: /sarn hands out a nonce and a challenge, /vorf takes a proof of them with the fingerprint.
    private static String signGuard(String src, String origin, String id) throws Exception {
        Map<String, String> h = browser("same-origin", "empty", "cors");
        h.put("Accept", "*/*");
        h.put("Referer", src);
        h.put("acceptis", AllohaSign.YB + "." + id);
        Answer sarn = get(origin + "/sarn", h);
        JSONObject s = new JSONObject(sarn.body());
        String proof = hex(MessageDigest.getInstance("SHA-256")
            .digest((s.optString("nonce") + "|" + AllohaSign.YB + "|" + s.optString("uap") + "|" + origin + "|" + origin)
                .getBytes(StandardCharsets.UTF_8)));
        JSONObject request = new JSONObject();
        request.put("challenge", s.opt("challenge"));
        request.put("proof", proof);
        request.put("parentOrigin", origin);
        request.put("referrer", PARENT + "/");
        Map<String, String> v = browser("same-origin", "empty", "cors");
        v.put("Accept", "*/*");
        v.put("Referer", src);
        v.put("Origin", origin);
        v.put("Content-Type", "application/json");
        v.put("accepts-block", AllohaSign.YB);
        Answer vorf = post(origin + "/vorf", v, request.toString().getBytes(StandardCharsets.UTF_8));
        String token = new JSONObject(vorf.body()).optString("token");
        if (token.isEmpty()) throw new IOException("guard: refused " + vorf.code());
        return token;
    }

    // The player's own socket: the first message names the edge hash that signs every request to the CDN.
    private static void connect(Info s) throws Exception {
        Log.i(Main.TAG, "alloha: ws " + s.pnr.replaceAll("\\?.*", ""));
        s.lost = false;
        CountDownLatch ready = new CountDownLatch(1);
        Request request = new Request.Builder()
            .url(s.pnr + "?sid=" + encode(s.pnk) + "&v=2.1&t=" + System.currentTimeMillis())
            .header("Origin", s.origin)
            .header("User-Agent", ChromeNet.userAgent()) // as the http requests, as Node does
            .header("Accept-Language", LANG)
            .header("Cache-Control", "no-cache")
            .header("Pragma", "no-cache")
            .build();
        WebSocket ws = WS.newWebSocket(request, new WebSocketListener() {
            @Override
            public void onOpen(WebSocket webSocket, Response response) {
                Log.i(Main.TAG, "alloha: ws open");
                report(s, webSocket, "playback_start", s.pos); // a lost report is no loss: the socket still carries the edge hash
            }

            @Override
            public void onMessage(WebSocket webSocket, String text) {
                try {
                    JSONObject message = new JSONObject(text);
                    String type = message.optString("type");
                    Log.i(Main.TAG, "alloha: ws< " + type);
                    String edge = message.optString("edge_hash");
                    if (!edge.isEmpty()) {
                        s.edge = edge; // credentials: never logged
                        boolean first = ready.getCount() > 0;
                        ready.countDown();
                        if (first && !s.paused) report(s, webSocket, "resumed", s.pos);
                    }
                } catch (Exception e) {
                    // not json: a report's echo, nothing to sign with
                }
            }

            @Override
            public void onClosed(WebSocket webSocket, int code, String reason) {
                Log.i(Main.TAG, "alloha: ws closed " + code);
                if (s.ws == webSocket) {
                    s.ws = null;
                    s.lost = true;
                }
                ready.countDown();
            }

            @Override
            public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                Log.w(Main.TAG, "alloha: ws failed " + t.getClass().getSimpleName()
                    + (response == null ? "" : " HTTP " + response.code()));
                if (s.ws == webSocket) {
                    s.ws = null;
                    s.lost = true;
                }
                ready.countDown();
            }
        });
        s.ws = ws;
        if (!ready.await(SOCKET_WAIT, TimeUnit.SECONDS) || s.edge == null) {
            ws.cancel();
            s.ws = null;
            throw new IOException("edge hash timeout");
        }
        ticking();
    }

    // report() in alloha.mjs: false when the socket is not open or the report did not go out.
    private static boolean report(Info s, WebSocket ws, String type, double pos) {
        if (ws == null) return false;
        try {
            boolean sent = ws.send(AllohaSign.report(type, pos, s.q, System.currentTimeMillis()));
            if (sent) Log.i(Main.TAG, "alloha: ws> " + type + " " + (Double.isNaN(pos) ? 0 : (long) pos) + " " + s.q);
            return sent;
        } catch (Exception e) {
            return false;
        }
    }

    // What PlayProxy saw of a segment the CDN served (the /s handler of alloha.mjs): the second it starts at, and the
    // bytes it brings. Only an episode whose socket is open has a session to report.
    static void seen(String key, String t, String length) {
        Info live = key == null ? null : INFOS.get(key);
        if (live == null || live.ws == null || live.edge == null) return;
        if (t != null && !t.isEmpty()) {
            try {
                double at = Double.parseDouble(t);
                if (Double.isFinite(at)) live.pos = at;
            } catch (NumberFormatException e) {
                // not a second: the position stays
            }
        }
        try {
            live.bytes.addAndGet(Math.max(0, Long.parseLong(length == null ? "0" : length.trim())));
        } catch (NumberFormatException e) {
            // no length (chunked): nothing to add
        }
    }

    // One thread, started with a socket; it stops when no episode is left and the next connect starts it again.
    private static void ticking() {
        if (!TICKING.compareAndSet(false, true)) return;
        ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "alloha-tick");
            t.setDaemon(true);
            return t;
        });
        ticker.scheduleWithFixedDelay(() -> {
            try {
                tick();
            } catch (Throwable e) { // an Error would end the schedule silently: the reports would stop for good
                Log.w(Main.TAG, "alloha: tick failed, " + e);
            }
            if (INFOS.isEmpty()) {
                ticker.shutdown();
                TICKING.set(false);
                if (!INFOS.isEmpty()) ticking(); // an episode came in between
            }
        }, TICK, TICK, TimeUnit.SECONDS);
    }

    // The 30 s interval of alloha.mjs: forget what expired, then every episode reports, is closed idle, or reconnects.
    private static void tick() {
        long now = System.currentTimeMillis();
        try {
            sweep(now);
        } catch (RuntimeException e) {
            Log.w(Main.TAG, "alloha: sweep failed, " + e.getMessage());
        }
        for (Info info : INFOS.values()) {
            try {
                playback(info);
                if (now - info.used > SESSION_TTL) { // idle: nobody played it for ten minutes
                    if (info.ws != null) {
                        synchronized (SOCKET) {
                            close(info);
                        }
                    }
                } else if (info.lost) {
                    reconnect(info);
                }
            } catch (RuntimeException e) {
                Log.w(Main.TAG, "alloha: tick failed, " + e.getMessage());
            }
        }
    }

    private static void sweep(long now) {
        for (Map.Entry<String, Info> e : INFOS.entrySet()) {
            if (now - e.getValue().used > INFO_TTL && INFOS.remove(e.getKey(), e.getValue())) {
                synchronized (SOCKET) {
                    close(e.getValue());
                }
            }
        }
        FAILURES.values().removeIf(until -> now >= until);
        BLOCKS.values().removeIf(until -> now >= until);
        RECOVERED.values().removeIf(until -> now - (until - RECOVER_QUIET) > RECOVERED_KEPT);
        REFRESHES.values().removeIf(at -> now - at > REFRESH_EVERY);
        // What belongs to an episode goes with it, never while it resolves, recovers or refreshes. PAGES and WANT stay:
        // after a long pause the proxy finds the page by key to resolve the episode again; they are only capped.
        AllohaSign.cap(PAGES, KEPT);
        AllohaSign.cap(WANT, KEPT);
        for (Map<String, String> m : List.of(ORIGINS, MOVES)) {
            m.keySet().removeIf(k -> !INFOS.containsKey(k) && !PENDING.containsKey(k) && !RECOVERIES.containsKey(k)
                && !REFRESHES.containsKey(k));
        }
    }

    // Like the player: playing only while the position moves, one paused when it stops, and resumed before the next
    // playing. The decision is AllohaSign.tick; this carries it out.
    private static void playback(Info s) {
        double pos = s.pos;
        AllohaSign.Tick t = AllohaSign.tick(pos, s.reportedPos, s.paused, type -> report(s, s.ws, type, pos));
        s.paused = t.paused();
        s.reportedPos = t.reportedPos();
        if (t.flush()) {
            postEvents(s, t.played());
        }
    }

    // postEvents() in alloha.mjs: the analytics batch the player posts every 30 s. A failure is only logged.
    private static void postEvents(Info s, double played) {
        try {
            long now = System.currentTimeMillis();
            String q = s.q;
            AllohaSign.Meta m = q == null ? AllohaSign.Meta.NONE : s.meta.getOrDefault(q, AllohaSign.Meta.NONE);
            long bytes = s.bytes.get();
            boolean first = !s.viewStarted;
            s.viewStarted = true;
            String json = AllohaSign.events(AllohaSign.param(s.src, "token"), encode(PARENT + "/"), s.audio, q, m,
                s.pos, played, bytes, bytes - s.bytesReported, s.playerInitAt, s.lastFlush, s.clientSessionId,
                randomHex(), first, now);
            s.bytesReported = bytes;
            s.lastFlush = now;
            Map<String, String> h = browser("same-origin", "empty", "cors");
            h.put("Accept", "*/*");
            h.put("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8");
            h.put("Referer", s.src);
            h.put("Origin", s.origin);
            String form = "token=" + Url.enc(AllohaSign.param(s.src, "token"))
                + "&payload=" + Url.enc(json);
            Answer a = post(s.origin + "/events", h, form.getBytes(StandardCharsets.UTF_8));
            Log.i(Main.TAG, "alloha: events " + a.code());
        } catch (Exception e) {
            Log.w(Main.TAG, "alloha: events failed, " + e.getMessage()); // the token is in the body, not here
        }
    }

    // The socket closed on its own: two tries two seconds apart, and then the session id is spent with the episode.
    private static void reconnect(Info info) {
        for (int attempt = 0; ; attempt++) {
            try {
                synchronized (SOCKET) {
                    if (info.ws != null || INFOS.get(AllohaSign.episodeKey(info.src)) != info) return; // reopened, or gone
                    only(info);
                    connect(info);
                }
                return;
            } catch (Exception e) {
                if (attempt == 1) {
                    Log.w(Main.TAG, "alloha: socket lost for good, " + e.getMessage());
                    INFOS.remove(AllohaSign.episodeKey(info.src), info);
                    synchronized (SOCKET) {
                        close(info);
                    }
                    return;
                }
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    private static String randomHex() {
        byte[] b = new byte[16];
        RANDOM.nextBytes(b);
        return hex(b);
    }

    // The best quality the episode lists, null when it lists none.
    private static String quality(Map<String, String> qualities) {
        String label = null;
        int top = 0;
        for (Map.Entry<String, String> e : qualities.entrySet()) {
            Matcher m = NUMBER.matcher(e.getKey());
            int n = m.find() ? Integer.parseInt(m.group(1)) : 0;
            if (n > top) {
                top = n;
                label = e.getKey();
            }
        }
        return label;
    }

    // What Chrome sends out of the player's iframe; ChromeNet adds the user agent and puts the lot in Chrome's order.
    private static Map<String, String> browser(String site, String dest, String mode) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("sec-ch-ua", ChromeNet.secChUa());
        h.put("sec-ch-ua-mobile", "?0");
        h.put("sec-ch-ua-platform", "\"Windows\"");
        h.put("Accept-Language", LANG);
        h.put("Sec-Fetch-Site", site);
        h.put("Sec-Fetch-Mode", mode);
        h.put("Sec-Fetch-Dest", dest);
        if ("navigate".equals(mode)) {
            h.put("Upgrade-Insecure-Requests", "1");
            h.put("Sec-Fetch-User", "?1");
            h.put("Priority", "u=0, i");
        } else {
            h.put("Priority", "u=1, i");
        }
        return h;
    }

    private static Answer get(String url, Map<String, String> headers) throws IOException {
        return fetch(url, "GET", headers, null);
    }

    private static Answer post(String url, Map<String, String> headers, byte[] body) throws IOException {
        return fetch(url, "POST", headers, body);
    }

    private static Answer fetch(String url, String method, Map<String, String> headers, byte[] body) throws IOException {
        try (Upstream u = ChromeNet.open(method, url, headers, body, 20000)) {
            int code = u.code();
            Map<String, String> answer = u.headers();
            try (InputStream in = u.body()) {
                return new Answer(code, text(in), answer);
            }
        }
    }

    private static String text(InputStream in) throws IOException {
        return in == null ? "" : new String(Body.read(in, -1), StandardCharsets.UTF_8);
    }

    private static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) s.append(String.format("%02x", b));
        return s.toString();
    }

    // encodeURIComponent: a letter or a digit stays, as does the handful of marks it leaves alone.
    private static String encode(String s) {
        return Url.enc(s).replace("+", "%20");
    }
}
