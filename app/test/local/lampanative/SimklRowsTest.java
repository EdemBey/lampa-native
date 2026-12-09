package local.lampanative;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

class SimklRowsTest {
    void testEveryRequestNamesTheApp() {
        String u = SimklRows.url("/sync/watched?extended=episodes", "v1.6");
        assert u.equals("https://api.simkl.com/sync/watched?extended=episodes&client_id=" + SimklRows.CLIENT
            + "&app-name=lampax&app-version=v1.6") : u;
        assert SimklRows.url("/scrobble/pause", "v1.6").startsWith("https://api.simkl.com/scrobble/pause?client_id=");
    }

    void testSignInAsksWithTheClientIdOnly() {
        assert SimklRows.deviceForm().equals("client_id=" + SimklRows.CLIENT + "&scope=media%3Aread+media%3Awrite");
        assert SimklRows.tokenForm("d c").equals("grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Adevice_code&client_id="
            + SimklRows.CLIENT + "&device_code=d+c");
        assert SimklRows.refreshForm("simkl_rt_x").equals("grant_type=refresh_token&client_id=" + SimklRows.CLIENT
            + "&refresh_token=simkl_rt_x");
        assert SimklRows.revokeForm("simkl_rt_x").equals("client_id=" + SimklRows.CLIENT + "&token=simkl_rt_x");
    }

    void testTheCodeAndTheTokens() throws Exception {
        SimklRows.Code c = SimklRows.code("""
            {"device_code":"dev","user_code":"SX4C-Q1NB","verification_uri":"https://simkl.com/pin","expires_in":900,"interval":5}""");
        assert c.equals(new SimklRows.Code("SX4C-Q1NB", "dev", "simkl.com/pin", 900, 5)) : c;
        SimklRows.Auth a = SimklRows.Auth.of("""
            {"access_token":"simkl_at_a","token_type":"Bearer","expires_in":604800,"refresh_token":"simkl_rt_r"}""");
        assert a.equals(new SimklRows.Auth("simkl_at_a", "simkl_rt_r")) : a;
        assert SimklRows.Auth.of(a.save()).equals(a);
        assert SimklRows.Auth.of("{}") == null && SimklRows.Auth.of("") == null && SimklRows.Auth.of(null) == null;
    }

    void testAPollWaitsSlowsOrStops() {
        assert SimklRows.poll(400, "{\"error\":\"authorization_pending\"}") == SimklRows.Poll.WAIT;
        assert SimklRows.poll(400, "{\"error\":\"slow_down\"}") == SimklRows.Poll.SLOW;
        assert SimklRows.poll(400, "{\"error\":\"expired_token\"}") == SimklRows.Poll.EXPIRED;
        assert SimklRows.poll(401, "{\"error\":\"invalid_client\"}") == SimklRows.Poll.FAILED;
        assert SimklRows.poll(502, "<html>") == SimklRows.Poll.WAIT; // no answer of Simkl's: asked again, as the plugin's !s
    }

    // online_mod.js trakt.send: from 80 % a stop (Simkl marks it watched), below 1 % nothing, a pause between
    void testAnEpisodeGoesOutAsPauseOrStop() {
        SimklRows.Call p = SimklRows.scrobble(1396, 1, 2, 25);
        assert p.path().equals("/scrobble/pause") : p;
        assert p.body().equals("{\"show\":{\"ids\":{\"tmdb\":1396}},\"episode\":{\"season\":1,\"number\":2},\"progress\":25}") : p.body();
        assert SimklRows.scrobble(1396, 1, 2, 80).path().equals("/scrobble/stop");
        assert SimklRows.scrobble(1396, 1, 2, 130).body().endsWith("\"progress\":100}");
        assert SimklRows.scrobble(1396, 1, 2, 0) == null;
        // Simkl keeps no seconds: the percent carries the place, to Simkl's two decimals (half a second of an hour)
        assert SimklRows.scrobble(1396, 1, 2, 15.5169).body().endsWith("\"progress\":15.52}");
        assert SimklRows.scrobble(1396, 1, 2, 79.999).path().equals("/scrobble/stop"); // 80.00 as sent
    }

