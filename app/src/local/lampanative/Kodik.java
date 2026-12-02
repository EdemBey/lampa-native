package local.lampanative;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Kodik, the plugin's balancer on kodik-api.com: the search names the title and its voices (the token comes from the
 * owner's published plugin at run time, KpKeyLoader: never stored in the source), each voice's row is a player page,
 * and link() walks that page down to the HLS links, which are short-lived and so asked only when OK is pressed.
 */
final class Kodik implements Online.Provider {
    private static final String UA = "Mozilla/5.0";
    private static volatile String problem;
    private static volatile Keys keys;
    // The player script and the links path last seen (the plugin's last_player/last_info).
    private static volatile String lastPlayer = "", lastInfo = "";
    // Each row's qualities (by the row's url), for the player's menu; one search's rows replace the last.
    private static final Map<String, List<Online.Track>> KEPT = new ConcurrentHashMap<>();

    // The token's source (KpKeyLoader): this class stays free of android.* for the host tests.
    interface Keys {
        String await(); // the token, off the UI thread; null: none

        void invalidate(); // the service refused it
    }

    // Once at start (KpKeyLoader): without it the balancer says its token is missing.
    static void install(Keys loader) {
        keys = loader;
    }

    @Override
    public String name() {
        return KodikRows.NAME;
    }

    // The plugin searches by the card's ids and titles, not by a name alone.
    @Override
    public List<Online.Row> find(String title, int season, int episode) {
        return List.of();
    }

