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
import org.json.JSONObject;

/**
 * The pure part of FanCDN (online_mod.js fancdn, lines 9325-9989): the search form and the player requests, the
 * choice of the site's card for the title, the player JSON's seasons, voices and episodes as rows, and a file's
 * qualities and subtitles.
 */
final class FanCdnRows {
    private FanCdnRows() {}

    static final String NAME = "FanCDN";
    static final String UA = Web.UA; // Utils.baseUserAgent
    static final String QUALITY = "360p ~ 1080p"; // filtred(), lines 9871 and 9880
    static final String AUTH = "Authorization required FanSerials"; // online_mod_authorization_required + ' FanSerials'
    static final String DOWN = "FanCDN doesn't answer";
    static final String NO_LINK = "Failed to fetch link"; // online_mod_nolink
    // Utils.salt (line 2219): the password's JS 32-bit hash, spelled in ten letters.
    static String salt(String in) {
        int hash = 0;
        for (int i = 0; i < in.length(); i++) hash = (hash << 5) - hash + in.charAt(i);
        StringBuilder r = new StringBuilder();
        for (int i = 0, j = 29; j >= 0; i += 3, j -= 3) {
            int x = (((hash >>> i) & 7) << 3) + ((hash >>> j) & 7);
            r.append((char) (x < 26 ? 97 + x : x < 52 ? 39 + x : x - 4));
        }
        return r.toString();
    }

    // Utils.fanserialsHost (line 2217): the same site as FanSerials' own page, its own byte array.
    private static final int[] HOST = {95, 57, 28, 42, 55, 125, 28, 124, 75, 83, 86, 35, 27, 63, 54, 46, 82, 63, 9, 27, 88, 63, 15};
    private static final String HOST_KEY = new String(Base64.getDecoder().decode("RnVja0Zhbg=="), StandardCharsets.UTF_8);

    static String host() {
        StringBuilder h = new StringBuilder(salt("123456789" + HOST_KEY));
        while (h.length() < HOST.length) h.append(h);
        StringBuilder r = new StringBuilder();
        for (int i = 0; i < HOST.length; i++) r.append((char) (HOST[i] ^ h.charAt(i)));
        return r.toString();
    }

    // The site's own address and the Referer of every request but the player's: host + "/".
    static String ref() {
        return host() + "/";
    }

    // search(), line 9473: the search form's address and its body.
    static String searchUrl() {
        return ref() + "index.php?do=search";
    }

    static String searchBody(String title) {
        return "do=search&subaction=search&search_start=0&full_search=1&result_from=1&story=" + Url.enc(title).replace("+", "%20")
            + "&titleonly=3&searchuser=&replyless=0&replylimit=0&searchdate=0&beforeafter=after&sortby=title&resorder=asc&showposts=0&catlist%5B%5D=10";
    }

    // Line 9348: the saved cookie gets a PHPSESSID in front when it has none; no saved cookie: the site wants a sign-in.
    static String cookie(String saved, String randomHex) {
        String c = saved == null ? "" : saved;
        return c.contains("PHPSESSID=") ? c : "PHPSESSID=" + randomHex + (c.isEmpty() ? "" : "; " + c);
    }

    // fancdnFillCookie (line 9993): the login form, the site's own error block, and the Set-Cookie lines kept as name -> value.
    static String loginForm(String login, String password) {
        return "login_name=" + Url.enc(login) + "&login_password=" + Url.enc(password) + "&login=submit";
    }

    private static final Pattern FORM_ERROR = Pattern.compile("<div class=\"berrors-inner\">[^<]*<b class=\"berrors-title\">[^<]*</b>[^<]*</div>");

    // The site's error block as text (the plugin shows its html), null when the page has none.
    static String formError(String body) {
        Matcher m = FORM_ERROR.matcher(body == null ? "" : body.replace("\n", ""));
        return m.find() ? m.group().replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").trim() : null;
    }

