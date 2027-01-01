package local.lampanative;

class TmdbProxyTest {
    void testGeoAnswers() {
        assert TmdbProxy.wanted("RU\n") && TmdbProxy.wanted("by") && TmdbProxy.wanted("") && TmdbProxy.wanted(null);
        assert TmdbProxy.wanted("<html>an error page</html>") : "garbled";
        assert !TmdbProxy.wanted("US") && !TmdbProxy.wanted("ua");
    }

    void testOffLeavesTmdbAlone() {
        TmdbProxy.reset();
        TmdbProxy.install(() -> "US");
        String u = "https://api.themoviedb.org/3/movie/1?api_key=k";
        assert TmdbProxy.url(u).equals(u);
        TmdbProxy.reset();
    }

    void testOnRoutesApiAndImages() {
        TmdbProxy.reset();
        TmdbProxy.install(() -> "ru");
        assert TmdbProxy.url("https://api.themoviedb.org/3/movie/1?api_key=k")
            .equals("https://apitmdb.cub.best/3/movie/1?api_key=k&email=") : TmdbProxy.url("https://api.themoviedb.org/3/movie/1?api_key=k");
        assert TmdbProxy.url("https://image.tmdb.org/t/p/w300/a.jpg").equals("https://imagetmdb.com/t/p/w300/a.jpg?email=");
        assert TmdbProxy.url("https://image.tmdb.org/t/p/w300//a.jpg").equals("https://imagetmdb.com/t/p/w300/a.jpg?email=");
        assert TmdbProxy.url("https://cub.best/api/x").equals("https://cub.best/api/x");
        TmdbProxy.reset();
    }

    void testNoGeoAnswerTurnsItOn() {
        TmdbProxy.reset();
        TmdbProxy.install(() -> { throw new java.io.IOException("blocked"); });
        assert TmdbProxy.url("https://api.themoviedb.org/3/x").startsWith("https://apitmdb.cub.best/3/x");
        TmdbProxy.reset();
    }

    private static void race(String saved, java.util.function.Consumer<String> save, TmdbProxy.Probe p) {
        TmdbProxy.IMAGES.install(p, saved, save, true);
    }

    private static String image() {
        return TmdbProxy.url("https://image.tmdb.org/t/p/w300/a.jpg");
    }

    void testFirstWholePosterWins() throws Exception {
        TmdbProxy.reset();
        String[] saved = {""};
        TmdbProxy.install(() -> "US");
        var never = new java.util.concurrent.CountDownLatch(1);
        race("", m -> saved[0] = m, u -> {
            if (u.startsWith("https://image.tmdb.org/")) never.await(); // silent
            if (u.startsWith("https://imagetmdb.com/")) return false; // cut off
            if (!u.startsWith("https://pl.")) throw new java.io.IOException("blocked");
            return true;
        });
        assert image().equals("https://pl.imagetmdb.com/t/p/w300/a.jpg?email=") : "in any country: " + image();
        assert saved[0].equals("pl.imagetmdb.com/");
        race("", m -> { }, u -> u.startsWith("https://nl."));
        assert image().startsWith("https://pl.") : "kept until the app starts again";
        never.countDown();
        TmdbProxy.reset();
    }

    void testLastWinnerRunsFirst() {
        TmdbProxy.reset();
        TmdbProxy.install(() -> "ru");
        race("nl.imagetmdb.com/", m -> { }, u -> {
            if (u.startsWith("https://nl.")) Thread.sleep(100);
            return true;
        });
        assert image().startsWith("https://nl.") : "the others wait for it: " + image();
        TmdbProxy.reset();
        TmdbProxy.install(() -> "ru");
        race("nl.imagetmdb.com/", m -> { }, u -> u.startsWith("https://image.tmdb.org/"));
        assert image().equals("https://image.tmdb.org/t/p/w300/a.jpg") : "it failed: TMDB itself, as it is";
        TmdbProxy.reset();
    }

