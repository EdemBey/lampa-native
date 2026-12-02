package local.lampanative;

import static local.lampanative.WatchPlaceTest.NO_ARM;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import local.lampanative.KodikParts.Fetched;
import local.lampanative.KodikParts.Merged;
import local.lampanative.KodikParts.Mode;
import local.lampanative.WatchPlace.Alt;
import local.lampanative.WatchPlaceStore.TmdbSeason;
import local.lampanative.WatchPlaceStore.WatchCard;
import org.json.JSONObject;

// mergeParts and the rest of function kodik (plugin/online_mod.js 15078-15877). The plugin has no test for it: every expectation
// below is what the plugin's own mergeParts / filtred / watch.hashOf / watch.pinVariants produced for the same input, run in node
// over the sliced plugin code (the scenarios are the ones written here; the answers were read off that run, not worked out by hand).
class KodikPartsTest {
    static JSONObject eps(int n, String base) {
        JSONObject o = new JSONObject();
        for (int i = 1; i <= n; i++) o.put(String.valueOf(i), "L" + base + "_" + i);
        return o;
    }

    // seasons: key, episodes, key, episodes ...
    static JSONObject seasons(Object... kv) {
        JSONObject r = new JSONObject();
        for (int i = 0; i < kv.length; i += 2) r.put(String.valueOf(kv[i]), new JSONObject().put("episodes", (JSONObject) kv[i + 1]));
        return r;
    }

    // link null: the default "//k/<id>/<tr>"; "": no link at all
    static JSONObject row(long id, String title, int tr, JSONObject seasons, String link) {
        JSONObject o = new JSONObject().put("id", "r" + id + tr).put("title", title).put("shikimori_id", id)
            .put("translation", new JSONObject().put("id", tr).put("title", "V" + tr));
        if (link == null) o.put("link", "//k/" + id + "/" + tr);
        else if (!link.isEmpty()) o.put("link", link);
        if (seasons != null) o.put("seasons", seasons);
        return o;
    }

    static Fetched part(long id, JSONObject... rows) {
        return new Fetched(id, List.of(rows));
    }

    static String titles(Merged m) {
        StringBuilder b = new StringBuilder();
        for (KodikParts.Season s : m.seasons()) {
            b.append(s.id()).append('=').append(s.title()).append(s.single() ? "!single" : "").append(s.kodikKey() == null ? "" : "[" + s.kodikKey() + "]").append(';');
        }
        return b.toString();
    }

    // each kept row: shikimori id / translation id : season id -> its episode links in order
    static String items(Merged m) {
        StringBuilder b = new StringBuilder();
        for (JSONObject i : m.items()) {
            b.append(i.getLong("shikimori_id")).append('/').append(i.getJSONObject("translation").getInt("id")).append(':');
            JSONObject s = i.getJSONObject("seasons");
            Map<Integer, String> sorted = new TreeMap<>();
            for (String k : s.keySet()) {
                JSONObject e = s.getJSONObject(k).getJSONObject("episodes");
                Map<Integer, String> links = new TreeMap<>();
                for (String ek : e.keySet()) links.put(Integer.parseInt(ek), e.getString(ek));
                sorted.put(Integer.parseInt(k), k + links.values());
            }
            b.append(sorted.values()).append(' ');
        }
        return b.toString().trim();
    }

    void testMergeFranchise() {
        // two voices of part A, part B with two Kodik seasons, an OVA with no seasons; the page is about part B (index 1)
        Merged m = KodikParts.merge(List.of(
            part(100, row(100, "A", 1, seasons(1, eps(3, "a1")), null), row(100, "A", 2, seasons(1, eps(2, "a2")), null)),
            part(200, row(200, "B", 1, seasons(1, eps(2, "b1"), 2, eps(2, "b2")), null)),
            part(300, row(300, "C", 1, null, null))), 1, 200, "SEL");
        // parts in viewing order become consecutive seasons; the OVA is a one-episode season; "0"/"1" keys only beside others
        assert titles(m).equals("1=A;2=B / 1[1];3=B / 2[2];4=C!single;") : titles(m);
        assert items(m).equals("100/1:[1[La1_1, La1_2, La1_3]] 100/2:[1[La2_1, La2_2]] 200/1:[2[Lb1_1, Lb1_2], 3[Lb2_1, Lb2_2]] 300/1:[4[//k/300/1]]") : items(m);
        // the preselected part opens on its last season (wanted_id is overwritten per season)
        assert m.choice() == 2;
    }

