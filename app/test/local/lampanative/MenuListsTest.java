package local.lampanative;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONObject;

class MenuListsTest {
    void testPeopleSkipsNoPhoto() throws Exception {
        List<MenuLists.Who> p = MenuLists.people("""
            {"results":[{"id":1,"name":"A","known_for_department":"Acting","profile_path":"/a.jpg"},
            {"id":2,"name":"B","known_for_department":"Acting","profile_path":null}]}""");
        assert p.equals(List.of(new MenuLists.Who(1, "A", "Acting", "/a.jpg"))) : p;
    }

    void testCardOfAMark() throws Exception {
        assert MenuLists.cardUrl("tv_93740").startsWith(Workerless.API + "tv/93740?");
        Home.Card c = MenuLists.card("{\"id\":603,\"title\":\"The Matrix\",\"release_date\":\"1999-03-30\","
            + "\"poster_path\":\"/m.jpg\",\"vote_average\":8.2}", "movie");
        assert c.equals(new Home.Card(603, "movie", "The Matrix", "1999", "/m.jpg", 82, "")) : c;
    }

    void testCubCardsStayAsTheyAreInRussian() {
        String was = Workerless.LANG;
        Workerless.LANG = "ru";
        try {
            List<Home.Card> cards = List.of(new Home.Card(114, "movie", "Красотка", "1990", "/p.jpg", 74, ""));
            assert Workerless.inLanguage(cards) == cards; // CUB's names are Russian already: nothing asked
        } finally {
            Workerless.LANG = was;
        }
    }

    void testKeysOfNewestFirst() {
        Map<String, String> marks = new java.util.LinkedHashMap<>();
        marks.put("movie_1", "viewed");
        marks.put("movie_2", "thrown");
        marks.put("movie_3", "viewed");
        assert MenuLists.keysOf(marks, "viewed", 5).equals(List.of("movie_3", "movie_1"));
        assert MenuLists.keysOf(marks, "viewed", 1).equals(List.of("movie_3"));
        assert MenuLists.keysOf(marks, "scheduled", 5).isEmpty();
    }

    void testYearsAreTheCores() {
        List<String> y = MenuLists.years(2026);
        assert y.subList(0, 7).equals(List.of("Any", "2026", "2025", "2024", "2023", "2022", "2027-2022")) : y;
        assert y.get(y.size() - 1).equals("1937-1932") : y.get(y.size() - 1); // 19 spans
        assert y.size() == 25;
    }

    void testFilterRequest() {
        String u = MenuLists.Filter.START.url(2);
        assert u.startsWith(Workerless.API + "discover/movie?without_genres=16&include_adult=false" + TmdbGuard.WITHOUT + "&page=2&language=") : u;
        MenuLists.Filter f = new MenuLists.Filter("multtv", "6-8", Set.of("35"), Set.of("ja"), "2020-2016");
        u = f.url(1);
        assert u.contains("discover/tv?vote_average.gte=6&vote_average.lte=8&first_air_date.lte=2020-12-31"
            + "&first_air_date.gte=2016-01-01&with_genres=35,16&with_original_language=ja&include_adult=false" + TmdbGuard.WITHOUT + "&page=1") : u;
        assert !u.contains("without_genres");
        u = new MenuLists.Filter("anime", "8", Set.of(), Set.of("ru"), "2024").url(1);
        assert u.contains("discover/tv?vote_average.gte=8&first_air_date_year=2024&with_genres=16&with_original_language=ru%7Cja&") : u;
        assert new MenuLists.Filter("movie", "", Set.of("28"), Set.of(), "2024").url(1).contains("primary_release_year=2024&without_genres=16&with_genres=28");
        assert f.line().equals("Animated series · Rating from 6 to 8 · Comedy · Japanese · 2020-2016") : f.line();
    }