    void testEpisodesPlayedThroughGoToHistoryBySeason() {
        String h = SimklRows.history(1396, List.of(new WatchPlace.Place(1, 6), new WatchPlace.Place(1, 7), new WatchPlace.Place(2, 1)));
        assert h.equals("{\"shows\":[{\"ids\":{\"tmdb\":1396},\"seasons\":[{\"number\":1,\"episodes\":[{\"number\":6},{\"number\":7}]},"
            + "{\"number\":2,\"episodes\":[{\"number\":1}]}]}]}") : h;
    }

    void testResumePointsAreThisShowsOnly() throws Exception {
        List<SimklRows.Mark> got = SimklRows.playback("""
            [{"id":1,"progress":25.4,"paused_at":"2026-12-09T10:33:34Z","type":"episode","episode":{"season":1,"number":1},
              "show":{"ids":{"simkl":11121,"tmdb":"1396"}}},
             {"id":2,"progress":50,"paused_at":"2026-12-09T10:33:34Z","episode":{"season":1,"number":1},"show":{"ids":{"tmdb":"1399"}}},
             {"id":3,"progress":50,"paused_at":"2026-12-09T10:33:34Z","movie":{"ids":{"tmdb":"1396"}}}]""", 1396, false);
        assert got.equals(List.of(new SimklRows.Mark(1, 1, 25.4, 1796812414000L))) : got;
        assert SimklRows.playback("null", 1396, false).isEmpty();
    }

    void testWatchedEpisodesAreFullMarks() throws Exception {
        assert SimklRows.watchedBody(1396, false).equals("[{\"type\":\"show\",\"ids\":{\"tmdb\":1396}}]");
        List<SimklRows.Mark> got = SimklRows.watched("""
            [{"type":"show","ids":{"tmdb":1396},"result":true,"seasons":[{"number":0,"episodes":[{"number":1,"watched":true,"last_watched_at":"2026-12-01T00:00:00Z"}]},
             {"number":1,"episodes":[{"number":1,"watched":true,"aired":true,"last_watched_at":"2026-12-09T10:33:34Z"},
             {"number":2,"watched":false,"aired":true,"last_watched_at":null}]}]}]""");
        assert got.equals(List.of(new SimklRows.Mark(1, 1, 100, 1796812414000L))) : got; // specials=false, as the plugin asks Trakt
        assert SimklRows.watched("[{\"result\":\"not_found\"}]").isEmpty() && SimklRows.watched("null").isEmpty();
    }

    // online_mod.js trakt.pull apply: the newer side wins, the same mark is not written again, a watched one is not lowered
    void testSimklsMarkWinsOnlyWhenNewer() {
        Timeline.Point local = new Timeline.Point(600, 2400, 25, 1000);
        assert SimklRows.takes(null, 30, 5);
        assert SimklRows.takes(local, 60, 2000);
        assert !SimklRows.takes(local, 60, 1000); // not newer
        assert !SimklRows.takes(local, 25, 2000); // the same mark
        assert !SimklRows.takes(new Timeline.Point(2300, 2400, 95, 1000), 40, 2000); // a finished one is not lowered
        assert SimklRows.takes(new Timeline.Point(2300, 2400, 95, 1000), 100, 2000);
    }

