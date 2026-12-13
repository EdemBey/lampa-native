package local.lampanative;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The pure part of Kodik (online_mod.js kodik(), lines 15076-16077): the search requests, the plugin's choice of the
 * title a card means, a title's voices as rows, and the player page's chain down to the links with their decode. The
 * token is only ever a parameter here. No android.* (KodikRowsTest).
 */
final class KodikRows {
    private KodikRows() {}

    static final String NAME = "Kodik";
    static final String API = "https://kodik-api.com/search";
    static final String ALL_QUALITIES = "360p ~ 1080p"; // a row whose title names no quality (line 15832)
    static final String DOWN = "Kodik doesn't answer";
    static final String NO_KEY = "Kodik: its token could not be read from the plugin";
    static final String NO_MATCH = "Kodik: several titles fit this one and none is the sure one";
    static final String NO_LINK = "Kodik: no link for this one";

    // encodeURIComponent: a space is %20.
    private static String enc(String s) {
        return Url.enc(s).replace("+", "%20");
    }

    private static String base(String token, boolean episodes) {
        return "?token=" + token + "&limit=100" + (episodes ? "&with_episodes=true" : "");
    }

    // kodik_search_by_id: the Kinopoisk id when the card has one, else the IMDb id; "" when it has neither.
    static String byIdUrl(String token, int kpId, String imdb) {
        if (kpId > 0) return API + base(token, false) + "&kinopoisk_id=" + kpId;
        return imdb == null || imdb.isEmpty() ? "" : API + base(token, false) + "&imdb_id=" + enc(imdb);
    }

    // The plugin asks the IMDb id once more when the Kinopoisk one found nothing.
    static String byImdbUrl(String token, String imdb) {
        return imdb == null || imdb.isEmpty() ? "" : API + base(token, false) + "&imdb_id=" + enc(imdb);
    }

    // The owner's call (2026-12-07), not in kodik_search_by_id: the card's own Shikimori id (its YummyAnime page) before the title
    // search, when the Kinopoisk and IMDb ids name nothing; "" when there is none.
    static String byShikimoriUrl(String token, String shikimori) {
        return shikimori == null || !shikimori.matches("\\d+") ? "" : API + base(token, false) + "&shikimori_id=" + shikimori;
    }

    static String byTitleUrl(String token, String title) {
        return API + base(token, false) + "&translation_type=voice&title=" + enc(title);
    }

    // kodik_search_by_title_part: the longest word of the cleaned title, "" when that is the whole title.
    static String longestWord(String title) {
        String clean = title == null ? "" : title.replaceAll("[\\s.,:;’'`!?]+", " ").trim().replaceAll("[\\s—\\-+]+", " ").trim();
        String[] words = clean.split(" ");
        String best = words[0];
        for (String w : words) if (w.length() > best.length()) best = w; // the sort is stable: the first of the longest
        return best.equals(title) ? "" : best;
    }

    static String byTitlePartUrl(String token, String word) {
        return API + base(token, false) + "&translation_type=voice&title=" + enc(word);
    }

    // success(): the picked title's rows with their episodes, by the best id it has.
    static String detailUrl(String token, JSONObject media) {
        String q;
        if (has(media, "shikimori_id")) q = "&shikimori_id=" + enc(media.optString("shikimori_id"));
        else if (has(media, "worldart_link")) q = "&worldart_link=" + enc(media.optString("worldart_link"));
        else if (has(media, "kinopoisk_id")) q = "&kinopoisk_id=" + enc(media.optString("kinopoisk_id"));
        else if (has(media, "imdb_id")) q = "&imdb_id=" + enc(media.optString("imdb_id"));
        else if (has(media, "id")) q = "&id=" + enc(media.optString("id"));
        else return "";
        return API + base(token, true) + q;
    }

    private static boolean has(JSONObject o, String k) {
        return !o.isNull(k) && !o.optString(k).isEmpty() && !"0".equals(o.optString(k)) && !"false".equals(o.optString(k));
    }

    // component.containsAnyTitle / equalAnyTitle over the Kodik card's names.
    private static boolean any(JSONObject c, List<String> titles, boolean exact) {
        for (String t : titles) {
            if (t == null || t.isEmpty()) continue;
            for (String k : new String[] {"title_orig", "title", "other_title"}) {
                String s = c.optString(k, "");
                if (s.isEmpty()) continue;
                String a = AniLibriaRows.norm(s), b = AniLibriaRows.norm(t);
                if (exact ? a.equals(b) : a.contains(b)) return true;
            }
        }
        return false;
    }

