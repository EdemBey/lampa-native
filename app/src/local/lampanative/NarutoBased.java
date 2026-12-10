package local.lampanative;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Naruto Based, the plugin's balancer on the anime.home.kopenkin.tech site's "Lampa-friendly" API: a catalog search
 * names the series (or single episodes), a series lists its seasons and episodes with mirror tokens, the site's play
 * route answers with a redirect to the mp4, and its player route lists the qualities per provider. A row is a language
 * of an episode; link() asks the player route (through r.jina.ai when the site itself does not answer) for the best quality.
 */
final class NarutoBased implements Online.Provider {
    private static volatile String problem;
    // qualityCache (5 minutes, by slug and language): the quality map and the external player's options.
    private record Cached(long time, Map<String, String> map, List<Online.Track> options) {}
    private static final Map<String, Cached> CACHE = new ConcurrentHashMap<>();
    private static final long CACHE_MS = 5 * 60 * 1000;
    // Each asked row's qualities (by the row's play url), for the player's menu.
    private static final Map<String, List<Online.Track>> KEPT = new ConcurrentHashMap<>();
    // What the plugin keeps after its search: the series' payload (or {"direct": episode}), or the candidates left.
    private static final TitleKept<JSONObject> HELD = new TitleKept<>();
    private static final ThreadLocal<JSONObject> LAST = new ThreadLocal<>(); // the payload the last 5-argument find on this thread ended with

    static {
        // skipOf(): the episode's MAL id; chained after the one Kodik installs (the class loads before this one, see Online)
        Function<Online.Row, OnlineSkips.Ids> before = OnlineSkips.ids;
        OnlineSkips.ids = row -> NarutoBasedRows.NAME.equals(row.provider()) ? new OnlineSkips.Ids("", NarutoBasedRows.malId(row.page()), "")
            : before == null ? null : before.apply(row);
    }

    @Override
    public String name() {
        return NarutoBasedRows.NAME;
    }

    // The plugin searches by the card's titles, not by a name alone.
    @Override
    public List<Online.Row> find(String title, int season, int episode) {
        return List.of();
    }

