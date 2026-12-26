package local.lampanative;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The pure part of Naruto Based (online_mod.js narutobased, lines 18198-19248): the site's requests, the catalog's
 * series and episodes as candidates, a series' seasons, languages and episodes as rows, and the player answer's
 * qualities. The app's language for the plugin's `russian()` is Russian (the plugin's own default), its labels English.
 */
final class NarutoBasedRows {
    private NarutoBasedRows() {}

    static final String NAME = "Naruto Based";
    static final String SITE = "https://anime.home.kopenkin.tech"; // line 18206, the setting's default

    // online_mod_narutobased_site: no trailing slashes; empty: the default.
    static String site() {
        String s = Prefs.text("narutobased_site").replaceAll("/+$", "");
        return s.isEmpty() ? SITE : s;
    }
    static final String JINA = "https://r.jina.ai/"; // line 18778, online_mod_narutobased_quality_proxy's default
    static final String QUALITY = "auto";
    static final String DOWN = "Naruto Based doesn't answer";
    static final String NO_SOURCES = "No playable sources for this episode"; // online_mod_no_sources
    private static final String DUB = "Dub", SUB = "Subtitles", EPISODE = "Episode"; // online_mod_dub / _sub / _episode
    private static final List<String> SOURCES = List.of("4", "14", "26", "44", "5"); // playableMirror

    // encodeURIComponent.
    static String enc(String s) {
        return Url.enc(s).replace("+", "%20").replace("%7E", "~").replace("%21", "!").replace("%27", "'").replace("%28", "(").replace("%29", ")");
    }

    static String catalogUrl(String query) {
        return site() + "/api/catalog?page=1&q=" + enc(query);
    }

    static String seriesUrl(String slug) {
        return site() + "/api/series/" + enc(slug);
    }

    static String playUrl(JSONObject episode, String language) { // line 18253
        return site() + "/api/lampa/play/" + enc(str(episode, "slug")) + "?language=" + enc(language);
    }

    // The proxied address of a quality request that failed (line 18778): online_mod_narutobased_quality_proxy (JINA unless
    // set) with the request's, in its {url} when it has one; "" with no proxy set: the request just fails.
    static String proxied(String url) {
        String proxy = Prefs.text("narutobased_quality_proxy", JINA);
        if (proxy.isEmpty()) return "";
        return proxy.contains("{url}") ? proxy.replace("{url}", enc(url)) : proxy + enc(url);
    }

    // payloadOf(): the answer's data, or the answer itself; null for {"ok": false}.
    static JSONObject payload(JSONObject json) {
        if (json == null || json.has("ok") && !json.isNull("ok") && !json.optBoolean("ok", true)) return null;
        return json.optJSONObject("data") != null ? json.optJSONObject("data") : json;
    }

    // parseJsonText(): the text from the first "{" to the last "}" (the proxy wraps the answer); throws when there is none.
    static JSONObject jsonText(String text) throws JSONException {
        String s = text == null ? "" : text;
        int start = s.indexOf('{'), end = s.lastIndexOf('}');
        if (start == -1 || end == -1 || end < start) throw new JSONException("No JSON in response");
        return new JSONObject(s.substring(start, end + 1));
    }

    private static String str(JSONObject o, String k) { // a JSON null or a missing key is the empty text (JS falsy)
        return o == null || o.isNull(k) ? "" : o.optString(k, "");
    }

    private static boolean russian() {
        return true;
    }

    private static String first(String... v) {
        for (String s : v) if (!s.isEmpty()) return s;
        return "";
    }

    static String language(String l) { // languageLabel
        return l.equals("dub") ? DUB : l.equals("sub") ? SUB : l;
    }

    static String seriesName(JSONObject s, String select) {
        return first(russian() ? str(s, "titleRussian") : "", str(s, "titleEnglish"), str(s, "titleRomaji"), str(s, "title"), select);
    }

    private static String showName(JSONObject e, String select) {
        return first(russian() ? str(e, "showTitleRussian") : "", str(e, "showTitleEnglish"), str(e, "showTitleRomaji"), str(e, "showTitle"), select);
    }

    static String episodeTitle(JSONObject e, String select) { // episodeDisplayTitle
        String number = e.isNull("episodeNumber") ? null : e.optString("episodeNumber");
        return showName(e, select) + (number != null ? " · " + Lang.t(EPISODE) + " " + number : "") + (str(e, "title").isEmpty() ? "" : " — " + str(e, "title"));
    }

    // playableMirror(): a token that is not all stars, from one of the playable sources.
    private static boolean playable(JSONObject m) {
        String token = str(m, "token");
        return !token.isEmpty() && !token.matches("^\\*+$") && SOURCES.contains(str(m, "sourceCode"));
    }

    private static List<JSONObject> mirrors(JSONObject episode) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray a = episode.optJSONArray("mirrors");
        for (int i = 0; a != null && i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
        return out;
    }

    private static boolean hasSource(JSONObject episode) {
        return mirrors(episode).stream().anyMatch(NarutoBasedRows::playable);
    }

    static List<String> languages(JSONObject episode) { // languagesOf
        List<String> out = new ArrayList<>();
        for (JSONObject m : mirrors(episode)) if (playable(m) && !str(m, "language").isEmpty() && !out.contains(str(m, "language"))) out.add(str(m, "language"));
        return out;
    }

    // inSeason(): no season: yes; the season's slug or one of its aliases is the episode's (=== : a missing one equals a missing one).
    private static boolean inSeason(JSONObject episode, JSONObject season) {
        if (season == null) return true;
        Object slug = episode.opt("seasonSlug");
        if (Objects.equals(slug, season.opt("slug"))) return true;
        JSONArray aliases = season.optJSONArray("aliases");
        for (int i = 0; aliases != null && i < aliases.length(); i++) if (Objects.equals(aliases.opt(i), slug)) return true;
        return false;
    }

    // normalizeEpisodes(): the payload's episodes, one a slug.
    private static List<JSONObject> episodes(JSONObject payload) {
        List<JSONObject> out = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        JSONArray a = payload.optJSONArray("episodes");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject e = a.optJSONObject(i);
            if (e != null && !seen.contains(String.valueOf(e.opt("slug")))) {
                seen.add(String.valueOf(e.opt("slug")));
                out.add(e);
            }
        }
        return out;
    }

    // buildSeasons(): the series' seasons that have an episode with a playable source.
    static List<JSONObject> seasons(JSONObject payload) {
        List<JSONObject> out = new ArrayList<>();
        JSONObject series = payload.optJSONObject("series");
        JSONArray all = series == null ? null : series.optJSONArray("seasons");
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject s = all.optJSONObject(i);
            if (s != null && episodes(payload).stream().anyMatch(e -> inSeason(e, s) && hasSource(e))) out.add(s);
        }
        return out;
    }

    // getSeries(): the answer holds a series, episodes, and a season with a playable one; null otherwise (nothing found).
    static JSONObject series(JSONObject json) {
        JSONObject p = payload(json);
        if (p == null || p.optJSONObject("series") == null || p.optJSONArray("episodes") == null || p.optJSONArray("episodes").length() == 0) return null;
        return seasons(p).isEmpty() ? null : p;
    }

    private static boolean digits(String s) {
        return s.matches("\\d+");
    }

    // episodeQuery(): the player's own parameters, which make the site replace an ending music; none without both.
    private static String episodeQuery(String malId, String episode) {
        return malId.isEmpty() || episode.isEmpty() ? "" : "&malId=" + enc(malId) + "&episode=" + enc(episode);
    }

    // basedUrl(): the player's address with the mirrors' tokens, one source a distinct pair; "" without a mirror.
    static String basedUrl(List<JSONObject> mirrors, String malId, String episode) {
        List<String> seen = new ArrayList<>(), query = new ArrayList<>();
        for (JSONObject m : mirrors) {
            if (str(m, "sourceCode").isEmpty() || str(m, "sourceCode").equals("0")) continue;
            String key = str(m, "sourceCode") + ":" + (m.isNull("token") ? "null" : m.optString("token"));
            if (seen.contains(key)) continue;
            seen.add(key);
            query.add("source=" + enc(key));
        }
        return query.isEmpty() ? "" : site() + "/api/player/based?" + String.join("&", query) + episodeQuery(malId, episode);
    }

    // The anime id a row's player address carries (malId=), for the skip marks; "" none.
    static String malId(String based) {
        Matcher m = Pattern.compile("[&?]malId=([^&]*)").matcher(based == null ? "" : based);
        return m.find() ? Url.dec(m.group(1)) : "";
    }

    // The entry's own episode number beside it (episode=), 0 none.
    static int malEpisode(String based) {
        Matcher m = Pattern.compile("[&?]episode=(\\d+)").matcher(based == null ? "" : based);
        return m.find() ? lead(m.group(1)) : 0;
    }

    private static Online.Row row(JSONObject e, String language, String title) {
        List<JSONObject> own = new ArrayList<>();
        for (JSONObject m : mirrors(e)) if (playable(m) && language.equals(str(m, "language"))) own.add(m);
        return new Online.Row(NAME, title, language(language), QUALITY, "", playUrl(e, language), basedUrl(own, str(e, "malId"), str(e, "episodeNumber")), Map.of());
    }

    // playEpisodeDirect(): the languages of one episode, a row each.
    static List<Online.Row> episodeRows(JSONObject e, String film) {
        List<Online.Row> rows = new ArrayList<>();
        for (String l : languages(e)) rows.add(row(e, l, film));
        return rows;
    }

    // filtred(): the asked season's (the n-th of the playable ones; 0: the first) episodes that have the language,
    // one a number, by number; the asked episode (0: the first) gives a row a language it has.
    static List<Online.Row> rows(JSONObject payload, int season, int episode, String film) {
        List<Online.Row> rows = new ArrayList<>();
        List<JSONObject> seasons = seasons(payload);
        if (seasons.isEmpty() || season > seasons.size()) return rows;
        JSONObject s = seasons.get(Math.max(season, 1) - 1);
        List<String> languages = new ArrayList<>();
        for (JSONObject e : episodes(payload)) if (inSeason(e, s)) for (String l : languages(e)) if (!languages.contains(l)) languages.add(l);
        if (languages.isEmpty()) languages.add("sub");
        List<JSONObject> list = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (JSONObject e : episodes(payload)) {
            if (!inSeason(e, s) || !hasSource(e) || seen.contains(str(e, "episodeNumber"))) continue;
            seen.add(str(e, "episodeNumber"));
            list.add(e);
        }
        for (int i = 1; i < list.size(); i++) { // by parseInt(episode): a number that is none compares equal to all (V8), so not List.sort
            JSONObject x = list.get(i);
            int j = i - 1;
            while (j >= 0 && cmp(list.get(j), x) > 0) {
                list.set(j + 1, list.get(j));
                j--;
            }
            list.set(j + 1, x);
        }
        if (list.isEmpty()) return rows;
        JSONObject e = null;
        for (JSONObject c : list) if (episode > 0 ? str(c, "episodeNumber").equals(String.valueOf(episode)) : e == null) e = c;
        if (e == null) return rows;
        for (String l : languages) if (languages(e).contains(l)) rows.add(row(e, l, film));
        return rows;
    }

    // The series' list as the watch places it (filtred()'s watch_info): a site season is one MAL entry, numbered from 1, so
    // its part is placed by arm's TMDB season (watch.nbParts, watch.armed); without a MAL id a row is never placed by it.
    static Map<Integer, List<WatchPlaceRow.Elt>> elements(JSONObject payload) {
        List<JSONObject> seasons = seasons(payload), all = episodes(payload);
        List<WatchPlace.NbEpisode> ordered = new ArrayList<>();
        for (JSONObject s : seasons) for (JSONObject e : all) if (inSeason(e, s)) ordered.add(new WatchPlace.NbEpisode(str(e, "malId"), str(e, "episodeNumber")));
        Map<String, WatchPlace.Part> parts = WatchPlace.nbParts(ordered);
        Map<Integer, List<WatchPlaceRow.Elt>> by = new LinkedHashMap<>();
        for (int i = 0; i < seasons.size(); i++) {
            List<WatchPlaceRow.Elt> list = new ArrayList<>();
            for (JSONObject e : all) {
                if (!inSeason(e, seasons.get(i)) || !hasSource(e) || !digits(str(e, "episodeNumber"))) continue;
                WatchPlaceRow.Elt el = new WatchPlaceRow.Elt(i + 1, lead(str(e, "episodeNumber")));
                WatchPlace.Part part = parts.get(str(e, "malId"));
                el.src = part == null ? "naruto-based:" + str(e, "slug") : "shiki:" + str(e, "malId");
                if (part != null) el.part = () -> part;
                list.add(el);
            }
            by.put(i + 1, list);
        }
        return by;
    }

    // Lampa's episode as the site numbers it: {the n-th site season, episode}; null: the site has no such episode. The
    // plugin's page lists every row; ours asks for one, so an episode arm proves nothing about is taken by the site's own
    // numbers while they can be TMDB's (season 1, or as many seasons), never when it is proven to be another one or arm
    // has its entry elsewhere (Placed.elsewhere). A site with TMDB's seasons and this one's length is believed over arm's
    // season: arm's contradict each other for Jujutsu Kaisen.
    static int[] siteOf(WatchPlaceStore.WatchCard card, WatchPlaceRow.Placed all, int siteSeasons, int season, int episode) {
        int[] own = {season, episode};
        if (card == null) return own;
        int[] at = WatchPlaceRow.sourceOf(card, all, new WatchPlace.Place(season, episode), null);
        if (at != null) return at;
        if (all.placed.values().stream().anyMatch(x -> Arrays.equals(x, own))) return null;
        Map<Integer, Integer> counts = WatchPlaceStore.counts(card);
        boolean alike = siteSeasons == counts.size();
        if (all.foreign(season)) return null;
        if (alike && all.last(season) == counts.getOrDefault(season, 0)) return own;
        if (siteSeasons > 1 && all.elsewhere(season)) return null;
        return season == 1 || alike ? own : null;
    }

    private static int cmp(JSONObject a, JSONObject b) {
        String x = str(a, "episodeNumber"), y = str(b, "episodeNumber");
        Matcher p = Pattern.compile("^\\s*[+-]?\\d+").matcher(x), q = Pattern.compile("^\\s*[+-]?\\d+").matcher(y);
        if (!p.find() || !q.find()) return 0;
        return Long.compare(Long.parseLong(p.group().trim()), Long.parseLong(q.group().trim()));
    }

    // toCard() + display(): a series is a line of the list, the slug its key and its handle.
    // The catalog matches by substring (q=BB finds Orphen), and a card's alternative titles are asked one by one: a found
    // series or episode counts only when one of its names is one of the card's (Breaking Bad opened an anime, 2026-12-09).
    static JSONArray named(JSONArray found, List<String> names) {
        List<String> want = new ArrayList<>();
        for (String n : names) if (n != null && !AniLibriaRows.norm(n).isEmpty()) want.add(AniLibriaRows.norm(n));
        JSONArray out = new JSONArray();
        for (int i = 0; found != null && i < found.length(); i++) {
            JSONObject x = found.optJSONObject(i);
            if (x == null) continue;
            for (String k : List.of("titleRussian", "titleEnglish", "titleRomaji", "title", "showTitleRussian", "showTitleEnglish", "showTitleRomaji", "showTitle")) {
                if (want.contains(AniLibriaRows.norm(str(x, k)))) {
                    out.put(x);
                    break;
                }
            }
        }
        return out;
    }

    static List<Online.Candidate> seriesCandidates(JSONArray series, String select) {
        List<Online.Candidate> out = new ArrayList<>();
        for (int i = 0; series != null && i < series.length(); i++) {
            JSONObject s = series.optJSONObject(i);
            if (s == null) continue;
            int year = 0, episodes = 0;
            JSONArray ss = s.optJSONArray("seasons");
            for (int k = 0; ss != null && k < ss.length(); k++) {
                JSONObject x = ss.optJSONObject(k);
                year = Math.max(year, x == null ? 0 : lead(str(x, "year")));
                episodes += x == null ? 0 : lead(str(x, "episodesWithPayload"));
            }
            String title = seriesName(s, select);
            String orig = first(str(s, "titleRomaji"), str(s, "title"));
            out.add(new Online.Candidate(title, orig, year > 0 ? String.valueOf(year) : "", Similar.info(title, orig, ss == null ? 0 : ss.length(), episodes),
                Similar.key(str(s, "slug"), title, ""), "src", str(s, "slug")));
        }
        return out;
    }

    private static int lead(String s) { // parseInt(x) || 0
        Matcher m = Pattern.compile("^\\s*[+-]?\\d+").matcher(s);
        return m.find() ? (int) Math.min(Long.parseLong(m.group().trim()), Integer.MAX_VALUE) : 0;
    }

    // displayEpisodes(): the episodes of a catalog answer, one a slug, as lines of the list. The data is the episode;
    // the key is empty: the plugin never keeps an episode card as the title's choice (similarTitles.save).
    static List<Online.Candidate> episodeCandidates(JSONArray episodes, String select) {
        List<Online.Candidate> out = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (int i = 0; episodes != null && i < episodes.length(); i++) {
            JSONObject e = episodes.optJSONObject(i);
            if (e == null || seen.contains(String.valueOf(e.opt("slug")))) continue;
            seen.add(String.valueOf(e.opt("slug")));
            String year = "";
            try {
                if (!str(e, "releasedAt").isEmpty()) year = String.valueOf(Instant.parse(str(e, "releasedAt")).atZone(ZoneId.systemDefault()).getYear());
            } catch (RuntimeException x) {
                // not a date: no year
            }
            String orig = first(str(e, "title"), showName(e, select));
            out.add(new Online.Candidate(episodeTitle(e, select), orig, year, Similar.info(episodeTitle(e, select), orig, 1, 1), "", "src", e));
        }
        return out;
    }

    // The quality of a source: parseInt(q, 10), 0 for none.
    private static int weight(String q) {
        return lead(q);
    }

    private static final List<String> PRIORITY = Arrays.asList("dzen", "allvideo", "vk", "ok", "plvideo", "sibnet", "myvi", "ustore", "mail", "youtube");

    private static int rank(String provider) {
        String name = provider.toLowerCase(java.util.Locale.ROOT);
        for (int i = 0; i < PRIORITY.size(); i++) if (name.contains(PRIORITY.get(i))) return i;
        return PRIORITY.size() - 1;
    }

    private record Source(String key, String src, int rank, int weight) {}

    // The player answer's sources; one `src` with no list is the only one (its provider named only for the options).
    private static List<Source> sources(JSONObject p, boolean options) {
        List<Source> out = new ArrayList<>();
        JSONArray a = p == null ? null : p.optJSONArray("sources");
        for (int i = 0; a != null && i < a.length(); i++) if (a.optJSONObject(i) != null) add(out, a.optJSONObject(i), true);
        if ((a == null || a.length() == 0) && p != null) add(out, p, options);
        return out;
    }

    private static void add(List<Source> out, JSONObject s, boolean provider) {
        String src = str(s, "src");
        if (src.isEmpty()) return;
        if (src.startsWith("//")) src = "https:" + src;
        else if (!src.matches("(?i)^https?://.*")) src = site() + (src.startsWith("/") ? "" : "/") + src;
        String q = str(s, "quality");
        out.add(new Source(q.isEmpty() ? "auto" : q, src, rank(provider ? str(s, "provider") : ""), weight(q)));
    }

    // qualityMapFromPayload(): quality -> link, the best quality first, the preferred provider within one.
    static Map<String, String> qualityMap(JSONObject p) {
        List<Source> c = sources(p, false);
        c.sort((a, b) -> b.weight() != a.weight() ? Integer.compare(b.weight(), a.weight()) : Integer.compare(a.rank(), b.rank()));
        Map<String, String> map = new LinkedHashMap<>();
        for (Source s : c) map.putIfAbsent(s.key(), s.src());
        return map;
    }

    // qualityOptionsFromPayload(): the external player's list, the preferred provider first, a link and a label once.
    static List<Online.Track> options(JSONObject p) {
        List<Source> c = sources(p, true);
        c.sort((a, b) -> a.rank() != b.rank() ? Integer.compare(a.rank(), b.rank()) : Integer.compare(b.weight(), a.weight()));
        List<Online.Track> out = new ArrayList<>();
        List<String> files = new ArrayList<>(), covered = new ArrayList<>();
        for (Source s : c) {
            if (files.contains(s.src()) || covered.contains(s.key())) continue;
            files.add(s.src());
            covered.add(s.key());
            out.add(new Online.Track(s.key(), s.src()));
        }
        return out;
    }

    // pickBestQuality(): the link of the highest number (a label without one is 0; the first of equals); "" for none.
    // The best height the map lists (1080 for "1080p"), 0 when only "auto" or none: "Where to watch" shows it (the owner's
    // call, 2026-12-10; the plugin's list shows no quality for Naruto Based).
    static int height(Map<String, String> map) {
        int best = 0;
        for (String q : map.keySet()) best = Math.max(best, weight(q));
        return best;
    }

    static String best(Map<String, String> map) {
        String best = "";
        int value = -1;
        for (Map.Entry<String, String> e : map.entrySet()) {
            int v = weight(e.getKey());
            if (v > value) {
                value = v;
                best = e.getValue();
            }
        }
        return best;
    }
}
