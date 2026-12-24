package local.lampanative;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The anime film page's YummyAnime part, with no android.* (YaniOrderTest): plugin/yummyani.js read natively. Which YummyAnime
 * page an anime has (findYani), its recommendation rows and viewing order (yaniData, uniq, keyOf, orderItems, insideShow), the
 * note for a special that lives inside its show and the Shikimori ids of the order for Kodik. Line numbers are the plugin's.
 */
final class YaniOrder {
    private YaniOrder() {}

    static final String AI_TITLE = "AI recommendations · YummyAnime"; // l.25
    static final String USERS_TITLE = "Viewer recommendations · YummyAnime"; // l.26
    static final String BUTTON = "Watch order"; // l.444
    static final String SELECT_TITLE = "Watch order · YummyAnime"; // l.448

    /** A card of toCard (l.47): the list item with the ids toCard also keeps; tmdb is its find once known (searched: known, null: none, l.175). */
    static final class Entry {
        final Yani.Item item;
        final int id, kp;
        final String kind, rel, poster;
        volatile Yani.Hit tmdb; // written by the finds that outlast the page's wait
        volatile boolean searched;

        Entry(Yani.Item item, int id, int kp, String kind, String rel) {
            this(item, id, kp, kind, rel, "");
        }

        Entry(Yani.Item item, int id, int kp, String kind, String rel, String poster) {
            this.item = item;
            this.id = id;
            this.kp = kp;
            this.kind = kind;
            this.rel = rel;
            this.poster = poster;
        }
    }

    static String posterOf(JSONObject a) {
        JSONObject p = a == null ? null : a.optJSONObject("poster");
        if (p == null) return "";
        for (String k : new String[] {"medium", "big", "small", "fullsize"}) {
            String u = p.isNull(k) ? "" : p.optString(k).trim();
            if (!u.isEmpty()) return u.startsWith("//") ? "https:" + u : u;
        }
        return "";
    }

    static Entry entry(JSONObject a) {
        JSONObject ids = a.optJSONObject("remote_ids"), type = a.optJSONObject("type"), data = a.optJSONObject("data");
        return new Entry(Yani.item(a), a.optInt("anime_id"), ids == null ? 0 : ids.optInt("kp_id"),
            type == null || type.isNull("name") ? "" : type.optString("name"), data == null || data.isNull("text") ? "" : data.optString("text"),
            posterOf(a));
    }

    // l.197: seasons are separate yani pages but one Lampa card
    static String keyOf(Entry c) {
        Yani.Hit t = c.tmdb;
        return t != null ? t.method() + t.id() : c.kp > 0 ? "kp" + c.kp : "y" + c.id;
    }

    // l.202: drops a card when any of its ids was already seen or belongs to this page
    static List<Entry> uniq(List<Entry> cards, List<String> skip) {
        Set<String> seen = new HashSet<>(skip);
        List<Entry> out = new ArrayList<>();
        for (Entry c : cards) {
            List<String> keys = new ArrayList<>(List.of(keyOf(c), "y" + c.id));
            if (c.kp > 0) keys.add("kp" + c.kp);
            if (keys.stream().anyMatch(seen::contains)) continue;
            seen.addAll(keys);
            out.add(c);
        }
        return out;
    }

    // l.233: a special/OVA/ONA that TMDB keeps inside its show (pageKey null: no page asked)
    static boolean insideShow(Entry c, String pageKey) {
        String t = c.item.type();
        Yani.Hit h = c.tmdb;
        return h != null && h.method().equals("tv") && !t.equals("tv") && !t.equals("movie")
            && (h.loose() || pageKey == null || keyOf(c).equals(pageKey));
    }

    /** A Select item of the order (l.222-227). */
    record Line(String title, String subtitle, boolean selected, Entry card) {}

    // JS prints 8.5 as "8.5" and 8 as "8"
    private static String vote(int score) {
        return score % 10 == 0 ? String.valueOf(score / 10) : score / 10 + "." + score % 10;
    }

