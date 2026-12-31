package local.lampanative;

import java.util.List;

class CategoriesTest {
    void testMoviesRowsFollowTheReferenceOrder() {
        List<Categories.Cat> r = Categories.rows("movie", java.time.LocalDate.of(2026, 12, 14));
        assert r.get(0).title().equals("Watching now") && r.get(0).path().equals("movie/now_playing");
        assert r.get(1).title().equals("Popular") && r.get(2).title().equals("New");
        assert r.get(3).title().equals("Action") && r.get(3).query().equals("&with_genres=28");
        assert r.size() == 3 + MenuLists.GENRES_MOVIE.length : r.size();
    }

    void testPlainDropsAnimation() throws Exception {
        java.time.LocalDate day = java.time.LocalDate.of(2026, 12, 14);
        assert Categories.rows("movie", day, true).stream().noneMatch(c -> c.query().equals("&with_genres=16"));
        assert Categories.rows("tv", day, true).stream().noneMatch(c -> c.query().startsWith("&with_genres=16&"));
        assert Categories.rows("cartoons", day, true).size() == Categories.rows("cartoons", day).size();
        assert !Categories.plain("anime", true) && Categories.plain("tv", true) && !Categories.plain("tv", false);
        String kept = Categories.noAnimation("{\"page\":1,\"results\":[{\"id\":1,\"genre_ids\":[16,35]},{\"id\":2,\"genre_ids\":[18]},{\"id\":3}]}");
        org.json.JSONArray r = new org.json.JSONObject(kept).getJSONArray("results");
        assert r.length() == 2 && r.getJSONObject(0).getInt("id") == 2 : kept;
    }

    void testSeriesHaveThisWeekAndNoNowPlaying() {
        List<Categories.Cat> r = Categories.rows("tv", java.time.LocalDate.of(2026, 12, 14));
        assert r.get(0).title().equals("Popular") && r.get(0).tv();
        assert r.get(2).title().equals("This week") && r.get(2).query().contains("air_date.lte=2026-12-14&without_genres=" + Kinds.shows());
        assert r.stream().allMatch(c -> c.query().contains("without_genres=") && !c.title().equals("Talk show")) : r;
        List<Categories.Cat> s = Categories.rows("shows", java.time.LocalDate.of(2026, 12, 14));
        assert s.get(0).query().contains("with_genres=" + Kinds.shows()) && s.get(0).tv();
        assert s.stream().map(Categories.Cat::title).toList().equals(List.of("Popular", "New", "This week", "News", "Reality show", "Talk show")) : s;
        assert r.size() == 3 + MenuLists.GENRES_TV.length - 3 : r.size(); // News, Reality, Talk went to TV shows
    }

    void testNewIsThisYearsGoodOnesNewestFirst() {
        String q = Categories.rows("movie", java.time.LocalDate.of(2026, 12, 14)).get(2).query();
        assert q.contains("sort_by=release_date.desc") && q.contains("&year=2026") && q.contains("vote_average.gte=7") : q;
    }

    void testAnimeIsCubsCategoryNotTmdbLists() {
        List<Categories.Cat> a = Categories.rows("anime", java.time.LocalDate.of(2026, 12, 14));
        String[] titles = {"Watching now", "Top", "Ongoings", "Popular", "New this year", "Last year", "Worth a rewatch", "Highly rated"};
        for (int i = 0; i < titles.length; i++) assert a.get(i).title().equals(titles[i]) && a.get(i).cub() && a.get(i).tv() : a.get(i);
        assert a.get(0).url(1).equals("https://tmdb.cub.best/?cat=anime&sort=now_playing&airdate=2026&page=1") : a.get(0).url(1);
        assert a.get(2).url(2).equals("https://tmdb.cub.best/?cat=anime&sort=airing&airdate=2026&page=2");
        assert a.get(6).query().equals("?cat=anime&sort=top&airdate=2019-2024&vote=6-8") : a.get(6).query();
        assert a.get(7).query().endsWith("&vote=8-10");
        assert a.get(8).title().equals("Action & Adventure") && a.get(8).query().equals("?cat=anime&sort=top&genre=10759");
        for (Categories.Cat x : a) assert !x.query().contains("99") || !x.query().contains("genre=99") : x;
        assert a.size() == 8 + (MenuLists.GENRES_TV.length - 2) + 6 : a.size();
        Categories.Cat last = a.get(a.size() - 1);
        assert last.title().equals("Modern Comedies") && last.query().equals("?cat=anime&sort=top&airdate=2015-2020&genre=35") : last;
        assert a.get(a.size() - 6).title().equals("Golden 2000s");
    }

    void testCartoonsAskOnlyWhatLampaAsksAndAllFiltered() {
        List<Categories.Cat> c = Categories.rows("cartoons", java.time.LocalDate.of(2026, 12, 14));
        assert c.size() == 10 && c.get(0).title().equals("Watching now") && c.get(9).title().equals("Modern Classics") : c.size();
        for (Categories.Cat x : c) assert x.query().contains("&with_genres=16&without_keywords=210024") : x;
        assert c.get(2).query().contains("primary_release_year=2025");
        assert c.get(4).query().contains("primary_release_date.lte=2024-12-31&primary_release_date.gte=2019-01-01");
        assert c.get(6).query().contains("vote_average.gte=8&vote_average.lte=9");
    }