    void testPulledMarksLandOnLampasEpisodes() throws Exception {
        // TMDB's only season of 24, shown by Lampa as two parts of 12: TMDB's 1x14 is Lampa's 2x2
        WatchPlaceStore.WatchCard wc = new WatchPlaceStore.WatchCard("tmdb_7", 7, "Show", true, 1,
            List.of(new WatchPlaceStore.TmdbSeason(1, 24)), Map.of(1, 12, 2, 12));
        String key = Timeline.key("Show", 2, 2), old = Timeline.key("Show", 1, 1);
        Map<String, Timeline.Point> local = new HashMap<>(Map.of(old, new Timeline.Point(100, 1000, 10, 9_000_000_000_000L)));
        Map<String, Timeline.Point> out = new HashMap<>();
        String body = SimklRows.apply(List.of(new SimklRows.Mark(1, 14, 50, 2000), new SimklRows.Mark(1, 1, 90, 2000)), wc, "tv_7",
            local::get, k -> 0, out);
        assert out.equals(Map.of(key, new Timeline.Point(0, 0, 50, 2000))) : out; // no duration known: the percent alone
        org.json.JSONArray sent = new org.json.JSONObject(body).getJSONArray("timelines");
        assert sent.length() == 1 && sent.getJSONObject(0).similar(new org.json.JSONObject("{\"hash\":\"" + key
            + "\",\"time\":0,\"duration\":0,\"percent\":50,\"updated\":2000,\"card\":\"tv_7\",\"season\":2,\"episode\":2}")) : body;
        assert SimklRows.apply(List.of(), wc, "tv_7", local::get, k -> 0, out).isEmpty();
        // the episode's runtime (TMDB's) gives the seconds on a device that never played it
        out.clear();
        SimklRows.apply(List.of(new SimklRows.Mark(1, 14, 15.52, 2000)), wc, "tv_7", local::get, k -> 4560, out);
        assert out.get(key).equals(new Timeline.Point(708, 4560, 16, 2000)) : out;
        // the duration the device knows keeps the seconds
        local.put(key, new Timeline.Point(10, 1000, 1, 1000));
        out.clear();
        SimklRows.apply(List.of(new SimklRows.Mark(1, 14, 50, 2000)), wc, "tv_7", local::get, k -> 4560, out);
        assert out.get(key).equals(new Timeline.Point(500, 1000, 50, 2000)) : out;
    }

    void testASplitSeasonGoesOutByTmdbsNumbers() {
        WatchPlaceStore.WatchCard split = new WatchPlaceStore.WatchCard("tmdb_7", 7, "Show", true, 1,
            List.of(new WatchPlaceStore.TmdbSeason(1, 24)), Map.of(1, 12, 2, 12));
        WatchPlaceStore.WatchCard plain = new WatchPlaceStore.WatchCard("tmdb_8", 8, "Show", true, 2,
            List.of(new WatchPlaceStore.TmdbSeason(1, 10), new WatchPlaceStore.TmdbSeason(2, 10)), null);
        assert SimklRows.split(split).equals("12,12") && SimklRows.split(plain).isEmpty();
        assert SimklRows.tmdbOf("12,12", 2, 2).equals(WatchPlaceStore.tmdbOf(split, 2, 2)); // 1x14
        assert SimklRows.tmdbOf("12,12", 2, 2).equals(new WatchPlace.Place(1, 14));
        assert SimklRows.tmdbOf("", 2, 2).equals(new WatchPlace.Place(2, 2));
        assert SimklRows.tmdbOf(null, 3, 1).equals(new WatchPlace.Place(3, 1));
        assert SimklRows.tmdbOf("12,x", 3, 1).equals(new WatchPlace.Place(3, 1));
    }

    void testASeriesCardGivesItsTmdbId() {
        assert SimklRows.tmdb("tv_1396") == 1396;
        assert SimklRows.tmdb("movie_155") == 0 && SimklRows.tmdb(null) == 0 && SimklRows.tmdb("tv_x") == 0;
        assert SimklRows.film("movie_155") == 155 && SimklRows.film("tv_1396") == 0 && SimklRows.film(null) == 0;
    }