    void testMergeAbsentPart() {
        // a part absent in Kodik (some OVAs): the special usually sits as episode 0 of the next part
        Merged m = KodikParts.merge(List.of(
            part(100, row(100, "A", 1, seasons(1, eps(3, "a")), null)),
            new Fetched(200, List.of()),
            part(300, row(300, "C", 1, seasons(0, eps(1, "c0"), 1, eps(2, "c")), null))), 1, 200, "SEL");
        assert titles(m).equals("1=A;2=C / 0[0];3=C / 1[1];") : titles(m);
        assert items(m).equals("100/1:[1[La_1, La_2, La_3]] 300/1:[2[Lc0_1], 3[Lc_1, Lc_2]]") : items(m);
        assert m.choice() == 1;
        // nothing after it: the part before
        Merged last = KodikParts.merge(List.of(
            part(100, row(100, "A", 1, seasons(1, eps(3, "a")), null)),
            part(200, row(200, "B", 1, seasons(1, eps(3, "b")), null)),
            new Fetched(300, List.of())), 2, 300, "SEL");
        assert titles(last).equals("1=A;2=B;") && last.choice() == 1;
    }

    void testMergeSkipsAndSingles() {
        // a row without a link, a repeated id, an id 0 and a season with no episodes: the rest keeps its order
        Merged m = KodikParts.merge(List.of(
            part(100, row(100, "A", 1, seasons(1, eps(3, "a")), ""), row(100, "A", 2, seasons(1, eps(1, "a2")), null)),
            part(100, row(100, "A", 3, seasons(1, eps(3, "again")), null)),
            part(0, row(0, "Z", 1, seasons(1, eps(1, "z")), null)),
            part(400, row(400, "", 1, seasons(1, new JSONObject()), null))), -1, 0, "SEL");
        // an empty title falls back to the search title; a season without episodes makes the part a single video
        assert titles(m).equals("1=A;2=SEL!single;") : titles(m);
        assert items(m).equals("100/2:[1[La2_1]] 400/1:[2[//k/400/1]]") : items(m);
        assert m.choice() == 0;
        // a lone "0" is the show itself: no kodik_key
        assert titles(KodikParts.merge(List.of(part(100, row(100, "A", 1, seasons(0, eps(2, "z")), null))), 0, 100, "SEL")).equals("1=A;");
        // a part's season keys are the union of its rows' keys, in numeric order; a row without seasons adds nothing
        Merged u = KodikParts.merge(List.of(part(100, row(100, "A", 1, null, null), row(100, "A", 2, seasons(2, eps(2, "x"), 10, eps(1, "y")), null))), 0, 100, "SEL");
        assert titles(u).equals("1=A / 2[2];2=A / 10[10];") && items(u).equals("100/2:[1[Lx_1, Lx_2], 2[Ly_1]]") && u.choice() == 1 : titles(u) + items(u);
        // nothing to show: the plugin's false (the usual search follows)
        assert KodikParts.merge(List.of(new Fetched(100, List.of()), part(200, row(200, "B", 1, null, ""))), 0, 100, "SEL") == null;
    }

    void testModes() {
        // search (15497-15501)
        assert KodikParts.mode(false, true, 1, 200) == Mode.SINGLE;
        assert KodikParts.mode(false, true, -1, 0) == Mode.MERGED && KodikParts.mode(false, true, 0, 0) == Mode.MERGED;
        assert KodikParts.mode(true, true, 1, 200) == Mode.USUAL && KodikParts.mode(false, false, 1, 200) == Mode.SINGLE;
        assert KodikParts.mode(false, false, -1, 0) == Mode.USUAL;
        assert KodikParts.preselectId(200, 7) == 200 && KodikParts.preselectId(0, 7) == 7 && KodikParts.preselectId(0, 0) == 0;
        // the pick's part is absent in Kodik: the next part with rows, else the nearest before, else the title search
        List<Fetched> all = List.of(part(100, row(100, "A", 1, null, null)), new Fetched(200, List.of()), part(300, row(300, "C", 1, null, null)));
        assert KodikParts.neighbour(all, 1, 3) == 2;
        assert KodikParts.neighbour(all, 2, 3) == 2;
        assert KodikParts.neighbour(List.of(all.get(0), all.get(1), new Fetched(300, List.of())), 1, 3) == 0;
        assert KodikParts.neighbour(List.of(new Fetched(100, List.of()), new Fetched(200, List.of())), 1, 2) == -1;
        // the ids list bounds the walk forward
        assert KodikParts.neighbour(all, 1, 2) == 0;
    }

    static WatchCard card() {
        return new WatchCard("tmdb_5", 5, "X", true, 2, List.of(new TmdbSeason(1, 12), new TmdbSeason(2, 12)), null);
    }

