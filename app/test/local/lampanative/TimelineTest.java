package local.lampanative;

import java.util.List;

class TimelineTest {
    // Marked by hand: the episodes before one, over the seasons, without the specials
    void testEpisodesBeforeOneAreMarkedTogether() throws Exception {
        java.util.List<Film.Season> s = java.util.List.of(new Film.Season(0, 5), new Film.Season(1, 2), new Film.Season(2, 9));
        java.util.List<int[]> past = Timeline.before(s, 2, 3);
        assert past.size() == 4 && past.get(1)[0] == 1 && past.get(1)[1] == 2 && past.get(3)[0] == 2 && past.get(3)[1] == 2;
        assert Timeline.before(s, 1, 1).isEmpty() && Timeline.before(s, 0, 3).isEmpty();
        Film f = new Film("Game", "Game", "", "", java.util.List.of(), java.util.List.of(), "", s, "", java.util.List.of(), "", java.util.List.of(), "", 0,
            java.util.List.of(), "", false, "");
        LocalMine m = new LocalMine();
        assert m.handle(true, "/timeline", "", Timeline.watchedBody(f, "tv_1", past, java.util.Collections.nCopies(4, Timeline.watched(null, 9))).getBytes(java.nio.charset.StandardCharsets.UTF_8), null, 9).code() == 204;
        LocalMine.Pt p = m.points().get(Timeline.key(f, 1, 2));
        assert m.points().size() == 4 && p.percent() == 100 && p.season() == 1 && p.episode() == 2 && p.card().equals("tv_1") : m.points();
        assert Timeline.watched(new Timeline.Point(1400, 1440, 97, 5), 9).equals(new Timeline.Point(1400, 1440, 97, 9)) : "a played one keeps its length";
        assert Timeline.watched(new Timeline.Point(60, 1440, 4, 5), 9).equals(new Timeline.Point(0, 0, 100, 9));
        // S2 E1 watched, then the ones before it: Continue goes on after S2 E1, not after the last of those
        java.util.Map<String, Timeline.Point> marks = new java.util.HashMap<>();
        for (int[] e : new int[][] {{1, 1}, {1, 2}, {1, 3}, {2, 1}}) marks.put(e[0] + "_" + e[1], Timeline.watched(null, 9));
        assert java.util.Arrays.equals(Timeline.resume(s, (x, y) -> marks.get(x + "_" + y), null), new int[] {2, 2});
    }

    private static final Timeline.Playing FROM_START = new Timeline.Playing("1", "movie_1", 0, 0, 0);

    // Lampa's own keys (its Utils.hash), computed with its JavaScript; the formula matched 57 of the 58 resume
    // points Lampa had saved on the stick.
    void testKeysAreLampas() {
        assert Timeline.key("The Dark Knight", 0, 0).equals("13906648") : Timeline.key("The Dark Knight", 0, 0);
        assert Timeline.key("Foo", 1, 5).equals("46902274");     // "15Foo"
        assert Timeline.key("Foo", 10, 5).equals("1448807152");  // "105Foo": no ':' at season 10
        assert Timeline.key("Foo", 11, 5).equals("1996049771");  // "11:5Foo": after it
        assert Timeline.key("오징어 게임", 0, 0).equals("1826858475");
    }

    // Lampa keys a film by its original title (TMDB's original_title / original_name), not the English name.
    void testKeyOfAFilm() {
        Home.Card squid = new Home.Card(93405, "tv", "Squid Game", "2021", "", 0, "");
        Film f = Film.of(squid);
        Film korean = new Film("Squid Game", "오징어 게임", "", "", List.of(), List.of(), "", List.of(), "", List.of(), "",
            List.of());
        assert Timeline.key(korean, 0, 0).equals("1826858475") : "the original, not the name";
        assert Timeline.key(korean, 1, 5).equals(Timeline.key("오징어 게임", 1, 5));
        assert Timeline.key(f, 0, 0).equals(Timeline.key("Squid Game", 0, 0)) : "no original: the name";
    }

