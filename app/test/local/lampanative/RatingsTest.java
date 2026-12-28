package local.lampanative;

import java.util.List;
import java.util.Map;

class RatingsTest {
    private static Film.Score s(String label, String text, int value) {
        return new Film.Score(label, text, value);
    }

    private static RatingPlugin.Score r(String label, String text, int value) {
        return new RatingPlugin.Score(label, text, value);
    }

    // What a plugin gives is cut to what the line can hold: 4 scores, a label of 6 characters, a text of 5, a value of 0 to 100.
    void testCleanLimits() {
        List<Film.Score> got = RatingRunner.clean(java.util.Arrays.asList(r("RT", "93%", 93), null, r("Rotten Tomatoes", "7.3", 150), r("MC", "", 50), r("MC", "100/100", 50),
            r(null, "5", 5), r("MC", null, 5), r("A", "1", -5), r("B", "2", 20), r("C", "3", 30), r("D", "4", 40)));
        assert got.equals(List.of(s("RT", "93%", 93), s("Rotten", "7.3", 100), s("A", "1", 0), s("B", "2", 20))) : got;
        assert RatingRunner.clean(null).isEmpty();
        assert RatingRunner.clean(List.of(r("  R\n T ", " 9 ", 9))).equals(List.of(s("R T", "9", 9))); // control characters and padding go
    }

    // The app's own labels are the app's: a plugin can't put a score of its own under КП, IMDb, TMDB or Shikimori's.
    void testOwnLabelsAreRefused() {
        List<Film.Score> got = RatingRunner.clean(List.of(r("IMDb", "9.9", 99), r("imdb", "9.9", 99), r("КП", "9.9", 99), r("kp", "9.9", 99), r("TMDB", "9", 90),
            r("Shiki", "9", 90), r("SHIKI", "9", 90), r("RT", "93%", 93)));
        assert got.equals(List.of(s("RT", "93%", 93))) : got;
    }

    // The plugins' scores come in the order of their ids, each in the order it gave them; the first of a label stays.
    void testCombine() {
        List<Film.Score> got = Ratings.combine(List.of(List.of(s("RT", "93%", 93), s("MC", "79", 79)), List.of(s("MC", "1", 1), s("AB", "5", 50))));
        assert got.equals(List.of(s("RT", "93%", 93), s("MC", "79", 79), s("AB", "5", 50))) : got;
        assert Ratings.combine(List.of()).isEmpty();
        assert Ratings.combine(List.of(List.of(s("TMDB", "1", 1), s("rt", "1", 1)), List.of(s("RT", "2", 2)))).equals(List.of(s("rt", "1", 1)));
    }

    // 6 scores in a film's line, 5 on the billboard, the plugins' last ones to go.
    void testCap() {
        List<Film.Score> all = List.of(s("TMDB", "7", 70), s("КП", "8", 80), s("IMDb", "8", 80), s("RT", "9", 90), s("MC", "9", 90), s("AB", "5", 50), s("CD", "5", 50));
        assert Ratings.cap(all, Ratings.CARD).size() == 6 && Ratings.cap(all, Ratings.CARD).get(5).label().equals("AB");
        assert Ratings.cap(all, Ratings.BILLBOARD).size() == 5 && Ratings.cap(all.subList(0, 2), 5).size() == 2;
    }

    // What is kept: scores by title, forgotten after a day and past 500 titles; an empty answer stays; garbage is nothing.
    void testCache() {
        Map<String, RatingCache.Entry> all = new java.util.HashMap<>();
        all.put("movie_1", new RatingCache.Entry(1000, List.of(s("RT", "93%", 93))));
        all.put("tv_2", new RatingCache.Entry(1000, List.of()));
        String json = RatingCache.json(all);
        Map<String, RatingCache.Entry> back = RatingCache.parse(json, 2000, 5000, 500);
        assert back.equals(all) : back;
        assert RatingCache.parse(json, 7000, 5000, 500).isEmpty(); // too old
        assert RatingCache.parse(json, 2000, 5000, 1).size() == 1;
        assert RatingCache.parse("garbage", 2000, 5000, 500).isEmpty() && RatingCache.parse("{\"a\":5,\"b\":[1,2]}", 2000, 5000, 500).isEmpty();
        Map<String, RatingCache.Entry> many = new java.util.HashMap<>();
        for (int i = 0; i < 600; i++) many.put("movie_" + i, new RatingCache.Entry(1000 + i, List.of()));
        Map<String, RatingCache.Entry> kept = RatingCache.parse(RatingCache.json(many), 2000, 5000, 500);
        assert kept.size() == 500 && kept.containsKey("movie_599") && !kept.containsKey("movie_0"); // the newest stay
    }
}