    // A film (the owner's ask, 2026-12-09; the plugin's trakt sends series only): the same requests with "movie"
    void testAFilmGoesOutAndComesBackAsOneMark() throws Exception {
        SimklRows.Call p = SimklRows.scrobble(155, 0, 0, 19.456);
        assert p.path().equals("/scrobble/pause") && p.body().equals("{\"movie\":{\"ids\":{\"tmdb\":155}},\"progress\":19.46}") : p;
        assert SimklRows.scrobble(155, 0, 0, 85).path().equals("/scrobble/stop");
        List<SimklRows.Mark> got = SimklRows.playback("""
            [{"id":1,"progress":50,"paused_at":"2026-12-09T10:33:34Z","episode":{"season":1,"number":1},"show":{"ids":{"tmdb":"155"}}},
             {"id":3,"progress":19.46,"paused_at":"2026-12-09T10:33:34Z","type":"movie","movie":{"ids":{"tmdb":"155"}}}]""", 155, true);
        assert got.equals(List.of(new SimklRows.Mark(0, 0, 19.46, 1796812414000L))) : got;
        assert SimklRows.watchedBody(155, true).equals("[{\"type\":\"movie\",\"ids\":{\"tmdb\":155}}]");
        assert SimklRows.watchedFilm("[{\"result\":true,\"list\":\"completed\",\"last_watched_at\":\"2026-12-09T10:33:34Z\"}]")
            .equals(List.of(new SimklRows.Mark(0, 0, 100, 1796812414000L)));
        assert SimklRows.watchedFilm("[{\"result\":true,\"list\":\"plantowatch\",\"last_watched_at\":null}]").isEmpty();
        assert SimklRows.watchedFilm("[{\"result\":\"not_found\"}]").isEmpty() && SimklRows.watchedFilm("null").isEmpty();
        Map<String, Timeline.Point> out = new HashMap<>();
        String body = SimklRows.apply(got, "The Dark Knight", "movie_155", k -> null, k -> 9120, out);
        String key = Timeline.key("The Dark Knight", 0, 0);
        assert out.equals(Map.of(key, new Timeline.Point(1775, 9120, 19, 1796812414000L))) : out;
        org.json.JSONObject t = new org.json.JSONObject(body).getJSONArray("timelines").getJSONObject(0);
        assert t.getString("hash").equals(key) && t.getString("card").equals("movie_155") && t.getInt("season") == 0 : body;
    }

    void testTitlesBegunComeOnceNewestLastAndCapped() throws Exception {
        String json = """
            [{"progress":10,"paused_at":"2026-12-09T10:00:00Z","episode":{"season":1,"number":1},"show":{"ids":{"tmdb":"7"}}},
             {"progress":20,"paused_at":"2026-12-09T12:00:00Z","episode":{"season":1,"number":2},"show":{"ids":{"tmdb":"7"}}},
             {"progress":30,"paused_at":"2026-12-09T11:00:00Z","movie":{"ids":{"tmdb":"155"}}},
             {"progress":30,"paused_at":"2026-12-01T11:00:00Z","movie":{"ids":{"tmdb":"9"}}},
             {"progress":30,"paused_at":"2026-12-09T11:00:00Z","movie":{"ids":{"simkl":5}}}]""";
        List<SimklRows.Started> got = SimklRows.started(json, List.of(), 2);
        assert got.size() == 2 && got.get(0).card().equals("movie_155") && got.get(1).card().equals("tv_7") : got;
        assert got.get(1).at() == java.time.Instant.parse("2026-12-09T12:00:00Z").toEpochMilli();
        assert SimklRows.started(json, List.of(), 9).get(0).card().equals("movie_9") && SimklRows.started("null", List.of(), 9).isEmpty();
    }

