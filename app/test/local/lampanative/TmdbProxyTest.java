package local.lampanative;

class TmdbProxyTest {
    void testGeoAnswers() {
        assert TmdbProxy.wanted("RU\n") && TmdbProxy.wanted("by") && TmdbProxy.wanted("") && TmdbProxy.wanted(null);
        assert TmdbProxy.wanted("<html>an error page</html>") : "garbled";
        assert !TmdbProxy.wanted("US") && !TmdbProxy.wanted("ua");
    }

    void testOffLeavesTmdbAlone() {
        TmdbProxy.reset();
        TmdbProxy.install(() -> "US", "", m -> { });
        String u = "https://api.themoviedb.org/3/movie/1?api_key=k";
        assert TmdbProxy.url(u).equals(u);
        TmdbProxy.reset();
    }

    void testOnRoutesApiAndImages() {
        TmdbProxy.reset();
        TmdbProxy.install(() -> "ru", "", m -> { });
        assert TmdbProxy.url("https://api.themoviedb.org/3/movie/1?api_key=k")
            .equals("https://apitmdb.cub.best/3/movie/1?api_key=k&email=") : TmdbProxy.url("https://api.themoviedb.org/3/movie/1?api_key=k");
        assert TmdbProxy.url("https://image.tmdb.org/t/p/w300/a.jpg").equals("https://imagetmdb.com/t/p/w300/a.jpg?email=");
        assert TmdbProxy.url("https://image.tmdb.org/t/p/w300//a.jpg").equals("https://imagetmdb.com/t/p/w300/a.jpg?email=");
        assert TmdbProxy.url("https://cub.best/api/x").equals("https://cub.best/api/x");
        TmdbProxy.reset();
    }

    void testNoGeoAnswerTurnsItOn() {
        TmdbProxy.reset();
        TmdbProxy.install(() -> { throw new java.io.IOException("blocked"); }, "", m -> { });
        assert TmdbProxy.url("https://api.themoviedb.org/3/x").startsWith("https://apitmdb.cub.best/3/x");
        TmdbProxy.reset();
    }

    void testBrokenMirrorIsLeft() {
        TmdbProxy.reset();
        String[] saved = {""};
        TmdbProxy.install(() -> "ru", "nl.imagetmdb.com/", m -> saved[0] = m);
        assert TmdbProxy.current().equals("nl.imagetmdb.com/") : "the saved one";
        for (int i = 0; i < 19; i++) TmdbProxy.broken("https://nl.imagetmdb.com/t/p/w300/a.jpg", 1000 + i);
        assert TmdbProxy.current().equals("nl.imagetmdb.com/") : "19 is not enough";
        TmdbProxy.broken("https://nl.imagetmdb.com/t/p/w300/a.jpg", 1020);
        assert TmdbProxy.current().equals("imagetmdb.com/") && saved[0].equals("imagetmdb.com/");
        TmdbProxy.reset();
    }

    void testOldErrorsDontCount() {
        TmdbProxy.reset();
        for (int i = 0; i < 19; i++) TmdbProxy.broken("https://imagetmdb.com/a.jpg", i);
        TmdbProxy.broken("https://imagetmdb.com/a.jpg", 20000);
        assert TmdbProxy.current().equals("imagetmdb.com/");
        TmdbProxy.reset();
    }
}