    // YummyAnime sends data.text (rel) in Russian even with Lang: en; translate common phrases when the UI is English (the other languages keep it) and drop untranslated Cyrillic.
    private static final java.util.regex.Pattern AFTER_EP = java.util.regex.Pattern.compile("после\\s+(\\d+)(?:-й)?\\s+серии", java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);
    private static final java.util.regex.Pattern SEASON_N = java.util.regex.Pattern.compile("(\\d+)(?:-й)?\\s+сезон", java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);
    private static final java.util.regex.Pattern CYRILLIC = java.util.regex.Pattern.compile("[А-Яа-яЁё]");

    static String relText(String s) {
        if (s == null || s.isEmpty() || !Lang.en()) return s == null ? "" : s;
        String low = s.trim().toLowerCase(Locale.ROOT);
        String hit = switch (low) {
            case "адаптация манги" -> "manga adaptation";
            case "адаптация ранобэ" -> "light novel adaptation";
            case "адаптация игры" -> "game adaptation";
            case "оригинал" -> "original";
            case "дополнение" -> "extra";
            case "продолжение", "сиквел" -> "sequel";
            case "приквел", "предыстория" -> "prequel";
            case "ответвление", "ответвление сюжета", "spinoff (ответвление сюжета)" -> "spin-off";
            case "альтернативная история" -> "alternate story";
            case "альтернативная версия" -> "alternate version";
            case "компиляция", "компиляция сцен" -> "recap";
            case "спешл", "спецвыпуск" -> "special";
            default -> null;
        };
        if (hit != null) return hit;
        java.util.regex.Matcher m = AFTER_EP.matcher(low);
        if (m.matches()) return "after ep. " + m.group(1);
        m = SEASON_N.matcher(low);
        if (m.matches()) return "season " + m.group(1);
        return CYRILLIC.matcher(s).find() ? "" : s;
    }