    // Series are without shows, cartoons and anime; the shows have a type of their own; Cartoons are without anime (the owner's ask, 2026-12-29)
    void testFilterKindsDoNotMix() {
        java.util.function.BiFunction<String, Set<String>, String> url = (cat, genres) -> new MenuLists.Filter(cat, "", genres, Set.of(), "").url(1);
        assert url.apply("tv", Set.of("35")).contains("discover/tv?without_genres=16%7C10763%7C10764%7C10767&with_genres=35&");
        assert url.apply("shows", Set.of()).contains("discover/tv?with_genres=10763%7C10764%7C10767&");
        assert url.apply("shows", Set.of("10764")).contains("discover/tv?with_genres=10764&");
        assert url.apply("anime", Set.of()).contains("with_genres=16&with_original_language=ja&");
        for (String cat : List.of("multmovie", "multtv")) assert url.apply(cat, Set.of()).contains(TmdbGuard.WITHOUT + "," + Kinds.animeKeyword() + "&");
        assert !url.apply("tv", Set.of()).contains(Kinds.animeKeyword());
        assert new MenuLists.Filter("multtv", "", Set.of(), Set.of(), "").noAnime() && !new MenuLists.Filter("multtv", "", Set.of(), Set.of("ja"), "").noAnime();
        // no type offers a genre it leaves out
        assert Kinds.get("shows").genres().length == 3 && Kinds.get("multtv").genres().length == MenuLists.GENRES_TV.length;
        assert java.util.Arrays.stream(Kinds.get("tv").genres()).noneMatch(g -> g[0].equals("16") || g[0].equals("10767"));
        assert java.util.Arrays.stream(Kinds.get("movie").genres()).noneMatch(g -> g[0].equals("16"));
    }

    void testFilterSortsAndLeavesCountriesOut() throws Exception {
        java.time.LocalDate day = java.time.LocalDate.of(2026, 12, 29);
        MenuLists.Filter tv = new MenuLists.Filter("tv", "", Set.of(), Set.of(), "");
        assert !tv.url(1, day).contains("sort_by") && !tv.url(1, day).contains("origin_country");
        assert tv.sorted("rating").url(1, day).contains("&sort_by=vote_average.desc&vote_count.gte=200&");
        assert tv.sorted("votes").url(1, day).contains("&sort_by=vote_count.desc&");
        String u = tv.sorted("new").url(1, day);
        assert u.contains("first_air_date.lte=2026-12-29&") && u.contains("&sort_by=first_air_date.desc&") : u;
        u = new MenuLists.Filter("movie", "", Set.of(), Set.of(), "2027-2022").sorted("new").url(1, day);
        assert u.contains("primary_release_date.lte=2026-12-29&primary_release_date.gte=2022-01-01&") && u.indexOf(".lte=") == u.lastIndexOf(".lte=") : u;
        u = tv.without(Set.of("US", "JP")).url(1, day);
        assert u.contains("with_origin_country=AD%7C") && u.contains("%7CKR%7C") && !u.contains("%7CUS%7C") && !u.contains("%7CJP%7C") : u;
        // the other rows of the sheet leave both as they are
        MenuLists.Filter f = tv.sorted("in:SK").without(Set.of("US")).with("shows", "8", Set.of(), Set.of(), "2020-2016");
        assert f.popularIn().equals("SK") && f.not().equals(Set.of("US")) && tv.sorted("new").popularIn().isEmpty();
        assert f.years()[0] == 2016 && f.years()[1] == 2020 && new MenuLists.Filter("tv", "", Set.of(), Set.of(), "2024").years()[0] == 2024;
        assert f.line().equals("TV shows · Rating from 8 · 2020-2016 · Without: United States · Popular in: Slovakia") : f.line();
        assert MenuLists.makers().length > 50 && MenuLists.countryTable("SK DK")[0][1].equals("Denmark");
    }

