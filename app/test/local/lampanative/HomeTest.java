package local.lampanative;

import java.util.List;

class HomeTest {
    static final String JSON = """
        {"rows": [
          ["Watching now", [[791523, "movie", "Wildwood", "2026", "/a.jpg", 86, "/b.jpg"],
                            [1399, "tv", "Game of Thrones", "2011", "/p.jpg", 85, ""]]],
          ["Top series", []]
        ]}""";

    void testParsesRowsInOrder() throws Exception {
        List<Home.Row> rows = Home.parse(JSON);
        assert rows.size() == 2 : rows;
        assert rows.get(0).title().equals("Watching now") : rows.get(0).title();
        assert rows.get(1).title().equals("Top series") && rows.get(1).cards().isEmpty() : rows.get(1);
    }

    void testParsesEveryCardField() throws Exception {
        Home.Card first = Home.parse(JSON).get(0).cards().get(0);
        assert first.equals(new Home.Card(791523, "movie", "Wildwood", "2026", "/a.jpg", 86, "/b.jpg")) : first;
        assert Home.parse(JSON).get(0).cards().get(1).type().equals("tv");
    }

    // A card without a score (TMDB has no votes yet) or a backdrop (a /home cached from before it had one) still
    // parses: no badge, no backdrop.
    void testMissingScoreAndBackdrop() throws Exception {
        Home.Card c = Home.parse("{\"rows\": [[\"r\", [[1, \"movie\", \"n\", \"2020\", \"/p\"]]]]}").get(0).cards().get(0);
        assert c.score() == 0 && c.backdrop().isEmpty() : c;
    }

    // For you's row title while a card is focused: why the card is there, from /mine's "because".
    void testForYouTitle() {
        assert Home.forYouTitle("loved Up").equals("For you · because you loved Up");
        assert Home.forYouTitle(null).equals("For you") && Home.forYouTitle("").equals("For you");
    }

    // Settings → Country: Off first, then by name; a code not listed reads Off; Home's address has the country only when set
    void testCountries() {
        List<String[]> all = Home.COUNTRY_LIST;
        assert all.get(0)[0].isEmpty() && all.get(0)[1].equals("Off");
        java.text.Collator byName = java.text.Collator.getInstance(java.util.Locale.ENGLISH); // Réunion before Romania
        for (int i = 2; i < all.size(); i++) assert byName.compare(all.get(i - 1)[1], all.get(i)[1]) < 0 : all.get(i)[1];
        assert Home.countryName("BG").equals("Bulgaria") && Home.countryName("").equals("Off")
            && Home.countryName("XX").equals("Off");
        assert Home.url("https://w", "").equals("https://w/home");
        assert Home.url("https://w", "BG").equals("https://w/home?country=BG");
    }

    void testBrokenJsonThrows() {
        try {
            Home.parse("{\"rows\": 5}");
            assert false : "expected an exception";
        } catch (org.json.JSONException expected) {
            // the screen shows its retry message
        }
    }

    void testScoreColorsLikeLampa() {
        assert Home.scoreColor(70) == Home.GREEN && Home.scoreColor(97) == Home.GREEN;
        assert Home.scoreColor(50) == Home.ORANGE && Home.scoreColor(69) == Home.ORANGE;
        assert Home.scoreColor(49) == Home.RED && Home.scoreColor(1) == Home.RED;
    }

    // Poster rating pill (theme.js .card__vote + vote_colour.js): 1-10 one-decimal text, green >=8, blue 6-7.9, orange 4-5.9.
    void testPosterVoteBadge() {
        assert Home.voteText(77).equals("7.7") && Home.voteText(80).equals("8.0") && Home.voteText(0).isEmpty();
        assert Home.voteColor(85) == Home.VOTE_GREEN && Home.voteColor(80) == Home.VOTE_GREEN;
        assert Home.voteColor(79) == Home.VOTE_BLUE && Home.voteColor(60) == Home.VOTE_BLUE;
        assert Home.voteColor(59) == Home.VOTE_ORANGE && Home.voteColor(40) == Home.VOTE_ORANGE;
        assert Home.voteColor(39) == Home.VOTE_RED;
    }

