package local.lampanative;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import local.lampanative.WatchPlace.Alt;
import local.lampanative.WatchPlace.Arm;
import local.lampanative.WatchPlace.Part;
import local.lampanative.WatchPlace.Place;
import local.lampanative.WatchPlaceRow.Elt;
import local.lampanative.WatchPlaceRow.VRow;
import local.lampanative.WatchPlaceStore.WatchCard;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Kodik's franchise handling (plugin/online_mod.js function kodik, lines 15078-15877) as pure functions over Kodik's own JSON
 * (the shape KodikRows reads): which mode a search takes, mergeParts (the franchise's parts in viewing order become consecutive
 * seasons, a single video a one-episode season), the neighbouring part of one Kodik lacks, the rows of a merged season and the
 * watch_info each carries, and the walk that finds the rows of a wanted TMDB place. No network, no android.*.
 */
final class KodikParts {
    private KodikParts() {}

    /** What one search per shikimori id gave (kodik_api_search_parts, line 15114): results empty on a failure. id 0: none. */
    record Fetched(long id, List<JSONObject> results) {}

    /** A merged season (mergeParts, line 15224): kodikKey is Kodik's own season key when its part has several ("0" = the specials), else null. */
    record Season(int id, String title, boolean single, String kodikKey) {}

    /** The merged list (extract) and the season the plugin opens on (choice.season, an index into seasons). */
    record Merged(List<JSONObject> items, List<Season> seasons, int choice) {}

    enum Mode { SINGLE, MERGED, USUAL }

    // search (15497-15501): the one part of a "Порядок просмотра" pick (part >= 0 with its shikimori id), else the whole franchise when the
    // card carries YummyAnime's order (yaniOrder: yani_order_urls non-empty), else the usual search; a clarification skips all of it
    static Mode mode(boolean clarification, boolean yaniOrder, int partIndex, long onlyShikimori) {
        if (!clarification && partIndex >= 0 && onlyShikimori != 0) return Mode.SINGLE;
        return !clarification && yaniOrder ? Mode.MERGED : Mode.USUAL;
    }

    // the preselected part of a plain open (15536): the pick's id, else the page's own first shikimori id, else none
    static long preselectId(long onlyShikimori, long ownFirstShikimori) {
        return onlyShikimori != 0 ? onlyShikimori : ownFirstShikimori;
    }

    // the part absent in Kodik (15516-15527): the special usually sits as episode 0 of the next part, else the nearest before; the index of
    // the part whose first row opens, -1 when no part has rows (then the title search). all: the parts in the order's order.
    static int neighbour(List<Fetched> all, int part, int ids) {
        for (int p = part + 1; p < all.size() && p < ids; p++) if (!all.get(p).results().isEmpty()) return p;
        for (int q = part; q >= 0; q--) if (q < all.size() && !all.get(q).results().isEmpty()) return q;
        return -1;
    }

    private static boolean truthy(JSONObject o, String k) {
        Object v = o.opt(k);
        return v != null && !JSONObject.NULL.equals(v) && !"".equals(v) && !(v instanceof Number n && n.doubleValue() == 0) && !Boolean.FALSE.equals(v);
    }

    // Object.keys(season.episodes).length: a season with episodes
    private static boolean hasEpisodes(JSONObject season) {
        JSONObject eps = season == null ? null : season.optJSONObject("episodes");
        return eps != null && eps.length() > 0;
    }

    // JS Number(key) for the integer-like keys of a season's object: sorted as the engine lists them (ascending), others last
    private static List<String> sortedKeys(JSONObject o) {
        List<String> keys = new ArrayList<>();
        for (Iterator<String> it = o == null ? Collections.<String>emptyIterator() : o.keys(); it.hasNext(); ) keys.add(it.next());
        keys.sort(Comparator.comparingDouble((String k) -> k.matches("\\d+") ? Double.parseDouble(k) : Double.MAX_VALUE));
        return keys;
    }