    // A title that is not from discover is held to the same filter
    void testFilterKeepsWhatItAsksFor() throws Exception {
        JSONObject show = new JSONObject("""
            {"genres":[{"id":35},{"id":18}],"original_language":"ko","vote_average":8.1,"first_air_date":"2018-05-01",
            "origin_country":["KR","US"],"keywords":{"results":[{"id":5}]}}""");
        MenuLists.Filter tv = new MenuLists.Filter("tv", "", Set.of(), Set.of(), "");
        assert tv.keeps(show) && tv.with("tv", "8", Set.of("35", "18"), Set.of("zh|ko"), "2020-2016").keeps(show);
        for (MenuLists.Filter no : List.of(tv.with("tv", "6-8", Set.of(), Set.of(), ""), tv.with("tv", "", Set.of("80"), Set.of(), ""), tv.with("tv", "", Set.of(), Set.of("en"), ""),
            tv.with("tv", "", Set.of(), Set.of(), "2019"), tv.without(Set.of("US")), tv.with("shows", "", Set.of(), Set.of(), ""), tv.with("anime", "", Set.of(), Set.of(), ""),
            tv.with("multtv", "", Set.of(), Set.of(), ""))) assert !no.keeps(show) : no;
        JSONObject reality = new JSONObject("{\"genres\":[{\"id\":10764},{\"id\":35}],\"original_language\":\"ko\"}");
        assert !tv.keeps(reality) && tv.with("shows", "", Set.of(), Set.of(), "").keeps(reality) && !tv.with("shows", "", Set.of("10767"), Set.of(), "").keeps(reality);
        JSONObject anime = new JSONObject("{\"genres\":[{\"id\":16}],\"original_language\":\"ja\"}");
        assert !tv.keeps(anime) && tv.with("anime", "", Set.of(), Set.of(), "").keeps(anime) && !tv.with("multtv", "", Set.of(), Set.of(), "").keeps(anime);
        assert !tv.keeps(new JSONObject("{\"keywords\":{\"results\":[{\"id\":155477}]}}")) && !tv.keeps(new JSONObject("{\"adult\":true}"));
    }

    void testReleasesMixFilmsAndSeries() throws Exception {
        Person.Found f = MenuLists.releases("""
            {"page":1,"total_pages":9,"results":[
            {"id":5,"title":"Film","release_date":"2026-11-26","poster_path":"/f.jpg","vote_average":6.5},
            {"id":6,"name":"Show","first_air_date":"2025-01-02","poster_path":"/s.jpg","vote_average":0},
            {"id":7,"title":"No poster","poster_path":null}]}""");
        assert f.pages() == 9;
        assert f.cards().equals(List.of(new Home.Card(5, "movie", "Film", "2026", "/f.jpg", 65, ""),
            new Home.Card(6, "tv", "Show", "2025", "/s.jpg", 0, ""))) : f.cards();
        assert MenuLists.releasesUrl(3).endsWith("sort=releases&results=20&page=3");
    }

    void testReleasesTakeANullNameForAFilm() throws Exception {
        // CUB's collections send a film's "name": null and "first_air_date": null
        List<Home.Card> k = MenuLists.releases("""
            {"results":[{"id":1,"name":null,"first_air_date":null,"title":"Верность","release_date":"2019-10-31","poster_path":"/a.jpg"},
            {"id":2,"name":"Граница","first_air_date":"2000-12-13","poster_path":"/b.jpg"}]}""").cards();
        assert k.get(0).type().equals("movie") && k.get(0).name().equals("Верность") && k.get(0).year().equals("2019") : k.get(0);
        assert k.get(1).type().equals("tv") && k.get(1).name().equals("Граница") : k.get(1);
    }

