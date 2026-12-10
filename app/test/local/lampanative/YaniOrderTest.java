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
        String prev = Lang.code;
        try {
            Lang.code = "en";
            List<YaniOrder.Line> en = YaniOrder.orderItems(List.of(a, b), 10, "tv46260");
            assert en.get(0).subtitle().equals("ТВ Сериал, season 1, 2002 · ★ 8.5") : en.get(0).subtitle();
            assert en.get(1).subtitle().equals("OVA, 2003 · ★ 7 · in Lampa — inside the series") : en.get(1).subtitle();
            assert YaniOrder.relText("адаптация манги").equals("manga adaptation");
            assert YaniOrder.relText("после 175 серии").equals("after ep. 175");
            assert YaniOrder.relText("приложение к первому фильму").isEmpty();
            Lang.code = "ru";
            List<YaniOrder.Line> l = YaniOrder.orderItems(List.of(a, b), 10, "tv46260");
            assert l.get(0).title().equals("1. Наруто") && l.get(0).subtitle().equals("ТВ Сериал, 1 сезон, 2002 · ★ 8.5") && l.get(0).selected();
            assert l.get(1).title().equals("2. Наруто OVA") && l.get(1).subtitle().equals("OVA, 2003 · ★ 7 · в Lampa — внутри сериала") && !l.get(1).selected();
        } finally {
            Lang.code = prev;
        }
        assert YaniOrder.insideShow(b, null) && !YaniOrder.insideShow(a, null);
        b.tmdb = new Yani.Hit(5, "tv", "", "", false); // another show: inside only on its own page
        assert !YaniOrder.insideShow(b, "tv46260") && YaniOrder.insideShow(b, "tv5");
    }

    void testSameShow() {
        YaniOrder.Entry s1 = e(TV), s2 = e(TV.replace("\"anime_id\":10", "\"anime_id\":16")),
            film = e(OVA.replace("\"anime_id\":11", "\"anime_id\":15").replace("\"ova\"", "\"movie\""));
        s1.tmdb = new Yani.Hit(46260, "tv", "", "", false);
        s2.tmdb = new Yani.Hit(46260, "tv", "", "", false); // a season YummyAnime names apart
        film.tmdb = new Yani.Hit(9, "movie", "", "", false); // a film of its own on TMDB
        List<YaniOrder.Line> l = YaniOrder.orderItems(List.of(s1, film, s2), 10, "tv46260");
        assert YaniOrder.sameShow(new YaniOrder.Data(l, List.of(), List.of(), List.of(), List.of(), "tv46260"))
            .equals(List.of(s1.item.url(), s2.item.url()));
        YaniOrder.Data tvPage = new YaniOrder.Data(l, List.of(), List.of(), List.of(), List.of(), "tv46260");
        assert YaniOrder.around(tvPage, s2.item.url()).equals(List.of(s1.item.url(), s2.item.url()));
        assert YaniOrder.around(tvPage, film.item.url()).equals(List.of(film.item.url())); // a film stands alone
        // on the film's page only the film itself
        assert YaniOrder.sameShow(new YaniOrder.Data(l, List.of(), List.of(), List.of(), List.of(), "movie9")).equals(List.of(film.item.url()));
    }

    void testOvas() {
        YaniOrder.Entry tv = e(TV), ova = e(OVA), other = e(OVA.replace("\"anime_id\":11", "\"anime_id\":13")),
            unknown = e(OVA.replace("\"anime_id\":11", "\"anime_id\":14")),
            movie = e(OVA.replace("\"anime_id\":11", "\"anime_id\":15").replace("\"ova\"", "\"movie\""));
        tv.tmdb = new Yani.Hit(46260, "tv", "", "", false); // a main season of the show
        ova.tmdb = new Yani.Hit(46260, "tv", "", "", true); // a special TMDB keeps inside the show
        other.tmdb = new Yani.Hit(5, "tv", "", "", false); // another title
        List<YaniOrder.Line> l = YaniOrder.orderItems(List.of(tv, ova, other, unknown, movie), 10, "tv46260");
        List<YaniOrder.Line> o = YaniOrder.ovas(l, 46260);
        // matched special + unmapped special (e.g. Episode 0 "Guardian Fitz"); movies and other shows left out
        assert o.size() == 2 && o.get(0).card() == ova && o.get(1).card() == unknown : o.size();
        assert YaniOrder.ovas(l, 5).size() == 2 && YaniOrder.ovas(l, 5).get(0).card() == other; // each show keeps its own + unmapped
        assert YaniOrder.ovaMeta(ova).equals("★ 7 • 2003 • OVA") : YaniOrder.ovaMeta(ova);
        assert YaniOrder.posterOf(new JSONObject("{\"poster\":{\"medium\":\"//static.yani.tv/p.jpg\"}}")).equals("https://static.yani.tv/p.jpg");
        assert YaniOrder.posterOf(new JSONObject("{\"poster\":{\"big\":\"https://static.yani.tv/b.jpg\"}}")).equals("https://static.yani.tv/b.jpg");
        assert YaniOrder.posterOf(new JSONObject("{}")).isEmpty();
    }

    void testSeasonOf() {
        YaniOrder.Entry s1 = e("{\"anime_id\":1,\"anime_url\":\"a1\",\"title\":\"Mushoku Tensei\",\"type\":{\"alias\":\"tv\"}}");
        YaniOrder.Entry s1p2 = e("{\"anime_id\":2,\"anime_url\":\"a2\",\"title\":\"Mushoku Tensei Part 2\",\"type\":{\"alias\":\"tv\"}}");
        YaniOrder.Entry sp = e("{\"anime_id\":3,\"anime_url\":\"a3\",\"title\":\"Mushoku Tensei Special\",\"type\":{\"alias\":\"special\"}}");
        YaniOrder.Entry s2 = e("{\"anime_id\":4,\"anime_url\":\"a4\",\"title\":\"Mushoku Tensei Season 2\",\"type\":{\"alias\":\"tv\"}}");
        YaniOrder.Entry s2p2 = e("{\"anime_id\":5,\"anime_url\":\"a5\",\"title\":\"Mushoku Tensei Season 2 Part 2\",\"type\":{\"alias\":\"tv\"}}");
        YaniOrder.Entry s3 = e("{\"anime_id\":6,\"anime_url\":\"a6\",\"title\":\"Mushoku Tensei Season 3\",\"type\":{\"alias\":\"tv\"}}");
        List<YaniOrder.Line> order = YaniOrder.orderItems(List.of(s1, s1p2, sp, s2, s2p2, s3), 1, "tv94664");
        List<Film.Season> seasons = List.of(new Film.Season(1, 23), new Film.Season(2, 24), new Film.Season(3, 14));
        assert YaniOrder.seasonOf(order, s1, seasons, 94664) == 1;
        assert YaniOrder.seasonOf(order, s1p2, seasons, 94664) == 1;
        assert YaniOrder.seasonOf(order, s2, seasons, 94664) == 2;
        assert YaniOrder.seasonOf(order, s2p2, seasons, 94664) == 2;
        assert YaniOrder.seasonOf(order, s3, seasons, 94664) == 3;
        // consecutive TV seasons of this show merge: S1+S1P2 -> "1. Season 1", OVA stays, S2+S2P2+S3 -> "3. Seasons 2–3"
        Yani.Hit show = new Yani.Hit(94664, "tv", "", "", false);
        for (YaniOrder.Entry x : List.of(s1, s1p2, s2, s2p2, s3)) x.tmdb = show;
        String prev = Lang.code;
        try {
            Lang.code = "en";
            List<YaniOrder.OrderRow> rows = YaniOrder.viewOrder(order, seasons, 94664, "tv94664", "Mushoku Tensei");
            assert rows.size() == 3 : rows;
            assert rows.get(0).title().equals("1. Season 1") && rows.get(0).season() == 1 && rows.get(0).selected();
            assert rows.get(1).title().equals("2. Special") && rows.get(1).season() == 0 : rows.get(1).title();
            assert rows.get(2).title().equals("3. Seasons 2–3") && rows.get(2).season() == 2 && !rows.get(2).selected();
            Lang.code = "ru";
            List<YaniOrder.OrderRow> ru = YaniOrder.viewOrder(order, seasons, 94664, "tv94664", "Mushoku Tensei");
            assert ru.get(0).title().equals("1. Сезон 1") && ru.get(2).title().equals("3. Сезоны 2–3");
            assert YaniOrder.shortTitle("Mushoku Tensei: Jobless Reincarnation - Eris the Goblin Slayer", "Mushoku Tensei: Jobless Reincarnation")
                .equals("Eris the Goblin Slayer");
            assert YaniOrder.shortTitle("Mushoku Tensei: Jobless Reincarnation 2nd Season - Episode 0 \"Guardian Fitz\"", "Mushoku Tensei: Jobless Reincarnation")
                .equals("2nd Season - Episode 0 \"Guardian Fitz\"");
            assert YaniOrder.shortTitle("Реинкарнация безработного: Эрис, убийца гоблинов", "Реинкарнация безработного: История о приключениях в другом мире")
                .equals("Эрис, убийца гоблинов");
            assert YaniOrder.shortTitle("Boruto: Naruto Next Generations", "Naruto").equals("Boruto: Naruto Next Generations");
            assert YaniOrder.shortTitle("Naruto", "Naruto").equals("Naruto");
        } finally {
            Lang.code = prev;
        }
    }

    void testNote() {
        String prev = Lang.code;
        try {
            Lang.code = "en";
            assert YaniOrder.note("X", 0).equals("\"X\" has no separate card. Look inside the series: Specials (season 0)");
            assert YaniOrder.note("X", 3).endsWith("(season 0), episode 3");
            Lang.code = "ru";
            assert YaniOrder.note("Х", 0).equals("«Х» — в Lampa нет отдельной карточки. Ищи в сериале: «Спецвыпуски» (сезон 0)");
            assert YaniOrder.note("Х", 3).endsWith("(сезон 0), серия 3");
        } finally {
            Lang.code = prev;
        }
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
