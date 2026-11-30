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

    void testCartoonsAndAnimeAreFilteredAndHaveNoGenreRows() {
        List<Categories.Cat> c = Categories.rows("cartoons", 2026), a = Categories.rows("anime", 2026);
        assert c.size() == 3 && a.size() == 3 : c.size() + " " + a.size();
        for (Categories.Cat x : c) assert x.query().contains("with_genres=16") && !x.tv() : x;
        for (Categories.Cat x : a) assert x.tv() && x.query().contains("with_origin_country=JP") : x;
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
}