    void testMarksMadeBeforeSimklGoUpWithoutLoweringSimkls() throws Exception {
        long t = java.time.Instant.parse("2026-12-05T10:00:00Z").toEpochMilli();
        String mine = "{\"timelines\":{"
            + "\"1\":{\"time\":7000,\"duration\":7200,\"percent\":97,\"updated\":" + t + ",\"card\":\"movie_155\"},"
            + "\"2\":{\"time\":600,\"duration\":6000,\"percent\":10,\"updated\":" + t + ",\"card\":\"movie_9\"},"
            + "\"3\":{\"time\":300,\"duration\":3000,\"percent\":10,\"updated\":" + t + ",\"card\":\"movie_10\"},"
            + "\"4\":{\"time\":2900,\"duration\":3000,\"percent\":97,\"updated\":" + t + ",\"card\":\"tv_7\",\"season\":2,\"episode\":2},"
            + "\"5\":{\"time\":1500,\"duration\":3000,\"percent\":50,\"updated\":" + (t + 5000) + ",\"card\":\"tv_7\",\"season\":2,\"episode\":3},"
            + "\"6\":{\"time\":0,\"duration\":3000,\"percent\":0,\"updated\":" + t + ",\"card\":\"tv_7\",\"season\":2,\"episode\":4},"
            + "\"7\":{\"time\":5,\"duration\":10,\"percent\":50,\"updated\":" + t + "}}}";
        // Simkl has movie 9 newer (stays) and movie 10 older (the device's goes up)
        String theirs = """
            [{"progress":40,"paused_at":"2026-12-06T10:00:00Z","movie":{"ids":{"tmdb":"9"}}},
             {"progress":5,"paused_at":"2026-12-04T10:00:00Z","movie":{"ids":{"tmdb":"10"}}}]""";
        SimklRows.Upload up = SimklRows.upload(mine, id -> id == 7 ? "12,12" : "", theirs, 9);
        assert new org.json.JSONObject(up.history()).similar(new org.json.JSONObject("""
            {"movies":[{"ids":{"tmdb":155},"watched_at":"2026-12-05T10:00:00Z"}],
             "shows":[{"ids":{"tmdb":7},"seasons":[{"number":1,"episodes":[{"number":14,"watched_at":"2026-12-05T10:00:00Z"}]}]}]}""")) : up.history();
        assert up.pauses().size() == 2 : up.pauses();
        assert up.pauses().get(0).body().equals("{\"show\":{\"ids\":{\"tmdb\":7}},\"episode\":{\"season\":1,\"number\":15},\"progress\":50}");
        assert up.pauses().get(1).body().equals("{\"movie\":{\"ids\":{\"tmdb\":10}},\"progress\":10}");
        assert SimklRows.upload(mine, id -> "", theirs, 1).pauses().size() == 1;
        SimklRows.Upload none = SimklRows.upload("{\"timelines\":{}}", id -> "", "[]", 9);
        assert none.history().isEmpty() && none.pauses().isEmpty();
    }

    // Simkl names an anime's series "anime", not "show" (Black Clover's point was missed on the other device)
    void testAnAnimesPointIsASeries() throws Exception {
        String json = """
            [{"progress":27.47,"paused_at":"2026-12-09T11:36:57Z","type":"episode","episode":{"season":1,"number":2},
              "anime":{"title":"Black Clover","anime_type":"tv","ids":{"simkl":644079,"tmdb":"73223"}}}]""";
        assert SimklRows.playback(json, 73223, false).equals(List.of(new SimklRows.Mark(1, 2, 27.47, 1796816217000L)));
        assert SimklRows.started(json, List.of(), 9).get(0).card().equals("tv_73223");
        String mine = "{\"timelines\":{\"1\":{\"time\":300,\"duration\":1440,\"percent\":21,\"updated\":1796816000000,"
            + "\"card\":\"tv_73223\",\"season\":1,\"episode\":2}}}";
        assert SimklRows.upload(mine, id -> "", json, 9).pauses().isEmpty(); // Simkl's is newer: it stays
    }

    void testAMarkKeptWithoutSecondsGetsThemOnceTheRuntimeIsKnown() {
        Map<String, Timeline.Point> out = new HashMap<>();
        String key = Timeline.key("Film", 0, 0);
        List<SimklRows.Mark> marks = List.of(new SimklRows.Mark(0, 0, 40, 2000));
        SimklRows.apply(marks, "Film", "movie_1", k -> new Timeline.Point(0, 0, 40, 2000), k -> 6000, out);
        assert out.get(key).equals(new Timeline.Point(2400, 6000, 40, 2000)) : out;
        out.clear();
        assert SimklRows.apply(marks, "Film", "movie_1", k -> new Timeline.Point(0, 0, 40, 2000), k -> 0, out).isEmpty();
        assert SimklRows.apply(marks, "Film", "movie_1", k -> new Timeline.Point(2400, 6000, 40, 2000), k -> 6000, out).isEmpty();
    }

