package local.lampanative;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

class YaniOrderTest {
    private static YaniOrder.Entry e(String json) {
        return YaniOrder.entry(new JSONObject(json));
    }

    private static final String TV = "{\"anime_id\":10,\"anime_url\":\"naruto\",\"title\":\"Наруто\",\"year\":2002,\"type\":{\"alias\":\"tv\",\"name\":\"ТВ Сериал\"},"
        + "\"data\":{\"text\":\"1 сезон\"},\"rating\":8.5,\"remote_ids\":{\"kp_id\":77,\"shikimori_id\":20}}";
    private static final String OVA = "{\"anime_id\":11,\"anime_url\":\"naruto-ova\",\"title\":\"Наруто OVA\",\"year\":2003,\"type\":{\"alias\":\"ova\",\"name\":\"OVA\"},\"rating\":7}";

    void testKeysAndUniq() {
        YaniOrder.Entry a = e(TV), b = e(OVA);
        assert YaniOrder.keyOf(a).equals("kp77") && YaniOrder.keyOf(b).equals("y11");
        a.tmdb = new Yani.Hit(46260, "tv", "", "", false);
        assert YaniOrder.keyOf(a).equals("tv46260");
        // an entry of the page itself (by TMDB key, kp or yani id) and a repeat are dropped
        YaniOrder.Entry c = e(TV.replace("\"anime_id\":10", "\"anime_id\":12"));
        c.tmdb = a.tmdb;
        List<YaniOrder.Entry> out = YaniOrder.uniq(List.of(a, b, e(OVA), c), List.of("movie1"));
        assert out.size() == 2 && out.get(0) == a && out.get(1) == b : out.size();
        assert YaniOrder.uniq(List.of(a, b), List.of("tv46260")).equals(List.of(b));
        assert YaniOrder.uniq(List.of(a, b), List.of("y11")).equals(List.of(a));
    }

    void testOrderItems() {
        YaniOrder.Entry a = e(TV), b = e(OVA);
        b.tmdb = new Yani.Hit(46260, "tv", "", "", true);
        List<YaniOrder.Line> l = YaniOrder.orderItems(List.of(a, b), 10, "tv46260");
        assert l.get(0).title().equals("1. Наруто") && l.get(0).subtitle().equals("ТВ Сериал, 1 сезон, 2002 · ★ 8.5") && l.get(0).selected();
        assert l.get(1).title().equals("2. Наруто OVA") && l.get(1).subtitle().equals("OVA, 2003 · ★ 7 · в Lampa — внутри сериала") && !l.get(1).selected();
        assert YaniOrder.insideShow(b, null) && !YaniOrder.insideShow(a, null);
        b.tmdb = new Yani.Hit(5, "tv", "", "", false); // another show: inside only on its own page
        assert !YaniOrder.insideShow(b, "tv46260") && YaniOrder.insideShow(b, "tv5");
    }

    void testNote() {
        assert YaniOrder.note("Х", 0).equals("«Х» — в Lampa нет отдельной карточки. Ищи в сериале: «Спецвыпуски» (сезон 0)");
        assert YaniOrder.note("Х", 3).endsWith("(сезон 0), серия 3");
        JSONObject s0 = new JSONObject("{\"episodes\":[{\"name\":\"OVA\",\"episode_number\":1,\"air_date\":\"2003-01-01\"},"
            + "{\"name\":\"Naruto Special\",\"episode_number\":2,\"air_date\":\"2005-01-01\"}]}");
        JSONObject rec = new JSONObject("{\"other_titles\":[\"Naruto Special\"]}");
        assert YaniOrder.specialEpisode(rec, "Х", s0, 1999) == 2; // by name
        assert YaniOrder.specialEpisode(new JSONObject("{}"), "OVA", s0, 2003) == 1; // a short name does not match; the one of its year does
        assert YaniOrder.specialEpisode(new JSONObject("{}"), "OVA", s0, 1999) == 0;
    }