    // A series' keys for the worker's ?hash=: every episode of every season, in order.
    void testKeysOfASeries() {
        Film f = new Film("Foo", "", "", "", List.of(), List.of(), "", List.of(new Film.Season(1, 2),
            new Film.Season(11, 1)), "", List.of(), "", List.of());
        String all = String.join(",", Timeline.key("Foo", 1, 1), Timeline.key("Foo", 1, 2), Timeline.key("Foo", 11, 1));
        assert Timeline.keys(f).equals(all) : Timeline.keys(f);
        Film soap = new Film("Foo", "", "", "", List.of(), List.of(), "", List.of(new Film.Season(1, 1500)), "",
            List.of(), "", List.of());
        assert Timeline.keys(soap).split(",").length == 1500 : "a mark past the 1000th episode is read back too";
    }

    // A film's key for its own mark (no episodes).
    void testKeysOfAFilm() {
        Film f = new Film("Foo", "", "", "", List.of(), List.of(), "", List.of(), "", List.of(), "", List.of());
        assert Timeline.keys(f).equals(Timeline.key("Foo", 0, 0));
    }

    // Where a series goes on: the furthest episode with a point; being watched → it, watched → the next one (into
    // the next season); nothing played, or the last one watched → nowhere.
    void testResume() {
        List<Film.Season> s = List.of(new Film.Season(1, 3), new Film.Season(2, 2));
        Timeline.Point watched = new Timeline.Point(2300, 2400, 95), watching = new Timeline.Point(600, 2400, 25);
        assert Timeline.resume(s, (a, b) -> null) == null;
        assert java.util.Arrays.equals(Timeline.resume(s, (a, b) -> a == 1 && b == 2 ? watching
            : a == 1 && b == 1 ? watched : null), new int[] {1, 2});
        assert java.util.Arrays.equals(Timeline.resume(s, (a, b) -> a == 1 ? watched : null), new int[] {2, 1})
            : "season 1 all watched: season 2's first";
        assert java.util.Arrays.equals(Timeline.resume(s, (a, b) -> a == 1 && b == 1 ? watched : null),
            new int[] {1, 2});
        assert java.util.Arrays.equals(Timeline.resume(s, (a, b) -> a == 1 && b == 1 ? watching
            : a == 2 && b == 1 ? watched : null), new int[] {2, 2}) : "equal stamps: the later episode";
        assert java.util.Arrays.equals(Timeline.resume(s, (a, b) -> watched), new int[] {2, 2}) : "all watched: stays";
    }

