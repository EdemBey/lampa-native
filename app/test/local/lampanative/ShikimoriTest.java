package local.lampanative;

import java.util.List;
import org.json.JSONArray;

class ShikimoriTest {
    // Recorded shape of GET /api/animes?search=...: score is a string.
    static final String LIST = "[{\"id\":5114,\"name\":\"Fullmetal Alchemist: Brotherhood\",\"score\":\"9.1\","
        + "\"kind\":\"tv\",\"aired_on\":\"2009-04-05\"},{\"id\":121,\"name\":\"Fullmetal Alchemist\",\"score\":\"8.11\","
        + "\"kind\":\"tv\",\"aired_on\":\"2003-10-04\"},{\"id\":1,\"score\":\"0.0\",\"aired_on\":null}]";

    void testAnimeRule() {
        assert Shikimori.isAnime("ja", List.of(16, 28));
        assert !Shikimori.isAnime("ja", List.of(28)) && !Shikimori.isAnime("en", List.of(16));
    }

    void testSearchUrl() {
        assert "https://shikimori.io/api/animes?limit=10&kind=!movie&search=Fullmetal%20Alchemist"
            .equals(Shikimori.searchUrl("Fullmetal Alchemist", true));
        assert Shikimori.searchUrl("Ты", false).endsWith("kind=movie&search=%D0%A2%D1%8B");
    }

    void testNamesAreDistinctAndNonEmpty() {
        assert List.of("A", "B").equals(Shikimori.names("A", "B"));
        assert List.of("A").equals(Shikimori.names("A", "A")) && List.of("B").equals(Shikimori.names("", "B"));
    }

    void testPickFiltersByYearAndName() throws Exception {
        JSONArray l = new JSONArray(LIST);
        String fma = "Fullmetal Alchemist";
        assert Shikimori.pick(l, 2009, fma) == 9.1;
        assert Shikimori.pick(l, 2004, fma) == 8.11; // 2003 is within one
        assert Shikimori.pick(l, 0, fma) == 9.1 : "no year: the first";
        assert Shikimori.pick(l, 2015, fma) == -1 : "the one without a name is no match, whatever its year";
        assert Shikimori.pick(l, 2009, "Naruto") == -1 : "right year, wrong name";
        assert Shikimori.pick(new JSONArray("[{\"name\":\"X\",\"russian\":\"Стальной алхимик\",\"score\":\"7.5\"}]"), 2009,
            "стальной алхимик") == 7.5 : "the Russian name counts, a missing year passes";
        assert Shikimori.pick(new JSONArray("[]"), 2009, fma) == -1;
    }

    void testGap() {
        assert Shikimori.delay(1000, 1200) == 500 && Shikimori.delay(1000, 2000) == 0;
    }

    void testAnimeOriginalAndMerge() throws Exception {
        String j = "{\"original_language\":\"ja\",\"original_name\":\"Naruto\",\"genres\":[{\"id\":16},{\"id\":10759}]}";
        assert "Naruto".equals(Shikimori.animeOriginal(new org.json.JSONObject(j), true));
        assert Shikimori.animeOriginal(new org.json.JSONObject("{\"original_language\":\"en\",\"genres\":[{\"id\":16}]}"), true) == null;
        List<Film.Score> base = List.of(new Film.Score("TMDB", "8.0", 80)), sh = List.of(new Film.Score("SHIKI", "8.3", 83));
        assert Shikimori.merge(base, sh).size() == 1 && "SHIKI".equals(Shikimori.merge(base, sh).get(0).label());
        assert Shikimori.merge(base, List.of()).equals(base);
    }

    void testCardFlag() throws Exception {
        org.json.JSONObject a = new org.json.JSONObject("{\"id\":1,\"original_language\":\"ja\",\"genre_ids\":[16,35],\"title\":\"A\"}");
        assert Shikimori.flag(a) == Boolean.TRUE;
        assert Shikimori.flag(new org.json.JSONObject("{\"original_language\":\"en\",\"genre_ids\":[16]}")) == Boolean.FALSE;
        assert Shikimori.flag(new org.json.JSONObject("{\"original_language\":\"ja\",\"genres\":[{\"id\":16}]}")) == Boolean.TRUE;
        assert Shikimori.flag(new org.json.JSONObject("{\"id\":1}")) == null;
        // a worker's 7-element card is unknown, a 8-element one carries the flag; save/of keep it
        assert Home.card(new org.json.JSONArray("[1,\"tv\",\"n\",\"2020\",\"p\",80,\"b\"]")).anime() == null;
        Home.Card c = Home.card(new org.json.JSONArray("[1,\"tv\",\"n\",\"2020\",\"p\",80,\"b\",\"anime\"]"));
        assert c.anime() == Boolean.TRUE && Home.Card.of(c.save()).anime() == null;
        assert Home.card(new org.json.JSONArray("[1,\"tv\",\"n\",\"2020\",\"p\",80,\"b\",97]")).anime() == null : "Voice's sure";
        assert Home.Card.tmdb(a, "movie").anime() == Boolean.TRUE;
    }
}