    // A series whose episodes were watched to the end elsewhere has no resume point: Simkl's "watching" lists name it
    void testSeriesBeingWatchedComeWithTheBegunOnes() throws Exception {
        String playback = "[{\"progress\":30,\"paused_at\":\"2026-12-09T11:00:00Z\",\"movie\":{\"ids\":{\"tmdb\":\"155\"}}}]";
        String anime = """
            {"anime":[{"last_watched_at":"2026-12-09T12:00:56Z","status":"watching","next_to_watch":"E2",
              "show":{"title":"Black Clover","ids":{"simkl":644079,"tmdb":"73223"}},"anime_type":"tv"}]}""";
        String shows = "{\"shows\":[{\"last_watched_at\":\"2026-12-01T12:00:00Z\",\"show\":{\"ids\":{\"tmdb\":\"7\"}}},"
            + "{\"last_watched_at\":null,\"show\":{\"ids\":{\"simkl\":1}}}]}";
        List<SimklRows.Started> got = SimklRows.started(playback, List.of(shows, anime, "{}", "null"), 9);
        assert got.size() == 3 && got.get(0).card().equals("tv_7") && got.get(1).card().equals("movie_155")
            && got.get(2).card().equals("tv_73223") : got;
        assert got.get(2).at() == java.time.Instant.parse("2026-12-09T12:00:56Z").toEpochMilli();
    }

    // CUB's history and marks hold titles, not episodes (the owner's ask, 2026-12-09: "send what there is"): a title
    // marked Watched goes up watched whole, a series in the history without a mark goes to Simkl's Watching list;
    // what Simkl already has stays as it is (completed is not watched again, a known title not listed again)
    void testCubsTitlesGoUpAsWatchedOrWatching() throws Exception {
        java.util.function.IntFunction<Home.Card> tv = id -> new Home.Card(id, "tv", "", "", "", 0, "");
        LocalMine.Cloud cub = new LocalMine.Cloud(
            List.of(new LocalMine.Entry(5, tv.apply(1)), new LocalMine.Entry(4, tv.apply(2)), new LocalMine.Entry(3, tv.apply(3)),
                new LocalMine.Entry(2, tv.apply(4)), new LocalMine.Entry(1, new Home.Card(9, "movie", "", "", "", 0, ""))),
            List.of(), List.of(),
            Map.of("tv_2", "viewed", "tv_3", "thrown", "movie_8", "viewed", "movie_7", "viewed", "tv_6", "viewed"));
        String simkl = """
            {"shows":[{"status":"watching","show":{"ids":{"tmdb":"4"}}},{"status":"completed","show":{"ids":{"tmdb":"6"}}}],
             "movies":[{"status":"completed","movie":{"ids":{"tmdb":7}}}]}""";
        SimklRows.FromCub up = SimklRows.fromCub(cub, List.of(simkl, "null"));
        org.json.JSONObject h = new org.json.JSONObject(up.history()), l = new org.json.JSONObject(up.lists());
        assert h.getJSONArray("movies").length() == 1 && h.getJSONArray("movies").getJSONObject(0).getJSONObject("ids").getInt("tmdb") == 8 : h;
        assert h.getJSONArray("shows").length() == 1 && h.getJSONArray("shows").getJSONObject(0).getJSONObject("ids").getInt("tmdb") == 2 : h;
        assert l.getJSONArray("shows").length() == 1 : l; // tv 1 only: 2 viewed, 3 thrown, 4 known; the film 9 is not known watched
        assert l.getJSONArray("shows").getJSONObject(0).getString("to").equals("watching")
            && l.getJSONArray("shows").getJSONObject(0).getJSONObject("ids").getInt("tmdb") == 1 : l;
        SimklRows.FromCub none = SimklRows.fromCub(new LocalMine.Cloud(List.of(), List.of(), List.of(), Map.of()), List.of());
        assert none.history() == null && none.lists() == null;
    }
}