    // mergeParts (15179): every season/OVA of a franchise is a title of its own in Kodik, so the seasons are numbered in viewing
    // order. preselectIndex: the part (index in parts) the page is about, -1 none; preselectId: its shikimori id, 0 none.
    // null: nothing to show (the plugin's false: the usual search follows)
    static Merged merge(List<Fetched> parts, int preselectIndex, long preselectId, String selectTitle) throws org.json.JSONException {
        List<JSONObject> items = new ArrayList<>();
        List<Season> seasons = new ArrayList<>();
        Map<Integer, Integer> starts = new LinkedHashMap<>();
        Set<Long> seen = new HashSet<>();
        int wantedId = 0;
        for (int partIndex = 0; partIndex < parts.size(); partIndex++) {
            Fetched part = parts.get(partIndex);
            List<JSONObject> rows = part.results();
            // Empty parts and two urls with one shikimori id must not shift the season order.
            if (rows.isEmpty() || part.id() == 0 || !seen.add(part.id())) continue;
            // Rows of one id may differ (a compilation row has no seasons): take the union.
            List<String> keys = new ArrayList<>();
            for (JSONObject c : rows) {
                JSONObject cs = c.optJSONObject("seasons");
                for (String k : sortedKeys(cs)) if (!keys.contains(k) && hasEpisodes(cs.optJSONObject(k))) keys.add(k);
            }
            keys.sort(Comparator.comparingDouble(Double::parseDouble)); // x - y
            Map<String, Integer> map = new LinkedHashMap<>();
            String title = truthy(rows.get(0), "title") ? rows.get(0).optString("title") : selectTitle;
            starts.put(partIndex, seasons.size() + 1);
            int single = 0;
            if (keys.isEmpty()) {
                // Single video (OVA/film): a season with one episode.
                single = seasons.size() + 1;
                seasons.add(new Season(single, title, true, null));
                if (part.id() == preselectId) wantedId = single;
            } else {
                for (String k : keys) {
                    int sid = seasons.size() + 1;
                    map.put(k, sid);
                    // only beside other seasons is "0" the specials; a lone "0" is the show itself
                    seasons.add(new Season(sid, title + (keys.size() > 1 ? " / " + k : ""), false, keys.size() > 1 ? k : null));
                    if (part.id() == preselectId) wantedId = sid;
                }
            }
            for (JSONObject c : rows) {
                if (!truthy(c, "link")) continue;
                JSONObject mine = new JSONObject();
                if (keys.isEmpty()) {
                    mine.put(String.valueOf(single), new JSONObject().put("episodes", new JSONObject().put("1", c.optString("link"))));
                } else {
                    JSONObject cs = c.optJSONObject("seasons");
                    for (String k : keys) {
                        JSONObject season = cs == null ? null : cs.optJSONObject(k);
                        if (hasEpisodes(season)) mine.put(String.valueOf(map.get(k)), season);
                    }
                }
                if (mine.length() == 0) continue;
                JSONObject copy = new JSONObject();
                for (String f : sortedKeys(c)) copy.put(f, c.get(f));
                copy.put("seasons", mine);
                items.add(copy);
            }
        }
        if (seasons.isEmpty()) return null;
        // Drop seasons no row produced (every link missing).
        Set<Integer> used = new HashSet<>();
        for (JSONObject c : items) for (String k : sortedKeys(c.optJSONObject("seasons"))) used.add(Integer.parseInt(k));
        List<Season> kept = new ArrayList<>();
        for (Season s : seasons) if (used.contains(s.id())) kept.add(s);
        if (kept.isEmpty()) return null;
        int wanted = used.contains(wantedId) ? wantedId : 0;
        // Part absent in Kodik (some OVAs): the special usually sits as episode 0 of the next part.
        if (wanted == 0 && preselectIndex >= 0) {
            int length = starts.isEmpty() ? 0 : Collections.max(starts.keySet()) + 1;
            for (int p = preselectIndex + 1; p < length && wanted == 0; p++) {
                if (starts.containsKey(p) && used.contains(starts.get(p))) wanted = starts.get(p);
            }
            for (int q = preselectIndex; q >= 0 && wanted == 0; q--) {
                if (starts.containsKey(q) && used.contains(starts.get(q))) wanted = starts.get(q);
            }
        }
        int choice = 0;
        for (int i = 0; i < kept.size(); i++) if (kept.get(i).id() == wanted) choice = i;
        return new Merged(items, kept, choice);
    }

    // watchPart (15710): where a merged season sits among the franchise's TV parts, for watch.stacked; ys = YummyAnime's TV parts' ids (null: not known)
    static Part partOf(Merged m, int seasonId, List<String> ys) {
        if (m == null) return new Part(-2, new int[] {0}, 0);
        List<WatchPlace.PartSeason> seasons = new ArrayList<>();
        for (Season s : m.seasons()) seasons.add(new WatchPlace.PartSeason(s.id(), s.single(), s.kodikKey()));
        List<WatchPlace.PartRow> rows = new ArrayList<>();
        for (JSONObject c : m.items()) {
            Map<Integer, Set<String>> eps = new LinkedHashMap<>();
            JSONObject cs = c.optJSONObject("seasons");
            for (String k : sortedKeys(cs)) {
                JSONObject s = cs.optJSONObject(k);
                if (s == null) continue;
                Set<String> keys = new LinkedHashSet<>(sortedKeys(s.optJSONObject("episodes")));
                eps.put(Integer.parseInt(k), keys);
            }
            rows.add(new WatchPlace.PartRow(truthy(c, "shikimori_id") ? c.optString("shikimori_id") : "", eps));
        }
        return WatchPlace.kodikPart(seasons, rows, ys, seasonId);
    }