    void testCartoonsHaveThreeSeriesRowsAfterTheFirstThreeFilmRows() {
        List<Categories.Cat> c = Categories.rows("cartoons", java.time.LocalDate.of(2026, 12, 14));
        int[] at = {1, 3, 5};
        String[] sort = {"&sort_by=popularity.desc&with", "first_air_date.gte=2025-01-01", "sort_by=vote_average.desc&vote_count.gte=300"};
        for (int i = 0; i < 3; i++) {
            Categories.Cat x = c.get(at[i]);
            assert x.path().equals("discover/tv") && x.tv() && x.query().contains(sort[i]) && x.query().contains("&without_original_language=ja") : x;
            assert x.title().startsWith("Cartoon series: ");
        }
        assert c.get(0).path().equals("discover/movie") && c.get(2).path().equals("discover/movie") && c.get(4).path().equals("discover/movie");
    }

    void testNoJapaneseDropsOriginalLanguageJa() throws Exception {
        String r = Categories.noJapanese("{\"results\":[{\"id\":1,\"original_language\":\"ja\"},{\"id\":2,\"original_language\":\"en\"},{\"id\":3}]}");
        org.json.JSONArray a = new org.json.JSONObject(r).getJSONArray("results");
        assert a.length() == 2 && a.getJSONObject(0).getInt("id") == 2 && a.getJSONObject(1).getInt("id") == 3 : r;
    }

    void testUrlHasThePage() {
        String u = Categories.rows("movie", java.time.LocalDate.of(2026, 12, 14)).get(1).url(3);
        assert u.startsWith(Workerless.API + "movie/popular?language=") && u.endsWith("&page=3") : u;
    }

    void testOnlyTheTmdbHomeRowsHaveAMoreTarget() {
        assert Categories.home("Popular films").path().equals("movie/popular");
        assert Categories.home("Popular series").query().endsWith("&without_genres=16%7C" + Kinds.shows());
        assert Categories.home("Popular TV shows").query().endsWith("&with_genres=" + Kinds.shows());
        for (Categories.Cat row : Shelves.rows("home", java.time.LocalDate.now())) assert Categories.home(row.title()) != null : row; // each has a request
        assert Categories.home("Today in trend").mixed();
        assert Categories.home("Top 10 on Netflix") == null;
    }

    void testMoreNeedsAFullPage() {
        assert Categories.hasMore(20) && !Categories.hasMore(19);
        assert Categories.isKind("movie") && !Categories.isKind("kids");
    }

    // The shared rows (Continue, episode releases) per section: type, animation and Japanese judged as the web plugin does.
    void testSharedRowsAreKeptPerSection() throws Exception {
        Categories.Facts drawn = Categories.facts("{\"genres\":[{\"id\":16},{\"id\":35}],\"original_language\":\"en\"}");
        Categories.Facts anime = Categories.facts("{\"genres\":[{\"id\":16}],\"original_language\":\"ja\"}");
        Categories.Facts plain = Categories.facts("{\"genres\":[{\"id\":18}],\"original_language\":\"ja\"}");
        assert drawn.animation() && !drawn.japanese() && anime.animation() && anime.japanese() && !plain.animation();
        assert Categories.keeps("movie", true, "movie", plain) && !Categories.keeps("movie", true, "tv", plain);
        assert !Categories.keeps("tv", true, "tv", drawn) && !Categories.keeps("tv", true, "tv", anime);
        assert Categories.keeps("tv", false, "tv", drawn) : "the setting off keeps animation";
        assert Categories.keeps("tv", true, "tv", null) && Categories.keeps("movie", false, "movie", null);
        assert Categories.keeps("cartoons", true, "tv", drawn) && Categories.keeps("cartoons", true, "movie", drawn);
        assert !Categories.keeps("cartoons", true, "tv", anime) && !Categories.keeps("cartoons", true, "tv", plain) && !Categories.keeps("cartoons", true, "tv", null);
        assert Categories.keeps("anime", true, "tv", anime) && !Categories.keeps("anime", true, "tv", drawn) && !Categories.keeps("anime", true, "tv", null);
        Categories.Facts talk = Categories.facts("{\"genres\":[{\"id\":10767}],\"original_language\":\"ru\"}");
        assert Categories.keeps("shows", true, "tv", talk) && Categories.needsFacts("shows", false);
        for (Categories.Facts f : new Categories.Facts[] {drawn, anime, plain, null}) assert !Categories.keeps("shows", false, "tv", f) : f;
        assert Categories.needsFacts("anime", false) && Categories.needsFacts("tv", true) && !Categories.needsFacts("tv", false);
        assert Categories.known(new Home.Card(1, "tv", "A", "2026", "", 0, "", true)).japanese();
        assert Categories.known(new Home.Card(1, "tv", "A", "2026", "", 0, "", false)) == null;
        assert Categories.shared().stream().allMatch(Categories::isShared) && Categories.shared().get(0).title().equals("Continue browsing");
    }
}
