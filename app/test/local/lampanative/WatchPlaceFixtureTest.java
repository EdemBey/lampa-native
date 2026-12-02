package local.lampanative;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import local.lampanative.WatchPlace.Alt;
import local.lampanative.WatchPlace.Arm;
import local.lampanative.WatchPlace.NbEpisode;
import local.lampanative.WatchPlace.Part;
import local.lampanative.WatchPlace.PartRow;
import local.lampanative.WatchPlace.PartSeason;
import local.lampanative.WatchPlaceRow.Elt;
import local.lampanative.WatchPlaceStore.TmdbSeason;
import local.lampanative.WatchPlaceStore.WatchCard;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The plugin's own characterization of the placing (tools/placing.test.mjs over tools/fixtures/placing.json, copied beside this
 * test as placing.json): whole source lists go through hashOf as a balancer hands them over, and every row's outcome is compared
 * with what the plugin's code recorded for it. Run from the repository root (tools/check.sh does).
 */
class WatchPlaceFixtureTest {
    static final Path FILE = Path.of("app/test/local/lampanative/placing.json");

    static int[] ints(JSONArray a) {
        if (a == null) return null;
        int[] o = new int[a.length()];
        for (int i = 0; i < o.length; i++) o[i] = a.getInt(i);
        return o;
    }

    // storeOf (placing.test.mjs 28): the card's alt as altOf gives it (a 0 is absent), arm answers as armOf reads them
    static Alt altOf(JSONObject s) {
        if (s == null || s.optJSONObject("alt") == null) return null;
        JSONObject a = s.getJSONObject("alt");
        Alt alt = new Alt();
        alt.y = ints(a.optJSONArray("y"));
        alt.g = ints(a.optJSONArray("g"));
        if (a.optJSONArray("ys") != null) {
            alt.ys = new ArrayList<>();
            for (int i = 0; i < a.getJSONArray("ys").length(); i++) alt.ys.add(a.getJSONArray("ys").getString(i));
        }
        JSONArray runs = a.optJSONArray("a");
        if (runs != null) {
            alt.a = new int[runs.length()][];
            for (int i = 0; i < runs.length(); i++) alt.a[i] = ints(runs.getJSONArray(i));
        }
        return alt;
    }

    static Map<String, Arm> armsOf(JSONObject s) {
        Map<String, Arm> out = new HashMap<>();
        JSONObject arm = s == null ? null : s.optJSONObject("arm");
        long t = System.currentTimeMillis();
        for (String mal : arm == null ? new ArrayList<String>() : new ArrayList<>(arm.keySet())) {
            Object a = arm.get(mal);
            out.put("m" + mal, "fail".equals(a) ? new Arm(t, 0, 0, true, false) : "none".equals(a) ? new Arm(t, 0, 0, true, true)
                : new Arm(t, ((JSONArray) a).getInt(0), ((JSONArray) a).getInt(1), false, false));
        }
        return out;
    }

    // cardOf
    static WatchCard cardOf(JSONObject c, JSONObject store) {
        JSONObject counts = c.optJSONObject("counts");
        List<TmdbSeason> seasons = new ArrayList<>();
        for (String k : counts == null ? new ArrayList<String>() : new ArrayList<>(counts.keySet())) seasons.add(new TmdbSeason(Integer.parseInt(k), counts.getInt(k)));
        Map<Integer, Integer> split = null;
        if (store != null && store.optJSONObject("split") != null) {
            split = new java.util.TreeMap<>();
            for (String k : store.getJSONObject("split").keySet()) split.put(Integer.parseInt(k), store.getJSONObject("split").getInt(k));
        }
        boolean movie = c.optBoolean("movie");
        return new WatchCard("tmdb_" + c.getInt("id"), c.getInt("id"), c.getString("title"), !movie, movie ? 0 : seasons.size(), movie ? List.of() : seasons, split);
    }

    record Lst(String label, int seasons, List<Elt> items, Elt single) {}

    static List<Integer> range(int from, int to) {
        List<Integer> out = new ArrayList<>();
        for (int n = from; n <= to; n++) out.add(n);
        return out;
    }

    static int[][] spanOf(JSONArray a) {
        int[][] o = new int[a.length()][];
        for (int i = 0; i < o.length; i++) o[i] = ints(a.getJSONArray(i));
        return o;
    }

