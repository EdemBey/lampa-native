package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * КП and IMDb ratings, ported from nb557.github.io/plugins/rating.js: kinopoiskapiunofficial.tech finds the
 * Kinopoisk id (by imdb id, else by title), rating.kinopoisk.ru/{id}.xml gives both ratings without a key, and the
 * API's films/{id} is the fallback. The API needs an X-API-KEY (the plugin carries one, not copied here): it comes
 * from the "kp_key" setting. No android.* here (KpRatingsTest).
 */
final class KpRatings {
    private KpRatings() {}

    static final String API = "https://kinopoiskapiunofficial.tech/";
    static final String XML = "https://rating.kinopoisk.ru/";
    static final long TTL = 24L * 60 * 60 * 1000;
    static final int MAX = 500;

    private static final String[] ORIG = {"orig_title", "nameOriginal"}, EN = {"en_title", "nameEn"},
        RU = {"title", "ru_title", "nameRu"}, IMDB_ID = {"imdb_id", "imdbId"}; // `c.imdb_id || c.imdbId`

    // online_mod.js cleanTitle (line 19804): JS \s also holds the no-break space and its kin, which Java's \s does not.
    static String cleanTitle(String s) {
        return s.replaceAll("[\\t\\n\\x0B\\f\\r \\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000\\ufeff.,:;’'`!?]+", " ").trim();
    }

    static String searchTitle(String s) {
        return cleanTitle(s).replaceAll("^[ /\\\\]+", "").replaceAll("[ /\\\\]+$", "").replaceAll("\\+( *[+/\\\\])+", "+")
            .replaceAll("([+/\\\\] *)+\\+", "+").replaceAll("( *[/\\\\]+ *)+", "+");
    }

    static String normalize(String s) {
        return cleanTitle(s.toLowerCase(java.util.Locale.ROOT).replaceAll("[\\-\\u2010-\\u2015\\u2E3A\\u2E3B\\uFE58\\uFE63\\uFF0D]+", "-")
            .replace('ё', 'е'));
    }

    // Our own table of Kinopoisk ids by IMDb id (github.com/EdemBey/kp-mirror: Wikidata's, daily, a few KB a file), asked
    // before the API as online_mod.js kpByImdb does; "" when the id is not an IMDb one.
    static String tableUrl(String imdb) {
        if (!imdb.matches("tt\\d{1,9}")) return "";
        int file = Integer.parseInt(imdb.substring(2)) % 1024;
        return "https://edembey.github.io/kp-mirror/i/" + (file < 10 ? "00" : file < 100 ? "0" : "") + file + ".json";
    }

    // The id in the table's file; 0: not there.
    static int inTable(JSONObject file, String imdb) {
        return file.optInt(String.valueOf(Integer.parseInt(imdb.substring(2))));
    }

    static String byImdbUrl(String imdb) {
        return API + "api/v2.2/films?imdbId=" + ScoreCache.enc(imdb);
    }

    static String byTitleUrl(String title) {
        return API + "api/v2.1/films/search-by-keyword?keyword=" + ScoreCache.enc(searchTitle(title));
    }

    static String detailsUrl(int kpId) {
        return API + "api/v2.2/films/" + kpId;
    }

    static String xmlUrl(int kpId) {
        return XML + kpId + ".xml";
    }

    // The candidates of a search answer: its "items" (by imdb id) or "films" (by title), none: empty.
    static JSONArray items(JSONObject answer) {
        JSONArray a = answer.optJSONArray("items");
        if (a != null && a.length() > 0) return a;
        a = answer.optJSONArray("films");
        return a != null ? a : new JSONArray();
    }

    private static String first(JSONObject o, String[] keys) {
        for (String k : keys) {
            if (o.opt(k) instanceof String s && !s.isEmpty()) return s;
        }
        return null;
    }