    // "name=value; Path=/": the first part's name and the text up to its next "=" (as the plugin's split does); "deleted" drops it.
    static void keepCookies(Map<String, String> values, List<String> setCookies) {
        for (String line : setCookies) {
            String[] parts = line.split(";", -1)[0].split("=", -1);
            if (parts[0].isEmpty()) continue;
            if (parts.length > 1 && parts[1].equals("deleted")) values.remove(parts[0]);
            else values.put(parts[0], parts.length > 1 ? parts[1] : "");
        }
    }

    // The jar as one Cookie text, without the session id; plain: also without the names that start with "__".
    static String cookieText(Map<String, String> values, boolean plain) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (e.getKey().equals("PHPSESSID") || plain && e.getKey().startsWith("__")) continue;
            out.add(e.getKey() + "=" + e.getValue());
        }
        return String.join("; ", out);
    }

    // One card of the site's search answer: year 0 when it names none.
    record Card(int year, String title, String orig, String link) {}

    private static final Pattern ITEM = Pattern.compile(
        "<div class=\"item-search-header\">\\s*<h2>\\s*<a ([^>]*)>([^<]*)</a>\\s*</h2>\\s*<div class=\"name-origin-search\">([^<]*)</div>");
    private static final Pattern HREF = Pattern.compile("href\\s*=\\s*([\"'])(.*?)\\1");
    private static final Pattern YEAR = Pattern.compile("^(.*)\\((\\d{4}\\s*)\\)$");

    private static String text(String html) { // jQuery .text(): the entities decoded
        return html.replace("&amp;", "&").replace("&quot;", "\"").replaceAll("&#0?39;", "'").replace("&lt;", "<").replace("&gt;", ">").trim();
    }

    // search() success + display() first map: the cards of the answer, in its order; empty: the answer had no card.
    static List<Card> cards(String page) {
        List<Card> out = new ArrayList<>();
        Matcher m = ITEM.matcher((page == null ? "" : page).replace("\n", ""));
        while (m.find()) {
            Matcher h = HREF.matcher(m.group(1));
            String orig = text(m.group(3));
            int year = 0;
            Matcher y = YEAR.matcher(orig);
            if (y.find()) {
                year = Integer.parseInt(y.group(2).trim());
                orig = y.group(1).trim();
            }
            out.add(new Card(year, text(m.group(2)), orig, h.find() ? h.group(2) : ""));
        }
        return out;
    }

    // component.normalizeTitle: AniLibria's is the same function.
    private static boolean any(List<String> strings, List<String> titles, boolean exact) {
        for (String t : titles) {
            if (t == null || t.isEmpty()) continue;
            for (String s : strings) {
                if (s == null || s.isEmpty()) continue;
                String a = AniLibriaRows.norm(s), b = AniLibriaRows.norm(t);
                if (exact ? a.equals(b) : a.contains(b)) return true;
            }
        }
        return false;
    }

    // display(): the card that is the title, or null (then every card is the list to choose from). year 0: unknown.
    static Card pick(List<Card> items, List<String> originals, String title, int year) {
        List<Card> cards = items;
        boolean sure = false;
        if (!cards.isEmpty()) {
            if (!originals.isEmpty()) {
                List<Card> tmp = new ArrayList<>();
                for (Card c : cards) if (any(List.of(c.orig(), c.title()), originals, false)) tmp.add(c);
                if (!tmp.isEmpty()) {
                    cards = tmp;
                    sure = true;
                }
            }
            if (!title.isEmpty()) {
                List<Card> tmp = new ArrayList<>();
                for (Card c : cards) if (any(List.of(c.title(), c.orig()), List.of(title), false)) tmp.add(c);
                if (!tmp.isEmpty()) {
                    cards = tmp;
                    sure = true;
                }
            }
            if (cards.size() > 1 && year > 0) {
                List<Card> tmp = new ArrayList<>();
                for (Card c : cards) if (c.year() == year) tmp.add(c);
                if (tmp.isEmpty()) for (Card c : cards) if (c.year() > 0 && c.year() > year - 2 && c.year() < year + 2) tmp.add(c);
                if (!tmp.isEmpty()) cards = tmp;
            }
        }
        if (cards.size() != 1 || !sure) return null;
        Card c = cards.get(0);
        if (year > 0 && c.year() > 0) sure = c.year() > year - 2 && c.year() < year + 2;
        if (sure) {
            sure = !originals.isEmpty() && any(List.of(c.orig(), c.title()), originals, true);
            sure |= !title.isEmpty() && any(List.of(c.title(), c.orig()), List.of(title), true);
        }
        return sure ? c : null;
    }

    // display(): every card is a line of the list (component.similars); the link is the key and opens it.
    static List<Online.Candidate> candidates(List<Card> items) {
        List<Online.Candidate> out = new ArrayList<>();
        for (Card c : items) {
            String year = c.year() > 0 ? String.valueOf(c.year()) : "";
            out.add(new Online.Candidate(c.title(), c.orig(), year, Similar.info(c.title(), c.orig(), 0, 0), Similar.key(c.link(), c.title(), year), "src", c.link()));
        }
        return out;
    }

    private static final Pattern PLAYER = Pattern.compile("<iframe +id=\"iframe-player\" +src=\" *(/movies/(\\d+)[^\"]*)\"");

    // getPage() success: the player's iframe src (with its kp), null when the page has none.
    record Player(String src, String kp) {}

    static Player player(String page) {
        Matcher m = PLAYER.matcher((page == null ? "" : page).replace("\n", ""));
        return m.find() ? new Player(m.group(1), m.group(2)) : null;
    }

    // The player's address: film.php?kp=<kp>, the token after the iframe src's "?" added.
    static String playerUrl(Player p) {
        String token = token(p);
        return ref() + "film.php?kp=" + p.kp() + (token.isEmpty() ? "" : "&" + token);
    }

    // What the plugin keeps as online_mod_fancdn_token (line 9517).
    static String token(Player p) {
        int pos = p.src().indexOf('?');
        return pos == -1 ? "" : p.src().substring(pos + 1);
    }

    // parse(): the answer is a non-empty array, else there is nothing.
    static JSONArray list(String body) {
        try {
            JSONArray a = new JSONArray(body == null ? "" : body.trim());
            return a.length() > 0 ? a : null;
        } catch (org.json.JSONException e) {
            return null;
        }
    }

    private static String str(JSONObject o, String k) {
        return o == null || o.isNull(k) ? "" : o.optString(k, "");
    }

    private static boolean has(JSONObject o, String k) { // JS truthy for the keys read here
        return o != null && !o.isNull(k) && !str(o, k).isEmpty() && !str(o, k).equals("0") && !str(o, k).equals("false");
    }

    private static String name(JSONObject t) { // t.title || t.comment || ''
        return has(t, "title") ? str(t, "title") : str(t, "comment");
    }

    // `for (k in object)`: the integer-like keys ascending, then the others as they came (FanSerials' reading of it).
    private static List<String> keys(JSONObject o) {
        List<String> all = new ArrayList<>();
        for (Iterator<String> it = o == null ? List.<String>of().iterator() : o.keys(); it.hasNext(); ) all.add(it.next());
        List<String> ints = new ArrayList<>();
        for (String k : all) if (k.matches("\\d{1,9}")) ints.add(k);
        ints.sort((a, b) -> Integer.compare(Integer.parseInt(a), Integer.parseInt(b)));
        for (String k : all) if (!k.matches("\\d{1,9}")) ints.add(k);
        return ints;
    }

    private static double num(String s) {
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    // filter(): the season numbers of the list, sorted by `a - b`.
    static List<String> seasons(JSONArray extract) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < extract.length(); i++) {
            JSONObject t = extract.optJSONObject(i);
            if (t != null && t.optJSONObject("folder") != null) for (String s : keys(t.optJSONObject("folder"))) if (!out.contains(s)) out.add(s);
        }
        out.sort((a, b) -> Double.isNaN(num(a)) || Double.isNaN(num(b)) ? 0 : Double.compare(num(a), num(b)));
        return out;
    }

    // filtred() with every voice of the season: the asked episode of the asked season, a row a voice (season/episode 0:
    // the first ones); an item with a file and no folder is a row of its own. The row's url is the file, page its
    // subtitles' text. select: the title shown (a film item without a name).
    static List<Online.Row> rows(JSONArray extract, int season, int episode, String film, String select) {
        List<Online.Row> rows = new ArrayList<>();
        if (extract == null) return rows;
        List<String> seasons = seasons(extract);
        String sNum = season > 0 ? String.valueOf(season) : seasons.isEmpty() ? "" : seasons.get(0);
        Map<String, String> voices = new LinkedHashMap<>(); // the season's voices by id, the first item's name
        for (int i = 0; i < extract.length(); i++) {
            JSONObject t = extract.optJSONObject(i);
            if (t != null && t.optJSONObject("folder") != null && t.optJSONObject("folder").has(sNum)) voices.putIfAbsent(str(t, "id"), name(t));
        }
        for (int i = 0; i < extract.length(); i++) {
            JSONObject data = extract.optJSONObject(i);
            if (data == null) continue;
            JSONObject folder = data.optJSONObject("folder");
            if (folder != null) {
                // v_info.id == data.id: an item without an id never matches (undefined == '' is false)
                if (data.isNull("id") || !data.has("id") || !voices.containsKey(str(data, "id"))) continue;
                JSONObject s = folder.optJSONObject(sNum);
                JSONObject eps = s == null ? null : s.optJSONObject("folder");
                String eNum = null;
                for (String k : keys(eps)) {
                    JSONObject e = eps.optJSONObject(k);
                    if (!has(e, "file")) continue;
                    if (episode > 0 ? k.equals(String.valueOf(episode)) : eNum == null) {
                        eNum = k;
                        rows.add(new Online.Row(NAME, film, voices.get(str(data, "id")), QUALITY, "", str(e, "file"), str(e, "subtitles"), Map.of()));
                    }
                }
            } else if (has(data, "file")) {
                String t = name(data).isEmpty() ? select : name(data);
                rows.add(new Online.Row(NAME, film, t, QUALITY, "", str(data, "file"), str(data, "subtitles"), Map.of()));
            }
        }
        return rows;
    }

    // component.parsePlaylist (line 20178): "[label]link or link,[label]{voice}link; ..." as items.
    record Item(String label, String voice, List<String> links) {}

    static List<Item> playlist(String str) {
        List<Item> pl = new ArrayList<>();
        if (str == null || !str.startsWith("[")) return pl;
        for (String raw : str.substring(1).split(", *\\[")) {
            String item = raw.trim();
            if (item.endsWith(",")) item = item.substring(0, item.length() - 1).trim();
            int end = item.indexOf(']');
            if (end < 0) continue;
            String label = item.substring(0, end).trim();
            if (end + 1 < item.length() && item.charAt(end + 1) == '{') {
                for (String vraw : item.substring(end + 2).split("; *\\{")) {
                    String v = vraw.trim();
                    if (v.endsWith(";")) v = v.substring(0, v.length() - 1).trim();
                    int vend = v.indexOf('}');
                    if (vend >= 0) pl.add(new Item(label, v.substring(0, vend).trim(), links(v.substring(vend + 1))));
                }
            } else {
                pl.add(new Item(label, null, links(item.substring(end + 1))));
            }
        }
        pl.removeIf(i -> i.links().isEmpty());
        return pl;
    }

    private static List<String> links(String s) {
        List<String> out = new ArrayList<>();
        for (String l : s.split(" or ")) if (!l.trim().isEmpty()) out.add(l.trim());
        return out;
    }

    // Utils.fixLinkProtocol(link, prefer_http, true).
    static String protocol(String link) {
        return Prefs.fix(link, Prefs.HTTP);
    }

    // A stream's link with its label and the height the sort goes by (NaN: none).
    record Quality(String label, double quality, String file) {}

    // The items' sort: quality descending, then label descending; a NaN quality falls through to the label, as in JS.
    // Insertion sort: the comparator is not transitive with NaN, which List.sort may reject.
    private static void sort(List<Quality> items) {
        for (int i = 1; i < items.size(); i++) {
            Quality x = items.get(i);
            int j = i - 1;
            while (j >= 0 && after(items.get(j), x)) {
                items.set(j + 1, items.get(j));
                j--;
            }
            items.set(j + 1, x);
        }
    }

    private static boolean after(Quality a, Quality b) { // the JS comparator(a, b) > 0 with a before b
        if (b.quality() > a.quality()) return true;
        if (b.quality() < a.quality()) return false;
        return b.label().compareTo(a.label()) > 0;
    }

    // extractItemsPlaylist(), line 9655.
    static List<Quality> playlistItems(String str) {
        List<Quality> out = new ArrayList<>();
        for (Item it : playlist(str)) {
            Matcher q = Pattern.compile("(\\d\\d\\d+)").matcher(it.label());
            out.add(new Quality(it.label(), q.find() ? Double.parseDouble(q.group(1)) : Double.NaN, protocol(it.links().get(0))));
        }
        sort(out);
        return out;
    }

    // extractItems(), line 9616: an HLS master's lines (every line that is no comment is one), the height from RESOLUTION,
    // a bigger number before the dot of the link's name (up to 4320) wins.
    static List<Quality> m3uItems(String master, String url) {
        List<Quality> out = new ArrayList<>();
        int height = 0;
        for (String raw : master == null ? new String[0] : master.split("\n")) {
            String line = raw.trim();
            if (line.startsWith("#")) {
                if (line.startsWith("#EXT-X-STREAM-INF")) {
                    Matcher r = Pattern.compile("\\bRESOLUTION=(\\d+)x(\\d+)\\b").matcher(line);
                    if (r.find()) height = Integer.parseInt(r.group(2));
                }
            } else if (!line.isEmpty()) {
                int q = height;
                Matcher alt = Pattern.compile("\\b(\\d\\d\\d+)\\.").matcher(line);
                if (alt.find()) {
                    long h = Long.parseLong(alt.group(1));
                    if (h > q && h <= 4320) q = (int) h;
                }
                out.add(new Quality(q > 0 ? q + "p" : QUALITY, q, Web.fix(line, url)));
                height = 0;
            }
        }
        sort(out);
        return out;
    }

    // The label -> file map of the items (a later item of a label replaces the file, the label keeps its place).
    static List<Online.Track> tracks(List<Quality> items) {
        Map<String, String> m = new LinkedHashMap<>();
        for (Quality q : items) m.put(q.label(), q.file());
        List<Online.Track> out = new ArrayList<>();
        m.forEach((l, f) -> out.add(new Online.Track(l, f)));
        return out;
    }

    // getStreamM3U(), line 9715: the manifest's suffix is cut, then the variant name /720xxx.m3u8 becomes /hlsxxx.m3u8.
    static String cut(String file) {
        return file.replaceFirst("\\.mp4:hls:manifest", "");
    }

    static String hls(String cut) {
        return cut.replaceFirst("/\\d\\d\\d+([^/]*\\.m3u8)$", "/hls$1");
    }

    // parseSubs(), line 9766: the subtitles' text as named files, a relative one against url.
    static List<Online.Track> subtitles(String str, String url) {
        List<Online.Track> out = new ArrayList<>();
        for (Item it : playlist(str)) out.add(new Online.Track(it.label(), Web.fix(protocol(it.links().get(0)), url)));
        return out;
    }
}