    // What the plugin keeps after its search: the picked title's whole answer (every season, episode and voice) or the
    // candidates left; a find for another episode or season only filters it (filtred) and asks nothing.
    private static final TitleKept<List<JSONObject>> HELD = new TitleKept<>();
    private static final ThreadLocal<List<JSONObject>> LAST = new ThreadLocal<>(); // the title the last 5-argument find on this thread ended with
    // The skip marks' anime ids of the rows made lately (by the row's link), for OnlineSkips.ids; bounded.
    private static final Map<String, OnlineSkips.Ids> IDS = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, OnlineSkips.Ids> e) {
            return size() > 600;
        }
    });

    static {
        // animeSkip.prepare / skipOf: {shikimori: el.shikimori, mal: el.malId, voice: el.kodik_voice} of the Kodik element
        OnlineSkips.ids = row -> KodikRows.NAME.equals(row.provider()) ? IDS.get(row.url()) : null;
    }

    @Override
    public void forget(Home.Card card) {
        HELD.forget(TitleKept.key(card));
    }

    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        String key = TitleKept.key(card);
        TitleKept.Held<List<JSONObject>> h = HELD.take(key, this);
        if (h != null) {
            problem = h.problem();
            return h.data() == null ? new ArrayList<>() : rowsOf(h.data(), season, episode, film.name());
        }
        LAST.remove();
        List<Online.Row> rows = Online.replay(this, film, card, season, episode);
        HELD.keep(key, this, LAST.get(), problem);
        return rows;
    }

    private static List<Online.Row> rowsOf(List<JSONObject> items, int season, int episode, String film) {
        List<Online.Row> rows = KodikRows.rows(items, season, episode, film);
        IDS.putAll(KodikRows.idsOf(items, rows));
        return rows;
    }

    // pick: a title chosen from the list the search left (success(data[0])); null: search for it.
    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode, Online.Candidate pick) {
        problem = null;
        Online.leave(name(), null);
        LAST.remove();
        List<Online.Row> rows = new ArrayList<>();
        try {
            String token = token();
            if (token == null) {
                problem = KodikRows.NO_KEY;
                return rows;
            }
            JSONObject media;
            if (pick != null) {
                media = (JSONObject) pick.data();
            } else {
                int year = 0;
                try {
                    year = Integer.parseInt(card.year().trim());
                } catch (RuntimeException e) {
                    // no year
                }
                // online_mod.js kodik: select_title is the Russian title, orig_titles every alternative title + the originals
                SearchTitles.Titles t = SearchTitles.of(card.type(), card.id(), film.name(), film.original());
                List<String> originals = t.originals();
                String imdb = film.imdb();
                // The Kinopoisk id first, as the plugin asks; the IMDb id when it names nothing (or no id was found).
                int kp = KpId.resolve(card.type(), card.id(), film.name(), film.original(), year, imdb);
                String byId = KodikRows.byIdUrl(token, kp, imdb);
                JSONArray found = byId.isEmpty() ? new JSONArray() : results(byId);
                if (found.length() == 0 && kp > 0 && !imdb.isEmpty()) found = results(KodikRows.byImdbUrl(token, imdb));
                KodikRows.Pick got = KodikRows.pick(found, imdb, kp, originals, t.shown(), year);
                if (got.media() == null && !got.similars()) {
                    String word = KodikRows.longestWord(t.shown());
                    if (!word.isEmpty()) got = search(token, KodikRows.byTitlePartUrl(token, word), kp, imdb, originals, t.shown(), year);
                }
                if (got.media() == null && !got.similars()) {
                    got = search(token, KodikRows.byTitleUrl(token, t.shown()), kp, imdb, originals, t.shown(), year);
                }
                SearchTitles.log("kodik: searched \"" + t.shown() + "\" (kp " + kp + ", imdb " + imdb + "), " + (got.media() == null ? "none: " + (got.similars() ? "several candidates" : "no candidates")
                    : "picked \"" + got.media().optString("title") + "\" " + got.media().optInt("year") + " id " + got.media().optString("id")));
                if (got.media() == null) {
                    if (got.similars()) {
                        problem = KodikRows.NO_MATCH;
                        Online.leave(name(), new Online.Similars(KodikRows.candidates(got.left()), null));
                    }
                    return rows;
                }
                media = got.media();
            }
            String url = KodikRows.detailUrl(token, media);
            if (url.isEmpty()) return rows;
            List<JSONObject> its = KodikRows.ofTitle(results(url), media);
            LAST.set(its);
            rows = rowsOf(its, season, episode, film.name());
        } catch (IOException | JSONException e) {
            problem = problem != null ? problem : KodikRows.DOWN; // no log here: the url holds the token
            rows.clear();
        }
        if (pick != null) HELD.keepPicked(TitleKept.key(card), LAST.get(), problem);
        return rows;
    }

    private static String token() {
        Keys k = keys;
        return k == null ? null : k.await();
    }

    private static KodikRows.Pick search(String token, String url, int kp, String imdb, List<String> originals, String title, int year)
        throws IOException, JSONException {
        if (url.isEmpty()) return new KodikRows.Pick(null, List.of());
        return KodikRows.pick(results(url), imdb, kp, originals, title, year);
    }

    // A search's "results"; 401/403 drops the cached token (once per run) and says so.
    private static JSONArray results(String url) throws IOException, JSONException {
        Net.Answer a = ask(url, null, null, null);
        if (a.code() == 401 || a.code() == 403) {
            if (keys != null) keys.invalidate();
            problem = "Kodik refused its token (HTTP " + a.code() + ")";
            throw new IOException("HTTP " + a.code());
        }
        if (a.code() >= 400) throw new IOException("HTTP " + a.code());
        JSONArray r = new JSONObject(a.body()).optJSONArray("results");
        return r == null ? new JSONArray() : r;
    }

    private static Net.Answer ask(String url, String origin, String referer, String post) throws IOException {
        HttpURLConnection c = Net.open(url, 15000);
        c.setRequestProperty("User-Agent", UA);
        if (origin != null) { // what the plugin's requests to the player carry
            c.setRequestProperty("Origin", origin);
            c.setRequestProperty("Referer", referer);
        }
        return Net.send(c, post == null ? null : post.getBytes(StandardCharsets.UTF_8), "application/x-www-form-urlencoded; charset=UTF-8");
    }

    @Override
    public String problem() {
        return problem;
    }

    @Override
    public List<Online.Track> qualities(Online.Row row) {
        List<Online.Track> k = KEPT.get(row.url());
        return k == null ? List.of() : k;
    }

    // getStream(): the player page, its script's links path, then the links; the best one.
    @Override
    public String link(Online.Row row) {
        problem = null;
        try {
            String url = KodikRows.https(row.url()), origin = KodikRows.origin(row.url());
            if (!KodikRows.trusted(url)) return fail();
            String html = ask(url, null, null, null).body();
            KodikRows.Page page = KodikRows.page(html);
            if (page == null) return fail();
            String player = origin + page.playerPath();
            if (!KodikRows.trusted(player)) return fail();
            if (!player.equals(lastPlayer)) {
                String path = KodikRows.linksPath(ask(player, null, null, null).body());
                if (path == null) return fail();
                if (!KodikRows.trusted(origin + path)) return fail();
                lastInfo = origin + path;
                lastPlayer = player;
            }
            Net.Answer a = ask(lastInfo, origin, url, page.post());
            if (a.code() >= 400) return fail();
            List<Online.Track> qs = new ArrayList<>();
            for (Online.Track t : KodikRows.qualities(new JSONObject(a.body()).optJSONObject("links"))) {
                qs.add(new Online.Track(t.label(), KodikRows.hls(t.url())));
            }
            if (qs.isEmpty()) return fail();
            KEPT.clear();
            KEPT.put(row.url(), qs);
            return qs.get(0).url();
        } catch (IOException | JSONException e) {
            return fail();
        }
    }

    private static String fail() {
        problem = KodikRows.NO_LINK;
        return null;
    }
}