    // The plugin's resumeOf: the newer of our record and the newest point; 90 % goes on; seasons roll over.
    void testResumeRecord() {
        List<Film.Season> s = List.of(new Film.Season(0, 2), new Film.Season(1, 3), new Film.Season(2, 0), new Film.Season(3, 12));
        java.util.function.BiFunction<Integer, Integer, Timeline.Point> old = (a, b) ->
            a == 3 && b == 10 ? new Timeline.Point(600, 2400, 25, 1000) : a == 1 && b == 1 ? new Timeline.Point(2300, 2400, 95, 900) : null;
        Timeline.Last rec = new Timeline.Last(1, 2, "online:Foo", -1, "dub", 2000);
        assert java.util.Arrays.equals(Timeline.resume(s, old, rec), new int[] {1, 2}) : "rewatched: the record, no mark yet";
        assert java.util.Arrays.equals(Timeline.resume(s, (a, b) -> a == 1 && b == 2 ? new Timeline.Point(2300, 2400, 91, 2100)
            : old.apply(a, b), rec), new int[] {1, 3}) : "S1E2 finished: the next";
        assert java.util.Arrays.equals(Timeline.resume(s, old, new Timeline.Last(1, 2, "ab", 3, "x", 500)), new int[] {3, 10})
            : "a point newer than the record wins (TorBox record the same)";
        assert java.util.Arrays.equals(Timeline.resume(s, old, new Timeline.Last(3, 10, "ab", 3, "x", 500)), new int[] {3, 10})
            : "the same episode: the record's";
        assert java.util.Arrays.equals(Timeline.resume(s, (a, b) -> a == 0 ? new Timeline.Point(60, 100, 60, 5000) : null,
            new Timeline.Last(1, 3, "h", 0, "x", 100)), new int[] {1, 3}) : "a special's point is not seen";
        Timeline.Point done = new Timeline.Point(2300, 2400, 95, 10);
        assert java.util.Arrays.equals(Timeline.resume(s, (a, b) -> a == 1 && b == 3 ? done : null,
            new Timeline.Last(1, 3, "h", 0, "x", 100)), new int[] {1, 3}) : "no season 2 episodes: no season number + 1";
        assert java.util.Arrays.equals(Timeline.resume(List.of(new Film.Season(0, 1), new Film.Season(1, 3), new Film.Season(2, 4)),
            (a, b) -> a == 1 && b == 3 ? done : null, new Timeline.Last(1, 3, "h", 0, "x", 100)), new int[] {2, 1});
        assert java.util.Arrays.equals(Timeline.resume(s, (a, b) -> a == 3 && b == 12 ? done : null,
            new Timeline.Last(3, 12, "h", 0, "x", 100)), new int[] {3, 12}) : "the last of the series: stays";
        assert java.util.Arrays.equals(Timeline.resume(s, (a, b) -> a == 3 && b == 15 ? done : null,
            new Timeline.Last(3, 15, "h", 0, "x", 100)), new int[] {3, 16}) : "past the count: on in the season";
        assert Timeline.resume(s, (a, b) -> null, null) == null;
        assert Timeline.resume(s, (a, b) -> null, new Timeline.Last(0, 0, "h", 0, "film", 1)) == null : "a film's record";
    }

    // Absolute runs (alt.a): S1 = 1..2, S2 numbered on 3..5 (its count is 3: first 3 is not above it, so S3 is the run-on one)
    void testResumeRuns() {
        List<Film.Season> s = List.of(new Film.Season(1, 2), new Film.Season(2, 3), new Film.Season(3, 2));
        int[][] runs = {{1, 1, 1, 2}, {3, 2, 1, 3}, {6, 3, 6, 2}};
        Timeline.Point done = new Timeline.Point(2300, 2400, 95, 10);
        assert java.util.Arrays.equals(Timeline.resume(s, (a, b) -> a == 3 && b == 6 ? done : null, null, runs), new int[] {3, 7})
            : "a run-on season is read from its own first number";
        assert java.util.Arrays.equals(Timeline.resume(s, (a, b) -> a == 1 && b == 2 ? done : null, null, runs), new int[] {2, 1})
            : "the runs list the next episode";
        assert java.util.Arrays.equals(Timeline.resume(s, (a, b) -> a == 3 && b == 7 ? done : null, null, runs), new int[] {3, 8})
            : "past the runs: on in the season (1445)";
    }

    void testLastKeepsOldRecords() {
        Timeline.Last l = Timeline.Last.of("1\n9\nab12\n3\nFoo.mkv");
        assert l != null && l.at() == 0 && l.name().equals("Foo.mkv") && l.episode() == 9;
        Timeline.Last n = new Timeline.Last(1, 9, "ab", 3, "a\nb", 77);
        assert Timeline.Last.of(n.save()).equals(n);
    }

    // A point's state: watched from 90 % (Lampa stops resuming there), being watched past its first 10 s.
    void testState() {
        assert Timeline.state(null) == Timeline.State.NONE;
        assert Timeline.state(new Timeline.Point(8, 2400, 0)) == Timeline.State.NONE;
        assert Timeline.state(new Timeline.Point(600, 2400, 25)) == Timeline.State.WATCHING;
        assert Timeline.state(new Timeline.Point(5, 2400, 95)) == Timeline.State.WATCHED;
    }

