package local.lampanative;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

class KpRatingsTest {
    // Recorded shape of api/v2.1/films/search-by-keyword ("films") and api/v2.2/films?imdbId= ("items").
    static final String BY_TITLE = "{\"keyword\":\"Начало\",\"films\":[{\"filmId\":447301,\"nameRu\":\"Начало\","
        + "\"nameEn\":\"Inception\",\"year\":\"2010\"},{\"filmId\":99,\"nameRu\":\"Начало\",\"nameEn\":\"\","
        + "\"year\":\"1990\"}]}";
    static final String BY_IMDB = "{\"total\":1,\"items\":[{\"kinopoiskId\":447301,\"imdbId\":\"tt1375666\","
        + "\"nameRu\":\"Начало\",\"nameOriginal\":\"Inception\",\"year\":2010}]}";
    static final String XML = "<?xml version=\"1.0\"?><rating><kp_rating num_vote=\"1\">8.664</kp_rating>"
        + "<imdb_rating num_vote=\"2\">8.8</imdb_rating></rating>";

    void testUrls() {
        assert "https://kinopoiskapiunofficial.tech/api/v2.1/films/search-by-keyword?keyword=%D0%9D%D0%B0%D1%87%D0%B0%D0%BB%D0%BE"
            .equals(KpRatings.byTitleUrl("Начало"));
        assert "https://kinopoiskapiunofficial.tech/api/v2.2/films?imdbId=tt1375666".equals(KpRatings.byImdbUrl("tt1375666"));
        assert "https://rating.kinopoisk.ru/447301.xml".equals(KpRatings.xmlUrl(447301));
        assert "https://kinopoiskapiunofficial.tech/api/v2.2/films/5".equals(KpRatings.detailsUrl(5));
    }

    void testTitleCleaning() {
        assert "Привет мир".equals(KpRatings.cleanTitle("  Привет,  мир! "));
        assert "A+B".equals(KpRatings.searchTitle("A / B"));
        assert "елка-палка".equals(KpRatings.normalize("Ёлка—Палка"));
    }

    // tools/kp-decide.test.mjs: a 2026 series (KP year null) among films of the same name and partial matches
    void testTypeAndExactNameDecide() {
        JSONArray odessa = new JSONArray("[{\"filmId\":4853493,\"nameRu\":\"Одесса\",\"type\":\"TV_SERIES\",\"year\":\"null\"},"
            + "{\"filmId\":1176435,\"nameRu\":\"Одесса\",\"type\":\"FILM\",\"year\":\"2019\"},"
            + "{\"filmId\":645466,\"nameRu\":\"Одесса-мама\",\"type\":\"TV_SERIES\",\"year\":\"2012\"},"
            + "{\"filmId\":1100366,\"nameRu\":\"Ментовские войны. Одесса\",\"type\":\"TV_SERIES\",\"year\":\"2017\"},"
            + "{\"filmId\":820882,\"nameRu\":\"Одесса\",\"nameEn\":\"Odessa\",\"type\":\"FILM\",\"year\":\"2015\"}]");
        assert KpRatings.decide(odessa, "", List.of("Одесса"), "Одесса", 2026, "tv").id() == 4853493;
        assert KpRatings.decide(odessa, "", List.of("Одесса"), "Одесса", 2026, "movie").id() == 0;
    }

    // «Лиля» 2026 is a series and a film of one name and year
    void testTheOtherKindIsNeverSure() {
        String film = "{\"filmId\":8237728,\"nameRu\":\"Лиля\",\"type\":\"FILM\",\"year\":\"2026\"}";
        String series = "{\"filmId\":14273325,\"nameRu\":\"Лиля\",\"type\":\"TV_SERIES\",\"year\":\"2026\"}";
        String other = "{\"filmId\":15016376,\"nameRu\":\"Лиля Брик\",\"type\":\"FILM\",\"year\":\"2026\"}";
        assert lilya("tv", film, series, other).id() == 14273325;
        assert lilya("movie", film, series, other).id() == 8237728;
        KpRatings.Decision d = lilya("tv", film, other);
        assert d.id() == 0 && d.left().size() == 1 : "only the film: offered under its exact name, not taken";
        assert lilya("tv", film.replace("FILM", "UNKNOWN")).id() == 8237728;
        assert lilya("yani", series).id() == 14273325 && lilya("yani", film).id() == 8237728 : "an OVA is either";
        d = lilya("tv", film, other, series, series.replace("14273325", "5"));
        assert d.id() == 0 && d.left().stream().map(Online.Candidate::data).toList().equals(List.of(14273325, 5, 8237728));
        assert lilya("", film).id() == 8237728 && lilya("", film, other, series).left().size() == 3 : "typed by the user: either kind";
        assert lilya("tv", other).left().size() == 1 : "nothing of the kind or the name: all";
    }

