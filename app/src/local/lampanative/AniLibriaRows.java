package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The pure part of AniLibria.top (online_mod.js anilibria2, api.anilibria.app): the requests, the plugin's choice of
 * the release a card means, and an episode's rows with their HLS qualities.
 */
final class AniLibriaRows {
    private AniLibriaRows() {}

    static final String NAME = "AniLibria.top";
    static final String VOICE = "AniLibria"; // the one dub the release has
    static final String BASE = "https://api.anilibria.app/api/v1/";
    static final String BLOCKED_COPYRIGHT = "AniLibria: not available at the copyright holders' request";
    static final String DOWN = "AniLibria doesn't answer";
    static final String BLOCKED_GEO = "AniLibria: not available in your region";

    private static final Pattern JUNK = Pattern.compile("[\\s.,:;’'`!?]+");
    private static final Pattern DASHES = Pattern.compile("[\\-‐-―⸺⸻﹘﹣－]+");

    // encodeURIComponent: a space is %20.
    static String searchUrl(String query) {
        return BASE + "app/search/releases?query=" + Url.enc(query).replace("+", "%20");
    }

    static String releaseUrl(int id) {
        return BASE + "anime/releases/" + id;
    }

    // The plugin's normalizeTitle: lower case, one dash, "е" for "ё", the punctuation a space.
    static String norm(String s) {
        String t = DASHES.matcher(s.toLowerCase(Locale.ROOT)).replaceAll("-").replace('ё', 'е');
        return JUNK.matcher(t).replaceAll(" ").trim();
    }

    private static boolean contains(List<String> strings, List<String> titles) {
        for (String t : titles) {
            if (t.isEmpty()) continue;
            for (String s : strings) if (!s.isEmpty() && norm(s).contains(norm(t))) return true;
        }
        return false;
    }

    private static boolean equal(List<String> strings, List<String> titles) {
        for (String t : titles) {
            if (t.isEmpty()) continue;
            for (String s : strings) if (!s.isEmpty() && norm(s).equals(norm(t))) return true;
        }
        return false;
    }

    private static List<String> names(JSONObject c) {
        JSONObject n = c.optJSONObject("name");
        List<String> out = new ArrayList<>();
        for (String k : new String[] {"english", "main", "alternative"}) out.add(n == null || n.isNull(k) ? "" : n.optString(k));
        return out;
    }

    // The plugin's search(): the releases whose names contain a title of the card (its original names), then the shown
    // title, narrowed by the year (exact, else ±1); one that is left with an equal name and a year within one is the
    // release. Otherwise null: candidates() of the whole answer is what the plugin lists. year 0: unknown.
    static JSONObject pick(JSONArray items, List<String> originals, String title, int year) {
        List<JSONObject> cards = new ArrayList<>();
        for (int i = 0; items != null && i < items.length(); i++) if (items.optJSONObject(i) != null) cards.add(items.optJSONObject(i));
        List<String> shown = title == null || title.isEmpty() ? List.of() : List.of(title);
        boolean sure = false;
        for (List<String> want : List.of(originals, shown)) {
            if (want.isEmpty()) continue;
            List<JSONObject> tmp = new ArrayList<>();
            for (JSONObject c : cards) if (contains(names(c), want)) tmp.add(c);
            if (!tmp.isEmpty()) {
                cards = tmp;
                sure = true;
            }
        }
        if (cards.size() > 1 && year > 0) {
            List<JSONObject> tmp = new ArrayList<>();
            for (JSONObject c : cards) if (c.optInt("year") == year) tmp.add(c);
            if (tmp.isEmpty()) for (JSONObject c : cards) if (near(c.optInt("year"), year, 2)) tmp.add(c);
            if (!tmp.isEmpty()) cards = tmp;
        }
        if (!sure || cards.size() != 1) return null; // the plugin lists similars unless exactly one is left
        JSONObject c = cards.get(0);
        boolean yearOk = year <= 0 || c.optInt("year") <= 0 || near(c.optInt("year"), year, 2);
        return yearOk && (equal(names(c), originals) || equal(names(c), shown)) ? c : null;
    }

