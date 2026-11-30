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

    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        problem = null;
        List<Online.Row> rows = new ArrayList<>();
        try {
            int year = 0;
            try {
                year = Integer.parseInt(card.year().trim());
            } catch (RuntimeException e) {
                // no year
            }
            List<String> originals = film.original() == null || film.original().isEmpty() ? List.of() : List.of(film.original());
            JSONObject hit = release(film.name(), originals, film.name(), year);
            // The app's title is TMDB's English one (Workerless.LANG), the plugin searches by the Russian title: when the
            // shown title finds nothing, the original title is asked once more (same pick: exactly one card).
            if (hit == null && !originals.isEmpty() && !originals.get(0).equals(film.name())) {
                hit = release(originals.get(0), originals, film.name(), year);
            }
            if (hit == null) return rows; // problem says why when the site was the cause
            JSONObject release = get(AniLibriaRows.releaseUrl(hit.optInt("id")));
            problem = AniLibriaRows.blocked(release); // getRelease(): the notice shows even when the release has no episodes
            JSONObject ep = AniLibriaRows.episode(release, season, episode);
            if (ep == null) return rows;
            rows = AniLibriaRows.rows(ep, film.name());
            KEPT.clear();
            for (Online.Row r : rows) KEPT.put(r.url(), AniLibriaRows.qualities(ep));
        } catch (IOException | JSONException e) {
            problem = AniLibriaRows.DOWN; // the page says so, no log here: this class has no android import
            rows.clear();
        }
        return rows;
    }

    private static JSONObject release(String query, List<String> originals, String title, int year) throws IOException, JSONException {
        Net.Answer a = ask(AniLibriaRows.searchUrl(query));
        if (a.code() >= 400) throw new IOException("HTTP " + a.code());
        return AniLibriaRows.pick(new JSONArray(a.body()), originals, title, year);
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
        return problem;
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
