package local.lampanative;

import java.util.List;

class SearchTest {
    // /search, the query encoded.
    void testUrl() {
        assert Search.url("тёмный р & co").equals("/search?v=2&q=%D1%82%D1%91%D0%BC%D0%BD%D1%8B%D0%B9+%D1%80+%26+co")
            : Search.url("тёмный р & co");
    }

    // /search is built in the app from TMDB's multi search (people and posterless entries dropped).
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
        // each layout holds the digits once and its letters
        assert String.join("", Search.QWERTY).length() == 36 && String.join("", Search.QWERTY).startsWith("1234567890");
        assert String.join("", Search.JCUKEN).length() == 43 && String.join("", Search.JCUKEN).contains("ё");
        assert String.join("", Search.UK).matches("(?=.*і)(?=.*ї)(?=.*є)(?=.*ґ).{44}") && String.join("", Search.BE).matches("(?=.*і)(?=.*ў)(?=.*ё)(?=.*').{43}");
    }

    // Space: never first, never twice; ⌫ takes the last character.
    void testTyping() {
        assert Search.type("dar", "k").equals("dark");
        assert Search.type("dark", " ").equals("dark ") && Search.type("dark ", " ").equals("dark ");
        assert Search.type("", " ").isEmpty();
        assert Search.erase("dark").equals("dar") && Search.erase("").isEmpty();
        assert Search.type("x".repeat(100), "y").length() == 100 : "a search takes 100";
    }

    // The last searches, newest first, each once, at most 8; kept as lines in the settings.
    void testRecent() {
        assert Search.remember("", "dark").equals("dark");
        assert Search.remember("dark\ninter", "inter").equals("inter\ndark");
        assert Search.remember("a\nb\nc\nd\ne\nf\ng\nh", "x").equals("x\na\nb\nc\nd\ne\nf\ng");
        assert Search.remember("dark", "  ").equals("dark") : "nothing typed: nothing kept";
        assert Search.recent("inter\ndark").equals(List.of("inter", "dark")) && Search.recent("").isEmpty();
    }

    // A request with a line break is one line: the saved list is split on them.
    void testRememberOneLine() {
        assert Search.remember("", "dark\n knight  ").equals("dark knight");
        assert Search.recent(Search.remember("a", "b\nc")).equals(java.util.List.of("b c", "a"));
    }

}