    // Continue: a series goes where resume() says; a film only while it's being watched and its source is kept
    // here (else Watch is the same thing). It plays that source again when it is that episode (or the film).
    void testContinue() {
        Film film = new Film("Foo", "", "", "", List.of(), List.of(), "", List.of(), "", List.of(), "", List.of());
        Film show = new Film("Bar", "", "", "", List.of(), List.of(), "", List.of(new Film.Season(1, 3)), "",
            List.of(), "", List.of());
        Timeline.Point watching = new Timeline.Point(600, 2400, 25), watched = new Timeline.Point(2300, 2400, 95);
        Timeline.Last filmLast = new Timeline.Last(0, 0, "h", 0, "Foo.mkv");
        assert Timeline.continueTo(false, film, k -> watching, null) == null : "no source kept: Watch";
        assert java.util.Arrays.equals(Timeline.continueTo(false, film, k -> watching, filmLast), new int[] {0, 0});
        assert Timeline.continueTo(false, film, k -> watched, filmLast) == null;
        String e2 = Timeline.key(show, 1, 2);
        int[] to = Timeline.continueTo(true, show, k -> k.equals(e2) ? watched : null, null);
        assert java.util.Arrays.equals(to, new int[] {1, 3});
        assert Timeline.replays(new Timeline.Last(1, 3, "h", 2, "x"), to);
        assert !Timeline.replays(new Timeline.Last(1, 2, "h", 1, "x"), to) : "the next episode: its list";
        assert !Timeline.replays(null, to);
    }

    // The worker's answer goes into the marks, but never over a point DDD handed back this session (its POST may
    // land after the answer left).
    void testMerge() {
        java.util.Map<String, Timeline.Point> marks = new java.util.HashMap<>();
        marks.put("1", new Timeline.Point(900, 1000, 90));
        Timeline.merge(marks, java.util.Map.of("1", new Timeline.Point(10, 1000, 1), "2", new Timeline.Point(5, 6, 7)),
            java.util.Set.of("1"));
        assert marks.get("1").equals(new Timeline.Point(900, 1000, 90)) && marks.get("2").equals(new Timeline.Point(5, 6, 7));
    }

    // The source last played of a film or series, kept on the stick: Continue plays it again.
    void testLastSource() {
        Timeline.Last l = new Timeline.Last(1, 9, "ab12", 3, "Foundation.S01E09 · 4K | x.mkv");
        assert Timeline.Last.of(l.save()).equals(l);
        assert Timeline.Last.of(null) == null && Timeline.Last.of("junk") == null;
    }

    // The worker's points: hash → {time, duration, percent}.
    void testMarksParsed() throws Exception {
        java.util.Map<String, Timeline.Point> m = Timeline.marks(
            "{\"timelines\":{\"7\":{\"time\":600,\"duration\":2400,\"percent\":25,\"updated\":1,\"card\":\"tv_1\"}}}");
        assert m.size() == 1 && m.get("7").equals(new Timeline.Point(600, 2400, 25, 1));
        assert Timeline.marks("{\"timelines\":{}}").isEmpty();
        // a point without duration (Lampa's) keeps the others' marks
        m = Timeline.marks("{\"timelines\":{\"7\":{\"time\":600,\"percent\":25},\"8\":{\"time\":1,\"duration\":2,\"percent\":50}}}");
        assert m.size() == 2 && m.get("7").equals(new Timeline.Point(600, 0, 25));
    }

    // An episode's mark: watched from 90 % (where Lampa stops resuming), else the minutes left; nothing in the
    // first 10 s (Lampa starts those over).
    void testEpisodeMark() {
        assert Timeline.episodeMark(null).isEmpty();
        assert Timeline.episodeMark(new Timeline.Point(8, 2400, 0)).isEmpty();
        assert Timeline.episodeMark(new Timeline.Point(2300, 2400, 95)).equals("Watched");
        assert Timeline.episodeMark(new Timeline.Point(600, 2400, 25)).equals("Watching · 30 min left");
        assert Timeline.episodeMark(new Timeline.Point(2380, 2400, 89)).equals("Watching · 1 min left") : "never 0";
        assert Timeline.episodeMark(new Timeline.Point(600, 0, 25)).equals("Watching") : "no duration from Lampa";
    }

