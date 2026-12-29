package local.lampanative;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the app itself asks of Alloha's API and of kinobox: the Kinopoisk id of a title for the ratings and for every source that
 * searches by it (named, with the user's token), kinobox's players list that Turbo shares (players), and the two for Lampa in
 * LampaX Mobile (route). The source itself, with its search, its pages, the signing and the stream, is the app's plugin
 * "alloha" (lampax-plugins), repaired by an update of its own; it gets kinobox's list through Plugin.players, the token through
 * its options (PluginStore) and the Chromium network stack through Plugin.ask (PluginHost).
 */
final class Alloha {
    // Settings → Alloha token: the user's own, for Alloha's API ("": none)
    static final String TOKEN_KEY = "alloha_token";
    private static final String TURBO_DOMAIN = "own_domain", TURBO_ID = "own_id"; // Settings → Turbo (the turbo plugin's options)
    private static volatile SharedPreferences settings, turbo;
    private static final String LANG = "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7";

    private Alloha() {}

    static void install(Context c) {
        settings = c.getSharedPreferences("settings", Context.MODE_PRIVATE);
        turbo = c.getSharedPreferences("turbo", Context.MODE_PRIVATE);
    }

    // A request's answer: its status and its body.
    private record Answer(int code, String body) {}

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
        Map<String, String> h = browser();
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
        return fetch(AllohaApi.searchUrl(Hosts.ALLOHA_MIRROR.url(), token, query), "GET", h, null, timeout);
    }

    // kinobox's players list for a query ("" when it fails or refuses): Alloha's and Turbo's plugins (Plugin.players) ask it.
    // One at a time, so Turbo, asking right after Alloha, reads the kept answer instead of asking again.
    private static final Object PLAYERS_LOCK = new Object();

    static String players(String query) {
        synchronized (PLAYERS_LOCK) {
            return askPlayers(query);
        }
    }

    // kinobox's answer to what it takes for a bot (4 MB of zeros: Body's "body too large") or a refusal: not asked again for
    // this long, kept across starts, so the app doesn't keep an address banned by asking on every film
    static final long QUIET_MS = 6 * 3_600_000L;
    static final String QUIET_KEY = "kinobox_quiet_until", QUIET_HOST = "kinobox_quiet_host"; // a new address (Hosts) is asked at once

    private static String askPlayers(String query) {
        SharedPreferences sp = settings;
        if (sp != null && System.currentTimeMillis() < sp.getLong(QUIET_KEY, 0) && Hosts.KINOBOX.url().equals(sp.getString(QUIET_HOST, Hosts.KINOBOX.url()))) return "";
        return AllohaApi.players(query, AllohaApi.KEPT, url -> {
            try {
                Map<String, String> h = browser();
                h.put("Accept", "*/*");
                h.put("Origin", Hosts.ALLOHA_PARENT.url()); // kinobox's page on kinohub sends these two, the site its Alloha links are issued to
                h.put("Referer", Hosts.ALLOHA_PARENT.url() + "/");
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
        if (sp != null) sp.edit().putLong(QUIET_KEY, System.currentTimeMillis() + QUIET_MS).putString(QUIET_HOST, Hosts.KINOBOX.url()).apply();
        Log.w(Main.TAG, "players: kinobox takes this app for a bot, not asked for " + QUIET_MS / 3_600_000L + " h");
    }

    // ---- what the plugin's own-server routes ask (route() below, for Lampa in LampaX Mobile) -----------------------------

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

    private static final String JSON = "application/json; charset=utf-8";

    // /search and /kp of the Node helper (alloha.mjs, kp.mjs), the two of its routes the app itself answers for Lampa in LampaX
    // Mobile: they ask by the user's keys and kinobox, which stay in the app. The episode's own routes (/play.m3u8, /seg,
    // /voiceovers, /sub.vtt, /skips, /page, /tracks, /qualities, /audios, /subs) are the plugin's (PlayProxy, PluginSource.route).
    static boolean route(HelperHttp.Req req, HelperHttp.Reply w) throws Exception {
        if ("/search".equals(req.path())) { // alloha.mjs /search; its ALLOHA_TOKEN is the token kinobox's answers carried
            setToken(req.get("token")); // the plugin's own field (online_mod_alloha_token), next to its server address
            turboSetKeys(req.get("domain"), req.get("id")); // the plugin's Turbo fields, as its Settings → Turbo does
            String query = AllohaApi.searchQuery(req.get("kinopoisk"), req.get("imdb"));
            if (query.isEmpty()) {
                w.text(400, "bad query");
                return true;
            }
            // The plugin comes here when kinobox refused its page or named no player. The app asks kinobox as Chrome on
            // kinohub does (players); what that lacks comes from the user's own keys, as the app's own search takes
            // them: Alloha's API by the token, Turbo's own obrut link first (the turbo plugin's search).
            String kp = query.startsWith("kp=") ? query.substring(3) : "";
            String imdb = query.startsWith("imdb=") ? query.substring(5) : "";
            // As the app's own search: with the keys kinobox is not asked (it bans what asks too often); without them it is
            // asked once, and the keys its answer carries are kept (setToken, turboSetKeys)
            String body = ownSearch(query); // null: no Alloha token
            String alloha = body == null ? "" : AllohaApi.player(AllohaApi.searchAnswer(body), "Alloha");
            String turboUrl = turboOwnEmbed(kp.length() > 0 && kp.length() < 10 ? Integer.parseInt(kp) : 0, imdb);
            String players = body == null || turboUrl.isEmpty() ? players(kp.isEmpty() ? query : "kinopoisk=" + kp) : "";
            if (body == null) {
                alloha = AllohaApi.player(players, "Alloha");
                setToken(AllohaApi.token(players));
            }
            if (turboUrl.isEmpty()) {
                turboUrl = AllohaApi.player(players, "Turbo");
                String[] own = turboOwnParts(turboUrl);
                if (own != null) turboSetKeys(own[0], own[1]);
            }
            if (alloha.isEmpty() && turboUrl.isEmpty()) w.text(503, "no ALLOHA_TOKEN");
            else w.send(200, JSON, AllohaApi.playersAnswer(alloha, turboUrl));
            return true;
        }
        if ("/kp".equals(req.path())) { // server/kp.mjs: LampaX Mobile's plugin asks what our table of Kinopoisk ids lacks
            setToken(req.get("token"));
            String type = "tv".equals(req.get("type")) ? "tv" : "movie";
            String imdb = AllohaApi.matched(req.get("imdb"), "tt\\d{1,10}");
            String tmdb = AllohaApi.matched(req.get("tmdb"), "\\d{1,9}");
            String year = AllohaApi.matched(req.get("year"), "\\d{4}");
            String name = req.get("name") == null ? "" : req.get("name").trim();
            Named n = named(name, imdb, tmdb.isEmpty() ? 0 : Integer.parseInt(tmdb), year.isEmpty() ? 0 : Integer.parseInt(year), type);
            if (n.at() == 0) {
                w.text(503, "no answer"); // not «none»: the plugin asks again
                return true;
            }
            int kp = n.id() > 0 || year.isEmpty() ? n.id()
                : KpRatings.decide(n.titles(), imdb, List.of(), name, Integer.parseInt(year), type).id();
            w.send(200, JSON, "{\"kp\":" + kp + "}");
            return true;
        }
        return false;
    }

    // The Turbo plugin's options (own_domain, own_id) in the "turbo" preferences it reads: the Turbo part of /search for Lampa in
    // LampaX Mobile, which asks kinobox and fills them when they are empty.
    private static void turboSetKeys(String domain, String id) {
        SharedPreferences p = turbo;
        if (p == null) return;
        String d = domain == null ? "" : domain.trim(), i = id == null ? "" : id.trim();
        if (!d.isEmpty()) p.edit().putString(TURBO_DOMAIN, d).apply();
        if (!i.isEmpty()) p.edit().putString(TURBO_ID, i).apply();
    }

    private static String turboOwnEmbed(int kp, String imdb) {
        SharedPreferences p = turbo;
        if (p == null) return "";
        String d = p.getString(TURBO_DOMAIN, "").trim().replaceFirst("^https?://", "").replaceAll("/.*", "");
        String id = p.getString(TURBO_ID, "").trim();
        String tt = imdb == null ? "" : imdb.trim();
        if (d.isEmpty() || id.isEmpty()) return "";
        if (!d.contains(".")) d += ".obrut.show";
        if (!d.matches("(?i)([a-z0-9-]+\\.)*obrut\\.show")) return ""; // the page gets a link to obrut's own hosts only
        if (kp > 0) return "https://" + d + "/embed/" + id + "/kinopoisk/" + kp;
        return tt.matches("tt\\d+") ? "https://" + d + "/embed/" + id + "/imdb/" + tt : "";
    }

    private static String[] turboOwnParts(String embed) {
        if (embed == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^https://([^/]+\\.obrut\\.show)/embed/([^/]+)/").matcher(embed);
        return m.find() ? new String[] {m.group(1), m.group(2)} : null;
    }

    // What Chrome sends from a page to another site's API; ChromeNet adds the user agent and puts the lot in Chrome's order.
    private static Map<String, String> browser() {
        Map<String, String> h = ChromeNet.hints();
        h.put("Accept-Language", LANG);
        h.put("Sec-Fetch-Site", "cross-site");
        h.put("Sec-Fetch-Mode", "cors");
        h.put("Sec-Fetch-Dest", "empty");
        h.put("Priority", "u=1, i");
        return h;
    }

    private static Answer get(String url, Map<String, String> headers) throws IOException {
        return fetch(url, "GET", headers, null, TIMEOUT);
    }

    private static final int TIMEOUT = 20000;

    private static Answer fetch(String url, String method, Map<String, String> headers, byte[] body, int timeout) throws IOException {
        try (Upstream u = ChromeNet.open(method, url, headers, body, timeout)) {
            int code = u.code();
            try (InputStream in = u.body()) {
                return new Answer(code, text(in));
            }
        }
    }

    private static String text(InputStream in) throws IOException {
        return in == null ? "" : new String(Body.read(in, -1), StandardCharsets.UTF_8);
    }
}
