package local.lampanative;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The left menu's YummyAnime, with no android.* (YaniTest): the owner's plugin/yummyani.js read natively. Its
 * api.yani.tv requests, its card mapping and how it finds the TMDB title of an anime (MAL id through
 * arm.haglund.dev, else a TMDB title search), plus its cache of those finds (key yummyani_tmdb5). Line numbers are the
 * plugin's.
 */
final class Yani {
    private Yani() {}

    static final String API = "https://api.yani.tv"; // l.7
    static final int LIMIT = 20; // l.8
    static final String STORE = "yummyani_tmdb5"; // l.9
    static final int CAP = 3000; // l.160

    /** One row (l.16-23): feed = the season from /feed; q = the /anime query; max = the pages end at max items. */
    record Section(String title, boolean feed, String q, int max, boolean random) {}

    static final List<Section> SECTIONS = List.of(
        new Section("Аниме сезона", true, "", 0, false),
        new Section("Онгоинги", false, "status=ongoing&sort=views&sort_forward=false", 0, false),
        new Section("Популярное", false, "sort=rating_counters&sort_forward=false", 0, false),
        new Section("Топ 100", false, "sort=top&sort_forward=true", 100, false),
        new Section("Фильмы", false, "types=movie&sort=top&sort_forward=true", 0, false),
        new Section("Случайное", false, "sort=random", 0, true));

    /** An anime of the lists (toCard, l.47): type is its type.alias ("" none), mal its MAL (else Shikimori) id, 0 none. */
    record Item(String url, List<String> titles, String type, int year, int mal, String title, int score) {
        // l.68-77: Lampa takes a card for a film when it is a "movie", for a series otherwise (a feed item has no type)
        boolean tv() {
            return !type.equals("movie");
        }
    }

    // ---- requests of the lists ----

    // category (l.536): the first LIMIT of a section
    static String categoryUrl(String q) {
        return API + "/anime?limit=" + LIMIT + "&" + q;
    }

    // list (l.561): page 1 is offset 0
    static String pageUrl(String q, int page) {
        return API + "/anime?limit=" + LIMIT + "&offset=" + (page - 1) * LIMIT + "&" + q;
    }

    static String feedUrl() {
        return API + "/feed"; // l.525
    }

    // The pages a section has (l.560): max items at LIMIT a page, any other without end; the feed's season query too
    static int pages(String q) {
        for (Section s : SECTIONS) if (s.q().equals(q) && s.max() > 0) return (s.max() + LIMIT - 1) / LIMIT;
        return Integer.MAX_VALUE;
    }

    static boolean random(String q) {
        for (Section s : SECTIONS) if (s.random() && s.q().equals(q)) return true;
        return false;
    }

    // The last page of a list (l.563): a short one or the section's last
    static boolean lastPage(int got, int page, String q) {
        return got < LIMIT || page >= pages(q);
    }

    // The full record, which holds the ids a feed item lacks (l.105)
    static String recordUrl(String animeUrl) {
        return API + "/anime/" + animeUrl + "?need_videos=false";
    }

    static final String RANDOM_ONE = API + "/anime?limit=1&sort=random"; // l.608

    // ---- reading the answers ----

    private static String str(JSONObject o, String key) {
        return o == null || o.isNull(key) ? "" : o.optString(key);
    }

