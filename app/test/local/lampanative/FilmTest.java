package local.lampanative;

import java.util.List;

class FilmTest {
    // The worker's answer for Squid Game (trimmed overview and cast; a collection made up: series have none).
    static final String JSON = """
        {"name": "Squid Game", "original": "오징어 게임", "line": "2021 · 2 seasons · Drama",
         "overview": "Hundreds of players accept an invitation.",
         "scores": [["Excellent", "90", 90], ["TMDB", "8.4", 84], ["RT", "99%", 99]],
         "seasons": [["S1", "8.2", 82]], "imdb": "tt10919420", "episodes": [[1, 9], [2, 7]],
         "people": "Created by Hwang Dong-hyuk · Cast Lee Jung-jae",
         "cast": [["Lee Jung-jae", "Seong Gi-hun", "/a.jpg", 1]], "collection": "Squid Collection",
         "parts": [[93405, "tv", "Squid Game", "2021", "/p.jpg", 79, "/b.jpg"]], "trailer": "oqxAJKy0ii4"}""";

    void testParsesEveryField() throws Exception {
        Film f = Film.parse(JSON);
        assert f.equals(new Film("Squid Game", "오징어 게임", "2021 · 2 seasons · Drama",
            "Hundreds of players accept an invitation.",
            List.of(new Film.Score("Excellent", "90", 90), new Film.Score("TMDB", "8.4", 84),
                new Film.Score("RT", "99%", 99)),
            List.of(new Film.Score("S1", "8.2", 82)), "tt10919420",
            List.of(new Film.Season(1, 9), new Film.Season(2, 7)), "Created by Hwang Dong-hyuk · Cast Lee Jung-jae",
            List.of(new Film.Actor("Lee Jung-jae", "Seong Gi-hun", "/a.jpg", 1)), "Squid Collection",
            List.of(new Home.Card(93405, "tv", "Squid Game", "2021", "/p.jpg", 79, "/b.jpg")), "oqxAJKy0ii4")) : f;
    }

    // Where to watch: the worker's line; none from an older /card.
    void testOvaFilm() {
        Film show = new Film("Наруто", "NARUTO", "", "", List.of(), List.of(), "tt0409591", List.of(new Film.Season(1, 220)), "", List.of(),
            "", List.of(), "", 0, List.of(), "", false, "");
        Film o = show.ova("Наруто OVA", "kitsu:960:1");
        // its own name for its key (never the show's episodes), its Kitsu id for the torrents, nothing of the show's
        assert o.name().equals("Наруто OVA") && o.original().isEmpty() && o.imdb().equals("kitsu:960:1") && o.episodes().isEmpty();
        assert Timeline.original(o).equals("Наруто OVA");
    }

    void testWhere() throws Exception {
        String base = "{\"name\": \"F\", \"original\": \"\", \"line\": \"\", \"overview\": \"\", \"scores\": [], "
            + "\"seasons\": [], \"people\": \"\"";
        assert Film.parse(base + ", \"where\": \"On Netflix\"}").where().equals("On Netflix");
        assert Film.parse(base + "}").where().isEmpty();
    }

    // A family title and its rating; neither from an older /card.
    void testFamily() throws Exception {
        String base = "{\"name\": \"F\", \"original\": \"\", \"line\": \"\", \"overview\": \"\", \"scores\": [], "
            + "\"seasons\": [], \"people\": \"\"";
        Film f = Film.parse(base + ", \"family\": true, \"cert\": \"PG\"}");
        assert f.family() && f.cert().equals("PG");
        f = Film.parse(base + "}");
        assert !f.family() && f.cert().isEmpty();
    }

    // A film's minutes: when it ends if started now; a series' (0) none.
    void testRuntime() throws Exception {
        assert Film.parse("{\"name\": \"F\", \"original\": \"\", \"line\": \"\", \"overview\": \"\", \"scores\": [], "
            + "\"seasons\": [], \"people\": \"\", \"runtime\": 166}").runtime() == 166;
        assert Film.endsAt(166, java.time.LocalTime.of(20, 55)).equals("ends at 23:41");
        assert Film.endsAt(130, java.time.LocalTime.of(23, 0)).equals("ends at 01:10"); // past midnight
        assert Film.endsAt(0, java.time.LocalTime.of(20, 55)).isEmpty();
        assert Film.length(166).equals("2h 46m") && Film.length(58).equals("58m");
    }

