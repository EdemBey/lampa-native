package local.lampanative;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

class RatingsTest {
    static List<Ratings.Row> rows() {
        return List.of(new Ratings.Row(1, new int[] {90, 86, 0, 82}), new Ratings.Row(2, new int[] {86, 100}),
            new Ratings.Row(3, new int[] {70, 95, 99, 94, 80, 79}));
    }

    static List<Film.Season> seasons(int... counts) {
        List<Film.Season> s = new java.util.ArrayList<>();
        for (int i = 0; i < counts.length; i++) s.add(new Film.Season(i + 1, counts[i]));
        return s;
    }

    static int[] range(int n) { // 1, 2, ... n: each score says which episode it was
        return java.util.stream.IntStream.rangeClosed(1, n).toArray();
    }

    // IMDb's scores into the app's own seasons (TMDB's): an episode without one is 0, the app's rows as they are.
    void testImdb() throws Exception {
        List<Ratings.Row> r = Ratings.imdb(seasons(3, 2), "{\"d\":[[1,[90,86,0]],[2,[100]]]}");
        assert r.size() == 2 && Arrays.equals(r.get(0).score(), new int[] {90, 86, 0});
        assert r.get(1).season() == 2 && Arrays.equals(r.get(1).score(), new int[] {100, 0}) : "its last one unrated";
        assert Ratings.url("tt0903747").equals(Home.worker + "/ratings/tt0903747");
        List<Ratings.Row> more = Ratings.imdb(seasons(10, 8), "{\"d\":[[1,[80,80,80,80,80,80,80,80,80,80]],[2,[80,80,80,80,80,80,80,80,91]]]}");
        assert more != null && more.get(1).score().length == 8 : "one episode TMDB hasn't got: left out";
    }

    // Numbered another way than the app's seasons (its names, marks and sources): not shown as another episode's score.
    void testImdbNumberedAnotherWay() throws Exception {
        assert Ratings.imdb(seasons(16), "{\"d\":[[1,[80,80,80,80,80,80,80,80]],[2,[80,80,80,80,80,80,80,80]]]}") == null;
        assert Ratings.imdb(seasons(5), "{\"d\":[[1,[0,0,0]]]}") == null && Ratings.imdb(seasons(5), "{\"d\":[]}") == null : "nothing rated";
        // One Piece: one season of all its episodes on IMDb, TMDB's seasons count on through them
        String all = "{\"d\":[[1," + Arrays.toString(range(90)).replace(" ", "") + "]]}";
        List<Ratings.Row> r = Ratings.imdb(seasons(40, 30, 25), all);
        assert r.get(1).score()[0] == 41 && r.get(2).score()[0] == 71 && r.get(2).score()[19] == 90 && r.get(2).score()[20] == 0;
        assert Ratings.imdb(seasons(2, 2), "{\"d\":[[2,[70,71]]]}").get(1).score()[0] == 70 : "only the second rated: in its place";
        List<Ratings.Row> soon = Ratings.imdb(seasons(10, 3), "{\"d\":[[1,[80,80,80,80,80,80,80,80,80,80,91]]]}");
        assert soon.get(1).score()[0] == 0 : "one more than TMDB's first season isn't the second's first";
        assert Ratings.imdb(seasons(6, 8), "{\"d\":[[1,[80,80,80,80,80,80,80]]]}") == null : "nor in a short one";
        assert Ratings.imdb(seasons(40, 30), all) == null : "a fifth of it has no place: numbered another way";
    }