    private static boolean any(JSONObject o, String want, boolean equal) {
        String w = normalize(want);
        for (String[] keys : new String[][] {ORIG, EN, RU}) {
            String s = first(o, keys);
            if (s != null && (equal ? normalize(s).equals(w) : normalize(s).contains(w))) return true;
        }
        return false;
    }

    private static boolean anyOf(JSONObject o, List<String> wants, boolean equal) {
        for (String w : wants) if (has(w) && any(o, w, equal)) return true;
        return false;
    }

    // postprocess() of online_mod.js (line 19916): "1969-12-31" (a zero date) counts as none, and then the year field is read.
    private static int year(JSONObject c) {
        String start = c.opt("start_date") instanceof String s && !s.equals("1969-12-31") ? s : "";
        Object y = c.opt("year") == null || "1969-12-31".equals(c.opt("year")) ? "" : c.opt("year");
        String d = !start.isEmpty() ? start : String.valueOf(y);
        return Shikimori.yearOf(d);
    }

    private static boolean has(String s) {
        return s != null && !s.isEmpty();
    }

    static int choose(JSONArray all, String imdb, String original, String title, int year) {
        return choose(all, imdb, has(original) ? List.of(original) : List.of(), title, year);
    }

    /** What postprocess() makes of the answer: the id of the one sure film (0: none) and, when not sure, the list to choose from. */
    record Decision(int id, List<Online.Candidate> left) {}

    static int choose(JSONArray all, String imdb, List<String> originals, String title, int year) {
        return decide(all, imdb, originals, title, year).id();
    }

    // The list's line (component.similars): the title and original title as the answer names them, the year, the Kinopoisk id as key.
    static Online.Candidate candidate(JSONObject c) {
        String title = first(c, new String[] {"title", "ru_title", "nameRu", "en_title", "nameEn", "orig_title", "nameOriginal"});
        String orig = first(c, new String[] {"orig_title", "nameOriginal", "en_title", "nameEn"});
        title = title == null ? "" : title;
        orig = orig == null ? "" : orig;
        int y = year(c);
        String year = y > 0 ? String.valueOf(y) : "";
        int id = 0;
        for (String k : new String[] {"kp_id", "kinopoisk_id", "kinopoiskId", "filmId"}) {
            if (id == 0 && c.optInt(k) > 0) id = c.optInt(k);
        }
        return new Online.Candidate(title, orig, year, Similar.info(title, orig, 0, 0), Similar.key(id > 0 ? String.valueOf(id) : "", title, year), "find", id);
    }

    // postprocess() of online_mod.js (line 19916): narrow by imdb id, original title, shown title and year, and take the one left only
    // when it is sure (found by imdb id, or a title that equals and a year within one). Otherwise id 0, and the items after
    // the imdb narrowing (the plugin's error(items)) are the list to choose from.
    static Decision decide(JSONArray all, String imdb, List<String> originals, String title, int year) {
        return decide(all, imdb, originals, title, year, "");
    }

    // online_mod.js kpSameKind; any other type ("" unknown, "yani": an OVA is either) tells nothing.
    private static boolean sameKind(JSONObject c, String type) {
        String t = c.opt("type") instanceof String s ? s : ""; // Android's optString makes "null" of a null
        return !(type.equals("tv") || type.equals("movie")) || t.isEmpty() || t.equals("UNKNOWN")
            || t.matches("TV_SERIES|MINI_SERIES|TV_SHOW") == type.equals("tv");
    }

    // online_mod.js kpOffer, the list to choose from: the title's kind, then the other kind under the exact name (KP and TMDB
    // may disagree on it); else all.
    private static List<JSONObject> offer(List<JSONObject> cards, List<String> names, String type) {
        List<JSONObject> out = cards.stream().filter(c -> sameKind(c, type)).collect(Collectors.toList());
        cards.stream().filter(c -> !sameKind(c, type) && anyOf(c, names, true)).forEach(out::add);
        return out.isEmpty() ? cards : out;
    }