    @Override
    public void forget(Home.Card card) {
        HELD.forget(TitleKept.key(card));
    }

    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        String key = TitleKept.key(card);
        TitleKept.Held<JSONObject> h = HELD.take(key, this);
        if (h != null) {
            problem = h.problem();
            return h.data() == null ? new ArrayList<>() : rows(h.data(), season, episode, film.name());
        }
        LAST.remove();
        List<Online.Row> rows = Online.replay(this, film, card, season, episode);
        HELD.keep(key, this, LAST.get(), problem);
        return rows;
    }

    private static List<Online.Row> rows(JSONObject kept, int season, int episode, String film) {
        JSONObject direct = kept.optJSONObject("direct");
        return direct != null ? NarutoBasedRows.episodeRows(direct, film) : NarutoBasedRows.rows(kept, season, episode, film);
    }

    // pick: a series (its slug) or an episode chosen from the list the search left; null: search for it.
    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode, Online.Candidate pick) {
        problem = null;
        Online.leave(name(), null);
        LAST.remove();
        List<Online.Row> rows = new ArrayList<>();
        try {
            if (pick != null) {
                rows = open(pick.data(), film, season, episode);
            } else {
                SearchTitles.Titles t = SearchTitles.of(card.type(), card.id(), film.name(), film.original());
                // search(): the shown title, the card's own names, then the alternative titles; each once (normalized)
                List<String> queries = new ArrayList<>();
                List<String> all = new ArrayList<>(List.of(t.shown(), film.name(), film.original() == null ? "" : film.original()));
                all.addAll(t.originals());
                for (String q : all) {
                    String n = AniLibriaRows.norm(q == null ? "" : q);
                    if (!n.isEmpty() && queries.stream().noneMatch(x -> AniLibriaRows.norm(x).equals(n))) queries.add(q);
                }
                for (String q : queries) {
                    JSONObject p = NarutoBasedRows.payload(json(NarutoBasedRows.catalogUrl(q), 15000));
                    JSONArray series = NarutoBasedRows.named(p == null ? null : p.optJSONArray("series"), all);
                    JSONArray episodes = NarutoBasedRows.named(p == null ? null : p.optJSONArray("episodes"), all);
                    if (series != null && series.length() > 0) {
                        List<Online.Candidate> cards = NarutoBasedRows.seriesCandidates(series, t.shown());
                        if (cards.size() == 1) rows = open(cards.get(0).data(), film, season, episode);
                        else if (!cards.isEmpty()) Online.leave(name(), new Online.Similars(cards, null));
                        break;
                    }
                    if (episodes != null && episodes.length() > 0) {
                        List<Online.Candidate> cards = NarutoBasedRows.episodeCandidates(episodes, t.shown());
                        if (cards.size() == 1) rows = open(cards.get(0).data(), film, season, episode);
                        else if (cards.size() > 1) Online.leave(name(), new Online.Similars(cards, null));
                        break;
                    }
                }
            }
        } catch (IOException e) {
            problem = NarutoBasedRows.DOWN;
            rows.clear();
        }
        if (pick != null) HELD.keepPicked(TitleKept.key(card), LAST.get(), problem);
        return rows;
    }

    // A series' slug: its seasons and episodes (getSeries); an episode: its languages (playEpisodeDirect).
    private static List<Online.Row> open(Object data, Film film, int season, int episode) throws IOException {
        if (data instanceof JSONObject e) {
            if (NarutoBasedRows.languages(e).isEmpty()) {
                problem = NarutoBasedRows.NO_SOURCES;
                return new ArrayList<>();
            }
            LAST.set(new JSONObject(Map.of("direct", e)));
            return NarutoBasedRows.episodeRows(e, film.name());
        }
        JSONObject p = NarutoBasedRows.series(json(NarutoBasedRows.seriesUrl((String) data), 20000));
        LAST.set(p);
        return p == null ? new ArrayList<>() : NarutoBasedRows.rows(p, season, episode, film.name());
    }

    // An answer that is no JSON is no answer of the site's: the plugin finds nothing in it.
    private static JSONObject json(String url, int timeout) throws IOException {
        try {
            return new JSONObject(get(url, timeout));
        } catch (JSONException e) {
            return null;
        }
    }

    private static String get(String url, int timeout) throws IOException {
        HttpURLConnection c = Net.open(url, timeout);
        Net.Answer a = Net.send(c, null, null);
        if (a.code() >= 400) throw new IOException("HTTP " + a.code());
        return a.body();
    }

    @Override
    public String problem() {
        return problem == null ? null : Lang.t(problem); // set in English, shown in the interface language
    }

    @Override
    public List<Online.Track> qualities(Online.Row row) {
        List<Online.Track> k = KEPT.get(row.url());
        return k == null ? List.of() : k;
    }

    // resolveQuality() and startPlayback() for the external player: the best quality the player route lists, else the play
    // route's own address; the list is that address as "Auto" and the route's options.
    @Override
    public String link(Online.Row row) {
        problem = null;
        Cached c = CACHE.get(row.url());
        if (c != null && System.currentTimeMillis() - c.time() >= CACHE_MS) c = null;
        if (c == null) c = resolve(row);
        List<Online.Track> list = new ArrayList<>(List.of(new Online.Track("Auto", row.url())));
        if (c != null) {
            for (Online.Track o : c.options()) if (!o.url().isEmpty() && list.stream().noneMatch(x -> x.url().equals(o.url()))) list.add(o);
        }
        KEPT.put(row.url(), list);
        String best = c == null ? "" : NarutoBasedRows.best(c.map());
        return best.isEmpty() ? row.url() : best;
    }

    // The best height the player route lists for "Where to watch"; the answer is kept for the play (qualityCache).
    @Override
    public int best(Online.Row row) {
        Cached c = CACHE.get(row.url());
        if (c == null || System.currentTimeMillis() - c.time() >= CACHE_MS) c = resolve(row);
        return c == null ? 0 : NarutoBasedRows.height(c.map());
    }

    private static Cached resolve(Online.Row row) {
        String based = row.page();
        if (based.isEmpty()) return null;
        String text;
        try {
            text = get(based, 20000);
        } catch (IOException e) {
            String proxied = NarutoBasedRows.proxied(based);
            if (proxied.isEmpty()) return null;
            try {
                text = get(proxied, 30000);
            } catch (IOException e2) {
                return null;
            }
        }
        try {
            JSONObject payload = NarutoBasedRows.payload(NarutoBasedRows.jsonText(text));
            Map<String, String> map = NarutoBasedRows.qualityMap(payload);
            if (NarutoBasedRows.best(map).isEmpty()) return null; // No playable sources
            Cached c = new Cached(System.currentTimeMillis(), map, NarutoBasedRows.options(payload));
            CACHE.put(row.url(), c);
            return c;
        } catch (JSONException e) {
            return null;
        }
    }
}