    // TMDB's fallback: every score unread (-1) until its season is; then no votes is 0.
    void testTmdb() {
        List<Ratings.Row> r = Ratings.blank(List.of(new Film.Season(1, 3), new Film.Season(2, 0), new Film.Season(3, 2)), -1);
        assert r.size() == 2 && r.get(1).season() == 3 && r.get(0).score()[2] == -1 : "an empty season has no row";
        Ratings.fill(r.get(0), List.of(new Film.Episode(1, "a", 0, "", "", "", 86), new Film.Episode(3, "c", 0, "", "", "", 91),
            new Film.Episode(4, "d", 0, "", "", "", 99)), 0);
        assert Arrays.equals(r.get(0).score(), new int[] {86, 0, 91}) : "past the season's count: left out";
        List<Film.Episode> counted = List.of(new Film.Episode(4, "a", 0, "", "", "", 70), new Film.Episode(5, "b", 24, "", "", "", 71));
        Ratings.fill(r.get(1), counted, Ratings.before(r, 3)); // counted on from the 3 before, as One Piece's
        assert Ratings.before(r, 3) == 3 && Ratings.before(r, 1) == 0;
        assert Arrays.equals(r.get(1).score(), new int[] {70, 71});
        assert Ratings.about(counted, 2, 3).name().equals("b") && Ratings.about(counted, 3, 3) == null && Ratings.about(List.of(), 1, 0) == null;
        List<Film.Episode> long2 = new java.util.ArrayList<>();
        for (int n = 11; n <= 30; n++) long2.add(new Film.Episode(n, "e" + n, 0, "", "", "", n));
        Ratings.Row second = new Ratings.Row(2, new int[20]);
        Ratings.fill(second, long2, 10); // longer than the season before it
        assert second.score()[0] == 11 && second.score()[19] == 30 && Ratings.about(long2, 1, 10).name().equals("e11");
        List<Film.Episode> lacks = List.of(new Film.Episode(2, "two", 0, "", "", "", 1), new Film.Episode(3, "three", 0, "", "", "", 2));
        assert Ratings.about(lacks, 1, 5) == null && Ratings.about(lacks, 2, 5).name().equals("two") : "only its first is missing";
        List<Film.Episode> zero = List.of(new Film.Episode(0, "pilot", 0, "", "", "", 1), new Film.Episode(1, "one", 0, "", "", "", 2));
        assert Ratings.about(zero, 1, 0).name().equals("one") : "an episode 0 shifts nothing";
    }

    // One season read at a time: the focused one first, then (TMDB's scores) the others on the screen, each once.
    void testNext() {
        List<Ratings.Row> r = rows();
        assert Ratings.next(r, Set.of(), 1, 0, 3, true) == 1;
        assert Ratings.next(r, Set.of(2), 1, 0, 3, true) == 0 && Ratings.next(r, Set.of(2, 1), 1, 0, 3, true) == 2;
        assert Ratings.next(r, Set.of(2, 1), 1, 0, 2, true) == -1 : "the third isn't on the screen";
        assert Ratings.next(r, Set.of(2), 1, 0, 3, false) == -1 : "IMDb's: only the focused one, for its name";
        assert Ratings.next(r, Set.of(1, 2, 3), 1, 0, 9, true) == -1;
    }

    // The design's bands: 9.5+, 9.0+, 8.0+, below 8; the cell says 8.6, and 10 for ten.
    void testBandsAndText() {
        int[] f = Ratings.FIXED;
        assert Ratings.band(100, f) == 3 && Ratings.band(95, f) == 3 && Ratings.band(94, f) == 2 && Ratings.band(90, f) == 2;
        assert Ratings.band(89, f) == 1 && Ratings.band(80, f) == 1 && Ratings.band(79, f) == 0 && Ratings.band(-1, f) == 0;
        assert Arrays.equals(Ratings.legend(f), new String[] {"9.5+", "9.0+", "8.0+", "below 8"});
        assert Ratings.text(86).equals("8.6") && Ratings.text(100).equals("10") && Ratings.text(90).equals("9.0");
        assert Ratings.text(0).isEmpty() && Ratings.text(-1).isEmpty();
        assert Ratings.best(rows()) == 100 && Ratings.best(List.of()) == 0;
        assert Ratings.best(List.of(new Ratings.Row(1, new int[] {90}), new Ratings.Row(2, new int[] {-1}))) == 0
            : "a season unread: nothing is called the best yet";
    }

    static List<Ratings.Row> one(int... scores) {
        return List.of(new Ratings.Row(1, scores));
    }

