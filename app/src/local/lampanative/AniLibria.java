package local.lampanative;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * AniLibria.top, the plugin's active AniLibria balancer: its public API names the release and its episodes with HLS
 * links, no key, no sign-in. A row is an episode's quality; link() is the row's own url.
 */
final class AniLibria implements Online.Provider {
    private static final String UA = "Mozilla/5.0";
    private static volatile String problem;
    // Each row's episode qualities (by the row's url), for the player's menu; one film's rows replace the last.
    private static final Map<String, List<Online.Track>> KEPT = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return AniLibriaRows.NAME;
    }

    // The plugin searches by the card's titles and year, not by a name alone.
    @Override
    public List<Online.Row> find(String title, int season, int episode) {
        return List.of();
    }

    // What the plugin keeps after its search: the release with all its episodes (getRelease), or the candidates left; a find
    // for another episode only picks the episode from it and asks nothing.
    private static final TitleKept<JSONObject> HELD = new TitleKept<>();
    private static final ThreadLocal<JSONObject> LAST = new ThreadLocal<>(); // the release the last 5-argument find on this thread ended with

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
            return h.data() == null ? new ArrayList<>() : episodeRows(h.data(), season, episode, film.name());
        }
        LAST.remove();
        List<Online.Row> rows = Online.replay(this, film, card, season, episode);
        HELD.keep(key, this, LAST.get(), problem);
        return rows;
    }

    private static List<Online.Row> episodeRows(JSONObject release, int season, int episode, String film) {
        JSONObject ep = AniLibriaRows.episode(release, season, episode);
        if (ep == null) return new ArrayList<>();
        List<Online.Row> rows = AniLibriaRows.rows(ep, film);
        KEPT.clear();
        for (Online.Row r : rows) KEPT.put(r.url(), AniLibriaRows.qualities(ep));
        return rows;
    }

    // pick: a title chosen from the list the search left (getRelease of the chosen); null: search for it.
    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode, Online.Candidate pick) {
        problem = null;
        Online.leave(name(), null);
        LAST.remove();
        List<Online.Row> rows = new ArrayList<>();
        try {
            int id;
            if (pick != null) {
                id = (Integer) pick.data();
            } else {
                int year = 0;
                try {
                    year = Integer.parseInt(card.year().trim());
                } catch (RuntimeException e) {
                    // no year
                }
                // The plugin searches by the Russian title (select_title) and matches orig_titles: all alternative titles + originals.
                SearchTitles.Titles t = SearchTitles.of(card.type(), card.id(), film.name(), film.original());
                List<String> originals = t.originals();
                Found f = release(t.shown(), originals, t.shown(), year);
                // Only when no Russian title was obtained (TMDB unreachable: shown is the English name) and the search found
                // nothing, the original title is asked once more.
                if (f.found().length() == 0 && t.shown().equals(film.name()) && !originals.isEmpty() && !originals.get(0).equals(film.name())) {
                    f = release(originals.get(0), originals, film.name(), year);
                }
                if (f.hit() == null) {
                    // display(): the whole answer is the list to choose from (component.similars)
                    if (f.found().length() > 0) Online.leave(name(), new Online.Similars(AniLibriaRows.candidates(f.found()), null));
                    return rows; // problem says why when the site was the cause
                }
                id = f.hit().optInt("id");
            }
            JSONObject release = get(AniLibriaRows.releaseUrl(id));
            problem = AniLibriaRows.blocked(release); // getRelease(): the notice shows even when the release has no episodes
            LAST.set(release);
            rows = episodeRows(release, season, episode, film.name());
        } catch (IOException | JSONException e) {
            problem = AniLibriaRows.DOWN; // the page says so, no log here: this class has no android import
            rows.clear();
        }
        if (pick != null) HELD.keepPicked(TitleKept.key(card), LAST.get(), problem);
        return rows;
    }

    private record Found(JSONObject hit, JSONArray found) {}

    private static Found release(String query, List<String> originals, String title, int year) throws IOException, JSONException {
        Net.Answer a = ask(AniLibriaRows.searchUrl(query));
        if (a.code() >= 400) throw new IOException("HTTP " + a.code());
        JSONArray found = new JSONArray(a.body());
        JSONObject hit = AniLibriaRows.pick(found, originals, title, year);
        JSONObject n = hit == null ? null : hit.optJSONObject("name");
        SearchTitles.log("anilibria: searched \"" + query + "\", " + (hit == null ? "none: " + found.length() + " candidates"
            : "picked \"" + (n == null ? "" : n.optString("main")) + "\" " + hit.optInt("year") + " id " + hit.optInt("id")));
        return new Found(hit, found);
    }

    private static JSONObject get(String url) throws IOException, JSONException {
        Net.Answer a = ask(url);
        if (a.code() >= 400) throw new IOException("HTTP " + a.code());
        return new JSONObject(a.body());
    }

    private static Net.Answer ask(String url) throws IOException {
        HttpURLConnection c = Net.open(url, 15000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", "application/json");
        return Net.send(c, null, null);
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

    // The HLS link itself: the CDN asks for nothing else.
    @Override
    public String link(Online.Row row) {
        return row.url().startsWith("https://") ? row.url() : null;
    }
}