    // listsOf: the lists a balancer draws
    static List<Lst> listsOf(JSONObject c, Alt alt) {
        JSONObject so = c.getJSONObject("source");
        String type = so.getString("type");
        List<Lst> out = new ArrayList<>();
        if (type.equals("plain")) {
            for (int i = 0; i < so.getJSONArray("lists").length(); i++) {
                JSONObject l = so.getJSONArray("lists").getJSONObject(i);
                List<Integer> nums = new ArrayList<>();
                if (l.optJSONArray("eps") != null) for (int k = 0; k < l.getJSONArray("eps").length(); k++) nums.add(l.getJSONArray("eps").getInt(k));
                else nums = range(l.getInt("from"), l.getInt("to"));
                List<Elt> items = new ArrayList<>();
                for (int e : nums) {
                    Elt el = new Elt(l.getInt("season"), e);
                    if (so.optJSONArray("span") != null) {
                        int[][] span = spanOf(so.getJSONArray("span"));
                        el.span = () -> span;
                    }
                    if (so.has("src")) el.src = so.getString("src");
                    items.add(el);
                }
                out.add(new Lst(l.optString("label", "s" + l.getInt("season")), so.getInt("seasons"), items, null));
            }
        } else if (type.equals("kodik")) {
            // a merged franchise as mergeParts leaves it: one season per shikimori entry, numbered from 1 unless told
            JSONArray parts = so.getJSONArray("parts");
            List<PartSeason> seasons = new ArrayList<>();
            List<PartRow> rows = new ArrayList<>();
            for (int i = 0; i < parts.length(); i++) {
                JSONArray p = parts.getJSONArray(i);
                seasons.add(new PartSeason(i + 1, false, null));
                int first = p.length() > 2 ? p.getInt(2) : 1;
                java.util.Set<String> keys = new java.util.LinkedHashSet<>();
                for (int e : range(first, first + p.getInt(1) - 1)) keys.add(String.valueOf(e));
                rows.add(new PartRow(p.get(0).toString(), Map.of(i + 1, keys)));
            }
            for (int i = 0; i < parts.length(); i++) {
                JSONArray p = parts.getJSONArray(i);
                int first = p.length() > 2 ? p.getInt(2) : 1;
                Part part = WatchPlace.kodikPart(seasons, rows, alt == null ? null : alt.ys, i + 1);
                List<Elt> items = new ArrayList<>();
                for (int e : range(first, first + p.getInt(1) - 1)) {
                    Elt el = new Elt(i + 1, e);
                    el.src = "shiki:" + p.get(0);
                    el.part = () -> part;
                    items.add(el);
                }
                out.add(new Lst("shiki " + p.get(0), parts.length(), items, null));
            }
        } else if (type.equals("entry")) {
            JSONArray lists = so.getJSONArray("lists");
            for (int i = 0; i < lists.length(); i++) {
                JSONObject l = lists.getJSONObject(i);
                List<Elt> items = new ArrayList<>();
                for (int e : range(l.getInt("from"), l.getInt("to"))) {
                    Elt el = new Elt(l.getInt("season"), e);
                    el.src = "shiki:" + so.get("shiki");
                    items.add(el);
                }
                out.add(new Lst("shiki " + so.get("shiki") + " s" + l.getInt("season"), so.getInt("seasons"), items, null));
            }
        } else if (type.equals("nb")) {
            // Naruto Based as its filtred() does: seasons of [malId, episodeNumber]
            JSONArray seasons = so.getJSONArray("seasons");
            List<NbEpisode> ordered = new ArrayList<>();
            for (int i = 0; i < seasons.length(); i++) {
                for (int k = 0; k < seasons.getJSONArray(i).length(); k++) {
                    JSONArray e = seasons.getJSONArray(i).getJSONArray(k);
                    ordered.add(new NbEpisode(e.isNull(0) ? "" : e.get(0).toString(), e.get(1).toString()));
                }
            }
            Map<String, Part> parts = WatchPlace.nbParts(ordered);
            for (int i = 0; i < seasons.length(); i++) {
                List<Elt> items = new ArrayList<>();
                for (int k = 0; k < seasons.getJSONArray(i).length(); k++) {
                    JSONArray e = seasons.getJSONArray(i).getJSONArray(k);
                    String mal = e.isNull(0) ? "" : e.get(0).toString();
                    Elt el = new Elt(i + 1, e.getInt(1));
                    if (!mal.isEmpty()) {
                        el.src = "shiki:" + mal;
                        Part part = parts.get(mal);
                        el.part = () -> part;
                    } else el.src = "naruto-based:slug";
                    items.add(el);
                }
                out.add(new Lst("site season " + (i + 1), seasons.length(), items, null));
            }
        } else if (type.equals("file")) {
            JSONArray files = so.getJSONArray("files");
            for (int i = 0; i < files.length(); i++) {
                JSONArray f = files.getJSONArray(i);
                out.add(new Lst("S" + f.getInt(0) + "E" + f.getInt(1), 0, null, new Elt(f.getInt(0), f.getInt(1))));
            }
        } else throw new IllegalArgumentException(type);
        return out;
    }