    /** What the search's results make of the card: media is the sure title, left the titles to choose from, neither: nothing. */
    record Pick(JSONObject media, List<JSONObject> left) {
        boolean similars() {
            return !left.isEmpty();
        }
    }

    // display(): the lines of the list (component.similars): the Kinopoisk id, else the IMDb id, is the key; the media opens it.
    static List<Online.Candidate> candidates(List<JSONObject> left) {
        List<Online.Candidate> out = new ArrayList<>();
        for (JSONObject c : left) {
            String title = c.optString("title"), orig = c.optString("title_orig"), year = c.optInt("year") > 0 ? String.valueOf(c.optInt("year")) : "";
            String id = has(c, "kinopoisk_id") ? c.optString("kinopoisk_id") : has(c, "imdb_id") ? c.optString("imdb_id") : "";
            out.add(new Online.Candidate(title, orig, year, Similar.info(title, orig, 0, c.optInt("episodes_count")), Similar.key(id, title, year), "src", c));
        }
        return out;
    }

    // display(): the results grouped by title and id, narrowed by the card's ids, its original names, its shown title and
    // its year; one sure card is the title (never by title alone when the card has a Kinopoisk or IMDb id that missed),
    // else the cards left before the year narrowing are the list (left).
    static Pick pick(JSONArray results, String imdb, int kpId, List<String> originals, String title, int year) {
        List<JSONObject> items = titles(results);
        if (items.isEmpty()) return new Pick(null, List.of());
        boolean hasId = (imdb != null && !imdb.isEmpty()) || kpId > 0;
        boolean sure = false, byId = false;
        if (hasId) {
            List<JSONObject> tmp = new ArrayList<>();
            for (JSONObject c : items) {
                boolean imdbHit = imdb != null && !imdb.isEmpty() && imdb.equals(c.optString("imdb_id"));
                boolean kpHit = kpId > 0 && String.valueOf(kpId).equals(c.optString("kinopoisk_id"));
                if (imdbHit || kpHit) tmp.add(c);
            }
            if (!tmp.isEmpty()) {
                items = tmp;
                sure = byId = true;
            }
        }
        List<JSONObject> cards = items;
        if (!originals.isEmpty()) {
            List<JSONObject> tmp = new ArrayList<>();
            for (JSONObject c : cards) if (any(c, originals, false)) tmp.add(c);
            if (!tmp.isEmpty()) {
                cards = tmp;
                sure = true;
            }
        }
        if (title != null && !title.isEmpty()) {
            List<JSONObject> tmp = new ArrayList<>();
            for (JSONObject c : cards) if (any(c, List.of(title), false)) tmp.add(c);
            if (!tmp.isEmpty()) {
                cards = tmp;
                sure = true;
            }
        }
        if (!sure) cards = new ArrayList<>();
        items = cards;
        if (cards.size() > 1 && year > 0) {
            List<JSONObject> tmp = new ArrayList<>();
            for (JSONObject c : cards) if (c.optInt("year") == year) tmp.add(c);
            if (tmp.isEmpty()) for (JSONObject c : cards) if (c.optInt("year") > year - 2 && c.optInt("year") < year + 2 && c.optInt("year") > 0) tmp.add(c);
            if (!tmp.isEmpty()) cards = tmp;
        }
        if (cards.size() == 1 && sure && !byId) {
            // The owner's call (2026-12-13), not in online_mod.js: when the card has a Kinopoisk or IMDb id and none of
            // the search results matched it, never auto-pick by title alone — list the candidates so the user chooses
            // (stops a same-year namesake like Korean "Подмена" / Daerisuneung 2026 from playing for Phony 2026).
            if (hasId) {
                sure = false;
            } else {
                JSONObject c = cards.get(0);
                if (year > 0 && c.optInt("year") > 0) sure = c.optInt("year") > year - 2 && c.optInt("year") < year + 2;
                if (sure) sure = any(c, originals, true) || any(c, title == null || title.isEmpty() ? List.of() : List.of(title), true);
            }
        }
        if (cards.size() == 1 && sure) return new Pick(cards.get(0), List.of());
        return new Pick(null, items);
    }

    // The owner's call (2026-12-10), not in online_mod.js (display() empties the list when no title is sure): when the last
    // search, by the full title, matched nothing for sure, every title it found is the list to choose from.
    static Pick orAll(Pick got, JSONArray results) {
        return got.media() != null || got.similars() ? got : new Pick(null, titles(results));
    }

