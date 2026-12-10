package local.lampanative;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * CDNVideoHub, the plugin's balancer on the public player API (no key): a playlist by the title's Kinopoisk id names
 * the voices (and a series' episodes), a video by its id gives VK's mp4 links. A row is a voice; link() asks the video.
 */
final class CdnVideoHub implements Online.Provider {
    private static volatile String problem;
    // Each asked video's qualities (by the row's video id), for the player's menu.
    private static final Map<String, List<Online.Track>> KEPT = new ConcurrentHashMap<>();
    // The plugin asks the playlist once and filters it per season, voice and episode: here 4 titles for 10 minutes (a
    // picker session over a long series), a failure or an empty answer for 5 seconds. A video's links are never kept.
    private record Title(JSONObject playlist, String problem) {}
    private static final TitleKeep<Title> TITLES = new TitleKeep<>();

    private static String key(Home.Card card) {
        return card.type() + "_" + card.id();
    }

    @Override
    public void forget(Home.Card card) {
        TITLES.drop(key(card));
        KpId.forget(card.type(), card.id());
    }

    @Override
    public String name() {
        return CdnVideoHubRows.NAME;
    }

    // The plugin searches by the card's Kinopoisk id, not by a name.
    @Override
    public List<Online.Row> find(String title, int season, int episode) {
        return List.of();
    }

    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        Title t = TITLES.get(key(card));
        if (t == null) {
            t = load(film, card);
            TITLES.put(key(card), t, t.problem() == null && t.playlist() != null && t.playlist().optJSONArray("items") != null
                && t.playlist().optJSONArray("items").length() > 0 ? TitleKeep.LIFE : TitleKeep.SHORT);
        }
        problem = t.problem();
        return t.playlist() == null ? new ArrayList<>() : CdnVideoHubRows.rows(t.playlist(), season, episode, film.name());
    }

    private static Title load(Film film, Home.Card card) {
        int kp = KpId.resolve(card.type(), card.id(), film.name(), film.original(), CdnVideoHubRows.year(card.year()), film.imdb());
        if (kp <= 0) return new Title(null, null); // no sure Kinopoisk id: the balancer is asked by nothing else
        try {
            Net.Answer a = get(CdnVideoHubRows.playlistUrl("" + kp));
            return new Title(CdnVideoHubRows.playlist(a.code(), a.body()), null);
        } catch (IOException | JSONException e) {
            return new Title(null, CdnVideoHubRows.DOWN);
        }
    }

    private static Net.Answer get(String url) throws IOException {
        HttpURLConnection c = Net.open(url, 10000);
        c.setRequestProperty("User-Agent", CdnVideoHubRows.UA);
        // nb557 online_mod.js cdnvideohub(): both requests carry the player's site, see ORIGIN
        c.setRequestProperty("Origin", CdnVideoHubRows.ORIGIN);
        c.setRequestProperty("Referer", CdnVideoHubRows.ORIGIN + "/");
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

    // The CDN signs each link for the user agent that asked (srcAg=CHROME) and answers 400 to another, so the player sends ours.
    @Override
    public Map<String, String> headers(Online.Row row) {
        return Map.of("User-Agent", CdnVideoHubRows.UA);
    }

    // The voice's best height for "Where to watch" (CdnVideoHubRows.best); the links are asked again on OK (they're signed).
    @Override
    public int best(Online.Row row) {
        try {
            Net.Answer a = get(CdnVideoHubRows.videoUrl(row.url(), row.page()));
            if (a.code() >= 400) throw new IOException("HTTP " + a.code());
            int best = CdnVideoHubRows.best(new JSONObject(a.body()));
            SearchTitles.log("cdnvideohub: " + row.voice() + " up to " + best + "p");
            return best;
        } catch (IOException | JSONException e) {
            SearchTitles.log("cdnvideohub: qualities " + e.getMessage());
            return 0;
        }
    }

    // getStream(): the video's links, the best first; the VK CDN asks for nothing else.
    @Override
    public String link(Online.Row row) {
        problem = null;
        try {
            Net.Answer a = get(CdnVideoHubRows.videoUrl(row.url(), row.page()));
            if (a.code() >= 400) throw new IOException("HTTP " + a.code());
            List<Online.Track> q = CdnVideoHubRows.qualities(new JSONObject(a.body()));
            if (q.isEmpty()) {
                problem = CdnVideoHubRows.NO_LINK;
                return null;
            }
            KEPT.put(row.url(), q);
            return q.get(0).url();
        } catch (IOException | JSONException e) {
            problem = CdnVideoHubRows.DOWN;
            return null;
        }
    }
}