    void testNobodyWins() {
        TmdbProxy.reset();
        TmdbProxy.install(() -> "US");
        race("", m -> { }, u -> false);
        assert image().equals("https://image.tmdb.org/t/p/w300/a.jpg");
        TmdbProxy.reset();
        TmdbProxy.install(() -> "ru");
        race("", m -> { }, u -> false);
        assert image().startsWith("https://imagetmdb.com/");
        TmdbProxy.reset();
    }

    void testFailingWinnerIsRacedAgain() {
        for (boolean dead : new boolean[] {true, false}) {
            TmdbProxy.reset();
            TmdbProxy.install(() -> "ru");
            String[] good = {"https://nl."};
            race("nl.imagetmdb.com/", m -> { }, u -> u.startsWith(good[0]));
            String old = image();
            assert old.startsWith("https://nl.");
            good[0] = "https://pl.";
            int few = dead ? 2 : 19;
            for (int i = 0; i < few; i++) TmdbProxy.IMAGES.broken(old, dead, 1000 + i);
            TmdbProxy.IMAGES.broken("https://imagetmdb.com/a.jpg", dead, 1100); // not the host in use
            assert image().equals(old) : few + " are not enough";
            TmdbProxy.IMAGES.broken(old, dead, 70000);
            assert image().equals(old) : "the first are old";
            for (int i = 0; i < few; i++) TmdbProxy.IMAGES.broken(old, dead, 70001 + i);
            assert image().startsWith("https://pl.") : image();
            TmdbProxy.reset();
        }
    }

    void testApiHasItsOwnRace() {
        TmdbProxy.reset();
        TmdbProxy.install(() -> "ru");
        String[] saved = {""};
        var asked = new java.util.concurrent.atomic.AtomicInteger();
        TmdbProxy.APIS.install(u -> {
            asked.incrementAndGet();
            return u.startsWith("https://apitmdb.cub.black/3/movie/") && u.contains("api_key=k&");
        }, "", m -> saved[0] = m, false);
        assert asked.get() == 0 : "run with the first address, not before";
        String u = "https://api.themoviedb.org/3/movie/1?api_key=k";
        assert TmdbProxy.url(u).equals("https://apitmdb.cub.black/3/movie/1?api_key=k&email=") : TmdbProxy.url(u);
        assert TmdbProxy.url(TmdbProxy.url(u)).equals(TmdbProxy.url(u)) : "rewritten once";
        assert saved[0].equals("apitmdb.cub.black/3/");
        assert image().startsWith("https://imagetmdb.com/") : "the pictures' host is another matter";
        TmdbProxy.reset();
        TmdbProxy.install(() -> "ru");
        TmdbProxy.APIS.install(x -> x.startsWith("https://api.themoviedb.org/"), "", m -> { }, false);
        assert TmdbProxy.url(u).equals(u) : "TMDB answers in Russia too: as it is";
        TmdbProxy.reset();
    }

    void testRetriesHoldNobody() throws Exception {
        TmdbProxy.reset();
        TmdbProxy.install(() -> "US");
        var up = new java.util.concurrent.CountDownLatch(1);
        boolean[] net = {false};
        long was = TmdbProxy.again;
        try {
            race("", m -> { }, u -> {
                if (!net[0]) return false;
                up.await();
                return u.startsWith("https://pl.");
            });
            assert image().startsWith("https://image.tmdb.org/") : "nobody won";
            net[0] = true;
            TmdbProxy.again = -1;
            long t = System.nanoTime();
            assert image().startsWith("https://image.tmdb.org/") && System.nanoTime() - t < 2_000_000_000L : "not waited for";
            TmdbProxy.again = 60000;
            up.countDown();
            for (int i = 0; i < 200 && !image().startsWith("https://pl."); i++) Thread.sleep(10);
            assert image().startsWith("https://pl.") : "taken once it has a winner";
        } finally {
            TmdbProxy.again = was;
            TmdbProxy.reset();
        }
    }
}