    // A started film's poster (the worker's "left", seconds): hours and minutes, rounded, never 0; nonsense: none.
    void testPosterLeft() {
        assert Timeline.posterLeft("4000").equals("1h 7m left");
        assert Timeline.posterLeft("3570").equals("1h left") : "59.5 min rounds to an hour";
        assert Timeline.posterLeft("1500").equals("25m left");
        assert Timeline.posterLeft("10").equals("1m left") : "never 0";
        assert Timeline.posterLeft(null) == null && Timeline.posterLeft("0") == null && Timeline.posterLeft("x") == null;
        assert Timeline.posterLeft("26 ep").equals("26 ep left") : "a series' episodes left";
    }

    // A season's line: its episodes, how many watched, the last one being watched.
    void testSeasonLine() {
        Timeline.Point watched = new Timeline.Point(2300, 2400, 95), watching = new Timeline.Point(600, 2400, 25);
        assert Timeline.seasonLine(10, e -> null).equals("10 episodes");
        assert Timeline.seasonLine(10, e -> e <= 3 ? watched : e == 4 ? watching : null)
            .equals("10 episodes · 3 watched · watching E4") : Timeline.seasonLine(10, e -> e <= 3 ? watched : null);
        assert Timeline.seasonLine(2, e -> watched).equals("2 episodes · all watched");
        assert Timeline.seasonLine(5, e -> e == 2 || e == 5 ? watching : null).equals("5 episodes · watching E5");
    }

    // Lampa resumes after 10 s and before 90 %; else from the start.
    void testWhereToStart() {
        assert Timeline.startMs(3000, 43) == 3_000_000;
        assert Timeline.startMs(9, 1) == 0 : "the first seconds: from the start";
        assert Timeline.startMs(6400, 91) == 0 : "past 90 %: watched, from the start";
        assert Timeline.startMs(0, 0) == 0;
    }

    // What DDD hands back (ms) as Lampa saves it (seconds, percent); played to the end: 100 %.
    void testSavedAsLampaSavesIt() {
        assert java.util.Arrays.equals(FROM_START.saved(3_000_400, 7_000_000, false), new long[] {3000, 7000, 43});
        assert java.util.Arrays.equals(FROM_START.saved(7_000_000, 7_000_000, true), new long[] {7000, 7000, 100});
        assert FROM_START.saved(5000, -9_223_372_036_854_775L, false) == null : "no duration: nothing to save";
    }

    // Resumed at 50 min and back after a few seconds (or the link died): Lampa's point stays; 0 would win as newest.
    void testAFewSecondsAfterAResumeKeepThePoint() {
        Timeline.Playing resumed = new Timeline.Playing("1", "movie_1", 0, 0, 3_000_000);
        assert resumed.saved(4000, 7_000_000, false) == null;
        assert resumed.saved(3_060_000, 7_000_000, false) != null : "watched on: saved";
        assert FROM_START.saved(4000, 7_000_000, false) != null : "started from the start: saved as Lampa saves it";
    }

    // The worker's /play answer: the link and where to start, or what to tell.
    void testPlayAnswer() {
        Timeline.Link l = Timeline.link(200, "{\"url\":\"https://x/f.mkv\",\"time\":3000,\"percent\":43}");
        assert l.url().equals("https://x/f.mkv") && l.startMs() == 3_000_000 && l.message() == null : l;
        assert Timeline.link(200, "{\"url\":\"u\",\"time\":0,\"percent\":0}").startMs() == 0;
        assert Timeline.link(202, "{\"progress\":37}").message().equals("TorBox is downloading it: 37 %. Try again later.");
        assert Timeline.link(502, "{\"error\":\"no video in it\"}").message().equals("Can't get the link: no video in it");
        assert Timeline.link(503, "<html>Cloudflare</html>").message().equals("Can't get the link: HTTP 503");
        assert Timeline.link(404, "No S01E09 in this release.").message().equals("Can't get the link: No S01E09 in this release.")
            : "the worker's own line of text";
        assert Timeline.link(502, "").message().equals("Can't get the link: HTTP 502");
        assert Timeline.link(200, "{\"time\":3000}").message().equals("Can't get the link: HTTP 200") : "no JSON shown";
        assert Timeline.link(200, "{\"time\":3000}").url() == null : "no link: a message, not DDD on null";
    }