    // display(): every release of the answer, in its order, is a line of the list: the release id is the key; the episode
    // count is shown for what is not a movie.
    static List<Online.Candidate> candidates(JSONArray items) {
        List<Online.Candidate> out = new ArrayList<>();
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject c = items.optJSONObject(i);
            if (c == null) continue;
            List<String> n = names(c); // english, main, alternative
            JSONObject type = c.optJSONObject("type");
            boolean movie = type != null && "MOVIE".equals(type.optString("value"));
            String year = c.optInt("year") > 0 ? String.valueOf(c.optInt("year")) : "";
            out.add(new Online.Candidate(n.get(1), n.get(0), year, Similar.info(n.get(1), n.get(0), 0, movie ? 0 : c.optInt("episodes_total")),
                Similar.key(String.valueOf(c.optInt("id")), n.get(1), year), "src", c.optInt("id")));
        }
        return out;
    }

    // year within less than `gap` of the card's.
    private static boolean near(int year, int of, int gap) {
        return year > 0 && year > of - gap && year < of + gap;
    }

    // The episode's HLS links, best first (extractItems): 1080p, 720p, 480p when it has them.
    static List<Online.Track> qualities(JSONObject episode) {
        List<Online.Track> out = new ArrayList<>();
        for (int q : new int[] {1080, 720, 480}) {
            String url = episode.isNull("hls_" + q) ? "" : episode.optString("hls_" + q).trim();
            if (url.startsWith("https://")) out.add(new Online.Track(q + "p", url));
        }
        return out;
    }

    // The episode the card asks for: a movie release (one episode) or a one-episode release is the film; else the
    // ordinal (the plugin lists the release's own numbers, season 1; a film asked of a series gets its first one).
    static JSONObject episode(JSONObject release, int season, int episode) {
        JSONArray eps = release.optJSONArray("episodes");
        if (eps == null || eps.length() == 0) return null;
        JSONObject type = release.optJSONObject("type");
        boolean movie = type != null && "MOVIE".equals(type.optString("value"));
        // anilibria2 filtred(): only a MOVIE with one episode is a single row; any other release lists its ordinals
        if ((movie && eps.length() == 1) || season < 1) {
            JSONObject first = eps.optJSONObject(0);
            for (int i = 1; i < eps.length(); i++) {
                JSONObject e = eps.optJSONObject(i);
                if (e != null && (first == null || e.optInt("ordinal") < first.optInt("ordinal"))) first = e;
            }
            return first;
        }
        // A release numbers its own episodes from 1, one release a season: a later season's episode comes only from a
        // release whose name says that season (the owner's report, 2026-12-09: S2E10 played the first release's 10th).
        // WatchPlaceRow.pinRow's rule too: AniLibria is never taken by its own numbers.
        if (season > 1 && !seasonOf(release, season)) return null;
        for (int i = 0; i < eps.length(); i++) {
            JSONObject e = eps.optJSONObject(i);
            if (e != null && e.optInt("ordinal") == episode) return e;
        }
        return null;
    }

    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

    // "… 2", "2nd Season", "Season 2", "II": the season's number standing alone (not inside another number) in a name.
    static boolean seasonOf(JSONObject release, int season) {
        java.util.regex.Pattern n = java.util.regex.Pattern.compile("(?<!\\d)" + season + "(?!\\d)"
            + (season < ROMAN.length ? "|(?<![A-Za-z])" + ROMAN[season] + "(?![A-Za-z])" : ""));
        for (String name : names(release)) if (n.matcher(name).find()) return true;
        return false;
    }

    // One row a quality of the episode (the list's info line gives the range), the link of each its own.
    static List<Online.Row> rows(JSONObject episode, String title) {
        List<Online.Row> rows = new ArrayList<>();
        if (episode != null) {
            for (Online.Track t : qualities(episode)) rows.add(new Online.Row(NAME, title, VOICE, t.label(), "", t.url(), "", java.util.Map.of()));
        }
        return rows;
    }

    // Why a release gives nothing: the plugin's two notices.
    static String blocked(JSONObject release) {
        return release.optBoolean("is_blocked_by_copyrights") ? BLOCKED_COPYRIGHT : release.optBoolean("is_blocked_by_geo") ? BLOCKED_GEO : null;
    }
}