    private static int yearOf(String s) { // l.43
        String y = s == null ? "" : s.substring(0, Math.min(4, s.length()));
        try {
            return Integer.parseInt(y.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static Item item(JSONObject a) {
        String title = str(a, "title");
        List<String> titles = new ArrayList<>();
        if (!title.isEmpty()) titles.add(title);
        JSONArray other = a.optJSONArray("other_titles");
        for (int i = 0; other != null && i < other.length(); i++) {
            String t = other.isNull(i) ? "" : other.optString(i);
            if (!t.isEmpty() && !titles.contains(t)) titles.add(t);
        }
        Object r = a.opt("rating");
        double rating = r instanceof Number n ? n.doubleValue() : r instanceof JSONObject o ? o.optDouble("average", 0) : 0;
        JSONObject ids = a.optJSONObject("remote_ids");
        int mal = ids == null ? 0 : ids.optInt("myanimelist_id") != 0 ? ids.optInt("myanimelist_id") : ids.optInt("shikimori_id");
        return new Item(str(a, "anime_url"), titles, str(a.optJSONObject("type"), "alias"), a.isNull("year") ? 0 : a.optInt("year"),
            mal, title, (int) Math.round(rating * 10));
    }

    // {"response": [...]} (get, l.34: no response is an error)
    static List<Item> list(String json) throws JSONException {
        JSONArray a = new JSONObject(json).getJSONArray("response");
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null && !str(a.optJSONObject(i), "anime_url").isEmpty()) out.add(item(a.optJSONObject(i)));
        return out;
    }

    /** The season row (l.525-531): its items, and the query its next pages ask. */
    record Feed(String q, List<Item> items) {}

    static Feed feed(String json) throws JSONException {
        JSONObject top = new JSONObject(json).getJSONObject("response").optJSONObject("top_carousel");
        JSONArray items = top == null ? null : top.optJSONArray("items");
        if (items == null || items.length() == 0) return null;
        int year = 2000 + top.optInt("year");
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) if (items.optJSONObject(i) != null && !str(items.optJSONObject(i), "anime_url").isEmpty()) out.add(item(items.optJSONObject(i)));
        return new Feed("season=" + top.optInt("season") + "&from_year=" + year + "&to_year=" + year + "&sort=views&sort_forward=false", out);
    }

    // ---- the TMDB match (findTmdb, l.83-154) ----

    /** What the plugin keeps of a match: the TMDB id and type ("movie" / "tv"), the pictures, loose = a guess (l.95-97, 127). */
    record Hit(int id, String method, String poster, String backdrop, boolean loose) {}

    /** What reads a url: api.yani.tv's with the header Lang: ru (l.40), the others as they are. IOException: no answer. */
    interface Fetch {
        String get(String url) throws IOException;
    }

    static String armUrl(int mal) {
        return "https://arm.haglund.dev/api/v2/ids?source=myanimelist&id=" + mal; // l.87
    }

    static String tmdbUrl(String method, int id) { // l.92
        return Workerless.API + method + "/" + id + "?language=" + Workerless.LANG + "&api_key=" + Workerless.key();
    }

    static String searchUrl(String q) { // l.135
        return Workerless.API + "search/multi?query=" + Url.enc(q).replace("+", "%20")
            + "&language=" + Workerless.LANG + "&api_key=" + Workerless.key();
    }

    /**
     * The TMDB title of an anime, null when it has none (the plugin keeps that as 0). IOException: not known (the plugin's
     * undefined: a failed TMDB call; nothing is kept). A failed yani record or arm answer goes on to the title search.
     */
    static Hit find(Item it, Fetch f) throws IOException {
        int mal = it.mal();
        if (mal == 0 && !it.url().isEmpty()) { // l.104: a feed item has no ids; its full record does
            try {
                JSONObject ids = new JSONObject(f.get(recordUrl(it.url()))).getJSONObject("response").optJSONObject("remote_ids");
                if (ids != null) mal = ids.optInt("myanimelist_id") != 0 ? ids.optInt("myanimelist_id") : ids.optInt("shikimori_id");
            } catch (IOException | JSONException e) {
                return byTitle(it, f);
            }
        }
        if (mal == 0) return byTitle(it, f);
        JSONObject ids;
        try {
            ids = new JSONObject(f.get(armUrl(mal)));
        } catch (IOException | JSONException e) {
            return byTitle(it, f);
        }
        int tmdb = ids.optInt("themoviedb");
        if (tmdb <= 0) return byTitle(it, f);
        // l.89-90: arm gives no media type for the id; a film kept inside a show has a season (0)
        String method = "MOVIE".equals(ids.optString("media")) && ids.isNull("themoviedb-season") ? "movie" : "tv";
        JSONObject r;
        try {
            r = new JSONObject(f.get(tmdbUrl(method, tmdb)));
        } catch (Net.Status e) {
            if (e.code != 404) throw e; // not known now: nothing is kept
            return byTitle(it, f); // TMDB has no such id: the title search
        } catch (JSONException e) {
            return byTitle(it, f);
        }
        if (r.optInt("id") == 0 || !animation(r.optJSONArray("genres"), "id")) return byTitle(it, f); // l.94
        return new Hit(r.optInt("id"), method, str(r, "poster_path"), str(r, "backdrop_path"), ids.optInt("themoviedb-season", -1) == 0);
    }

    private static boolean animation(JSONArray genres, String key) {
        for (int i = 0; genres != null && i < genres.length(); i++) {
            Object g = genres.opt(i);
            if (g instanceof JSONObject o ? o.optInt(key) == 16 : g instanceof Integer n && n == 16) return true;
        }
        return false;
    }

    private static final Pattern BASE = Pattern.compile("\\s*(\\d+|[:—–]\\s.*)$"); // l.118

    // The titles tried, in order (l.114-122): the others first, the first last; a series also with its base name
    static List<String> queries(Item it) {
        List<String> q = new ArrayList<>(it.titles().size() > 1 ? it.titles().subList(1, it.titles().size()) : List.of());
        if (!it.titles().isEmpty()) q.add(it.titles().get(0));
        if (it.type().equals("tv")) {
            List<String> more = new ArrayList<>();
            for (String s : q) {
                String b = BASE.matcher(s).replaceFirst("");
                if (!b.isEmpty() && !b.equals(s)) more.add(b);
            }
            q.addAll(more);
        }
        return q;
    }

    private static Hit pack(JSONObject r, boolean guess) { // l.126
        return new Hit(r.optInt("id"), str(r, "media_type"), str(r, "poster_path"), str(r, "backdrop_path"), guess);
    }

    private static int dateYear(JSONObject r) {
        String d = str(r, "first_air_date");
        return yearOf(d.isEmpty() ? str(r, "release_date") : d);
    }

    // l.111-153: animation only, the same type and year first; a year match from any title beats a same-type guess
    static Hit byTitle(Item it, Fetch f) throws IOException {
        boolean tv = it.tv();
        Hit loose = null, fallback = null;
        for (String q : queries(it)) {
            List<JSONObject> list = new ArrayList<>();
            try {
                JSONArray res = new JSONObject(f.get(searchUrl(q))).optJSONArray("results");
                for (int i = 0; res != null && i < res.length(); i++) {
                    JSONObject r = res.optJSONObject(i);
                    if (r == null) continue;
                    String t = str(r, "media_type");
                    if ((t.equals("tv") || t.equals("movie")) && animation(r.optJSONArray("genre_ids"), "")) list.add(r);
                }
            } catch (JSONException e) {
                // no results: the next title
            }
            JSONObject hit = null, sameYear = null, same = null;
            for (JSONObject r : list) {
                boolean y = dateYear(r) == it.year(), s = str(r, "media_type").equals("tv") == tv;
                if (y && sameYear == null) sameYear = r;
                if (s && same == null) same = r;
                if (y && s && hit == null) hit = r;
            }
            // a later season shares no year with its show, so a same-year film (a recap) must not beat the show itself
            if (hit == null && !it.type().equals("tv")) hit = sameYear;
            if (fallback == null && sameYear != null) fallback = pack(sameYear, false);
            if (hit != null) return pack(hit, false);
            if (loose == null && same != null) loose = pack(same, true);
        }
        return loose != null ? loose : fallback;
    }

    // ---- the cache of the finds (l.156-163, 185) ----

    /** yani_url → its find; a null value is the plugin's 0: searched, not found. */
    static Map<String, Hit> decode(String json) {
        Map<String, Hit> map = new LinkedHashMap<>();
        try {
            JSONObject o = new JSONObject(json);
            for (java.util.Iterator<String> k = o.keys(); k.hasNext(); ) {
                String url = k.next();
                JSONObject h = o.optJSONObject(url);
                map.put(url, h == null ? null : new Hit(h.optInt("id"), str(h, "method"), str(h, "poster_path"),
                    str(h, "backdrop_path"), h.optBoolean("loose")));
            }
        } catch (JSONException e) {
            map.clear(); // not ours: start again
        }
        return map;
    }

    static String encode(Map<String, Hit> map) throws JSONException {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, Hit> e : map.entrySet()) {
            Hit h = e.getValue();
            if (h == null) {
                o.put(e.getKey(), 0);
                continue;
            }
            JSONObject j = new JSONObject().put("id", h.id()).put("method", h.method()).put("poster_path", h.poster())
                .put("backdrop_path", h.backdrop());
            if (h.loose()) j.put("loose", true);
            o.put(e.getKey(), j);
        }
        return o.toString();
    }

    // remember (l.158-163, but the plugin empties a map past CAP): the new finds go in, the oldest go out past CAP
    static void remember(Map<String, Hit> map, Map<String, Hit> entries) {
        map.putAll(entries);
        for (java.util.Iterator<String> i = map.keySet().iterator(); map.size() > CAP && i.hasNext(); ) {
            i.next();
            i.remove();
        }
    }

    /** The anime as a Home card: the plugin's own title, year and grade over the TMDB title's pictures; null with no poster. */
    static Home.Card card(Item it, Hit h) {
        if (h == null || h.poster().isEmpty()) return null;
        return new Home.Card(h.id(), h.method(), it.title(), it.year() == 0 ? "" : String.valueOf(it.year()), h.poster(), it.score(), h.backdrop());
    }
}