    void testCardKey() {
        assert Timeline.card(new Home.Card(155, "movie", "n", "", "", 0, "")).equals("movie_155");
        assert Timeline.card(new Home.Card(1399, "tv", "n", "", "", 0, "")).equals("tv_1399");
    }

    // The worker's /play path: the file Torrentio meant, its name encoded, and this point's key.
    void testPlayPath() {
        String p = Timeline.playPath("ab12", 3, "Темный рыцарь / The Dark Knight [2008].mkv", "13906648", null);
        assert p.startsWith("/play/ab12?file=3&name=") && p.endsWith("&tl=13906648") : p;
        assert !p.contains(" ") && !p.contains("/ The") && p.contains("%D0%A2") : p;
        assert Timeline.playPath("ab12", -1, "a&b=c", "1", null).contains("name=a%26b%3Dc") : "& and = stay inside the name";
        assert Timeline.playPath("ab12", 8, "F.S01E09.mkv", "1", "Foundation & Co").endsWith("&tl=1&series=Foundation+%26+Co")
            : "an episode: the series' original name, for the playlist's keys";
    }

    // An episode's /play answer: the playlist, this one first, as the worker's /stream addresses.
    static final String SEASON = "{\"url\":\"https://w/stream/11/4?a\",\"time\":2303,\"percent\":40,\"playlist\":["
        + "[1,9,\"9\",\"F.S01E09.mkv\",\"https://w/stream/11/4?a\"],[1,10,\"10\",\"F.S01E10.mkv\",\"https://w/stream/11/5?b\"],"
        + "[2,1,\"21\",\"F.S02E01.mkv\",\"https://w/stream/11/6?c\"]]}";

    void testPlaylist() {
        Timeline.Link l = Timeline.link(200, SEASON);
        assert l.playlist().size() == 3 && l.startMs() == 2_303_000 : l;
        assert l.playlist().get(1).equals(new Timeline.Episode(1, 10, "10", "F.S01E10.mkv", "https://w/stream/11/5?b"));
        assert Timeline.link(200, "{\"url\":\"u\",\"time\":0,\"percent\":0,\"playlist\":[[1,2,\"k\",\"n\",\"u\",\"abc\"]]}")
            .playlist().get(0).hash().equals("abc") : "the same release's other torrent";
        assert Timeline.link(200, "{\"url\":\"u\",\"time\":0,\"percent\":0}").playlist().isEmpty() : "a film";
    }

    // DDD answers with the address it stopped on: that episode is saved, from its start; the ones before it ended.
    void testPlaylistAnswer() {
        Timeline.Playing p = new Timeline.Playing("9", "tv_93740", 1, 9, 2_303_000, Timeline.link(200, SEASON).playlist());
        assert p.at("https://w/stream/11/4?a") == p && p.at(null) == p && p.at("https://elsewhere") == p;
        assert p.before("https://w/stream/11/4?a").isEmpty() && p.before(null).isEmpty();
        Timeline.Playing s2 = p.at("https://w/stream/11/6?c");
        assert s2.equals(new Timeline.Playing("21", "tv_93740", 2, 1, 0)) : s2;
        assert s2.saved(5_000, 3_000_000, false) != null : "a later episode started at 0: its first seconds count";
        assert p.before("https://w/stream/11/6?c").stream().map(Timeline.Episode::key).toList().equals(java.util.List.of("9", "10"));
        assert Timeline.Playing.of(p.save()).equals(p) : "the playlist survives process death too";
    }

