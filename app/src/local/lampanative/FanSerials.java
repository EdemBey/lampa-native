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
 * FanSerials, the plugin's series-only balancer: the embed site's page for a Kinopoisk id carries the seasons,
 * episodes and voices, videos.php gives an episode's coded link and subtitles. The plugin sends the site's Origin,
 * Referer and a Chrome user agent only on Android, which the app counts as.
 */
final class FanSerials implements Online.Provider {
    private static volatile String problem;
    private record Kept(List<Online.Track> qualities, List<Online.Track> subtitles) {}
    // Each asked video's qualities and subtitles (by the row's video id), for the player's menu.
    private static final Map<String, Kept> KEPT = new ConcurrentHashMap<>();
    // The plugin reads the page once and filters its playerData per season, voice and episode: here 4 titles for 10
    // minutes, a failure or an empty answer for 5 seconds. videos.php (the coded link) is asked fresh by every link().
    private record Title(JSONObject data, String notice, String problem) {}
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
        return FanSerialsRows.NAME;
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
            TITLES.put(key(card), t, t.problem() == null && t.data() != null ? TitleKeep.LIFE : TitleKeep.SHORT);
        }
        problem = t.problem();
        List<Online.Row> rows = t.data() == null ? new ArrayList<>() : FanSerialsRows.rows(t.data(), season, episode, film.name());
        if (t.problem() == null && rows.isEmpty()) problem = t.notice();
        return rows;
    }

    private static Title load(Film film, Home.Card card) {
        int kp = KpId.resolve(card.type(), card.id(), film.name(), film.original(), CdnVideoHubRows.year(card.year()), film.imdb());
        if (kp <= 0) return new Title(null, null, null); // no sure Kinopoisk id: the balancer is asked by nothing else
        try {
            Net.Answer a = ask(FanSerialsRows.pageUrl("" + kp), true);
            if (FanSerialsRows.notFound(a.code(), a.body())) return new Title(null, null, null); // the plugin says nothing found
            if (a.code() >= 400) throw new IOException("HTTP " + a.code());
            return new Title(FanSerialsRows.playerData(a.body()), FanSerialsRows.region(a.body()), null);
        } catch (IOException e) {
            return new Title(null, null, FanSerialsRows.DOWN);
        }
    }

    private static Net.Answer ask(String url, boolean site) throws IOException {
        HttpURLConnection c = Net.open(url, 10000);
        if (site) { // lines 10798-10802
            String host = FanSerialsRows.host();
            c.setRequestProperty("Origin", host);
            c.setRequestProperty("Referer", host + "/");
            c.setRequestProperty("User-Agent", FanSerialsRows.UA);
        }
        return Net.send(c, null, null);
    }

    @Override
    public String problem() {
        return problem == null ? null : Lang.t(problem); // set in English, shown in the interface language
    }

    @Override
    public List<Online.Track> qualities(Online.Row row) {
        Kept k = KEPT.get(row.url());
        return k == null ? List.of() : k.qualities();
    }

    @Override
    public List<Online.Track> subtitles(Online.Row row) {
        Kept k = KEPT.get(row.url());
        return k == null ? List.of() : k.subtitles();
    }

    // getStream(): the coded link; an HLS master is read for its variants (the master itself when it can't be).
    @Override
    public String link(Online.Row row) {
        problem = null;
        try {
            String url = FanSerialsRows.videoUrl(row.url());
            Net.Answer a = ask(url, true);
            if (a.code() >= 400) throw new IOException("HTTP " + a.code());
            JSONObject json = new JSONObject(a.body());
            String file = FanSerialsRows.decode(json.optString("h", ""));
            if (file == null) {
                problem = FanSerialsRows.NO_LINK;
                return null;
            }
            file = FanSerialsRows.fix(file, url);
            if (!file.startsWith("https://") && !file.startsWith("http://")) { // the player gets no file: or content:
                problem = FanSerialsRows.NO_LINK;
                return null;
            }
            List<Online.Track> qs = List.of();
            if (file.startsWith("https://") && file.endsWith(".m3u8")) {
                try {
                    qs = FanSerialsRows.variants(ask(file, false).body(), file);
                } catch (IOException e) {
                    // the master itself plays, as in the plugin
                }
            }
            KEPT.put(row.url(), new Kept(qs, FanSerialsRows.subtitles(json, url)));
            return qs.isEmpty() ? file : qs.get(0).url();
        } catch (IOException | JSONException e) {
            problem = FanSerialsRows.DOWN;
            return null;
        }
    }
}