    // display()'s grouping: one result per id and title, in the answer's order.
    private static List<JSONObject> titles(JSONArray results) {
        Map<String, List<JSONObject>> elements = new LinkedHashMap<>();
        for (int i = 0; results != null && i < results.length(); i++) {
            JSONObject c = results.optJSONObject(i);
            if (c == null) continue;
            String id;
            if (has(c, "shikimori_id")) id = "sm_" + c.optString("shikimori_id");
            else if (has(c, "worldart_link")) id = "wa_" + c.optString("worldart_link");
            else if (has(c, "kinopoisk_id")) id = "kp_" + c.optString("kinopoisk_id");
            else if (has(c, "imdb_id")) id = "im_" + c.optString("imdb_id");
            else if (has(c, "id")) id = "k_" + c.optString("id");
            else continue;
            elements.computeIfAbsent(id + c.optString("title"), k -> new ArrayList<>()).add(c);
        }
        List<JSONObject> items = new ArrayList<>();
        for (List<JSONObject> l : elements.values()) items.add(l.get(0));
        return items;
    }

    // extractData(): the answer's rows of the picked title (every row has the title the pick had).
    static List<JSONObject> ofTitle(JSONArray results, JSONObject media) {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; results != null && i < results.length(); i++) {
            JSONObject c = results.optJSONObject(i);
            if (c != null && c.optString("title").equals(media.optString("title"))) out.add(c);
        }
        return out;
    }

    // A title with seasons lists a season's episodes; one without is a film.
    private static boolean hasSeasons(List<JSONObject> items) {
        for (JSONObject c : items) if (c.optJSONObject("seasons") != null && c.optJSONObject("seasons").length() > 0) return true;
        return false;
    }

    // The season ids the rows name, ascending (extractData sorts them by number).
    static List<String> seasonIds(List<JSONObject> items) {
        List<String> out = new ArrayList<>();
        for (JSONObject c : items) {
            JSONObject s = c.optJSONObject("seasons");
            for (Iterator<String> it = s == null ? List.<String>of().iterator() : s.keys(); it.hasNext(); ) {
                String k = it.next();
                if (s.optJSONObject(k) != null && !out.contains(k)) out.add(k);
            }
        }
        out.sort((a, b) -> Double.compare(num(a), num(b)));
        return out;
    }

    private static double num(String s) {
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return Double.MAX_VALUE;
        }
    }

    // filtred(): a voice a row. A series: the voices that have the asked episode of the season (the season of the
    // card; for a film asked of a series the first one, and its first episode); a film: every row of the title.
    static List<Online.Row> rows(List<JSONObject> items, int season, int episode, String film) {
        return rows(items, season, episode > 0 ? String.valueOf(episode) : "", film);
    }

    // The season's episode 0 (an OVA some titles keep there; the plugin's page lists it as any other): none, nothing.
    static List<Online.Row> zero(List<JSONObject> items, int season, String film) {
        return hasSeasons(items) ? rows(items, season, "0", film) : new ArrayList<>();
    }

    // ep "": the lowest episode any voice has
    private static List<Online.Row> rows(List<JSONObject> items, int season, String ep, String film) {
        List<Online.Row> rows = new ArrayList<>();
        if (!hasSeasons(items)) {
            for (JSONObject c : items) {
                if (c.optJSONObject("seasons") != null) continue;
                String link = c.optString("link", "");
                if (link.isEmpty()) continue;
                JSONObject t = c.optJSONObject("translation");
                rows.add(row(c, t == null ? film : t.optString("title", film), link, film));
            }
            return rows;
        }
        List<String> ids = seasonIds(items);
        String sid = season > 0 ? String.valueOf(season) : ids.isEmpty() ? "" : ids.get(0);
        // Kodik lists each season of an anime as a title of its own, numbered as its source does ("2" for the only season
        // of a 2011 remake): a title with one season only is the card's first season (the plugin opens on the list's first
        // season) and never a later one: the plugin does not place such a title's episodes in another TMDB season.
        if (!ids.contains(sid) && ids.size() == 1 && season <= 1) sid = ids.get(0);
        if (!ids.contains(sid)) return rows;
        Map<String, Boolean> seen = new LinkedHashMap<>();
        Map<String, JSONObject> first = new LinkedHashMap<>();
        for (JSONObject c : items) { // the voice's first row of the season, as the plugin takes it
            JSONObject t = c.optJSONObject("translation"), s = c.optJSONObject("seasons");
            if (t == null || s == null || s.optJSONObject(sid) == null) continue;
            first.putIfAbsent(t.optString("id"), c);
        }
        if (ep.isEmpty()) { // the lowest episode any voice has
            double low = Double.MAX_VALUE;
            for (JSONObject c : first.values()) {
                JSONObject eps = c.optJSONObject("seasons").optJSONObject(sid).optJSONObject("episodes");
                for (Iterator<String> it = eps == null ? List.<String>of().iterator() : eps.keys(); it.hasNext(); ) {
                    String k = it.next();
                    if (num(k) < low) {
                        low = num(k);
                        ep = k;
                    }
                }
            }
        }
        for (JSONObject c : first.values()) {
            JSONObject eps = c.optJSONObject("seasons").optJSONObject(sid).optJSONObject("episodes");
            String link = eps == null ? "" : eps.optString(ep, "");
            if (!link.isEmpty()) rows.add(row(c, c.optJSONObject("translation").optString("title", film), link, film));
        }
        return rows;
    }

    // skipOf's Kodik element: shikimori = translation.shikimori_id, kodik_voice = the voice's name, no malId (the plugin's Kodik
    // element has none); by each row's link, from the answer's rows the row was made of.
    static Map<String, OnlineSkips.Ids> idsOf(List<JSONObject> items, List<Online.Row> rows) {
        Map<String, OnlineSkips.Ids> out = new LinkedHashMap<>();
        for (Online.Row r : rows) {
            for (JSONObject c : items) {
                if (!hasLink(c, r.url())) continue;
                out.put(r.url(), new OnlineSkips.Ids(has(c, "shikimori_id") ? c.optString("shikimori_id") : "", "", r.voice()));
                break;
            }
        }
        return out;
    }

    private static boolean hasLink(JSONObject c, String url) {
        if (url.equals(c.optString("link", null))) return true;
        JSONObject seasons = c.optJSONObject("seasons");
        for (Iterator<String> it = seasons == null ? List.<String>of().iterator() : seasons.keys(); it.hasNext(); ) {
            JSONObject s = seasons.optJSONObject(it.next()), eps = s == null ? null : s.optJSONObject("episodes");
            for (Iterator<String> e = eps == null ? List.<String>of().iterator() : eps.keys(); e.hasNext(); ) {
                if (url.equals(eps.optString(e.next(), null))) return true;
            }
        }
        return false;
    }

    private static Online.Row row(JSONObject c, String voice, String link, String film) {
        String q = c.optString("quality", "");
        return new Online.Row(NAME, film, voice, q.isEmpty() ? ALL_QUALITIES : q, "", link, "", Map.of());
    }

    // getStream(): "//kodikplayer.com/seria/..." -> its https url and its origin ("//kodikplayer.com" when there is none).
    static String https(String link) {
        return link.startsWith("//") ? "https:" + link : link;
    }

    private static final Pattern PLAYER_HOST = Pattern.compile("(?:[a-z0-9-]+\\.)*(?:kodik[a-z0-9-]*|aniqit)\\.[a-z]+");

    // Pages and scripts are fetched only from https on a Kodik host (shortcut: any "kodik*" or aniqit name, as the
    // plugin's player hosts change; tighten when the list settles).
    static boolean trusted(String url) {
        try {
            java.net.URI u = java.net.URI.create(url);
            return "https".equals(u.getScheme()) && u.getUserInfo() == null && u.getPort() < 0 && u.getHost() != null
                && PLAYER_HOST.matcher(u.getHost().toLowerCase(java.util.Locale.ROOT)).matches();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static final Pattern ORIGIN = Pattern.compile("^((https?:)?//[^/]+)/.*$");

    static String origin(String link) {
        Matcher m = ORIGIN.matcher(link);
        return https(m.matches() ? m.group(1) : "//kodikplayer.com");
    }

    /** The player page's contents the links call needs: the post body and the player script's path. */
    record Page(String post, String playerPath) {}

    private static String find(Pattern p, String s) {
        Matcher m = p.matcher(s);
        return m.find() ? m.group(1) : null;
    }

    private static final Pattern PARAMS = Pattern.compile("\\burlParams = '([^']+)'");
    private static final Pattern TYPE = Pattern.compile("\\b(?:videoInfo|vInfo)\\.type = '([^']+)'");
    private static final Pattern HASH = Pattern.compile("\\b(?:videoInfo|vInfo)\\.hash = '([^']+)'");
    private static final Pattern ID = Pattern.compile("\\b(?:videoInfo|vInfo)\\.id = '([^']+)'");
    private static final Pattern PLAYER = Pattern.compile("<script [^>]*\\bsrc=\"(/assets/js/app\\.player_single[^\"]+)\"");
    private static final Pattern POST_URL = Pattern.compile("\\$\\.ajax\\(\\{type: *\"POST\", *url: *atob\\(\"([^\"]+)\"\\)");

    // The player page (line breaks dropped): null when it lacks what the plugin needs.
    static Page page(String html) {
        String s = html == null ? "" : html.replace("\n", "");
        String params = find(PARAMS, s), type = find(TYPE, s), hash = find(HASH, s), id = find(ID, s), player = find(PLAYER, s);
        if (params == null || type == null || hash == null || id == null || player == null) return null;
        JSONObject j;
        try {
            j = new JSONObject(params);
        } catch (JSONException e) {
            return null;
        }
        String post = "d=" + str(j, "d") + "&d_sign=" + str(j, "d_sign") + "&pd=" + str(j, "pd") + "&pd_sign=" + str(j, "pd_sign")
            + "&ref=" + str(j, "ref") + "&ref_sign=" + str(j, "ref_sign") + "&bad_user=true&cdn_is_working=true&type=" + type
            + "&hash=" + hash + "&id=" + id + "&info=%7B%7D";
        return new Page(post, player);
    }

    private static String str(JSONObject j, String k) {
        return j.has(k) ? j.optString(k) : "undefined"; // the plugin concatenates json.d, undefined or not
    }

    // The player script's POST path, atob'ed from its $.ajax call; null unless it is a path.
    static String linksPath(String js) {
        String b = find(POST_URL, js == null ? "" : js.replace("\n", ""));
        if (b == null) return null;
        try {
            String p = new String(Base64.getDecoder().decode(b), StandardCharsets.ISO_8859_1);
            return p.startsWith("/") ? p : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // decode(): a plain link stays; else every letter moves 18 on (wrapping inside its case) and the text is base64.
    static String decode(String s) {
        if (s.startsWith("http") || s.startsWith("//")) return s;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char x = s.charAt(i);
            if ((x >= 'a' && x <= 'z') || (x >= 'A' && x <= 'Z')) {
                int c = x + 18;
                x = (char) ((x <= 'Z' ? 90 : 122) >= c ? c : c - 26);
            }
            b.append(x);
        }
        try {
            return new String(Base64.getDecoder().decode(b.toString()), StandardCharsets.ISO_8859_1);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    // extractItems(): the links call's "links" as qualities, best first; the label of a key with no number is the range.
    static List<Online.Track> qualities(JSONObject links) {
        List<Online.Track> out = new ArrayList<>();
        List<Integer> nums = new ArrayList<>();
        for (Iterator<String> it = links == null ? List.<String>of().iterator() : links.keys(); it.hasNext(); ) {
            String key = it.next();
            JSONArray a = links.optJSONArray(key);
            JSONObject o = a == null ? null : a.optJSONObject(0);
            String link = https(decode(o == null ? "" : o.optString("src", "")));
            if (!link.startsWith("https://") && !link.startsWith("http://")) continue; // the player gets no file: or content:
            int q = leadingInt(key);
            out.add(new Online.Track(q > 0 ? q + "p" : ALL_QUALITIES, link));
            nums.add(q);
        }
        Integer[] idx = new Integer[out.size()];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        java.util.Arrays.sort(idx, (a, b) -> nums.get(a).equals(nums.get(b)) ? out.get(b).label().compareTo(out.get(a).label()) : nums.get(b) - nums.get(a));
        List<Online.Track> sorted = new ArrayList<>();
        for (Integer i : idx) sorted.add(out.get(i));
        return sorted;
    }

    // parseInt: the digits a string starts with, 0 for none.
    private static int leadingInt(String s) {
        int i = 0;
        while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
        return i == 0 || i > 9 ? 0 : Integer.parseInt(s.substring(0, i));
    }

    // getDefaultQuality's own fix: an HLS link with no query gets an empty one.
    static String hls(String link) {
        return link.endsWith(".m3u8") && link.lastIndexOf('?') <= link.lastIndexOf('/') ? link + "?" : link;
    }
}