    // fold: rows with consecutive numbers and one kind of outcome fold into "1-61 => 1:1-61"
    static List<String> fold(List<Integer> eps, List<String> outs) {
        List<String> lines = new ArrayList<>();
        int i = 0;
        while (i < eps.size()) {
            int j = i;
            boolean placed = outs.get(i).contains(":");
            int s0 = placed ? Integer.parseInt(outs.get(i).split(":")[0]) : 0, e0 = placed ? Integer.parseInt(outs.get(i).split(":")[1]) : 0;
            while (j + 1 < eps.size() && eps.get(j + 1) == eps.get(j) + 1
                && (placed ? outs.get(j + 1).equals(s0 + ":" + (e0 + (j + 1 - i))) : outs.get(j + 1).equals(outs.get(i)))) j++;
            String from = eps.get(i) + (j > i ? "-" + eps.get(j) : "");
            lines.add(from + " => " + (placed ? s0 + ":" + e0 + (j > i ? "-" + (e0 + j - i) : "") : outs.get(i)));
            i = j + 1;
        }
        return lines;
    }

    // outcome: "S:E" placed, "?" not proven (pending), "-" never linked or kept on the source's key, "x" not a card episode at all
    static String outcome(Elt el) {
        if (el.place != null) {
            assert !el.pending;
            return el.place.season() + ":" + el.place.episode();
        }
        return el.pending ? "?" : el.q != null ? "-" : "x";
    }

    void testEveryCaseOfThePluginsPlacingFixture() throws Exception {
        JSONObject fixture = new JSONObject(Files.readString(FILE));
        JSONArray cases = fixture.getJSONArray("cases");
        assert cases.length() == 44 : cases.length();
        for (int ci = 0; ci < cases.length(); ci++) {
            JSONObject c = cases.getJSONObject(ci);
            JSONObject store = c.optJSONObject("store");
            WatchCard card = cardOf(c.getJSONObject("card"), store);
            Alt alt = altOf(store);
            Map<String, Arm> arms = armsOf(store);
            String id = card.id();
            JSONObject stored = store != null && store.optJSONObject("map") != null ? store.getJSONObject("map") : null;
            boolean anime = c.getJSONObject("card").optBoolean("anime");
            Map<String, List<String>> got = new LinkedHashMap<>();
            for (Lst l : listsOf(c, alt)) {
                List<Elt> els = l.items() != null ? l.items() : List.of(l.single());
                List<String> outs = new ArrayList<>();
                List<Integer> nums = new ArrayList<>();
                for (Elt el : els) {
                    WatchPlaceRow.hashOf(card, c.getJSONObject("source").getString("balancer"), el, l.items(), l.seasons(), stored, alt, anime,
                        WatchPlaceStore.armLookup(arms, System.currentTimeMillis()));
                    outs.add(outcome(el));
                    nums.add(el.episode);
                }
                assert !got.containsKey(l.label()) : "list label used twice: " + l.label();
                got.put(l.label(), fold(nums, outs));
            }
            JSONObject expect = c.getJSONObject("expect");
            assert expect.length() == got.size() : c.getString("name") + ": lists " + got.keySet() + " vs " + expect.keySet();
            for (Map.Entry<String, List<String>> e : got.entrySet()) {
                List<Object> want = expect.getJSONArray(e.getKey()).toList();
                assert want.equals(new ArrayList<Object>(e.getValue())) : c.getString("name") + " / " + e.getKey() + ": " + e.getValue() + " vs " + want + " (" + id + ")";
            }
        }
    }
}
