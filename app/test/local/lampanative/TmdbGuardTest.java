package local.lampanative;

class TmdbGuardTest {
    void testDiscoverLeavesAdultOut() {
        String u = TmdbGuard.clean("https://api.themoviedb.org/3/discover/movie?page=1");
        assert u.contains("include_adult=false") && u.contains("without_keywords=155477") : u;
        assert TmdbGuard.clean(u).equals(u) : "twice";
    }

    void testOtherUrlsAreKept() {
        String u = "https://api.themoviedb.org/3/movie/popular?page=1";
        assert TmdbGuard.clean(u).equals(u);
        assert TmdbGuard.clean("https://tmdb.cub.best/?page=1").equals("https://tmdb.cub.best/?page=1");
    }

    void testNoPathIsNoImage() {
        assert !TmdbGuard.has("") && !TmdbGuard.has("null") && !TmdbGuard.has(null);
        assert TmdbGuard.has("/abc.jpg");
    }
}