    // What the worker sends when TMDB knows nothing but the name and MDBList is down; also a /card cached on the stick
    // from before it had imdb, episodes, cast and the collection.
    void testEmptyPage() throws Exception {
        Film f = Film.parse("""
            {"name": "Film", "original": "", "line": "", "overview": "",
             "scores": [], "seasons": [], "people": ""}""");
        assert f.name().equals("Film") && f.scores().isEmpty() && f.seasons().isEmpty() : f;
        assert f.imdb().isEmpty() && f.episodes().isEmpty() : f;
        assert f.cast().isEmpty() && f.collection().isEmpty() && f.parts().isEmpty() && f.similar().isEmpty() : f;
    }

    // More like this (8b): TMDB's recommendations, as Home cards.
    void testSimilar() throws Exception {
        Film f = Film.parse("""
            {"name": "Dune: Part Two", "original": "", "line": "", "overview": "", "scores": [], "seasons": [],
             "people": "", "similar": [[438631, "movie", "Dune", "2021", "/d.jpg", 78, ""]]}""");
        assert f.similar().equals(List.of(new Home.Card(438631, "movie", "Dune", "2021", "/d.jpg", 78, ""))) : f;
    }

    // A /card cached on the stick from before the cast had person ids: the photos show, OK on them does nothing.
    void testCastWithoutIds() throws Exception {
        Film f = Film.parse("""
            {"name": "Film", "original": "", "line": "", "overview": "", "scores": [], "seasons": [], "people": "",
             "cast": [["Lee Jung-jae", "Seong Gi-hun", "/a.jpg"]]}""");
        assert f.cast().equals(List.of(new Film.Actor("Lee Jung-jae", "Seong Gi-hun", "/a.jpg", 0))) : f.cast();
    }

    // What the page shows at once, from the card, until /card answers.
    void testPageFromTheCard() {
        Film f = Film.of(new Home.Card(155, "movie", "The Dark Knight", "2008", "/p", 85, "/b"));
        assert f.name().equals("The Dark Knight") && f.line().equals("2008") && f.original().isEmpty() : f;
        assert f.imdb().isEmpty() && f.scores().isEmpty() && f.cast().isEmpty() && f.parts().isEmpty() : f;
    }

    void testBrokenJsonThrows() {
        try {
            Film.parse("{\"name\": \"Film\"}");
            assert false : "expected an exception";
        } catch (org.json.JSONException expected) {
            // the page keeps what the card already showed
        }
    }

    void testSeason() throws Exception {
        List<Film.Episode> s = Film.season("{\"episodes\":[[8,\"Better Call Saul\",47,\"Badger is arrested.\",\"/s8.jpg\","
            + "\"2009-04-26\",86],[9,\"Episode 9\",0,\"\",\"\",\"2026-11-10\"],[10,\"Episode 10\",0,\"\",\"\"]]}");
        assert s.equals(List.of(new Film.Episode(8, "Better Call Saul", 47, "Badger is arrested.", "/s8.jpg", "2009-04-26", 86),
            new Film.Episode(9, "Episode 9", 0, "", "", "2026-11-10", 0),
            new Film.Episode(10, "Episode 10", 0, "", "", "", 0))) : "an older answer has no date or score: " + s;
        assert Film.seasonUrl(new Home.Card(1396, "tv", "n", "2008", "/p", 90, ""), 2).endsWith("/season/1396/2?v=3");
        assert Film.seasonUrl(new Home.Card(1396, "tv", "n", "2008", "/p", 90, ""), 2, "RU").endsWith("?v=3&lang=RU");
        assert Film.seasonUrl(new Home.Card(1396, "tv", "n", "2008", "/p", 90, ""), 2, null).endsWith("?v=3");
    }