    // type: the card's "tv" or "movie" ("" unknown); as online_mod.js kpDecide (module kp-decide), a known type narrows the
    // candidates before the names (KP's TV_SERIES, MINI_SERIES, TV_SHOW are tv, the rest movie; no type: stays), and among
    // several left the ones named exactly as a title win before the year is looked at. The other kind is never sure.
    static Decision decide(JSONArray all, String imdb, List<String> originals, String title, int year, String type) {
        List<JSONObject> cards = new ArrayList<>();
        for (int i = 0; i < all.length(); i++) {
            if (all.optJSONObject(i) != null) cards.add(all.optJSONObject(i));
        }
        if (cards.isEmpty()) return new Decision(0, List.of());
        boolean sure = false, byImdb = false;
        if (has(imdb)) {
            List<JSONObject> t = cards.stream().filter(c -> imdb.equals(first(c, IMDB_ID))).collect(Collectors.toList());
            if (!t.isEmpty()) {
                cards = t;
                sure = byImdb = true;
            }
        }
        List<String> names = new ArrayList<>(originals);
        if (has(title)) names.add(title);
        List<JSONObject> left = byImdb ? cards : offer(cards, names, type);
        if (!byImdb) {
            List<JSONObject> t = cards.stream().filter(c -> sameKind(c, type)).collect(Collectors.toList());
            if (!t.isEmpty()) cards = t;
        }
        for (List<String> ws : List.of(originals, has(title) ? List.of(title) : List.<String>of())) {
            if (ws.isEmpty()) continue;
            List<JSONObject> t = cards.stream().filter(c -> anyOf(c, ws, false)).collect(Collectors.toList());
            if (!t.isEmpty()) {
                cards = t;
                sure = true;
            }
        }
        if (cards.size() > 1) {
            List<JSONObject> t = cards.stream().filter(c -> anyOf(c, names, true)).collect(Collectors.toList());
            if (!t.isEmpty()) cards = t;
        }
        if (cards.size() > 1 && year != 0) {
            List<JSONObject> t = cards.stream().filter(c -> year(c) == year).collect(Collectors.toList());
            if (t.isEmpty()) t = cards.stream().filter(c -> year(c) != 0 && Math.abs(year(c) - year) <= 1).collect(Collectors.toList());
            if (!t.isEmpty()) cards = t;
        }
        if (cards.size() == 1 && sure && !byImdb) {
            JSONObject c = cards.get(0);
            if (year != 0 && year(c) != 0) sure = Math.abs(year(c) - year) <= 1;
            if (sure) sure = sameKind(c, type) && anyOf(c, names, true);
        }
        if (cards.size() == 1 && sure) {
            int id = candidate(cards.get(0)).data() instanceof Integer n ? n : 0;
            if (id > 0) return new Decision(id, List.of());
        }
        return new Decision(0, left.stream().map(KpRatings::candidate).collect(Collectors.toList()));
    }

    // films/{id} -> {kp, imdb}; a missing or null rating is 0.
    static double[] details(JSONObject d) {
        return new double[] {num(d.opt("ratingKinopoisk")), num(d.opt("ratingImdb"))};
    }

    private static double num(Object o) {
        return o instanceof Number n && !Double.isNaN(n.doubleValue()) ? n.doubleValue() : 0;
    }

    private static final Pattern KP = Pattern.compile("<kp_rating[^>]*>([^<]*)<"), IMDB = Pattern.compile("<imdb_rating[^>]*>([^<]*)<");

    // rating.kinopoisk.ru/{id}.xml -> {kp, imdb}, or null when it is not a rating answer (then films/{id} is asked).
    static double[] xml(String s) {
        return s.contains("<rating>") ? new double[] {tag(KP, s), tag(IMDB, s)} : null;
    }

    private static double tag(Pattern p, String s) {
        Matcher m = p.matcher(s);
        try {
            return m.find() ? Math.max(0, Double.parseDouble(m.group(1).trim())) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