    static Merged franchise() {
        return KodikParts.merge(List.of(
            part(100, row(100, "A", 1, seasons(1, eps(12, "a")), null)),
            part(200, row(200, "B", 1, seasons(1, eps(12, "b1")), null), row(200, "B", 2, seasons(1, eps(10, "b2")), null)),
            part(300, row(300, "C", 1, null, null))), 1, 200, "SEL");
    }

    static String placed(List<KodikParts.Row> rows) {
        StringBuilder b = new StringBuilder();
        for (KodikParts.Row r : rows) {
            WatchPlaceRow.Elt e = r.element();
            b.append(r.seasonIndex()).append('/').append(r.voice()).append('/').append(e.episode).append('=')
                .append(e.place != null ? e.place.season() + ":" + e.place.episode() : e.pending ? "?" : "-").append(' ');
        }
        return b.toString().trim();
    }

    static String pins(Merged m, WatchCard card, int season, int episode, Alt alt) {
        StringBuilder b = new StringBuilder();
        for (KodikParts.Row r : KodikParts.find(m, card, new WatchPlace.Place(season, episode), null, alt, true, NO_ARM)) {
            b.append(b.length() == 0 ? "" : " | ").append(r.voice()).append('@').append(r.seasonIndex()).append(':').append(r.ep().link());
        }
        return b.toString();
    }

    // the rows of every merged season placed by YummyAnime's TV parts; the pinned TMDB episode per voice
    void testRowsAndFind() {
        Merged m = franchise();
        assert m.seasons().size() == 3 && m.choice() == 1;
        // the watch_info of a merged row: the entry's id, and the season's place among the TV parts
        assert KodikParts.partOf(m, 2, List.of("100", "200")).index() == 1 && KodikParts.partOf(m, 1, List.of("100", "200")).index() == 0;
        assert KodikParts.partOf(m, 2, null).index() == -2 && KodikParts.partOf(m, 3, List.of("100", "200")).index() == -1;
        assert KodikParts.voices(m, 2).size() == 2 && KodikParts.filtred(m, 2, "2").size() == 10 && KodikParts.filtred(m, 2, "2").get(0).src().equals("shiki:200");
        Alt alt = new Alt().y(12, 12).ys("100", "200");
        WatchCard card = card();
        String got = placed(KodikParts.rows(m, card, null, alt, true, NO_ARM));
        String want = "0/V1/1=1:1 0/V1/2=1:2 0/V1/3=1:3 0/V1/4=1:4 0/V1/5=1:5 0/V1/6=1:6 0/V1/7=1:7 0/V1/8=1:8 0/V1/9=1:9 0/V1/10=1:10 0/V1/11=1:11 0/V1/12=1:12 "
            + "1/V1/1=2:1 1/V1/2=2:2 1/V1/3=2:3 1/V1/4=2:4 1/V1/5=2:5 1/V1/6=2:6 1/V1/7=2:7 1/V1/8=2:8 1/V1/9=2:9 1/V1/10=2:10 1/V1/11=2:11 1/V1/12=2:12 "
            + "1/V2/1=2:1 1/V2/2=2:2 1/V2/3=2:3 1/V2/4=2:4 1/V2/5=2:5 1/V2/6=2:6 1/V2/7=2:7 1/V2/8=2:8 1/V2/9=2:9 1/V2/10=2:10 2/V1/1=-";
        assert got.equals(want) : got;
        assert pins(m, card, 1, 3, alt).equals("V1@0:La_3");
        assert pins(m, card, 2, 5, alt).equals("V1@1:Lb1_5 | V2@1:Lb2_5");
        // a voice without the episode gives no row
        assert pins(m, card, 2, 11, alt).equals("V1@1:Lb1_11") && pins(m, card, 2, 12, alt).equals("V1@1:Lb1_12");
        // the OVA is never linked; a season TMDB lacks has no row
        assert pins(m, card, 3, 1, alt).isEmpty();
        // without YummyAnime's parts nothing is proven: every row is pending and none is pinned (a source with its own releases is never taken by its numbers)
        String bare = placed(KodikParts.rows(m, card, null, new Alt(), true, NO_ARM));
        assert !bare.contains(":") && bare.contains("=?") && !bare.contains("=-");
        assert pins(m, card, 1, 3, new Alt()).isEmpty() && pins(m, card, 2, 5, new Alt()).isEmpty();
        List<Object> sanity = new ArrayList<>(KodikParts.list(new org.json.JSONArray("[{\"a\":1},5,{\"b\":2}]")));
        assert sanity.size() == 2;
    }
}