    // A torrent's next episode is asked for only when DDD stopped on the playlist's last one (its 3 here: 9, 10, S2E1)
    void testStoppedOnLast() {
        Timeline.Playing p = new Timeline.Playing("9", "tv_93740", 1, 9, 0, Timeline.link(200, SEASON).playlist());
        assert !p.lastAt(null) && !p.lastAt("https://w/stream/11/5?b") : "DDD had more to go on to";
        assert p.lastAt("https://w/stream/11/6?c");
        assert new Timeline.Playing("4", "tv_1", 1, 4, 0).lastAt(null) : "one file, no list";
    }

    // What DDD is playing survives process death (onSaveInstanceState → onCreate).
    void testPlayingRoundTrip() {
        Timeline.Playing p = new Timeline.Playing("46902274", "tv_1399", 1, 5, 3_000_000);
        assert Timeline.Playing.of(p.save()).equals(p);
        assert Timeline.Playing.of(null) == null;
    }

    // The play log's fields after the release: the card, the name (encoded), an episode's numbers.
    void testPlayLog() {
        assert Timeline.playLog("movie_155", "The Dark Knight", 0, 0).equals("&card=movie_155&title=The+Dark+Knight");
        assert Timeline.playLog("tv_1399", "A & B", 2, 7).equals("&card=tv_1399&title=A+%26+B&s=2&e=7");
    }

    // DDD's answer says how it ended; a report while it plays doesn't.
    void testTimelineBodyEnd() throws Exception {
        Timeline.Playing p = new Timeline.Playing("1", "movie_155", 0, 0, 0);
        assert new org.json.JSONObject(p.body(new long[] {7000, 7000, 100}, "completion")).getJSONArray("timelines")
            .getJSONObject(0).getString("end").equals("completion");
        assert !p.body(new long[] {1, 2, 50}, null).contains("\"end\"");
    }

    // POST /timeline: one point as the worker takes it (it stamps `updated` itself).
    void testTimelineBody() throws Exception {
        String body = new Timeline.Playing("46902274", "tv_1399", 1, 5, 0).body(new long[] {3000, 7000, 43}, null);
        org.json.JSONObject t = new org.json.JSONObject(body).getJSONArray("timelines").getJSONObject(0);
        assert t.getString("hash").equals("46902274") && t.getLong("time") == 3000 && t.getLong("duration") == 7000;
        assert t.getInt("percent") == 43 && t.getString("card").equals("tv_1399");
        assert t.getInt("season") == 1 && t.getInt("episode") == 5 && !t.has("updated") : body;
    }

    // The receiver's decision: only the address playing, or one of its playlist, is a report about it.
    void testReports() {
        Timeline.Playing p = new Timeline.Playing("k1", "tv_1", 1, 1, 0, List.of(new Timeline.Episode(1, 1, "k1", "a", "https://w/s/1"),
            new Timeline.Episode(1, 2, "k2", "b", "https://w/s/2")));
        assert p.reports("https://w/s/1", "https://w/s/1") && p.reports("https://w/s/2", "https://w/s/1");
        assert !p.reports("https://w/s/3", "https://w/s/1") && !p.reports(null, "https://w/s/1") && !p.reports("", "x");
        Timeline.Playing film = new Timeline.Playing("k", "movie_1", 0, 0, 0);
        assert film.reports("https://w/f", "https://w/f") && !film.reports("https://w/g", "https://w/f");
    }

    // A saved playback that is damaged is none (the receiver runs with the app killed).
    void testPlayingOfDamaged() {
        assert Timeline.Playing.of(null) == null && Timeline.Playing.of(new String[0]) == null;
        assert Timeline.Playing.of(new String[] {"k", "movie_1", "0"}) == null;
        assert Timeline.Playing.of(new String[] {"k", "movie_1", "x", "0", "0"}) == null;
        assert Timeline.Playing.of(new String[] {"k", "movie_1", "0", "0", "0", "1", "two", "k", "n", "u", "h"}) == null;
        assert Timeline.Playing.of(new String[] {"k", "movie_1", "0", "0", "0"}).card().equals("movie_1");
    }