    // Its row: TMDB's stand-in name once; the day it airs while not out.
    void testEpisodeTitleAndAirs() {
        assert Film.title(8, new Film.Episode(8, "Better Call Saul", 47, "", "", "", 0)).equals("8 · Better Call Saul");
        assert Film.title(9, new Film.Episode(9, "Episode 9", 0, "", "", "", 0)).equals("Episode 9");
        assert Film.title(5, null).equals("Episode 5") : "before /season answers";
        java.time.LocalDate today = java.time.LocalDate.of(2026, 11, 2); // a Monday
        assert Film.airs("2026-11-10", today).equals("Airs Tuesday, 10 Nov") : Film.airs("2026-11-10", today);
        assert Film.airs("2026-11-03", today).equals("Airs tomorrow");
        assert Film.airs("2026-11-02", today).isEmpty() && Film.airs("2009-04-26", today).isEmpty() : "out";
        assert Film.airs("", today).isEmpty() : "no date";
    }

    // Film page URLs: TMDB's two types map to the worker's /card routes; v = the answer's version, so a day-old
    // cached answer of an older one is never read.
    void testCardUrl() {
        assert Film.url(new Home.Card(693134, "movie", "n", "2024", "/p", 81, "/b")).endsWith("/card/movie/693134?v=9");
        assert Film.url(new Home.Card(126308, "tv", "n", "2024", "/p", 84, "")).endsWith("/card/tv/126308?v=9");
        Film.country = "BG";
        try {
            assert Film.url(new Home.Card(1, "movie", "n", "2024", "/p", 8, "")).endsWith("/card/movie/1?v=9&country=BG");
        } finally {
            Film.country = "";
        }
    }

    // Story so far: the three episodes before where Continue goes on, back into the season before.
    void testBefore() {
        List<Film.Season> seasons = List.of(new Film.Season(1, 7), new Film.Season(2, 13));
        assert Film.before(seasons, new int[] {2, 2}, 3).stream().map(java.util.Arrays::toString).toList()
            .equals(List.of("[1, 6]", "[1, 7]", "[2, 1]"));
        assert Film.before(seasons, new int[] {1, 2}, 3).size() == 1; // only S1 E1 before it
        assert Film.before(seasons, new int[] {1, 1}, 3).isEmpty() && Film.before(seasons, null, 3).isEmpty();
    }

    void testRecapBody() throws Exception {
        String b = Film.recapBody(new Home.Card(1396, "tv", "Breaking Bad", "2008", "/p", 89, ""), 2, 8,
            List.<String[]>of(new String[] {"S2 E8", "Better Call Saul", "Badger is arrested."}), "Russian");
        org.json.JSONObject o = new org.json.JSONObject(b);
        assert o.getString("key").equals("tv_1396 S2E8") && o.getString("upto").equals("season 2, episode 8") : b;
        assert o.getString("series").equals("Breaking Bad") && o.getString("year").equals("2008") : b;
        assert o.getJSONArray("episodes").getJSONArray(0).getString(2).equals("Badger is arrested.") : b;
        assert o.getString("language").equals("Russian") : b;
    }

