package local.lampanative;

import java.time.LocalDate;
import java.util.List;

class SearchTest {
    // The worker's /search, the query encoded.
    void testUrl() {
        assert Search.url("тёмный р & co").equals(Home.worker + "/search?v=2&q=%D1%82%D1%91%D0%BC%D0%BD%D1%8B%D0%B9+%D1%80+%26+co")
            : Search.url("тёмный р & co");
    }

    // No worker: /search is built in the app from TMDB's multi search (people and posterless entries dropped).
    void testWorkerlessSearch() throws Exception {
        assert Workerless.serves("/search?v=2&q=iron+man") && Workerless.serves("/search") && !Workerless.serves("/season/1");
        String tmdb = "{\"results\": [{\"media_type\":\"movie\",\"id\":1726,\"title\":\"Iron Man\","
            + "\"release_date\":\"2008-04-30\",\"poster_path\":\"/i.jpg\",\"vote_average\":7.65,\"backdrop_path\":\"/b.jpg\"},"
            + "{\"media_type\":\"person\",\"id\":3223,\"name\":\"Robert Downey Jr.\",\"poster_path\":\"/p.jpg\"},"
            + "{\"media_type\":\"tv\",\"id\":5,\"name\":\"Iron Chef\",\"first_air_date\":\"1993-10-10\",\"poster_path\":\"/c.jpg\"},"
            + "{\"media_type\":\"movie\",\"id\":9,\"title\":\"No poster\",\"poster_path\":null}]}";
        List<Home.Card> r = Search.parse(Workerless.search(new org.json.JSONObject(tmdb)));
        assert r.size() == 2 : r.size();
        assert r.get(0).id() == 1726 && r.get(0).name().equals("Iron Man") && r.get(0).year().equals("2008") : r.get(0);
        assert r.get(1).id() == 5 && r.get(1).name().equals("Iron Chef") : r.get(1);
    }

    void testParsesHomeCards() throws Exception {
        List<Home.Card> r = Search.parse("{\"results\": [[155, \"movie\", \"The Dark Knight\", \"2008\", \"/k.jpg\", 85, "
            + "\"/kb.jpg\"]]}");
        assert r.size() == 1 && r.get(0).id() == 155 && r.get(0).name().equals("The Dark Knight");
        assert Search.parse("{\"results\": []}").isEmpty();
    }

    // Alphabetical grids, 6 to a row (a remote moves through a b c faster than through QWERTY).
    // A pause ends: asked unless those results are shown, or that query is still out ("dark" → "dark ").
    void testAsks() {
        assert Search.asks("dark", null, null);
        assert !Search.asks("dark", "dark", null);
        assert !Search.asks("dark", "dar", "dark");
        assert Search.asks("dark", "dar", "darkn");
    }

    void testKeyboards() {
        assert Search.EN.length() == 36 && Search.EN.startsWith("abcdef") && Search.EN.endsWith("567890");
        assert Search.RU.length() == 33 && Search.RU.startsWith("абвгде") && Search.RU.contains("ё");
        // the computer layouts hold every letter and digit of the alphabetical ones, once each
        for (String[] l : new String[][] {{String.join("", Search.QWERTY), Search.EN}, {String.join("", Search.JCUKEN), Search.RU + "1234567890"}}) {
            assert l[0].length() == l[1].length() && l[0].chars().allMatch(c -> l[1].indexOf(c) >= 0) : l[0];
        }
    }

    // Space: never first, never twice; ⌫ takes the last character.
    void testTyping() {
        assert Search.type("dar", "k").equals("dark");
        assert Search.type("dark", " ").equals("dark ") && Search.type("dark ", " ").equals("dark ");
        assert Search.type("", " ").isEmpty();
        assert Search.erase("dark").equals("dar") && Search.erase("").isEmpty();
        assert Search.type("x".repeat(100), "y").length() == 100 : "the worker reads 100";
    }