    // Mark unwatched: the points are gone from the marks and from the keys DDD answered, so the worker's next answer
    // (which merge() keeps out of those keys) can tell the truth.
    void testForget() {
        java.util.Map<String, Timeline.Point> marks = new java.util.HashMap<>(java.util.Map.of("a", new Timeline.Point(10, 100, 95),
            "b", new Timeline.Point(5, 100, 5)));
        java.util.Set<String> played = new java.util.HashSet<>(java.util.Set.of("a", "b"));
        Timeline.forget(marks, played, List.of("a", "gone"));
        assert marks.keySet().equals(java.util.Set.of("b")) && played.equals(java.util.Set.of("b"));
        Timeline.merge(marks, java.util.Map.of("a", new Timeline.Point(0, 0, 0)), played);
        assert marks.get("a").percent() == 0 : "the worker's answer lands now";
    }

    // The one saved copy (the "playing" file): what goes in comes out, a damaged one is none.
    void testPlayingJson() {
        Timeline.Playing p = new Timeline.Playing("k1", "tv_1", 1, 2, 5000, List.of(new Timeline.Episode(1, 2, "k1", "a \"b\"\n", "https://w/s/1"),
            new Timeline.Episode(1, 3, "k2", "c", "https://w/s/2", "abc")));
        assert Timeline.Playing.fromJson(p.toJson()).equals(p) : "another torrent's episode keeps its hash";
        Timeline.Playing film = new Timeline.Playing("k", "movie_1", 0, 0, 0);
        assert Timeline.Playing.fromJson(film.toJson()).equals(film);
        for (String bad : new String[] {"", "[]", "{}", "not json", "[\"k\",\"movie_1\"]", "[\"k\",\"c\",\"x\",\"0\",\"0\"]"}) {
            assert Timeline.Playing.fromJson(bad) == null : bad;
        }
    }

    // The process ends behind DDD only for GPU drawing, our own playback, and a film page to come back to.
    void testEndsBehindPlayer() {
        assert Timeline.endsBehindPlayer(true, true, true);
        assert !Timeline.endsBehindPlayer(false, true, true) : "software is within the budget";
        assert !Timeline.endsBehindPlayer(true, false, true) : "the Home key is no playback";
        assert !Timeline.endsBehindPlayer(true, true, false) : "from Home a restore loses its place";
        assert Timeline.waitsForReport(1, true) : "a report still being sent";
        assert Timeline.waitsForReport(0, false) : "a broadcast may wait on the main thread";
        assert !Timeline.waitsForReport(0, true);
    }

    void testResumeMsIsThePluginsRule() {
        assert Timeline.resumeMs(6, 10) == 6000 && Timeline.resumeMs(5, 10) == 0 && Timeline.resumeMs(3000, 94) == 3_000_000;
        assert Timeline.resumeMs(3000, 95) == 0;
    }

    void testOnlineSeasonStartsInTheMiddle() {
        List<Timeline.Episode> l = List.of(new Timeline.Episode(1, 1, "a", "v", "https://w/1"), new Timeline.Episode(1, 2, "b", "v", "https://w/2"),
            new Timeline.Episode(1, 3, "c", "v", "https://w/3"));
        Timeline.Playing p = new Timeline.Playing("b", "tv_1", 1, 2, 0, l);
        assert p.before("https://w/3").equals(l.subList(1, 2)) : "only from the one it started on";
        assert p.before("https://w/1").isEmpty() && p.before("https://w/2").isEmpty();
        assert p.at("https://w/1").key().equals("a") && p.at("https://w/3").episode() == 3 && p.at("https://w/2") == p;
    }
}
