package local.lampanative;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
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
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Alloha: a balancer whose player signs every request to its CDN three ways — the Borth header from the fingerprint of
 * the page it serves, a guard token from /sarn + /vorf, and an edge hash that only its websocket sends. All three are
 * reproduced here, without a browser. It hands out working tokens to a home address only, which is what the phone's
 * own address is.
 */
final class Alloha implements Online.Provider {

    private static final String PARENT = "https://on.kinohub.vip"; // the site kinobox's Alloha links are issued to: any other Referer gets 404
    // Settings → Alloha token: the user's own, for Alloha's API when kinobox has nothing ("": none)
    static final String TOKEN_KEY = "alloha_token";
    private static volatile SharedPreferences settings;
    // Settings → Player → Default video quality (the Filter's too): "" unset
    private static volatile java.util.function.Supplier<String> wanted = () -> "";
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
    private static final Map<String, String> AUDIO = new ConcurrentHashMap<>();    // episode key -> voice the player switched to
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
    private static final OkHttpClient WS = LegacyTls.okhttp(new OkHttpClient.Builder())
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS) // the player's socket is idle between reports
        .build();

    private Alloha() {}

    static void install(Context c) {
        settings = c.getSharedPreferences("settings", Context.MODE_PRIVATE);
        if (c instanceof Main main) wanted = () -> main.kept("online").getString("quality", "");
        pages = c.getSharedPreferences("alloha_pages", Context.MODE_PRIVATE);
        AllohaApi.NAMED_HOSTS.addAll(pages.getStringSet("hosts", Set.of()));
        Online.register(new Alloha());
    }

    // The pages of the last episodes handed out, kept in the app's private preferences (never logged: the query carries the
    // token), so after the process is started again the player's /hls, /seg and /voiceovers still find the page by key
    // and the ladder signs the episode again, as alloha.mjs's url parameter lets it.
    private static volatile SharedPreferences pages;
    private static final int PERSISTED = 20;

    // The host of a player page the search named: the helper's routes and the player's links take it from now on.
    static synchronized void trust(String page) {
        if (!AllohaApi.trust(page)) return;
        SharedPreferences p = pages;
        if (p != null) p.edit().putStringSet("hosts", Set.copyOf(AllohaApi.NAMED_HOSTS)).apply();
        Log.i(Main.TAG, "alloha: a new domain, " + Web.parse(page).host());
    }

    private static synchronized void remember(String key, String src) {
        if (src.equals(PAGES.put(key, src)) || pages == null) return;
        List<String> order = new ArrayList<>(List.of(pages.getString("order", "").split("\n")));
        order.remove(key);
        order.remove("");
        order.add(key);
        SharedPreferences.Editor e = pages.edit().putString("p." + key, src);
        while (order.size() > PERSISTED) e.remove("p." + order.remove(0));
        e.putString("order", String.join("\n", order)).apply();
    }

    private static String page(String key) {
        String src = PAGES.get(key);
        SharedPreferences p = pages;
        if (src == null && p != null && key != null) {
            src = p.getString("p." + key, null);
            if (src != null) PAGES.put(key, src);
        }
        return src;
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
        volatile String track;     // the audioId of the track being played: the reports' track_id
        volatile AllohaPlace place = new AllohaPlace();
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

    // What the plugin keeps while the page is open (alloha: the players answer's iframe, then only filtred()): the card's
    // translations {name, quality, iframe}; a find for another episode or season only puts the episode into each iframe.
    // TitleKept: 10 minutes, 8 titles. Nothing found and every failure are not kept (the next find asks again); the
    // iframe's token is the page's own, and the signed session (INFOS) is another cache with its own life.
    private static final TitleKept<List<String[]>> TRANSLATIONS = new TitleKept<>();

    /**
     * An OVA picked from Episodes' OVA list: Alloha searches by the OVA's own Kinopoisk id (from YummyAnime's remote_ids,
     * else Kinopoisk lookup by the OVA's title and year), never falling back to the parent show's ids.
     */
    record Only(String card, int id, int kp, String title, String original, int year) {}

    private static volatile Only only;

    static void openOn(Only o) {
        only = o;
        if (o != null) {
            String k = heldKey(o.card());
            TRANSLATIONS.forget(k);
            SEASONS.forget(k);
        }
    }

    private static String heldKey(String card) {
        Only o = only;
        return o != null && o.card().equals(card) ? card + "#ova" + o.id() : card;
    }

    @Override
    public void forget(Home.Card card) {
        String key = heldKey(TitleKept.key(card));
        TRANSLATIONS.forget(key);
        SEASONS.forget(key);
    }

    // The balancer's own list for the film: one row per translation, its page the link is asked of. The Kinopoisk id
    // first, the IMDb id when the answer holds no Alloha player (the plugin's alloha search, online_mod.js ~16113).
    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        Only o = only;
        boolean ova = o != null && o.card().equals(TitleKept.key(card));
        String title = ova ? o.title() : film.name();
        List<Online.Row> rows = new ArrayList<>();
        try {
            String key = heldKey(TitleKept.key(card));
            TitleKept.Held<List<String[]>> held = TRANSLATIONS.get(key);
            List<String[]> found = held == null ? search(film, card, ova ? o : null) : held.data();
            if (held == null && !found.isEmpty()) {
                TRANSLATIONS.put(key, new TitleKept.Held<>(found, null, null, false, null), TitleKept.LIFE);
            }
            if (season > 0 && !found.isEmpty()) {
                // Lampa's episode as Alloha numbers it (the plugin places its list: watch.hashOf); its list unread: as asked
                Map<Integer, Map<Integer, java.util.Set<Integer>>> list = seasonsOf(key, found.get(0)[2]);
                WatchPlaceStore.WatchCard wc = WatchPlaceStore.cardOf(card, film);
                if (!list.isEmpty()) {
                    Map<Integer, List<WatchPlaceRow.Elt>> by = new LinkedHashMap<>();
                    list.forEach((s, eps) -> by.put(s, eps.keySet().stream().map(e -> new WatchPlaceRow.Elt(s, e)).collect(java.util.stream.Collectors.toList())));
                    Workerless.Show show = Workerless.SHOWS.get(card.id());
                    boolean anime = show != null && show.anime();
                    // the card's other season lists (YummyAnime, TMDB's groups) as the plugin's hashOf has them (watch.alt, anime only)
                    WatchPlace.Alt alt = anime ? Kodik.alt(card, film) : null;
                    // episode 0 (an OVA kept there, the plugin's page lists it): Alloha's season is the one episode 1 is placed in
                    boolean zero = episode == 0;
                    int[] at = WatchPlaceRow.sourceOf(wc, name(), by, new WatchPlace.Place(season, zero ? 1 : episode), alt, anime);
                    if (at != null && zero) at = new int[] {at[0], 0};
                    Log.i(Main.TAG, "alloha: S" + season + "E" + episode + " is " + (at == null ? "not listed" : "its S" + at[0] + "E" + at[1]));
                    if (at == null) return rows;
                    season = at[0];
                    episode = at[1];
                    // only the voices that have this episode (the plugin's filter: all[season][episode]); else Alloha's 404 page
                    java.util.Set<Integer> voices = list.getOrDefault(season, Map.of()).get(episode);
                    if (voices == null && zero) return rows; // no episode 0 there
                    if (voices != null) found = AllohaApi.voicedIn(found, voices);
                } else if (episode == 0) {
                    return rows; // no list to tell an episode 0 by
                }
            }
            if (season == 0 && !found.isEmpty()) filmMarks(key, found.get(0)[2]);
            for (String[] t : found) {
                String page = AllohaSign.withEpisode(t[2], season, episode);
                // the uhd mark the season list's page carried (markUhd): 4K shows before the voice plays (the owner's ask, 2026-12-09)
                rows.add(new Online.Row(name(), title, t[0], AllohaApi.listQuality(t[1], uhd(page)), "", "", page, Map.of()));
            }
            Log.i(Main.TAG, "alloha: " + rows.size() + " rows for " + title);
        } catch (Exception e) {
            Log.w(Main.TAG, "alloha: find " + title, e);
            rows.clear();
        }
        return rows;
    }

    // The title's seasons and episodes (the plugin's getPage: the player page's fileList.all, read once at its search); kept as the
    // translations are, a failed read is not kept (empty: the episode goes as asked).
    private static final TitleKept<Map<Integer, Map<Integer, java.util.Set<Integer>>>> SEASONS = new TitleKept<>();

    private static Map<Integer, Map<Integer, java.util.Set<Integer>>> seasonsOf(String key, String page) {
        TitleKept.Held<Map<Integer, Map<Integer, java.util.Set<Integer>>>> held = SEASONS.get(key);
        if (held != null) return held.data();
        Map<Integer, Map<Integer, java.util.Set<Integer>>> out = Map.of();
        try {
            JSONObject fileList = fileListOf(page);
            if (fileList != null) {
                out = AllohaApi.seasons(fileList);
                markUhd(fileList, page); // the same page marks each voice and episode uhd: the rows say 2160p from it
            }
        } catch (Exception e) {
            Log.w(Main.TAG, "alloha: no season list: " + e);
        }
        if (!out.isEmpty()) SEASONS.put(key, new TitleKept.Held<>(out, null, null, false, null), TitleKept.LIFE);
        return out;
    }

    // The player page's fileList (the plugin's extract.pl), null when the page has none.
    private static JSONObject fileListOf(String page) throws Exception {
        Map<String, String> h = browser("cross-site", "iframe", "navigate");
        h.put("Accept", HTML);
        h.put("Referer", PARENT + "/");
        Matcher list = FILE_LIST.matcher(get(page, h).body().replace("\n", ""));
        return list.find() ? new JSONObject(list.group(1).replace("\\'", "'")) : null;
    }

    // A film's uhd marks, before any voice plays: its player page asked once a title (the owner's ask, 2026-12-09: 4K on
    // "Where to watch" for films too). shortcut: kept for the process's life with UHD; a failed read is asked again.
    private static final java.util.Set<String> FILM_MARKED = ConcurrentHashMap.newKeySet();

    private static void filmMarks(String key, String page) {
        if (!FILM_MARKED.add(key)) return;
        try {
            JSONObject fileList = fileListOf(page);
            if (fileList != null) markUhd(fileList, page);
        } catch (Exception e) {
            FILM_MARKED.remove(key);
            Log.w(Main.TAG, "alloha: no film marks: " + e);
        }
    }

    // With the user's own token (Settings → Alloha token): Alloha's own API alone, by the Kinopoisk id, again by the IMDb
    // id; kinobox is not asked. Without it: the players list (kinobox: the browser's client, ChromeNet, with a Referer;
    // it answers browsers only), the same two ways.
    private static List<String[]> search(Film film, Home.Card card, Only ova) throws Exception {
        String title = ova != null ? ova.title() : film.name();
        int year = CdnVideoHubRows.year(card.year());
        int kp = KpId.resolve(card.type(), card.id(), film.name(), film.original(), year, film.imdb());
        String imdb = film.imdb();
        if (ova != null) {
            Online.leave(Similar.KP, null); // the show's list of titles is not the OVA's
            kp = AllohaApi.ovaKp(ova.kp(), kp, () -> KpId.resolve("yani", ova.id(), ova.title(), ova.original(), ova.year(), ""));
            imdb = "";
        }
        String query = AllohaApi.query(kp, imdb);
        if (query.isEmpty()) return new ArrayList<>();
        String again = AllohaApi.again(kp, imdb);
        SharedPreferences p = settings;
        String token = p == null ? "" : p.getString(TOKEN_KEY, "").trim();
        List<String[]> found;
        if (token.isEmpty()) {
            String body = players(query);
            found = AllohaApi.listed(body);
            if (found.isEmpty() && !again.isEmpty()) found = AllohaApi.listed(body = players(again));
            if (!found.isEmpty()) rememberToken(p, body); // keep kinobox's token: the next film asks Alloha's own API
        } else {
            found = own(token, query);
            if (found.isEmpty() && !again.isEmpty()) found = own(token, again);
        }
        for (String[] x : found) trust(x[2]);
        if (found.isEmpty()) Log.w(Main.TAG, "alloha: nothing for " + title + (token.isEmpty() ? " (no own token)" : " (own token)"));
        return found;
    }

    // The account token from a kinobox Alloha iframe saved to Settings → Alloha token (never logged): from then on Alloha
    // searches its own API and does not ask kinobox.
    private static void rememberToken(SharedPreferences p, String playersBody) {
        if (p == null) return;
        String t = AllohaApi.token(playersBody);
        if (!t.isEmpty()) p.edit().putString(TOKEN_KEY, t).apply();
    }

    private static List<String[]> own(String token, String query) throws IOException {
        Answer a = api(token, query);
        return a.code() == 200 ? AllohaApi.translations(a.body()) : new ArrayList<>();
    }

    // The Kinopoisk id Alloha's own API has for a title (server/kp.mjs): by its IMDb id, its TMDB id, else the titles of that
    // name, for KpRatings.decide. Nothing without a token. Seven sources ask for the same title at once, on the pool the pages
    // load on: one lookup for all, eight seconds at most, an answer kept ten minutes, «none» too; one cut short is not kept,
    // and after a failure none is sent for two minutes.
    record Named(long at, int id, org.json.JSONArray titles) {}

    private static final Map<String, Named> NAMED = new ConcurrentHashMap<>();
    private static volatile long namedDown;

    static Named named(String title, String imdb, int tmdb, int year, String type) {
        Named n = NAMED.compute(type + "|" + imdb + "|" + tmdb + "|" + title, (k, kept) -> {
            long now = System.currentTimeMillis();
            if (kept != null && now - kept.at() < 600_000) return kept;
            long until = now + 8000;
            for (String by : new String[] {imdb.isEmpty() ? "" : "imdb=" + Url.enc(imdb), tmdb > 0 ? "tmdb=" + tmdb : ""}) {
                String body = by.isEmpty() ? null : brief(by, until);
                if (body == null && !by.isEmpty()) return null;
                int id = body == null ? 0 : AllohaApi.idCard(body, type);
                if (id > 0) return new Named(now, id, new org.json.JSONArray());
            }
            String list = title.isEmpty() ? "" : brief("list=1&name=" + Url.enc(title), until);
            return list == null ? null : new Named(now, 0, AllohaApi.names(list, imdb, year, type));
        });
        return n == null ? new Named(0, 0, new org.json.JSONArray()) : n;
    }

    // null: not asked (no token, no time left, a pause) or no answer about the title.
    private static String brief(String query, long until) {
        SharedPreferences p = settings;
        String token = p == null ? "" : p.getString(TOKEN_KEY, "").trim();
        long now = System.currentTimeMillis();
        if (token.isEmpty() || now < namedDown) return null;
        if (until - now < 1000) { // too slow: the other sources waiting for this title must not ask it all over again
            namedDown = now + 120_000;
            return null;
        }
        try {
            String body = api(token, query, (int) Math.min(2500, until - now)).body();
            if (AllohaApi.answered(body)) return body;
            Log.w(Main.TAG, "alloha: no Kinopoisk id: refused");
        } catch (IOException e) {
            Log.w(Main.TAG, "alloha: no Kinopoisk id: " + e.getClass().getSimpleName());
        }
        namedDown = System.currentTimeMillis() + 120_000;
        return null;
    }

    // Alloha's API, then its mirror when api.alloha.tv can't be reached or answers something that isn't its JSON (a
    // block page): the owner's call, 2026-12-09, not in the plugin. Never logged: the url holds the token.
    private static Answer api(String token, String query) throws IOException {
        return api(token, query, TIMEOUT);
    }

    private static volatile long apiDown;

    private static Answer api(String token, String query, int timeout) throws IOException {
        Map<String, String> h = browser("cross-site", "empty", "cors");
        h.put("Accept", "application/json, text/plain, */*");
        try {
            if (System.currentTimeMillis() < apiDown) throw new IOException("down"); // straight to the mirror
            Answer a = fetch(AllohaApi.searchUrl(token, query), "GET", h, null, timeout);
            if (a.code() == 200 && a.body().startsWith("{")) return a;
            Log.w(Main.TAG, "alloha: api " + a.code() + ", the mirror");
        } catch (IOException e) {
            if (!Thread.currentThread().isInterrupted() && System.currentTimeMillis() >= apiDown) apiDown = System.currentTimeMillis() + 120_000;
            Log.w(Main.TAG, "alloha: api unreachable, the mirror: " + e.getClass().getSimpleName());
        }
        return fetch(AllohaApi.searchUrl(AllohaApi.MIRROR, token, query), "GET", h, null, timeout);
    }

    // kinobox's players list for a query ("" when it fails or refuses): Turbo asks it too.
    // One at a time, so Turbo, asking right after Alloha, reads the kept answer instead of asking again.
    private static final Object PLAYERS_LOCK = new Object(); // not the class's: remember() must not wait on the network

    static String players(String query) {
        synchronized (PLAYERS_LOCK) {
            return askPlayers(query);
        }
    }

    // kinobox's answer to what it takes for a bot (4 MB of zeros: Body's "body too large") or a refusal: not asked again for
    // this long, kept across starts, so the app doesn't keep an address banned by asking on every film
    static final long QUIET_MS = 6 * 3_600_000L;
    static final String QUIET_KEY = "kinobox_quiet_until";

    private static String askPlayers(String query) {
        SharedPreferences sp = settings;
        if (sp != null && System.currentTimeMillis() < sp.getLong(QUIET_KEY, 0)) return "";
        return AllohaApi.players(query, AllohaApi.KEPT, url -> {
            try {
                Map<String, String> h = browser("cross-site", "empty", "cors");
                h.put("Accept", "*/*");
                h.put("Origin", PARENT); // kinobox's page on kinohub sends these two
                h.put("Referer", PARENT + "/");
                Answer a = get(url, h);
                if (a.code() != 200) Log.w(Main.TAG, "players: HTTP " + a.code());
                if (a.code() == 403 || a.code() == 429) quiet(sp);
                return a.code() == 200 ? a.body() : "";
            } catch (IOException e) {
                Log.w(Main.TAG, "players: " + e.getMessage());
                if ("body too large".equals(e.getMessage())) quiet(sp);
                return "";
            }
        });
    }

    private static void quiet(SharedPreferences sp) {
        if (sp != null) sp.edit().putLong(QUIET_KEY, System.currentTimeMillis() + QUIET_MS).apply();
        Log.w(Main.TAG, "players: kinobox takes this app for a bot, not asked for " + QUIET_MS / 3_600_000L + " h");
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
        remember(key, src); // the proxy asks by key alone, and the page is what a re-resolve needs
        // A playlist's other episodes: the plugin's /qualities answers a fixed list without a resolve ("a resolve here would
        // cost a /bnsi per episode"); the episode resolves when the player loads it (playlist()). OnlinePicker runs those
        // on its "playlist" thread, after the picked episode's own link (the plugin's /subs resolve).
        if ("playlist".equals(Thread.currentThread().getName())) return PlayProxy.hls(key, "");
        try {
            // Resolve only: prepared() would close the socket of the episode playing (one at a time); playlist() opens it.
            Info info = info(src);
            String label = chosen(info.qualities);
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
        List<String> labels = info == null ? List.of() : new ArrayList<>(info.qualities.keySet());
        // A playlist's other episodes: /qualities without real=1 (alloha.mjs QUALITIES), the plugin dropping 1440 and 2160
        // where the voice has no uhd mark (getStream); the player falls back in pickQuality for one the episode lacks.
        if (info == null && "playlist".equals(Thread.currentThread().getName()) && AllohaApi.isAllowedIframe(src)) {
            labels = uhd(src) ? List.of("360", "480", "720", "1080", "1440", "2160") : List.of("360", "480", "720", "1080");
        }
        labels = new ArrayList<>(labels);
        labels.sort((a, b) -> Integer.compare(digits(b), digits(a)));
        for (String label : labels) {
            String url = PlayProxy.hls(AllohaSign.episodeKey(src), label);
            if (url != null) out.add(new Online.Track(label.matches("\\d+") ? label + "p" : label, url));
        }
        return out;
    }

    // qWatch's /qualities?real=1 of the plugin: the best resolution the voice really lists (the resolve is kept for the
    // play), 0 when it cannot be had; allohaBest drops 1440 and 2160 without the uhd mark.
    @Override
    public int best(Online.Row row) {
        String src = row == null ? "" : row.page().isEmpty() ? row.url() : row.page();
        if (!src.startsWith("http") || !AllohaApi.isAllowedIframe(src)) return 0;
        try {
            int max = 0;
            Info info = info(src);
            boolean uhd = uhd(src);
            for (String label : info.qualities.keySet()) {
                int n = digits(label);
                if (n > max && (uhd || n != 2160 && n != 1440)) max = n;
            }
            return max;
        } catch (Exception e) {
            Log.w(Main.TAG, "alloha: qualities " + e.getMessage());
            return 0;
        }
    }

    // The labels the pressed episode listed: a playlist's other episodes reuse them (subsFor(elem, external && element)).
    private static volatile List<String> PRESSED = List.of();

    // The episode's subtitle tracks through the proxy's own /sub.vtt route (the player runs on this device). Forced ones go
    // last: ExoPlayer turns on the first sideloaded track, and Alloha lists a forced one (signs only) first.
    @Override
    public List<Online.Track> subtitles(Online.Row row) {
        String src = row == null ? "" : row.page().isEmpty() ? row.url() : row.page();
        Info info = INFOS.get(AllohaSign.episodeKey(src));
        String base = PlayProxy.address();
        List<Online.Track> out = new ArrayList<>();
        boolean other = "playlist".equals(Thread.currentThread().getName());
        if (base == null || !AllohaApi.isAllowedIframe(src)) return out;
        List<String> labels = new ArrayList<>();
        if (other) {
            labels.addAll(PRESSED);
        } else if (info != null) {
            for (AllohaSign.Subtitle t : info.subtitles) labels.add(t.label());
            labels.sort(Comparator.comparing(l -> l.toLowerCase(Locale.ROOT).contains("forced")));
            PRESSED = List.copyOf(labels);
        }
        for (String label : labels) {
            out.add(new Online.Track(label, base + "/sub.vtt?url=" + HlsRewrite.encode(src) + "&label=" + HlsRewrite.encode(label)));
        }
        return out;
    }

    // The row's own skip marks as an X-DDD-Segments entry: alloha_skips of the plugin (~16359) handed over as {url}, here
    // inline {segments} (DDD reads both; the marks are already in the resolve, so no /skips route and no second fetch).
    @Override
    public String skips(Online.Row row) {
        Info info = infoOf(row);
        try {
            if (info != null) return AllohaVoices.segments(info.skips);
            // Not resolved (a playlist's later episode): the plugin's alloha_skips (~16359), the player asks /skips itself.
            String src = row == null ? "" : row.page().isEmpty() ? row.url() : row.page();
            String base = PlayProxy.address();
            return base == null || !AllohaApi.isAllowedIframe(src) ? ""
                : new JSONObject().put("url", base + "/skips?url=" + HlsRewrite.encode(src)).toString();
        } catch (JSONException e) {
            return "";
        }
    }

    // first.voiceoverPath of the plugin (~16664): DDD asks the item's own address with this path (PlayProxy /voiceovers).
    @Override
    public String voiceoverPath(Online.Row row) {
        return infoOf(row) == null ? "" : "/voiceovers";
    }

    private static Info infoOf(Online.Row row) {
        String src = row == null ? "" : row.page().isEmpty() ? row.url() : row.page();
        return INFOS.get(AllohaSign.episodeKey(src));
    }

    static boolean known(String key) {
        return page(key) != null;
    }

    // /voiceovers of alloha.mjs (PlayProxy asks it): the episode's tracks as streams of this proxy. The row's own track
    // keeps the plain address link() gave, so the player finds the quality it plays in the list.
    static String voiceovers(String key, String audio) throws Exception {
        String src = key == null ? null : page(key);
        if (src == null) throw new IOException("proxy: unknown episode");
        Info info = info(src);
        AllohaSign.Source own = AllohaVoices.chosen(info.sources, info.audio);
        AllohaSign.Source now = audio == null || audio.isEmpty() ? own : AllohaVoices.chosen(info.sources, audio);
        return AllohaVoices.voiceovers(info.sources, now, (s, q) -> PlayProxy.hls(key, q, s == own ? "" : s.label()));
    }

    // The qualities of the voice the player switched to (alloha.mjs sourceFor); without one, the row's own.
    // The audioId the player reports for the track: the asked one, else the default, else the first (its AA()).
    private static String trackOf(Info info, String audio) {
        AllohaSign.Source s = AllohaVoices.chosen(info.sources, audio);
        return s == null || s.audioId() == null || s.audioId().isEmpty() ? "1" : s.audioId();
    }

    private static Map<String, String> qualitiesOf(Info info, String audio) {
        AllohaSign.Source s = AllohaVoices.pick(info.sources, audio);
        return s == null ? info.qualities : s.qualities();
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
    static byte[] playlist(String key, String quality, String audio) throws Exception {
        String src = key == null ? null : page(key);
        if (src == null) throw new IOException("proxy: unknown episode");
        Info info = info(src);
        AUDIO.put(key, audio == null ? "" : audio);
        Map<String, String> qualities = qualitiesOf(info, audio);
        String label = qualities.containsKey(quality) ? quality : quality(qualities);
        if (label == null) throw new IOException("bnsi: 404 without hlsSource");
        WANT.put(key, label);
        // The player's AA(quality, audioId) on readyhls and audiochange: a new quality or track is a new playback_start,
        // and the edge hash its config_update brings is the one the CDN takes for that track's segments. The socket is
        // opened (or reopened) with both already set, so its first report names them.
        String track = trackOf(info, audio);
        if (!label.equals(info.q) || !track.equals(info.track)) {
            info.q = label;
            info.track = track;
            synchronized (SOCKET) {
                close(info);
            }
        }
        info = prepared(src);
        PARKED.remove(key); // opened anew: it reports from where the player starts now
        String url = qualities.get(label);
        String masterUrl = url;
        Answer a = signed(key, url);
        if (a.code() != 200) throw new IOException("master HTTP " + a.code() + " " + a.header("x-vd"));
        String text = a.body().replace("\r\n", "\n");
        String master = text;
        if (text.contains("#EXT-X-STREAM-INF")) { // the quality is a master: the player is given its first variant
            url = resolve(url, first(text));
            a = signed(key, url);
            if (a.code() != 200) throw new IOException("variant HTTP " + a.code() + " " + a.header("x-vd"));
            text = a.body(); // no replace(): its CRs are trimmed line by line, and a film's variant is megabytes
        }
        if (!text.startsWith("#EXTM3U")) throw new IOException("proxy: not a playlist, " + a.header("content-type"));
        ORIGINS.put(key, dir(url));
        GIVEN.put(dir(url), label, audio);
        MOVES.remove(key); // the playlist the player is given sits where the player will ask for its segments
        info.meta.put(label, AllohaSign.meta(masterUrl, master, text)); // what /events reports of the stream
        String base = url;
        return HlsRewrite.bytes(text, key, s -> s.startsWith("#") ? tags(s, base) : uri(s, base));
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

    // Blocked with no new session to be had: the viewer's place waits for one (revive).
    private static final Map<String, Info> PARKED = new ConcurrentHashMap<>();
    private static final AllohaGiven GIVEN = new AllohaGiven();

    /**
     * A refused segment of another voice or quality than the session is opened for: the player plays that one, so the session goes
     * over to it. Two playlists asked at once (a voice picked in the player) left the session with the one asked last while the
     * player played the first, and every segment was refused (stream_token_invalid, the box, 2026-12-28). False: it is the
     * session's own, so something else is wrong. (lampax-plugins alloha/Player.java, as revive below)
     */
    static boolean follow(String key, String url) {
        AllohaGiven.Playlist of = GIVEN.of(dir(url));
        if (of == null || key == null) return false;
        synchronized (SOCKET) { // as the ladder connects: the segments refused beside it wait, and find the session theirs
            Info info = INFOS.get(key);
            if (info == null) return false;
            String track = trackOf(info, of.audio());
            if (of.label().equals(info.q) && track.equals(info.track)) return false;
            WANT.put(key, of.label());
            AUDIO.put(key, of.audio());
            if (!dir(url).equals(ORIGINS.put(key, dir(url)))) MOVES.remove(key);
            info.q = of.label();
            info.track = track;
            Log.i(Main.TAG, "alloha: the session goes over to the voice being played");
            close(info);
            only(info);
            try {
                connect(info);
            } catch (Exception e) {
                RECOVERED.remove(key); // the ladder goes on, with this voice
                return false;
            }
            RECOVERED.put(key, System.currentTimeMillis() + RECOVER_QUIET); // those that waited only ask again
        }
        return true;
    }

    // How long one segment waits out a block; the player waits two minutes for an answer, and asks some five times.
    private static final long HOLD = TimeUnit.SECONDS.toMillis(45);

    /**
     * A segment of an episode the CDN blocked, with no new session to be had then: it waits until the block's quiet minute is
     * over and one more session is asked for. Refused at once, the player used up its tries in twenty seconds and gave up.
     */
    static void revive(String key) throws Exception {
        long end = System.currentTimeMillis() + HOLD;
        while (key != null && PARKED.containsKey(key) && !INFOS.containsKey(key)) {
            long now = System.currentTimeMillis();
            for (Info x : INFOS.values()) if (x.ws != null) throw new IOException("another episode plays"); // its socket would go
            if (now >= BLOCKS.getOrDefault(key, 0L)) {
                REFRESHES.remove(key); // the quiet minute was the wait
                recover(key, true);
                return;
            }
            if (now >= end) throw new IOException("the block isn't over");
            Thread.sleep(500);
        }
    }

    /**
     * The recovery ladder: new guard, reopened socket, and only then the page resolved again (a refused signature is
     * usually a socket that died, and a /bnsi costs Alloha a throttle). One task per episode however many segments ask
     * at once, and a quarter of a minute of quiet after it worked.
     */
    static void recover(String key, boolean blocked) throws Exception {
        if (key == null || System.currentTimeMillis() < RECOVERED.getOrDefault(key, 0L)) return;
        if (blocked && System.currentTimeMillis() < BLOCKS.getOrDefault(key, 0L)) throw new IOException("the block isn't over"); // a segment asked before it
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
        if (blocked && info != null) PARKED.put(key, info); // before it goes: the segments that come meanwhile wait (revive)
        long now = System.currentTimeMillis();
        Long at = REFRESHES.get(key);
        if (at != null && now - at < REFRESH_EVERY) throw new IOException("refreshed " + (now - at) / 1000 + "s ago");
        REFRESHES.put(key, now);
        if (info != null) {
            INFOS.remove(key, info);
            close(info);
        }
        String src = page(key);
        if (src == null) throw new IOException("proxy: unknown episode");
        Info next;
        Map<String, String> qualities;
        String label;
        try {
            next = info(src);
            String want = WANT.get(key);
            qualities = qualitiesOf(next, AUDIO.get(key)); // the voice the player holds, not the row's
            label = want != null && qualities.containsKey(want) ? want : quality(qualities);
            next.q = label;
            next.track = trackOf(next, AUDIO.get(key)); // set before the socket opens, as in playlist()
            Info was = PARKED.get(key);
            if (was != null) { // refreshEpisode in alloha.mjs: the position and bytes carry over; before the socket's first report, which names them
                next.place = was.place;
                next.reportedPos = was.reportedPos;
                next.bytes.set(was.bytes.get());
            }
            next = prepared(src); // also opens the socket: without its edge hash the master gets a 401
        } catch (Exception e) {
            if (blocked) REFRESHES.remove(key); // nothing was refreshed, and the block's quiet minute says when to ask again
            throw e;
        }
        PARKED.remove(key);
        String url = label == null ? null : qualities.get(label);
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

    // ---- what the plugin's own-server routes ask (AllohaRoute, for Lampa in LampaX Mobile) -------------------------------

    // The plugin's own field (online_mod_alloha_token, next to its server address): kept as Settings → Alloha token, so
    // the app's own search uses it too. Empty or null: nothing is written.
    static void setToken(String token) {
        SharedPreferences p = settings;
        String t = token == null ? "" : token.trim();
        if (p != null && !t.isEmpty()) p.edit().putString(TOKEN_KEY, t).apply();
    }

    // /search of alloha.mjs: Alloha's own API by the token kinobox's answers carried (the server's ALLOHA_TOKEN there);
    // null without one.
    static String ownSearch(String query) throws IOException {
        SharedPreferences p = settings;
        String token = p == null ? "" : p.getString(TOKEN_KEY, "");
        if (token.isEmpty()) return null;
        return api(token, query).body();
    }

    record Page(int code, String fileList) {}

    // playerPage() of alloha.mjs: the player page's fileList as the plugin reads it ({} when the page has none).
    static Page playerPage(String src) throws IOException {
        Map<String, String> h = browser("cross-site", "iframe", "navigate");
        h.put("Accept", HTML);
        h.put("Referer", PARENT + "/");
        Answer page = get(src, h);
        Matcher list = FILE_LIST.matcher(page.body().replace("\n", ""));
        return new Page(page.code(), list.find() ? list.group(1).replace("\\'", "'") : "{}");
    }

    // ---- what /sub.vtt (AllohaRoute) asks of the episode ---------------------------------------------------------------

    // The episode's key; its page is remembered, as the recovery needs it by key alone.
    static String key(String src) {
        String key = AllohaSign.episodeKey(src);
        remember(key, src);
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

    private static final Pattern URI_ATTRIBUTE = Pattern.compile("URI=\"([^\"]*)\"");

    // A playlist's URI as an absolute address, its host remembered as one of the CDN's.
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
        markUhd(fileList, src);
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
        // alloha.mjs: the track bnsi marks default (else the first) is the row's voice; the page already turned the asked
        // translation into active.id, and every track of the file is listed beside it.
        JSONArray sources = bnsi.optJSONArray("hlsSource");
        List<AllohaSign.Source> listed = AllohaApi.sources(sources);
        AllohaSign.Source own = AllohaVoices.chosen(listed, null);
        if (own == null) throw new IOException("bnsi: " + answer.code() + " without hlsSource");
        String audio = own.label();
        String pnr = bnsi.optString("pnr");
        String pnk = bnsi.optString("pnk");
        // Without its websocket session Alloha hands out links the CDN will not decrypt.
        if (pnr.isEmpty() || pnk.isEmpty()) throw new IOException("bnsi: no websocket session");
        Info info = new Info(src, origin, id, kind, pnr, pnk, audio);
        info.qualities.putAll(own.qualities());
        info.sources = listed;
        info.subtitles = AllohaApi.subtitles(bnsi.optJSONArray("tracks"));
        Object skipTime = bnsi.opt("skipTime"); // String(bnsi.skipTime || '')
        boolean none = skipTime == null || skipTime == JSONObject.NULL || Boolean.FALSE.equals(skipTime)
            || "".equals(skipTime) || Integer.valueOf(0).equals(skipTime);
        info.skips = AllohaSign.skipsOf(none ? "" : String.valueOf(skipTime));
        info.guard = signGuard(src, origin, id);
        info.q = chosen(info.qualities); // playlist() names the quality really played; the socket opens before it
        return info;
    }

    // The player page's fileList.all is the plugin's extract.pl.all: serial all[season][episode][voice id], film
    // all[type][voice name][quality], each a media with id_translation and the uhd mark. The marks of every episode and voice
    // are kept by episodeKey, so a playlist's other episodes know theirs before they resolve.
    // shortcut: kept for the process's life, a few hundred booleans per title; drop with the title if it ever grows.
    private static final Map<String, Boolean> UHD = new ConcurrentHashMap<>();

    private static void markUhd(JSONObject fileList, String src) {
        JSONObject all = fileList.optJSONObject("all");
        boolean serial = "serial".equals(fileList.optString("type"));
        String base = src.replaceAll("&(translation|season|episode|audio)=[^&]*", "");
        for (java.util.Iterator<String> a = all == null ? java.util.Collections.emptyIterator() : all.keys(); a.hasNext(); ) {
            String top = a.next();
            JSONObject mid = all.optJSONObject(top);
            for (java.util.Iterator<String> b = mid == null ? java.util.Collections.emptyIterator() : mid.keys(); b.hasNext(); ) {
                String second = b.next();
                JSONObject leaf = mid.optJSONObject(second);
                for (java.util.Iterator<String> c = leaf == null ? java.util.Collections.emptyIterator() : leaf.keys(); c.hasNext(); ) {
                    String third = c.next();
                    JSONObject media = leaf.optJSONObject(third);
                    if (media == null) continue;
                    Object mark = media.opt("uhd");
                    boolean uhd = Boolean.TRUE.equals(mark) || mark instanceof Number n && n.doubleValue() != 0
                        || mark instanceof String t && !t.isEmpty() && !t.equals("0") && !t.equals("false");
                    String key = AllohaSign.episodeKey(base + "&translation=" + media.optString("id_translation")
                        + (serial ? "&season=" + top + "&episode=" + second : ""));
                    UHD.merge(key, uhd, Boolean::logicalOr);
                }
            }
        }
    }

    // The plugin's gate (getStream, allohaBest): 1440 and 2160 only where Alloha marks the voice or episode uhd.
    private static boolean uhd(String src) {
        return Boolean.TRUE.equals(UHD.get(AllohaSign.episodeKey(src)));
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
                report(s, webSocket, "playback_start", s.place.at); // a lost report is no loss: the socket still carries the edge hash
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
                        if (first && !s.paused) report(s, webSocket, "resumed", s.place.at);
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
            boolean sent = ws.send(AllohaSign.report(type, pos, s.q, s.track, System.currentTimeMillis()));
            if (sent) Log.i(Main.TAG, "alloha: ws> " + type + " " + (Double.isNaN(pos) ? 0 : (long) pos) + " " + s.q);
            return sent;
        } catch (Exception e) {
            return false;
        }
    }

    // What PlayProxy saw of a segment the CDN served (the /s handler of alloha.mjs): the second it starts at, and the
    // bytes it brings. Only an episode whose socket is open has a session to report.
    static void seen(String key, String n, String t, String length) {
        Info live = key == null ? null : INFOS.get(key);
        if (live == null || live.ws == null || live.edge == null) return;
        if (t == null || n == null) return; // an init map or a key
        try {
            if (!live.place.served(Integer.parseInt(n), Double.parseDouble(t))) return; // not the viewer's: neither his place nor his bytes
        } catch (NumberFormatException e) {
            return;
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
        AllohaSign.cap(AUDIO, KEPT);
        for (Map<String, String> m : List.of(ORIGINS, MOVES)) {
            m.keySet().removeIf(k -> !INFOS.containsKey(k) && !PENDING.containsKey(k) && !RECOVERIES.containsKey(k)
                && !REFRESHES.containsKey(k));
        }
    }

    // Like the player: playing only while the position moves, one paused when it stops, and resumed before the next
    // playing. The decision is AllohaSign.tick; this carries it out.
    private static void playback(Info s) {
        double pos = s.place.at;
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
                s.place.at, played, bytes, bytes - s.bytesReported, s.playerInitAt, s.lastFlush, s.clientSessionId,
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

    // The quality to play: getDefaultQuality's walk from Settings → Player → Default video quality (Alloha unset: 2160, 720
    // on Android 6 to 8); the best listed when no label is on its ladder; null when none is listed.
    private static String chosen(Map<String, String> qualities) {
        String q = OnlineList.defaultQuality(qualities.keySet(), wanted.get(), OnlineList.unset("Alloha", Build.VERSION.SDK_INT));
        return q != null ? q : quality(qualities);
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
        return fetch(url, "GET", headers, null, TIMEOUT);
    }

    private static Answer post(String url, Map<String, String> headers, byte[] body) throws IOException {
        return fetch(url, "POST", headers, body, TIMEOUT);
    }

    private static final int TIMEOUT = 20000;

    private static Answer fetch(String url, String method, Map<String, String> headers, byte[] body, int timeout) throws IOException {
        try (Upstream u = ChromeNet.open(method, url, headers, body, timeout)) {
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
