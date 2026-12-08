package local.lampanative;

import java.util.List;

class CategoriesTest {
    void testMoviesRowsFollowTheReferenceOrder() {
        List<Categories.Cat> r = Categories.rows("movie", 2026);
        assert r.get(0).title().equals("Watching now") && r.get(0).path().equals("movie/now_playing");
        assert r.get(1).title().equals("Popular") && r.get(2).title().equals("New");
        assert r.get(3).title().equals("Action") && r.get(3).query().equals("&with_genres=28");
        assert r.size() == 3 + MenuLists.GENRES_MOVIE.length : r.size();
    }

    void testSeriesHaveThisWeekAndNoNowPlaying() {
        List<Categories.Cat> r = Categories.rows("tv", 2026);
        assert r.get(0).title().equals("Popular") && r.get(0).tv();
        assert r.get(2).title().equals("This week") && r.get(2).path().equals("tv/airing_today");
        assert r.size() == 3 + MenuLists.GENRES_TV.length : r.size();
    }

    void testNewIsThisYearsGoodOnesNewestFirst() {
        String q = Categories.rows("movie", 2026).get(2).query();
        assert q.contains("sort_by=release_date.desc") && q.contains("&year=2026") && q.contains("vote_average.gte=7") : q;
    }

    void testAnimeIsCubsCategoryNotTmdbLists() {
        List<Categories.Cat> a = Categories.rows("anime", 2026);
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
        List<Categories.Cat> c = Categories.rows("cartoons", 2026);
        assert c.size() == 7 && c.get(0).title().equals("Watching now") && c.get(6).title().equals("Modern Classics") : c.size();
        for (Categories.Cat x : c) assert x.path().equals("discover/movie") && x.query().contains("&with_genres=16") && !x.tv() : x;
        assert c.get(1).query().contains("primary_release_year=2025");
        assert c.get(2).query().contains("primary_release_date.lte=2024-12-31&primary_release_date.gte=2019-01-01");
        assert c.get(3).query().contains("vote_average.gte=8&vote_average.lte=9");
    }

    void testUrlHasThePage() {
        String u = Categories.rows("movie", 2026).get(1).url(3);
        assert u.startsWith(Workerless.API + "movie/popular?language=") && u.endsWith("&page=3") : u;
    }

    void testOnlyTheTmdbHomeRowsHaveAMoreTarget() {
        assert Categories.home("Popular films").path().equals("movie/popular");
        assert Categories.home("Today in trend").mixed();
        assert Categories.home("Top 10 on Netflix") == null;
    }

    void testMoreNeedsAFullPage() {
        assert Categories.hasMore(20) && !Categories.hasMore(19);
        assert Categories.isKind("movie") && !Categories.isKind("kids");
    }

    void testCollectionsAreCubsNewListEachARowOfItsCards() throws Exception {
        assert Categories.COLLECTIONS.equals("https://cub.best/api/collections/list?category=new");
        List<Categories.Cat> c = Categories.collections("""
            {"secuses":true,"results":[{"id":5114,"title":"☆ТОП 100☆ 3","items_count":80},
            {"id":7,"title":"лучшие комедии"},{"title":"no id"}]}""");
        assert c.size() == 2 : c;
        assert c.get(0).title().equals("☆ТОП 100☆ 3") && c.get(0).cub() && c.get(0).mixed() : c.get(0);
        assert c.get(1).title().equals("Лучшие комедии") : c.get(1).title(); // capitalizeFirstLetter
        assert c.get(1).url(2).equals("https://tmdb.cub.best/collections/7?&page=2") : c.get(1).url(2);
        assert c.get(1).keyed(1).equals(c.get(1).url(1)); // CUB's mirror takes no TMDB key
        assert Categories.title("collections").equals("Collections");
        // a collection's films carry "name": null (and series "title" absent): a null name is a film
        List<Home.Card> k = MenuLists.releases("""
            {"results":[{"id":1,"name":null,"first_air_date":null,"title":"Верность","release_date":"2019-10-31","poster_path":"/a.jpg"},
            {"id":2,"name":"Граница","first_air_date":"2000-12-13","poster_path":"/b.jpg"}]}""").cards();
        assert k.get(0).type().equals("movie") && k.get(0).name().equals("Верность") && k.get(0).year().equals("2019") : k.get(0);
        assert k.get(1).type().equals("tv") && k.get(1).name().equals("Граница") : k.get(1);
    }
}