    void testCollectionsAreCubsNewListAPageAtATime() throws Exception {
        assert MenuLists.collectionsUrl(2, null).equals("https://cub.best/api/collections/list?category=new&page=2");
        List<MenuLists.Collection> c = MenuLists.collections("""
            {"secuses":true,"results":[{"id":5114,"title":"☆ТОП 100☆ 3","backdrop_path":"/b.jpg","items_count":80},
            {"id":7,"title":"лучшие комедии","backdrop_path":null},{"title":"no id"}]}""");
        assert c.size() == 2 : c;
        assert c.get(0).title().equals("☆ТОП 100☆ 3") && c.get(0).backdrop().equals("/b.jpg") : c.get(0);
        assert c.get(1).title().equals("Лучшие комедии") && c.get(1).backdrop().isEmpty() : c.get(1); // capitalizeFirstLetter
        assert MenuLists.collectionPage(7, 2, null).equals("https://tmdb.cub.best/collections/7?page=2");
        assert MenuLists.collectionsUrl(2, ListSource.TRAKT).equals(TraktRows.collections(2));
        assert MenuLists.collectionPage(7, 2, ListSource.TRAKT).equals("/trakt/collection/7?page=2");
    }

    private static PluginIndex.Entry lists(String id, String base) {
        return new PluginIndex.Entry(id, "Mine " + id, 1, 2, "", "", 0L, "", "KEY", "", "", "interface", "lists", "{\"base\":\"" + base + "\"}");
    }

    // Settings → Interface plugins: CUB, Trakt or an installed source, whatever the language; never chosen, by the language (CUB's are Russian only)
    void testCollectionsSourceFollowsTheSettingThenTheLanguage() {
        List<PluginIndex.Entry> mine = List.of(lists("mine", "https://example.com/l/"));
        assert MenuLists.source("trakt", true, mine) == ListSource.TRAKT && MenuLists.source("cub", false, mine) == null;
        assert MenuLists.source("", true, mine) == null && MenuLists.source("", false, mine) == ListSource.TRAKT;
        ListSource s = MenuLists.source("list:mine", true, mine);
        assert s != null && s.id().equals("mine") && s.name().equals("Mine mine") && s.base().equals("https://example.com/l/") : s;
        // one that is gone (removed, or its repository's data is bad) is as if never chosen
        assert MenuLists.source("list:gone", true, mine) == null && MenuLists.source("list:gone", false, mine) == ListSource.TRAKT;
        assert MenuLists.source("list:mine", true, List.of()) == null;
    }

    // What another person's lists may carry is bounded: 20 lists a page, a title of 100 characters, an address of 300, 20 titles a list, 500 pages.
    void testASourceOfOthersIsBounded() throws Exception {
        StringBuilder many = new StringBuilder("{\"results\":[");
        for (int i = 1; i <= 50; i++) many.append(i > 1 ? "," : "").append("{\"id\":").append(i).append(",\"title\":\"t").append(i).append("\"}");
        assert MenuLists.collections(many + "]}").size() == 20;
        String longTitle = "x".repeat(500), longPic = "https://a.io/" + "p".repeat(400);
        List<MenuLists.Collection> c = MenuLists.collections("{\"results\":[{\"id\":1,\"title\":\"" + longTitle + "\",\"backdrop_path\":\"" + longPic + "\"}]}");
        assert c.get(0).title().length() == 100 && c.get(0).backdrop().isEmpty() : c.get(0).title().length();
        StringBuilder items = new StringBuilder("{\"items\":[");
        for (int i = 1; i <= 50; i++) items.append(i > 1 ? "," : "").append("\"movie/").append(i).append("\"");
        assert TraktRows.items(items + "]}").size() == 20;
        assert TraktRows.pages("{\"total_pages\":1000000}") == 500;
    }

    // Another source's pages are asked through the app's own route, its base in the address, and nothing else is asked.
    void testTheRouteCarriesTheBase() {
        String r = MenuLists.collectionPage(7, 2, ListSource.of("a", "A", "{\"base\":\"https://example.com/l/\"}"));
        assert r.equals("/trakt/collection/7?page=2&base=https%3A%2F%2Fexample.com%2Fl%2F") : r;
        assert ListSource.at(Url.dec("https%3A%2F%2Fexample.com%2Fl%2F")).base().equals("https://example.com/l/");
        assert ListSource.at("") == null && ListSource.at("http://example.com/l/") == null;
    }
}