    // l.217
    static List<Line> orderItems(List<Entry> order, int currentId, String pageKey) {
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < order.size(); i++) {
            Entry c = order.get(i);
            List<String> parts = new ArrayList<>();
            for (String s : new String[] {c.kind, relText(c.rel), c.item.year() == 0 ? "" : String.valueOf(c.item.year())}) if (!s.isEmpty()) parts.add(s);
            String info = String.join(", ", parts);
            if (c.item.score() > 0) info += " · ★ " + vote(c.item.score());
            if (insideShow(c, pageKey)) info += " · " + Lang.t("in Lampa — inside the series");
            out.add(new Line((i + 1) + ". " + c.item.title(), info, c.id == currentId, c));
        }
        return out;
    }

    // The owner's call (2026-12-06), not in yummyani.js: the "OVA" row of the seasons list is this order with only the parts TMDB
    // keeps inside this show (its own tv id, or no separate TMDB card at all — e.g. Episode 0 specials), main seasons (tv) and movies left out.
    static List<Line> ovas(List<Line> order, int tmdbId) {
        List<Line> out = new ArrayList<>();
        for (Line l : order) {
            String t = l.card().item.type();
            if (t.equals("tv") || t.equals("movie")) continue;
            Yani.Hit h = l.card().tmdb;
            if (h == null || h.method().equals("tv") && h.id() == tmdbId) out.add(l);
        }
        return out;
    }

    private static final java.util.regex.Pattern EXPLICIT_SEASON = java.util.regex.Pattern.compile(
        "(?:season\\s+(\\d+)|(\\d+)(?:st|nd|rd|th)\\s+season|(\\d+)(?:-й)?\\s+сезон|сезон\\s+(\\d+))",
        java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);
    private static final java.util.regex.Pattern SAME_SEASON_PART = java.util.regex.Pattern.compile(
        "(?:\\b(?:part|cour)\\s*\\d+|\\bчасть\\s*\\d+|\\d+\\s*часть)",
        java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);

    private static int explicitSeason(Entry e) {
        for (String s : new String[] {e.item.title(), e.rel}) {
            if (s == null || s.isEmpty()) continue;
            java.util.regex.Matcher m = EXPLICIT_SEASON.matcher(s);
            if (m.find()) {
                for (int g = 1; g <= m.groupCount(); g++) if (m.group(g) != null) return Integer.parseInt(m.group(g));
            }
        }
        return 0;
    }

    // Which TMDB season of this show a "tv" entry in the viewing order belongs to, so Watch order opens Episodes on that season.
    static int seasonOf(List<Line> order, Entry target, List<Film.Season> seasons, int tmdbId) {
        int cur = 0;
        for (Line l : order) {
            Entry e = l.card();
            if (!e.item.type().equals("tv")) continue;
            Yani.Hit h = e.tmdb;
            if (h != null && (!h.method().equals("tv") || h.id() != tmdbId)) continue;
            int n = explicitSeason(e);
            if (n > 0) cur = n;
            else if (cur == 0) cur = 1;
            else if (!SAME_SEASON_PART.matcher(e.item.title()).find()) cur++;
            if (e == target) break;
        }
        if (cur <= 0) cur = 1;
        if (seasons == null || seasons.isEmpty()) return cur;
        for (Film.Season s : seasons) if (s.number() == cur) return cur;
        return cur > seasons.get(seasons.size() - 1).number() ? seasons.get(seasons.size() - 1).number() : seasons.get(0).number();
    }

    /** One row of the Watch order sheet: season > 0 is a (possibly merged) TV season block of this show; season == 0 is a single entry. */
    record OrderRow(String title, String subtitle, boolean selected, int season, Entry card) {}

    private static boolean sameShowTv(Line l, String pageKey) {
        Entry e = l.card();
        return e.item.type().equals("tv") && (l.selected() || keyOf(e).equals(pageKey));
    }

    // Strips the show's own title prefix from an OVA/special name ("Mushoku Tensei - Eris..." -> "Eris..."), keeping it if nothing meaningful remains.
    static String shortTitle(String title, String showName) {
        if (title == null || title.isEmpty() || showName == null || showName.isEmpty()) return title == null ? "" : title;
        String base = showName.trim();
        int colon = base.indexOf(':');
        String[] prefixes = colon >= 4 ? new String[] {base, base.substring(0, colon).trim()} : new String[] {base};
        String low = title.toLowerCase(Locale.ROOT);
        for (String p : prefixes) {
            if (p.length() < 3) continue;
            String pl = p.toLowerCase(Locale.ROOT);
            if (!low.startsWith(pl)) continue;
            int at = p.length();
            if (at < title.length() && Character.isLetterOrDigit(title.charAt(at))) continue;
            while (at < title.length() && " \t:-–—/·.,".indexOf(title.charAt(at)) >= 0) at++;
            String rest = title.substring(at).trim();
            if (rest.length() >= 2) return rest;
        }
        return title;
    }

    // Consecutive TV seasons of this show with no OVA/movie/other title between them merge into one row ("Season 1", "Seasons 2–3").
    static List<OrderRow> viewOrder(List<Line> order, List<Film.Season> seasons, int tmdbId, String pageKey, String showName) {
        List<OrderRow> out = new ArrayList<>();
        boolean canMerge = seasons != null && !seasons.isEmpty();
        int i = 0, num = 1;
        while (i < order.size()) {
            Line l = order.get(i);
            if (canMerge && sameShowTv(l, pageKey)) {
                int from = seasonOf(order, l.card(), seasons, tmdbId);
                int to = from;
                boolean sel = l.selected();
                int yMin = l.card().item.year(), yMax = yMin;
                int score = l.card().item.score();
                String kind = l.card().kind;
                int j = i + 1;
                while (j < order.size() && sameShowTv(order.get(j), pageKey)) {
                    Line next = order.get(j);
                    int sn = seasonOf(order, next.card(), seasons, tmdbId);
                    if (sn < from) from = sn;
                    if (sn > to) to = sn;
                    if (next.selected()) sel = true;
                    int yr = next.card().item.year();
                    if (yr > 0) {
                        if (yMin == 0 || yr < yMin) yMin = yr;
                        if (yr > yMax) yMax = yr;
                    }
                    if (score == 0) score = next.card().item.score();
                    j++;
                }
                String label = from == to ? Lang.t("Season ") + from : Lang.t("Seasons ") + from + "–" + to;
                List<String> parts = new ArrayList<>();
                if (!kind.isEmpty()) parts.add(kind);
                if (yMin > 0) parts.add(yMin == yMax ? String.valueOf(yMin) : yMin + "–" + yMax);
                String info = String.join(", ", parts);
                if (score > 0) info += (info.isEmpty() ? "" : " · ") + "★ " + vote(score);
                out.add(new OrderRow((num++) + ". " + label, info, sel, from, l.card()));
                i = j;
            } else {
                out.add(new OrderRow((num++) + ". " + shortTitle(l.card().item.title(), showName), l.subtitle(), l.selected(), 0, l.card()));
                i++;
            }
        }
        return out;
    }

    // Meta line for an OVA row in Episodes: "★ 7.2 • 2003 • Special • extra".
    static String ovaMeta(Entry c) {
        List<String> parts = new ArrayList<>();
        if (c.item.score() > 0) parts.add("★ " + vote(c.item.score()));
        if (c.item.year() > 0) parts.add(String.valueOf(c.item.year()));
        if (!c.kind.isEmpty()) parts.add(c.kind);
        String rel = relText(c.rel);
        if (!rel.isEmpty()) parts.add(rel);
        return String.join(" • ", parts);
    }

    // ---- the note of a special (specialNote, l.239-259) ----

    static String noteUrl(String animeUrl) {
        return Yani.recordUrl(animeUrl);
    }

    static String seasonZeroUrl(int tmdbId) { // l.248
        return Workerless.API + "tv/" + tmdbId + "/season/0?language=en&api_key=" + Workerless.key();
    }

    static String note(String name, int episode) {
        String at = "«" + name + "» — ";
        switch (Lang.code) {
            case "ru": return at + "в Lampa нет отдельной карточки. Ищи в сериале: «Спецвыпуски» (сезон 0)" + (episode > 0 ? ", серия " + episode : "");
            case "uk": return at + "у Lampa немає окремої картки. Шукай у серіалі: «Спецвипуски» (сезон 0)" + (episode > 0 ? ", серія " + episode : "");
            case "be": return at + "у Lampa няма асобнай карткі. Шукай у серыяле: «Спецвыпускі» (сезон 0)" + (episode > 0 ? ", серыя " + episode : "");
            default:
        }
        return "\"" + name + "\" has no separate card. Look inside the series: Specials (season 0)" + (episode > 0 ? ", episode " + episode : "");
    }

    // l.246-255: the episode of season 0 named like the entry (names of 8 letters or more), else the only one aired in its year; 0 none
    static int specialEpisode(JSONObject record, String name, JSONObject season0, int year) {
        List<String> titles = new ArrayList<>();
        JSONArray other = record == null ? null : record.optJSONArray("other_titles");
        for (int i = 0; other != null && i < other.length(); i++) titles.add(other.optString(i));
        titles.add(name);
        String all = String.join(" | ", titles).toLowerCase(Locale.ROOT);
        JSONArray eps = season0 == null ? null : season0.optJSONArray("episodes");
        int hit = 0, sameYear = 0, count = 0;
        for (int i = 0; eps != null && i < eps.length(); i++) {
            JSONObject e = eps.optJSONObject(i);
            if (e == null) continue;
            String n = e.isNull("name") ? "" : e.optString("name");
            if (hit == 0 && n.length() >= 8 && all.contains(n.toLowerCase(Locale.ROOT))) hit = e.optInt("episode_number");
            String d = e.isNull("air_date") ? "" : e.optString("air_date");
            if (d.length() >= 4 && d.substring(0, 4).matches("\\d{4}") && Integer.parseInt(d.substring(0, 4)) == year) {
                count++;
                if (count == 1) sameYear = e.optInt("episode_number");
            }
        }
        return hit != 0 ? hit : count == 1 ? sameYear : 0;
    }

    // ---- which YummyAnime page an anime has (findYani, l.262-349) ----

    /** What the page's movie gives findYani: type "tv"/"movie", year, genre 16, original_language, the KP id (0 none), the titles it is known by. */
    record Movie(String type, int year, boolean animation, String language, int kp, String shown, String original, List<String> names) {}

    // l.262
    static boolean looksAnime(Movie m) {
        return m.animation() && List.of("ja", "zh", "ko").contains(m.language());
    }

    private static String norm(String t) { // l.286
        return t == null ? "" : t.toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("[^a-zа-я0-9\\u3040-\\u30ff\\u4e00-\\u9fff]+", "");
    }

    // l.296: 2 = same name, 1 = one name starts the other, 0 = other anime
    private static int score(List<String> titles, List<String> names) {
        int best = 0;
        for (String title : titles) {
            String t = norm(title);
            if (t.length() < 3) continue;
            for (String n : names) {
                if (n.equals(t)) best = 2;
                else if (best < 1 && (n.startsWith(t) || t.startsWith(n))) best = 1;
            }
        }
        return best;
    }

    private static JSONArray response(Yani.Fetch f, String url) { // get (l.31): null is its error
        try {
            return new JSONObject(f.get(url)).optJSONArray("response");
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    private static JSONObject record(Yani.Fetch f, String animeUrl) {
        try {
            return new JSONObject(f.get(Yani.recordUrl(animeUrl))).optJSONObject("response");
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    static String kpUrl(int kp) {
        return "/anime?limit=1&kp_ids=" + kp; // l.273
    }

    static String searchUrl(String q) {
        return "/search?limit=10&q=" + Url.enc(q).replace("+", "%20"); // l.310
    }

    /** The anime_url of the anime on YummyAnime, null when it is not there. */
    static String findYani(Movie mv, Yani.Fetch f) {
        if (!mv.animation()) return null; // l.270
        if (mv.kp() > 0) {
            JSONArray list = response(f, kpUrl(mv.kp()));
            if (list != null && list.length() > 0 && list.optJSONObject(0) != null && !list.optJSONObject(0).optString("anime_url").isEmpty()) {
                return list.optJSONObject(0).optString("anime_url");
            }
        }
        if (!looksAnime(mv)) return null;
        boolean tv = mv.type().equals("tv");
        List<String> names = new ArrayList<>();
        for (String n : mv.names()) if (norm(n).length() >= 3) names.add(norm(n));
        List<String> queries = new ArrayList<>();
        for (String q : new String[] {mv.shown(), mv.original()}) if (q != null && !q.isEmpty()) queries.add(q);
        for (String q : queries) {
            JSONArray list = response(f, searchUrl(q));
            if (list == null) continue;
            List<Yani.Item> near = new ArrayList<>();
            for (int i = 0; i < list.length() && near.size() < 5; i++) {
                if (list.optJSONObject(i) == null) continue;
                Yani.Item a = Yani.item(list.optJSONObject(i));
                if (Math.abs(a.year() - mv.year()) <= 1) near.add(a);
            }
            if (near.isEmpty()) continue;
            int[] scores = new int[near.size()];
            int top = 0;
            for (int k = 0; k < near.size(); k++) {
                Yani.Item a = near.get(k);
                int own = score(List.of(a.title()), names);
                if (own != 2) { // search results carry only the Russian title (l.330)
                    JSONObject full = record(f, a.url());
                    if (full != null) {
                        List<String> ts = new ArrayList<>(List.of(full.optString("title")));
                        JSONArray other = full.optJSONArray("other_titles");
                        for (int i = 0; other != null && i < other.length(); i++) ts.add(other.optString(i));
                        own = Math.max(own, score(ts, names));
                    }
                }
                scores[k] = own;
                top = Math.max(top, own);
            }
            if (top == 0) continue;
            Yani.Item first = null;
            for (int k = 0; k < near.size(); k++) {
                if (scores[k] != top) continue;
                Yani.Item a = near.get(k);
                if (first == null) first = a;
                if ((!a.type().isEmpty() && !a.type().equals("movie")) == tv && a.year() == mv.year()) return a.url();
            }
            return first.url();
        }
        return null;
    }

    // ---- the page's data (yaniData, l.352-394) ----

    /** What the film page takes: the lines of the order, the two rows, the order's urls and the page's Shikimori id (l.374-381). */
    record Data(List<Line> order, List<Entry> ai, List<Entry> users, List<String> urls, List<String> shikimori, String pageKey) {}

    /** Gives the entries their TMDB find (enrich, l.166), waiting at most as long as the host allows (l.385-386). */
    interface Enricher {
        void run(List<Entry> all);
    }

    static String recsUrl(int animeId, boolean ai) {
        return "/anime/" + animeId + "/recommendations?from_ai=" + ai; // l.364
    }

    // null: the anime is not on YummyAnime
    static Data data(String pageKey, String url, Movie mv, Yani.Fetch f, Enricher enrich) {
        String u = url != null && !url.isEmpty() ? url : findYani(mv, f);
        if (u == null || u.isEmpty()) return null;
        JSONObject anime = record(f, u);
        if (anime == null) return null;
        JSONArray vo = anime.optJSONArray("viewing_order");
        List<Entry> order = new ArrayList<>();
        for (int i = 0; vo != null && vo.length() > 1 && i < vo.length(); i++) if (vo.optJSONObject(i) != null) order.add(entry(vo.optJSONObject(i)));
        int id = anime.optInt("anime_id");
        List<List<Entry>> lists = new ArrayList<>();
        for (boolean ai : new boolean[] {true, false}) {
            JSONArray recs = response(f, recsUrl(id, ai));
            List<Entry> l = new ArrayList<>();
            for (int i = 0; recs != null && i < recs.length(); i++) if (recs.optJSONObject(i) != null) l.add(entry(recs.optJSONObject(i)));
            lists.add(l);
        }
        List<Entry> all = new ArrayList<>(order);
        all.addAll(lists.get(0));
        all.addAll(lists.get(1));
        enrich.run(all);
        JSONObject ids = anime.optJSONObject("remote_ids");
        List<String> self = new ArrayList<>(List.of(pageKey, "y" + id));
        if (ids != null && ids.optInt("kp_id") > 0) self.add("kp" + ids.optInt("kp_id"));
        List<String> urls = new ArrayList<>();
        for (Entry c : order) urls.add(c.item.url());
        return new Data(order.isEmpty() ? List.of() : orderItems(order, id, pageKey), uniq(lists.get(0), self), uniq(lists.get(1), self), urls,
            ids != null && ids.optInt("shikimori_id") != 0 ? List.of(String.valueOf(ids.optInt("shikimori_id"))) : List.of(), pageKey);
    }

    // The owner's call (2026-12-10), not in online_mod.js (mergeParts glues the whole order): Kodik joins only the parts with
    // this page's TMDB key into one show's seasons; a part that is a film or a show of its own on TMDB stays apart.
    static List<String> sameShow(Data d) {
        List<String> out = new ArrayList<>();
        for (Line l : d.order()) if (keyOf(l.card()).equals(d.pageKey())) out.add(l.card().item.url());
        return out;
    }

    // The parts Kodik may open in place of a picked one it lacks (its neighbours in the order): this show's parts when the pick
    // is one of them, else the pick alone (a film or another show has no neighbour to stand in for it).
    static List<String> around(Data d, String url) {
        List<String> same = sameShow(d);
        return same.contains(url) ? same : List.of(url);
    }

    // ---- the Shikimori ids of the order for Kodik (shikimoriIds, l.620-663) ----

    /** The ids by position in the order (0: unknown), the parts' records read 4 at a time for at most waitMs; no urls: the page's own ids. */
    static long[] shikimoriIds(List<String> urls, List<String> own, Yani.Fetch f, long waitMs) {
        if (urls.isEmpty()) {
            List<Long> out = new ArrayList<>();
            for (String s : own) {
                long id = s.matches("\\d+") ? Long.parseLong(s) : 0;
                if (id != 0 && !out.contains(id)) out.add(id);
            }
            return out.stream().mapToLong(Long::longValue).toArray();
        }
        long[] ids = new long[urls.size()];
        ExecutorService pool = Executors.newFixedThreadPool(4);
        for (int i = 0; i < urls.size(); i++) {
            int at = i;
            pool.execute(() -> {
                JSONObject r = record(f, urls.get(at));
                JSONObject remote = r == null ? null : r.optJSONObject("remote_ids");
                if (remote != null) ids[at] = remote.optLong("shikimori_id");
            });
        }
        pool.shutdown();
        try {
            pool.awaitTermination(waitMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return ids.clone(); // what is known at the deadline; the rest of the reads end on their own
    }
}