    private static Yani.Fetch fake(Map<String, String> m, List<String> asked) {
        return u -> {
            asked.add(u);
            String a = m.get(u);
            if (a == null) throw new IOException(u);
            return a;
        };
    }

    void testFindYani() {
        Map<String, String> m = new LinkedHashMap<>();
        List<String> asked = new java.util.ArrayList<>();
        YaniOrder.Movie mv = new YaniOrder.Movie("tv", 2002, true, "ja", 77, "Наруто", "NARUTO", List.of("Наруто", "NARUTO", "Naruto"));
        m.put(YaniOrder.kpUrl(77), "{\"response\":[{\"anime_url\":\"by-kp\"}]}");
        assert "by-kp".equals(YaniOrder.findYani(mv, fake(m, asked)));
        assert YaniOrder.findYani(new YaniOrder.Movie("tv", 2002, false, "ja", 77, "x", "x", List.of()), fake(m, asked)) == null; // not animation
        // no KP answer: the title search, the same name wins, a far year is left out
        m.clear();
        m.put(YaniOrder.searchUrl("Наруто"), "{\"response\":[{\"anime_url\":\"far\",\"title\":\"Наруто\",\"year\":2010,\"type\":{\"alias\":\"tv\"}},"
            + "{\"anime_url\":\"naruto\",\"title\":\"Наруто\",\"year\":2002,\"type\":{\"alias\":\"tv\"}}]}");
        assert "naruto".equals(YaniOrder.findYani(mv, fake(m, asked)));
        assert YaniOrder.findYani(new YaniOrder.Movie("tv", 2002, true, "en", 0, "Наруто", "N", List.of("Наруто")), fake(m, asked)) == null; // not anime
    }

    void testDataRowsAndEnrich() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put(Yani.recordUrl("naruto"), "{\"response\":{\"anime_id\":10,\"anime_url\":\"naruto\",\"remote_ids\":{\"kp_id\":77,\"shikimori_id\":20},"
            + "\"viewing_order\":[" + TV + "," + OVA + "]}}");
        m.put(YaniOrder.recsUrl(10, true), "{\"response\":[" + TV + "," + OVA + ",{\"anime_id\":13,\"anime_url\":\"x\",\"title\":\"Икс\"}]}");
        // the users' list fails: an empty row, the page goes on
        YaniOrder.Data d = YaniOrder.data("tv46260", "naruto", null, fake(m, new java.util.ArrayList<>()), all -> {
            assert all.size() == 2 + 3;
            all.get(0).tmdb = new Yani.Hit(46260, "tv", "", "", false); // the page's own show
        });
        assert d.order().size() == 2 && d.urls().equals(List.of("naruto", "naruto-ova")) && d.shikimori().equals(List.of("20"));
        assert d.ai().size() == 2 && d.ai().get(0).id == 11 && d.ai().get(1).id == 13 : d.ai().size(); // naruto is the page itself (kp77)
        assert d.users().isEmpty();
        assert YaniOrder.data("tv1", "gone", null, fake(m, new java.util.ArrayList<>()), all -> { }) == null;
    }

    void testShikimoriIds() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put(Yani.recordUrl("a"), "{\"response\":{\"remote_ids\":{\"shikimori_id\":5}}}");
        m.put(Yani.recordUrl("c"), "{\"response\":{\"remote_ids\":{\"shikimori_id\":7}}}");
        long[] ids = YaniOrder.shikimoriIds(List.of("a", "b", "c"), List.of(), fake(m, new java.util.concurrent.CopyOnWriteArrayList<>()), 3000);
        assert ids.length == 3 && ids[0] == 5 && ids[1] == 0 && ids[2] == 7; // a part without an id keeps its place
        assert YaniOrder.shikimoriIds(List.of(), List.of("9", "9", "x"), null, 10).length == 1;
    }
}
