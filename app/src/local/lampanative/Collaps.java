package local.lampanative;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONObject;

/**
 * Collaps and Collaps (DASH), the plugin's balancer on the nextembed embed API: the page for a Kinopoisk (else IMDb) id
 * carries makePlayer({...}) with the film's source or the seasons' episodes, each with its stream and subtitles. A row is
 * an episode (or the film); link() is the row's own stream. The plugin goes direct unless its Collaps proxy is on, which
 * the app has no setting for.
 */
final class Collaps implements Online.Provider {
    private static volatile String problem;
    // Each row's subtitles (by its stream link), for the player's menu.
    private static final Map<String, List<Online.Track>> SUBS = new ConcurrentHashMap<>();
    // The plugin searches once and filters the object per season: here 4 titles for 10 minutes, a failure or an empty
    // answer for 5 seconds. Collaps and its DASH twin ask the same page, so they share it.
    private record Title(JSONObject json, String problem) {}
    private static final TitleKeep<Title> TITLES = new TitleKeep<>();

    private final boolean dash;

    Collaps(boolean dash) {
        this.dash = dash;
    }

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
        return dash ? CollapsRows.NAME_DASH : CollapsRows.NAME;
    }

    // The plugin searches by the card's Kinopoisk or IMDb id, not by a name.
    @Override
    public List<Online.Row> find(String title, int season, int episode) {
        return List.of();
    }

    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        Title t = TITLES.get(key(card));
        if (t == null) {
            t = load(film, card);
            TITLES.put(key(card), t, t.problem() == null && t.json() != null ? TitleKeep.LIFE : TitleKeep.SHORT);
        }
        problem = t.problem();
        List<Online.Row> rows = CollapsRows.rows(t.json(), season, episode, film.name(), dash);
        for (Online.Row r : rows) SUBS.put(r.url(), CollapsRows.subtitles(t.json(), r.url(), dash));
        return rows;
    }

    // search(): kp/<id>, else imdb/<id>; an empty answer asks imdb/<imdb id> too (when the first was the Kinopoisk one).
    private static Title load(Film film, Home.Card card) {
        int kp = KpId.resolve(card.type(), card.id(), film.name(), film.original(), CdnVideoHubRows.year(card.year()), film.imdb());
        String imdb = film.imdb() == null ? "" : film.imdb();
        if (kp <= 0 && imdb.isEmpty()) return new Title(null, null);
        String text = ask(CollapsRows.api(kp, imdb));
        if (text == null) return new Title(null, CollapsRows.DOWN);
        if (text.isEmpty() && kp > 0 && !imdb.isEmpty()) {
            text = ask(CollapsRows.api(0, imdb));
            if (text == null) return new Title(null, CollapsRows.DOWN);
        }
        return new Title(CollapsRows.player(text), null);
    }

    // collaps_api_search: the first host, the second when the first fails (but for a 404 that says no video); "" is
    // nothing found, null a failure.
    private static String ask(String api) {
        try {
            Net.Answer a = get(CollapsRows.url(api, false));
            if (a.code() < 400) return a.body();
            if (CollapsRows.unavailable(a.code(), a.body())) return "";
        } catch (IOException e) {
            // status 0: the second host is asked, as for any other error
        }
        try {
            Net.Answer a = get(CollapsRows.url(api, true));
            if (a.code() < 400) return a.body();
            if (CollapsRows.unavailable(a.code(), a.body())) return "";
            return null;
        } catch (SocketTimeoutException e) {
            return null;
        } catch (IOException e) {
            return ""; // status 0 that is not a timeout: nothing found
        }
    }

    private static Net.Answer get(String url) throws IOException {
        HttpURLConnection c = Net.open(url, 10000);
        CollapsRows.headers().forEach(c::setRequestProperty);
        return Net.send(c, null, null);
    }

    @Override
    public String problem() {
        return problem == null ? null : Lang.t(problem); // set in English, shown in the interface language
    }

    @Override
    public List<Online.Track> subtitles(Online.Row row) {
        List<Online.Track> s = SUBS.get(row.url());
        return s == null ? List.of() : s;
    }

    // play_headers: the player sends the embed's own Origin, Referer and user agent.
    @Override
    public Map<String, String> headers(Online.Row row) {
        return CollapsRows.headers();
    }

    @Override
    public String link(Online.Row row) {
        problem = row.url().isEmpty() ? CollapsRows.NO_LINK : null;
        return row.url().isEmpty() ? null : row.url();
    }
}