    // A date in a shape we can't read says nothing, as none does.
    void testAirsOfAnotherShape() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 11, 2);
        assert Film.airs("2026-11", today).isEmpty() && Film.airs("soon", today).isEmpty() && Film.airs("", today).isEmpty();
    }

    // Something to watch: an IMDb id, and for a series an episode out (Episodes opens the first season).
    void testWatchable() {
        Film none = Film.of(new Home.Card(1, "tv", "Soon", "2027", "", 0, ""));
        assert !none.watchable(true) && !none.watchable(false);
        Film noEpisodes = new Film("Soon", "", "", "", List.of(), List.of(), "tt1", List.of(), "", List.of(), "", List.of());
        assert !noEpisodes.watchable(true) && noEpisodes.watchable(false);
        Film out = new Film("Now", "", "", "", List.of(), List.of(), "tt1", List.of(new Film.Season(1, 8)), "", List.of(), "", List.of());
        assert out.watchable(true);
        assert out.heading(0, 0).equals("Now") && out.heading(3, 5).equals("Now · S3 E5");
    }

    // The trailer is a YouTube id and nothing that could add to the address.
    void testTrailerUrl() {
        assert Film.trailerUrl("dQw4w9WgXcQ").equals("https://www.youtube.com/watch?v=dQw4w9WgXcQ");
        for (String bad : new String[] {"", "abc", "x&list=PL1234567", "a#b1234567", "a b1234567", "../../x1234567"}) {
            assert Film.trailerUrl(bad) == null : bad;
        }
        assert Film.trailerUrl(null) == null;
    }

    // Reference Film/Series card hero metadata, collection ordering, cast split and TMDB season parser.
    void testHeroCardFormattingAndExtra() throws Exception {
        Film movie = new Film("Iron Man", "", "2008 · 2h 6m · Action, Science Fiction, Adventure", "",
            List.of(), List.of(), "tt0371746", List.of(), "", List.of(
                new Film.Actor("Jon Favreau", "Director", "/jf.jpg", 15277),
                new Film.Actor("Robert Downey Jr.", "Tony Stark", "/rdj.jpg", 3223)),
            "Iron Man Collection", List.of(
                new Home.Card(10138, "movie", "Iron Man 2", "2010", "/p2.jpg", 69, ""),
                new Home.Card(68721, "movie", "Iron Man 3", "2013", "/p3.jpg", 69, "")), "", 126);
        assert Film.clockRuntime(126).equals("02:06") && Film.clockRuntime(0).isEmpty();
        assert Film.heroDetails(movie, false).equals("02:06 • Action | Science Fiction | Adventure");
        assert Film.directors(movie.cast()).size() == 1 && Film.actorsOnly(movie.cast()).size() == 1;
        Home.Card self = new Home.Card(1726, "movie", "Iron Man", "2008", "/p1.jpg", 77, "");
        List<Home.Card> col = Film.collectionCards(self, movie.parts());
        assert col.size() == 3 && col.get(0).id() == 1726 && col.get(1).id() == 10138 && col.get(2).id() == 68721 : col;

        Film tv = Film.parse(JSON);
        assert Film.heroDetails(tv, true).equals("Seasons: 2 • Episodes: 16 • Drama") : Film.heroDetails(tv, true);

        Film.Extra ex = Film.parseExtra("""
            {"release_date":"2008-04-30","origin_country":["US"],"tagline":"Heroes aren't born. They're built.",
             "status":"Released","budget":140000000,"original_language":"en","genres":[{"id":28}],
             "release_dates":{"results":[{"iso_3166_1":"US","release_dates":[{"certification":"PG-13"}]}]}}""", "movie");
        assert ex.head().equals("2008, USA") && ex.cert().equals("PG-13") && ex.status().equals("Released") : ex;
        assert ex.released().equals("30 April 2008") && ex.budget().equals("$ 140 000 000") && !ex.anime() : ex;

        Film.Extra animeEx = Film.parseExtra("""
            {"first_air_date":"2025-07-11","origin_country":["JP"],"status":"Returning Series",
             "original_language":"ja","genres":[{"id":16}],"content_ratings":{"results":[{"iso_3166_1":"US","rating":"TV-MA"}]}}""", "tv");
        assert animeEx.head().equals("2025, Japan") && animeEx.cert().equals("TV-MA") && animeEx.anime() : animeEx;

        Film.SeasonDetail sd = Film.parseTmdbSeason("""
            {"overview":"Season 2 finds Dexter...","air_date":"2025-11-01","vote_average":8.3,
             "episodes":[{"episode_number":1,"name":"Risky Business","runtime":50,"overview":"Ep1",
                          "still_path":"/s1.jpg","air_date":"2025-11-01","vote_average":7.9}]}""");
        assert sd.vote() == 83 && sd.episodes().size() == 1 && sd.episodes().get(0).runtime() == 50 : sd;
    }

    // The chips' production companies and tags, and TMDB's similar (only out titles with a poster); series keep tags in "results".
    void testExtraChipsAndSimilar() throws Exception {
        Film.Extra ex = Film.parseExtra("""
            {"release_date":"2008-04-30","production_companies":[{"name":"Marvel Studios"},{"name":"Paramount"}],
             "keywords":{"keywords":[{"name":"hero"},{"name":"armor"},{"name":"war"}]},
             "similar":{"results":[{"id":1,"title":"Holes","release_date":"2003-04-18","poster_path":"/h.jpg","vote_average":6.9},
                                   {"id":2,"title":"No poster","release_date":"2003-04-18","poster_path":""},
                                   {"id":3,"title":"Not out","release_date":"2999-01-01","poster_path":"/n.jpg"}]}}""", "movie");
        assert ex.companies().equals(List.of("Marvel Studios", "Paramount")) && ex.tags().size() == 3 : ex;
        assert ex.similar().equals(List.of(new Home.Card(1, "movie", "Holes", "2003", "/h.jpg", 69, ""))) : ex.similar();
        Film.Extra tv = Film.parseExtra("{\"first_air_date\":\"2011-09-20\",\"keywords\":{\"results\":[{\"name\":\"sitcom\"}]}}", "tv");
        assert tv.tags().equals(List.of("sitcom")) && tv.companies().isEmpty() && tv.similar().isEmpty() : tv;
    }

    // Lampa's split of a single TMDB season (TMDB 105009: 63 episodes, Lampa's 24 + 13 + 13 + 13): a gap of over 90 days
    // starts a season, an undated episode stays in the one before, parts renumber from 1 and keep season 1's head.
    void testLampaSplit() {
        List<Film.Episode> eps = new java.util.ArrayList<>();
        String[] firsts = {"2021-04-11", "2023-01-08", "2023-10-04", "2026-10-03"};
        int[] sizes = {24, 13, 13, 13};
        int n = 0;
        for (int p = 0; p < 4; p++) {
            java.time.LocalDate d = java.time.LocalDate.parse(firsts[p]);
            for (int i = 0; i < sizes[p]; i++) eps.add(new Film.Episode(++n, "E" + n, 24, "", "", d.plusDays(7L * i).toString(), 0));
        }
        java.util.Collections.reverse(eps); // TMDB's order is not trusted: by number, as Lampa sorts
        Film.SeasonDetail one = new Film.SeasonDetail("plot", "2021-04-11", 80, eps);
        assert Film.lampaPart(one, 1).episodes().size() == 24;
        Film.SeasonDetail four = Film.lampaPart(one, 4);
        assert four.episodes().size() == 13 && four.episodes().get(0).number() == 1 && four.episodes().get(0).name().equals("E51")
            && four.episodes().get(12).name().equals("E63") && four.overview().equals("plot") : four;
        assert Film.lampaPart(one, 5) == null;
        List<Film.Episode> gapless = List.of(new Film.Episode(1, "", 0, "", "", "2020-01-01", 0),
            new Film.Episode(2, "", 0, "", "", "", 0), new Film.Episode(3, "", 0, "", "", "2020-03-25", 0),
            new Film.Episode(4, "", 0, "", "", "2020-07-01", 0));
        assert Film.splitSizes(gapless).equals(List.of(3, 1)) : Film.splitSizes(gapless); // Mar 25 -> Jul 1: 96 of Lampa's days
    }

    // Lampa's parseTime(air_date).full: the year only when it is not this one
    void testAirDateYearWhenNotThisOne() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 5);
        assert Film.humanShortDate("2025-10-04", today).equals("4 October 2025") : Film.humanShortDate("2025-10-04", today);
        assert Film.humanShortDate("2026-10-04", today).equals("4 October");
        assert Film.humanShortDate("", today).isEmpty();
    }

    // One Piece S23 on TMDB is 1156..1180: the screen counts a season from 1, the plugin's runOn tells the two apart
    void testRunOnSeasonCountsFromOne() {
        Film.SeasonDetail s23 = new Film.SeasonDetail("", "", 0, List.of(
            new Film.Episode(1157, "Cubes", 24, "", "/b.jpg", "2026-04-12", 0),
            new Film.Episode(1156, "Elbaf", 24, "", "/a.jpg", "2026-04-05", 0)));
        Film.SeasonDetail got = Film.fromOne(s23);
        assert got.episodes().get(1).number() == 1 && got.episodes().get(1).name().equals("Elbaf")
            && got.episodes().get(0).number() == 2 && got.episodes().get(0).still().equals("/b.jpg") : got;
        Film.SeasonDetail plain = new Film.SeasonDetail("", "", 0, List.of(new Film.Episode(2, "", 0, "", "", "", 0),
            new Film.Episode(3, "", 0, "", "", "", 0))); // a missing first episode, numbers within the count: as TMDB has it
        assert Film.fromOne(plain) == plain;
    }
}
