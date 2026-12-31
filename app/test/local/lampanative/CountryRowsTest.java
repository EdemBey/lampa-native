package local.lampanative;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

class CountryRowsTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 31);

    private static CountryRows.Ask ask(String kind, String title) {
        return CountryRows.ask(row(kind, title), "DE");
    }

    private static Categories.Cat row(String kind, String title) {
        return Shelves.rows(kind, DAY).stream().filter(c -> c.title().equals(title)).findFirst().orElseThrow();
    }

    private static JSONObject filter(CountryRows.Ask a) throws Exception {
        return new JSONObject(a.body(2)).getJSONObject("variables").getJSONObject("f");
    }

    private static JSONObject title(String genre, double vote, String lang, String aired) throws Exception {
        return new JSONObject("{\"id\":5,\"vote_count\":9,\"genres\":[{\"id\":" + genre + "}],\"vote_average\":" + vote + ",\"original_language\":\"" + lang
            + "\",\"last_episode_to_air\":{\"air_date\":\"" + aired + "\"},\"next_episode_to_air\":null}");
    }

    void testWorldwideAsksWhatItAlwaysDid() {
        for (String kind : Shelves.LISTS) for (Categories.Cat c : Shelves.rows(kind, DAY)) assert CountryRows.ask(c, "") == null && CountryRows.regional(c, "") == c;
    }

    void testWhichRowsAreAskedByCountry() {
        for (String kind : List.of("anime", "rus")) for (Categories.Cat c : Shelves.rows(kind, DAY)) assert c.cub() || c.query().contains("with_networks") || CountryRows.regional(c, "RU") == c : c;
        List<String> tmdb = new ArrayList<>();
        for (String kind : List.of("home", "movie", "tv", "shows", "cartoons")) for (Categories.Cat c : Shelves.rows(kind, DAY)) if (CountryRows.ask(c, "DE") == null) tmdb.add(kind + " " + c.title());
        assert tmdb.equals(List.of("home Today in trend", "home Watch in cinemas", "movie Watching now", "movie TV film", "tv Soap opera", "shows News", "shows Talk show",
            "cartoons Watching now", "cartoons Cartoon series: highly rated")) : tmdb;
        assert CountryRows.regional(row("movie", "Watching now"), "RU").query().equals("&region=RU");
        assert CountryRows.regional(row("shows", "Talk show"), "RU").query().contains("&watch_region=RU&");
        assert CountryRows.regional(row("home", "Today in trend"), "RU").query().isEmpty();
    }

    void testARequestIsAskedOfJustWatch() throws Exception {
        assert filter(ask("movie", "Popular")).keySet().equals(java.util.Set.of("objectTypes"));
        assert filter(ask("movie", "New")).getJSONObject("releaseYear").toString().equals(new JSONObject("{\"min\":2026,\"max\":2026}").toString());
        JSONObject drama = filter(ask("tv", "Drama"));
        assert drama.getJSONArray("genres").toList().equals(List.of("drm")) && drama.getJSONArray("excludeGenres").toList().equals(List.of("rly")) : drama;
        JSONObject old = filter(ask("cartoons", "Golden 2000s"));
        assert old.getJSONArray("genres").toList().equals(List.of("ani")) && old.getJSONObject("releaseYear").getInt("min") == 2000 && old.getJSONObject("releaseYear").getInt("max") == 2005 : old;
        assert new JSONObject(ask("movie", "Popular").body(2)).getJSONObject("variables").getInt("o") == 30;
    }

    void testATitleIsKeptByTheRowsRequest() throws Exception {
        assert ask("shows", "Popular").keeps(title("10767", 5, "ru", ""), DAY) && !ask("shows", "Popular").keeps(title("18", 5, "ru", ""), DAY);
        assert !ask("tv", "Popular").keeps(title("10764", 5, "en", ""), DAY) && ask("tv", "Popular").keeps(title("18", 5, "en", ""), DAY);
        assert ask("movie", "New").keeps(title("18", 7, "en", ""), DAY) && !ask("movie", "New").keeps(title("18", 6.9, "en", ""), DAY);
        assert ask("tv", "This week").keeps(title("18", 5, "en", "2026-12-25"), DAY) && !ask("tv", "This week").keeps(title("18", 5, "en", "2026-12-01"), DAY);
        assert !ask("cartoons", "Cartoon series: popular").keeps(title("16", 8, "ja", ""), DAY) && ask("cartoons", "Cartoon series: popular").keeps(title("16", 8, "en", ""), DAY);
        assert !ask("movie", "Popular").keeps(new JSONObject("{\"vote_count\":9,\"keywords\":{\"keywords\":[{\"id\":155477}]}}"), DAY) : "TmdbGuard's";
        assert Categories.noAnimation(new JSONObject().put("results", List.of(CountryRows.listed(title("16", 8, "en", "")))).toString()).contains("\"results\":[]");
    }

    void testNobodyTranslatedIt() throws Exception {
        String show = "{\"vote_count\":500,\"original_language\":\"ja\",\"original_name\":\"\u5c0f\",\"name\":\"%s\",\"origin_country\":[\"JP\"]}";
        JSONObject own = new JSONObject(show.formatted("\u5c0f"));
        assert CountryRows.unknown(own, "RU", "ru", 100) && !CountryRows.unknown(own, "JP", "ru", 100) && !CountryRows.unknown(own, "RU", "ja", 100);
        assert !CountryRows.unknown(new JSONObject(show.formatted("\u041d\u0430\u0440\u0443\u0442\u043e")), "RU", "ru", 100);
        assert !CountryRows.unknown(new JSONObject(show.formatted("\u5c0f").replace("\"ja\"", "\"en\"")), "RU", "ru", 100);
    }

    void testAForeignFilmFewHaveSeen() throws Exception {
        JSONObject scene = new JSONObject("{\"vote_count\":57,\"original_language\":\"ta\",\"original_title\":\"x\",\"title\":\"Сцена\"}");
        assert CountryRows.unknown(scene, "US", "ru", 100) && CountryRows.unknown(scene, "DE", "ru", 100) && !CountryRows.unknown(scene, "IN", "ru", 100);
        assert !CountryRows.unknown(scene.put("vote_count", 900), "US", "ru", 100) && !CountryRows.unknown(scene.put("vote_count", 0), "RU", "ru", 0);
    }

    void testRussianFilmsStayInBelarusian() throws Exception {
        JSONObject film = new JSONObject("{\"vote_count\":3,\"original_language\":\"ru\",\"original_title\":\"x\",\"title\":\"x\"}");
        for (String country : new String[] {"RU", "BY", "US"}) assert !CountryRows.unknown(film, country, "be", 100) : country;
        assert CountryRows.unknown(film, "US", "en-US", 100);
    }

    void testAFilmNobodyVotedForIsNotPopular() throws Exception {
        assert !ask("movie", "Popular").keeps(title("18", 7, "en", "").put("vote_count", 1), DAY) && ask("movie", "Popular").keeps(title("18", 7, "en", ""), DAY);
    }
}