    // The last searches, newest first, each once, at most 8; kept as lines in the settings.
    void testRecent() {
        assert Search.remember("", "dark").equals("dark");
        assert Search.remember("dark\ninter", "inter").equals("inter\ndark");
        assert Search.remember("a\nb\nc\nd\ne\nf\ng\nh", "x").equals("x\na\nb\nc\nd\ne\nf\ng");
        assert Search.remember("dark", "  ").equals("dark") : "nothing typed: nothing kept";
        assert Search.recent("inter\ndark").equals(List.of("inter", "dark")) && Search.recent("").isEmpty();
    }

    // A heard request with a line break is one line: the saved list is split on them.
    void testRememberOneLine() {
        assert Search.remember("", "dark\n knight  ").equals("dark knight");
        assert Search.recent(Search.remember("a", "b\nc")).equals(java.util.List.of("b c", "a"));
    }

    void testDifferent() {
        assert Search.different("Scare me", List.of()).equals("Scare me") : "nothing shown yet";
        assert Search.different("Scare me", List.of("Alien", "Heat")).equals("Scare me. Not: Alien; Heat");
        List<String> many = new java.util.ArrayList<>();
        for (int i = 0; i < 60; i++) many.add("A long film title number " + i);
        String s = Search.different("Scare me", many);
        assert s.length() <= 1000 : s.length();
        assert s.contains("number 59") && !s.contains("number 19;") : "the newest kept";
    }

    // The first theme, 1 December to 14 January only.
    void testHoliday() {
        for (String on : List.of("2026-12-01", "2026-12-31", "2027-01-01", "2027-01-14")) {
            assert Search.holiday(LocalDate.parse(on)).label().equals("New Year and Christmas films") : on;
        }
        for (String off : List.of("2026-11-30", "2027-01-15", "2027-02-01", "2026-07-14")) {
            assert Search.holiday(LocalDate.parse(off)) == null : off;
        }
    }

    void testWhereOn() {
        Home.Card lasso = new Home.Card(97546, "tv", "Ted Lasso", "2020", "/p", 84, "");
        Home.Card wed = new Home.Card(119051, "tv", "Wednesday", "2022", "/w", 85, "");
        Home.Card film = new Home.Card(119051, "movie", "Other", "2022", "/o", 70, "");
        List<Home.Row> rows = List.of(new Home.Row("Top 10 series on Netflix in Bulgaria", List.of(film, wed)),
            new Home.Row("Popular on Apple TV in Bulgaria", List.of(lasso)),
            new Home.Row("Trending for the week", List.of(new Home.Card(1, "movie", "X", "2025", "/x", 70, ""))));
        assert "Netflix Top 10".equals(Search.whereOn(rows, wed)) : Search.whereOn(rows, wed);
        assert "Apple TV".equals(Search.whereOn(rows, lasso));
        assert Search.whereOn(rows, new Home.Card(1, "movie", "X", "2025", "/x", 70, "")) == null : "TMDB's rows: no service";
        assert Search.whereOn(rows, new Home.Card(5, "tv", "Y", "2025", "/y", 70, "")) == null;
        Home.Card x = new Home.Card(1, "movie", "X", "2025", "/x", 70, ""), y = new Home.Card(5, "tv", "Y", "2025", "/y", 70, "");
        List<Voice.Found> shown = List.of(new Voice.Found(x, 90), new Voice.Found(lasso, 80), new Voice.Found(y, 70),
            new Voice.Found(wed, 60));
        List<Search.Pick> picks = Search.picks(rows, shown, true);
        assert picks.stream().map(p -> p.card().name()).toList().equals(List.of("Ted Lasso", "Wednesday", "X", "Y"))
            : "on a service first, the model's order within each";
        assert picks.get(0).badge().equals("Apple TV") && picks.get(2).badge() == null;
        assert Search.picks(List.of(), shown, true).stream().map(p -> p.card().name()).toList()
            .equals(List.of("X", "Ted Lasso", "Y", "Wednesday")) : "no Home rows: the model's order";
        List<Search.Pick> search = Search.picks(rows, shown, false);
        assert search.get(1).card().name().equals("Ted Lasso") && search.get(1).badge().equals("80%") : "a search: how sure";
    }
}