    // filter (15656): the voices of a season in the order the rows give them (one per translation id): their translation objects
    static List<JSONObject> voices(Merged m, int seasonId) {
        List<JSONObject> out = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (JSONObject c : m.items()) {
            JSONObject cs = c.optJSONObject("seasons"), t = c.optJSONObject("translation");
            if (cs == null || cs.optJSONObject(String.valueOf(seasonId)) == null || t == null) continue;
            if (ids.add(t.optString("id"))) out.add(t);
        }
        return out;
    }

    /** One episode of a voice in a merged season (filtred, line 15719): the translation row it came from, the key and number, the link. */
    record Ep(JSONObject row, int season, String key, int episode, String link) {
        // watch_info.src: the entry's shikimori id (the plugin writes 'shiki:' + translation.shikimori_id for every merged row)
        String src() {
            return "shiki:" + row.optString("shikimori_id");
        }
    }

    // filtred (15719): the episodes of one voice in one season; the voice's first row of that season holds them
    static List<Ep> filtred(Merged m, int seasonId, String voiceId) {
        for (JSONObject c : m.items()) {
            JSONObject cs = c.optJSONObject("seasons"), t = c.optJSONObject("translation");
            JSONObject s = cs == null ? null : cs.optJSONObject(String.valueOf(seasonId));
            if (s == null || t == null || !t.optString("id").equals(voiceId)) continue;
            List<Ep> out = new ArrayList<>();
            JSONObject eps = s.optJSONObject("episodes");
            for (String k : sortedKeys(eps)) {
                Integer n = WatchPlace.jsInt(k);
                out.add(new Ep(c, seasonId, k, n == null ? 0 : n, eps.optString(k)));
            }
            return out;
        }
        return List.of();
    }

    /** A row of the walk: the episode, its voice, the merged season's index, and the element hashOf placed. */
    record Row(Ep ep, String voice, int seasonIndex, Elt element) {}

    // The rows of every season and voice, placed as the plugin's list places them (the watch_info of Kodik's merged rows:
    // src 'shiki:<id>' and the part of the season, kept while alt does not change). seasons count is the filter's season list size.
    static List<Row> rows(Merged m, WatchCard card, JSONObject stored, Alt alt, boolean anime, Function<String, Arm> armOf) {
        List<Row> out = new ArrayList<>();
        for (int i = 0; i < m.seasons().size(); i++) {
            int seasonId = m.seasons().get(i).id();
            Part[] memo = {null};
            for (JSONObject t : voices(m, seasonId)) {
                List<Ep> eps = filtred(m, seasonId, t.optString("id"));
                List<Elt> elts = new ArrayList<>();
                for (Ep e : eps) {
                    Elt el = new Elt(seasonId, e.episode());
                    el.src = e.src();
                    el.part = () -> memo[0] != null ? memo[0] : (memo[0] = partOf(m, seasonId, alt == null ? null : alt.ys));
                    elts.add(el);
                }
                for (int k = 0; k < eps.size(); k++) {
                    WatchPlaceRow.hashOf(card, "kodik", elts.get(k), elts, m.seasons().size(), stored, alt, anime, armOf);
                    out.add(new Row(eps.get(k), t.optString("title"), i, elts.get(k)));
                }
            }
        }
        return out;
    }

    // "По сериям" for Kodik's merged list: per voice, the row of the pinned TMDB episode (pinVariants over every season and voice)
    static List<Row> find(Merged m, WatchCard card, Place pin, JSONObject stored, Alt alt, boolean anime, Function<String, Arm> armOf) {
        List<Row> all = rows(m, card, stored, alt, anime, armOf);
        Map<VRow, Row> back = new LinkedHashMap<>();
        List<VRow> vrows = new ArrayList<>();
        for (Row r : all) {
            VRow v = new VRow(r.seasonIndex(), r.voice(), r.element());
            back.put(v, r);
            vrows.add(v);
        }
        List<Row> out = new ArrayList<>();
        for (VRow v : WatchPlaceRow.pinVariants(pin, vrows)) out.add(back.get(v));
        return out;
    }

    // a JSON array of Kodik results as the list merge reads
    static List<JSONObject> list(JSONArray results) {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; results != null && i < results.length(); i++) if (results.optJSONObject(i) != null) out.add(results.optJSONObject(i));
        return out;
    }
}