    // Billboard header over Home's rows (theme.js .lampa-bb): chip, year + up to 3 genres (no runtime/seasons), ratings.
    void testHeroBillboardFormatting() {
        Home.Card movie = new Home.Card(1, "movie", "The Hunger Games", "2026", "/p.jpg", 77, "/b.jpg");
        Home.Card tv = new Home.Card(2, "tv", "Dexter: Resurrection", "2025", "/p.jpg", 87, "/b.jpg");
        assert Home.heroChip(movie).equals("MOVIES") && Home.heroChip(tv).equals("SERIES");
        assert Home.heroMeta("2026", "2026 · 1h 49m · Sci-Fi, Action, Adventure, Drama")
            .equals("2026 · Sci-Fi, Action, Adventure");
        assert Home.heroMeta("2025", "2025 · 2 seasons · Crime, Drama, Mystery")
            .equals("2025 · Crime, Drama, Mystery");
        assert Home.heroMeta("2026", "2026 · 58m").equals("2026");
        assert Home.heroMeta("2026", "").equals("2026");

        List<Home.Rate> fromCardOnly = Home.heroRates(77, List.of());
        assert fromCardOnly.equals(List.of(new Home.Rate("★", 0xffffc83d, "7.7"))) : fromCardOnly;
        assert Home.heroRates(0, List.of()).isEmpty();

        List<Home.Rate> full = Home.heroRates(77, List.of(
            new Film.Score("Excellent", "84", 84),
            new Film.Score("TMDB", "7.8", 78),
            new Film.Score("IMDb", "7.5", 75),
            new Film.Score("SHIKI", "8.3", 83)));
        assert full.equals(List.of(
            new Home.Rate("★", 0xffffc83d, "7.8"),
            new Home.Rate("IMDb", 0xfff5c518, "7.5"),
            new Home.Rate("Shiki", 0xff7fa8ff, "8.3"))) : full;
    }

    // The open film survives process death (killed while DDD plays): onSaveInstanceState → onCreate.
    void testCardRoundTrip() {
        Home.Card c = new Home.Card(155, "movie", "The Dark Knight", "2008", "/p.jpg", 85, "");
        assert Home.Card.of(c.save()).equals(c);
        assert Home.Card.of(null) == null;
    }

    // First setup (Main.configure): an https host with no path, a long enough token, nothing else.
    void testValidSetup() {
        assert Home.valid("server", "https://w.me.workers.dev") && Home.valid("server", "https://10.0.0.2:8443");
        assert !Home.valid("server", "http://w.me.workers.dev") && !Home.valid("server", "https://w.dev/x")
            && !Home.valid("server", "https://w.dev/");
        assert Home.valid("token", "0123456789abcdef0123") && !Home.valid("token", "short")
            && !Home.valid("token", "has space 0123456789");
    }

    // Where focus goes when your rows are drawn again: the film that had it, wherever it moved, else the first.
    void testFocusIndex() {
        Home.Card a = new Home.Card(1, "movie", "A", "", "", 0, ""), b = new Home.Card(2, "movie", "B", "", "", 0, ""),
            tv = new Home.Card(2, "tv", "B", "", "", 0, "");
        List<Home.Card> now = java.util.Arrays.asList(a, null, tv, b);
        assert Home.focusIndex(now, b, false) == 3 : "a film is found by id and type, a series 2 is not movie 2";
        assert Home.focusIndex(now, tv, false) == 2;
        assert Home.focusIndex(now, new Home.Card(9, "movie", "Gone", "", "", 0, ""), false) == 0 : "left the rows: the first";
        assert Home.focusIndex(now, HISTORY_TAG, false) == 0 : "History tile had it: the first (the tile itself is Main's)";
        assert Home.focusIndex(now, null, true) == 0 : "the card Home focused at start moves in";
        assert Home.focusIndex(now, null, false) == -1 : "focus was somewhere else: left alone";
        assert Home.focusIndex(List.of(), b, true) == -1;
    }

    private static final String HISTORY_TAG = "history";

    // /mine on disk: only an answer that changed and was drawn.
    void testKeepMine() {
        assert Home.keepMine("old", "new", "new");
        assert !Home.keepMine("same", "same", "same") : "unchanged";
        assert !Home.keepMine("old", "garbage", "old") : "not valid: not drawn, the good one stays on disk";
    }

    // A TMDB JSON null path is "", never the text "null" (it became .../w185null); an address with no file asks for nothing.
    void testNoImagePath() throws Exception {
        var o = new org.json.JSONObject("{\"id\":5,\"title\":\"X\",\"poster_path\":null,\"backdrop_path\":\"/b.jpg\"}");
        Home.Card c = Home.Card.tmdb(o, "movie");
        assert c.poster().isEmpty() && c.backdrop().equals("/b.jpg") : c;
        assert Home.noImage("https://image.tmdb.org/t/p/w185null") && Home.noImage("https://image.tmdb.org/t/p/w300")
            && Home.noImage(null);
        assert !Home.noImage("https://image.tmdb.org/t/p/w300/abc.jpg");
    }
}