    private static KpRatings.Decision lilya(String type, String... cards) {
        return KpRatings.decide(new JSONArray("[" + String.join(",", cards) + "]"), "", List.of("Лиля"), "Лиля", 2026, type);
    }

    void testChooseByTitleAndYear() throws Exception {
        JSONArray items = KpRatings.items(new JSONObject(BY_TITLE));
        assert KpRatings.choose(items, "", "Inception", "Начало", 2010) == 447301;
        assert KpRatings.choose(items, "", "", "Начало", 1990) == 99;
        assert KpRatings.choose(items, "", "Inception", "Начало", 2011) == 447301 : "one year off is fine";
    }

    void testChooseRefusesAGuess() throws Exception {
        JSONArray items = KpRatings.items(new JSONObject(BY_TITLE));
        assert KpRatings.choose(items, "", "Other", "Другое", 2010) == 0 : "no title matches";
        assert KpRatings.choose(items, "", "Inception", "Начало", 2020) == 0 : "year too far, single match not sure";
        assert KpRatings.choose(new JSONArray(), "", "Inception", "Начало", 2010) == 0;
    }

    void testChooseByImdbId() throws Exception {
        JSONArray items = KpRatings.items(new JSONObject(BY_IMDB));
        assert KpRatings.choose(items, "tt1375666", "Inception", "Начало", 2010) == 447301;
        assert KpRatings.choose(items, "tt0000000", "Zzz", "Яяя", 2010) == 0;
    }

    void testXmlAndDetails() throws Exception {
        double[] r = KpRatings.xml(XML);
        assert r[0] == 8.664 && r[1] == 8.8;
        assert KpRatings.xml("<html>not found</html>") == null;
        assert KpRatings.xml("<rating></rating>")[0] == 0;
        double[] d = KpRatings.details(new JSONObject("{\"ratingKinopoisk\":8.7,\"ratingImdb\":null}"));
        assert d[0] == 8.7 && d[1] == 0;
    }

    void testLikeTheBalancersPlugin() throws Exception {
        // JS \s holds the no-break space: "Человек<nbsp>паук" is "Человек паук"
        assert KpRatings.normalize("Человек\u00a0паук").equals(KpRatings.normalize("Человек паук"));
        // a zero start_date is none and the year field is read; an imdbId is read when imdb_id is empty
        JSONArray items = new JSONArray("[{\"filmId\":7,\"nameRu\":\"Ночь\",\"start_date\":\"1969-12-31\",\"year\":\"2026\"},"
            + "{\"filmId\":8,\"nameRu\":\"Ночь\",\"year\":\"1994\"}]");
        assert KpRatings.choose(items, "", "", "Ночь", 2026) == 7 : "the 2026 film, not the 1994 one";
        JSONArray byImdb = new JSONArray("[{\"kinopoiskId\":9,\"imdb_id\":\"\",\"imdbId\":\"tt1\",\"nameRu\":\"Ночь\",\"year\":2026}]");
        assert KpRatings.choose(byImdb, "tt1", "", "Ночь", 2026) == 9;
    }

    // postprocess() matches the whole orig_titles list: a card named like an alternative title is the one.
    void testChooseByAnAlternativeTitle() throws Exception {
        JSONArray items = new JSONArray("[{\"filmId\":77,\"nameRu\":\"Вымысел\",\"nameEn\":\"Made Up\",\"year\":\"2010\"}]");
        assert KpRatings.choose(items, "", List.of("Nope"), "Нет", 2010) == 0;
        assert KpRatings.choose(items, "", List.of("Nope", "Made Up"), "Нет", 2010) == 77;
    }

    void testOurOwnTableByImdbId() throws Exception {
        assert KpRatings.tableUrl("tt0133093").equals("https://edembey.github.io/kp-mirror/i/997.json");
        assert KpRatings.tableUrl("tt0000005").endsWith("/i/005.json") && KpRatings.tableUrl("tt0001023").endsWith("/i/1023.json");
        assert KpRatings.tableUrl("").isEmpty() && KpRatings.tableUrl("133093").isEmpty();
        org.json.JSONObject file = new org.json.JSONObject("{\"133093\":301}");
        assert KpRatings.inTable(file, "tt0133093") == 301 && KpRatings.inTable(file, "tt0000997") == 0;
    }
}