    // A quarter of its episodes at 8.0 or more: the design's steps. Else the series' own quarters (Foundation on TMDB:
    // 5.2 to 7.6), the steps' scores on the legend.
    void testSeriesBands() {
        assert Ratings.steps(rows()) == Ratings.FIXED : "IMDb's scale fits it";
        List<Ratings.Row> foundation = List.of(new Ratings.Row(1, new int[] {76, 69, 65, 64, 64, 62, 64, 64, 66, 65}),
            new Ratings.Row(2, new int[] {64, 61, 62, 62, 63, 65, 66, 70, 73, 71}),
            new Ratings.Row(3, new int[] {61, 52, 58, 60, 65, 64, 62, 63, 64, 72}));
        int[] s = Ratings.steps(foundation);
        assert Arrays.equals(s, new int[] {66, 64, 62}) : Arrays.toString(s);
        assert Ratings.band(76, s) == 3 && Ratings.band(66, s) == 3 && Ratings.band(65, s) == 2 && Ratings.band(62, s) == 1;
        assert Ratings.band(61, s) == 0 && Ratings.band(0, s) == 0 && Ratings.band(-1, s) == 0 : "lower, none, not read";
        assert Arrays.equals(Ratings.legend(s), new String[] {"6.6+", "6.4+", "6.2+", "lower"});
        assert Arrays.equals(Ratings.steps(one(100, 65, 64, 63, 62, 61, 60, 59)), new int[] {65, 63, 61})
            : "one 10 of TMDB's few votes doesn't decide the scale";
        assert Ratings.steps(one(70, 60, 50)) == Ratings.FIXED : "too few to rank";
        assert Ratings.steps(one(64, 64, 64, 64, 64)) == Ratings.FIXED : "all the same: nothing to rank";
        assert Ratings.steps(List.of()) == Ratings.FIXED && Ratings.steps(one(-1, -1, -1, -1)) == Ratings.FIXED;
        int[] ties = Ratings.steps(one(70, 70, 70, 70, 70, 60, 50, 40));
        assert Arrays.equals(ties, new int[] {70, 70, 60}) && Ratings.band(70, ties) == 3 : "a tie takes the higher band";
        assert Arrays.equals(Ratings.legend(ties), new String[] {"7.0+", "", "6.0+", "lower"}) : "an empty band: no chip";
        assert Arrays.equals(Ratings.steps(List.of(new Ratings.Row(1, new int[] {0, 70, -1, 65}), new Ratings.Row(2, new int[] {60, 0, 55}))),
            new int[] {70, 65, 60}) : "only the rated ones are ranked";
    }

    void testFoot() {
        Film.Episode oz = new Film.Episode(14, "Ozymandias", 47, "", "", "", 0);
        assert Ratings.title(5, 14, oz).equals("S5 E14 · Ozymandias");
        assert Ratings.title(5, 14, null).equals("S5 E14");
        assert Ratings.title(5, 14, new Film.Episode(14, "Episode 14", 0, "", "", "", 0)).equals("S5 E14") : "TMDB's stand-in";
        assert Ratings.title(2, 1, new Film.Episode(62, "Episode 62", 0, "", "", "", 0)).equals("S2 E1");
        assert Ratings.line("IMDb", 100, true, 47, "").equals("IMDb 10 · the best of the series · 47m · not watched yet");
        assert Ratings.line("IMDb", 93, false, 0, "Watched").equals("IMDb 9.3 · watched");
        assert Ratings.line("TMDB", 0, true, 62, "Watching · 19 min left").equals("no TMDB rating · 1h 2m · watching · 19 min left");
        assert Ratings.line("TMDB", -1, false, 0, "").equals("not watched yet") : "not read yet: nothing said of it";
    }

    // Left/Right stay in the row and stop at its ends; Up/Down keep the episode, or take the last of a shorter season.
    void testMove() {
        List<Ratings.Row> r = rows();
        assert Arrays.equals(Ratings.move(r, 0, 3, 0, 1), new int[] {0, 3}) : "the end of its row: nothing";
        assert Arrays.equals(Ratings.move(r, 0, 0, 0, -1), new int[] {0, 0});
        assert Arrays.equals(Ratings.move(r, 0, 3, 1, 0), new int[] {1, 1}) : "the last of a shorter season";
        assert Arrays.equals(Ratings.move(r, 0, 2, -1, 0), new int[] {0, 2}) : "the first season: stays";
        assert Arrays.equals(Ratings.move(r, 2, 1, 1, 0), new int[] {2, 1});
        assert Arrays.equals(Ratings.move(r, 2, 4, 0, 5), new int[] {2, 5}) : "held: five at once, stops at the end";
        assert Ratings.step(0) == 1 && Ratings.step(5) == 1 && Ratings.step(6) == 5;
    }

    // The window moves the least: down past the last row shown scrolls one, back up to the first scrolls one.
    void testWindow() {
        assert Ratings.first(36, 7, 0, 0) == 0 && Ratings.first(36, 7, 6, 0) == 0;
        assert Ratings.first(36, 7, 7, 0) == 1 && Ratings.first(36, 7, 35, 29) == 29;
        assert Ratings.first(36, 7, 2, 3) == 2 && Ratings.first(5, 7, 4, 0) == 0 : "fewer than fit";
        assert Ratings.first(1180, 16, 1179, 0) == 1164;
    }
}
