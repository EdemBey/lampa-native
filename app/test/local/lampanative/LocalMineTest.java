package local.lampanative;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

class LocalMineTest {
    private static final long LATER = 10_000_000_000L; // a "now" past the stamps of the old tests: points are cut to now
    private static final Home.Card IRON = new Home.Card(1726, "movie", "Iron Man", "2008", "/p.jpg", 76, "/b.jpg");
    private static final Home.Card SHOW = new Home.Card(1399, "tv", "Game", "2011", "/q.jpg", 84, "");

    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static String point(String hash, int time, int dur, int pct, long updated, String card, int s, int e) {
        return "{\"timelines\":[{\"hash\":\"" + hash + "\",\"time\":" + time + ",\"duration\":" + dur + ",\"percent\":" + pct
            + ",\"updated\":" + updated + ",\"card\":\"" + card + "\",\"season\":" + s + ",\"episode\":" + e + "}]}";
    }

    private static LocalMine.Result post(LocalMine m, String path, String body, Home.Card c, long now) {
        return m.handle(true, path, "", b(body), c, now);
    }

    private static JSONObject get(LocalMine m, String path, String q) throws Exception {
        LocalMine.Result r = m.handle(false, path, q, new byte[0], null, 1);
        assert r.code() == 200 : r;
        return new JSONObject(r.body());
    }

    // A card kept before TMDB had its backdrop (a new title: score 0, no backdrop) takes the one learnt since, in every
    // list, at its own time (Drive's merge sees the entry changed); one that has a backdrop keeps it.
    void testLearntBackdrop() throws Exception {
        LocalMine m = new LocalMine();
        Home.Card bare = new Home.Card(344176, "tv", "Одесса", "2026", "/p.jpg", 0, "");
        Home.Card full = new Home.Card(603, "movie", "The Matrix", "1999", "/m.jpg", 82, "/old.jpg");
        post(m, "/mine/history/tv/344176", "", bare, 10);
        post(m, "/mine/book/tv/344176", "", bare, 11);
        post(m, "/mine/book/movie/603", "", full, 12);
        m.takeChanged();
        m.backdrop(bare, "/b.jpg");
        assert m.takeChanged();
        JSONObject o = new JSONObject(m.json());
        assert o.getJSONArray("history").getJSONArray(0).getJSONArray(1).getString(6).equals("/b.jpg") : o;
        assert o.getJSONArray("history").getJSONArray(0).getLong(0) == 10 : o;
        assert o.getJSONArray("book").toString().contains("/b.jpg") && o.getJSONArray("book").toString().contains("/old.jpg") : o;
        m.backdrop(full, "/new.jpg");
        m.backdrop(bare, "/b.jpg");
        assert !m.takeChanged() && !m.json().contains("/new.jpg") : "a kept backdrop stays, the same one changes nothing";
    }

    // The worker's timeline: a bad point refuses the lot, the newer one wins, card and episode stay once sent.
    void testTimeline() throws Exception {
        LocalMine m = new LocalMine();
        assert post(m, "/timeline", point("42", 100, 7200, 1, 10, "movie_1726", 0, 0), null, 10).code() == 204;
        assert post(m, "/timeline", "{\"timelines\":[{\"hash\":\"x\",\"time\":1,\"duration\":1,\"percent\":1}]}", null, 1).code() == 400;
        assert post(m, "/timeline", "{\"timelines\":[{\"hash\":\"7\",\"time\":1,\"duration\":1,\"percent\":1},{\"hash\":\"8\"}]}",
            null, 1).code() == 400 && m.points().size() == 1 : "all or nothing";
        assert post(m, "/timeline", "{\"timelines\":[{\"hash\":\"42\",\"time\":5,\"duration\":7200,\"percent\":0,\"updated\":9}]}",
            null, 11).code() == 204;
        assert m.points().get("42").time() == 100 : "older loses";
        post(m, "/timeline", "{\"timelines\":[{\"hash\":\"42\",\"time\":200.4,\"duration\":7200,\"percent\":3}]}", null, 20);
        JSONObject o = get(m, "/timeline", "hash=42,99").getJSONObject("timelines");
        assert o.length() == 1 && o.getJSONObject("42").getInt("time") == 200 && o.getJSONObject("42").getLong("updated") == 20
            && o.getJSONObject("42").getString("card").equals("movie_1726") && !o.getJSONObject("42").has("season") : o;
        assert get(m, "/timeline", "").getJSONObject("timelines").length() == 1;
        post(m, "/timeline", point("43", 50, 100, 50, 30, "tv_1399", 2, 4), null, 30);
        JSONObject e = get(m, "/timeline", "hash=43").getJSONObject("timelines").getJSONObject("43");
        assert e.getInt("season") == 2 && e.getInt("episode") == 4 : e;
    }

    // Past 2000 points the oldest go; the store survives its JSON.
    void testPruneAndPersist() throws Exception {
        LocalMine m = new LocalMine();
        StringBuilder all = new StringBuilder("{\"timelines\":[");
        for (int i = 0; i < 2000; i++) all.append(i > 0 ? "," : "").append("{\"hash\":\"").append(i + 1).append("\",\"time\":1,"
            + "\"duration\":2,\"percent\":50,\"updated\":").append(1000 + i).append("}");
        assert post(m, "/timeline", all + "]}", null, LATER).code() == 204 && m.points().size() == 2000;
        post(m, "/timeline", point("99999", 1, 2, 3, 5000, "movie_1", 0, 0), null, LATER);
        assert m.points().size() == 2000 && !m.points().containsKey("1") && m.points().containsKey("99999");
        post(m, "/mine/history/movie/1726", "", IRON, 7);
        post(m, "/mine/book/tv/1399", "", SHOW, 8);
        post(m, "/mine/viewed/tv/1399", "", null, 9);
        LocalMine back = LocalMine.parse(m.json());
        assert back.points().equals(m.points());
        assert back.json().equals(m.json());
        assert LocalMine.parse("not json").points().isEmpty();
    }

    // History's rules: front, once, newest first, 100 at most; Remove and the marks; a card needed to add.
    void testLists() throws Exception {
        LocalMine m = new LocalMine();
        assert m.takeChanged() == false;
        assert post(m, "/mine/history/movie/1726", "", null, 1).code() == 502 : "no card";
        assert post(m, "/mine/history/movie/1726", "", IRON, 1).code() == 204 && m.takeChanged();
        post(m, "/mine/history/tv/1399", "", SHOW, 2);
        post(m, "/mine/history/movie/1726", "", IRON, 3);
        JSONArray items = get(m, "/mine/history", "tz=0").getJSONArray("items");
        assert items.length() == 2 && items.getJSONArray(0).getJSONArray(1).getInt(0) == 1726 : items;
        assert items.getJSONArray(0).getInt(3) == -1 && items.getJSONArray(0).getString(2).isEmpty();
        post(m, "/mine/unhistory/movie/1726", "", null, 4);
        assert get(m, "/mine/history", "").getJSONArray("items").length() == 1;
        for (int i = 0; i < 120; i++) post(m, "/mine/history/movie/" + (5000 + i), "", new Home.Card(5000 + i, "movie", "x", "", "", 0, ""), 10 + i);
        assert get(m, "/mine/history", "").getJSONArray("items").length() == 100;
        assert post(m, "/mine/thrown/movie/5", "", null, 1).code() == 204;
        assert get(m, "/mine", "").getJSONObject("marks").getString("movie_5").equals("thrown");
        post(m, "/mine/none/movie/5", "", null, 1);
        assert get(m, "/mine", "").getJSONObject("marks").length() == 0;
        assert m.handle(true, "/mine/bogus/movie/1", "", new byte[0], null, 1).code() == 404;
    }

    // /mine: Continue browsing has a film begun (not under FILM_STARTED_S, not 90 %), a series with its next episode, in
    // history order; away marks leave it; unwatch takes the point back; History's what/left are the worker's.
    void testContinueAndHistory() throws Exception {
        LocalMine m = new LocalMine();
        post(m, "/mine/history/tv/1399", "", SHOW, 1000);
        post(m, "/mine/history/movie/1726", "", IRON, 2000);
        post(m, "/timeline", point("1", 200, 7200, 3, 3000, "movie_1726", 0, 0), null, LATER);
        post(m, "/timeline", point("11", 2800, 3000, 95, 4000, "tv_1399", 1, 3), null, LATER);
        post(m, "/timeline", point("12", 600, 3000, 20, 4001, "tv_1399", 1, 4), null, LATER);
        JSONObject o = get(m, "/mine", "");
        JSONArray cards = o.getJSONArray("rows").getJSONArray(0).getJSONArray(1);
        assert o.getJSONArray("rows").getJSONArray(0).getString(0).equals("Continue browsing") && cards.length() == 2;
        assert cards.getJSONArray(0).getInt(0) == 1726 : "the newest in history first";
        assert Home.card(cards.getJSONArray(0)).equals(IRON);
        assert o.getJSONObject("left").getInt("movie_1726") == 7000 && o.getJSONObject("percent").getInt("movie_1726") == 3;
        assert o.getJSONObject("next").getString("tv_1399").equals("S1 E4 · 40m left") : o.getJSONObject("next");
        JSONArray h = get(m, "/mine/history", "tz=0").getJSONArray("items");
        JSONArray series = h.getJSONArray(0); // newest point: the series' (4000)
        assert series.getLong(0) == 4001 && series.getString(2).equals("S1 E3 and E4") && series.getInt(3) == 2400
            && series.getInt(4) == 0 && series.getJSONArray(5).length() == 2 : series;
        assert post(m, "/mine/unwatch", "{\"hashes\":[\"1\"]}", null, 5000).code() == 204;
        assert get(m, "/mine", "").getJSONObject("left").length() == 0 : "unwatched: out of Continue";
        assert post(m, "/mine/unwatch", "{\"hashes\":[]}", null, 1).code() == 400;
        post(m, "/mine/viewed/tv/1399", "", null, 1);
        post(m, "/mine/thrown/movie/1726", "", null, 1);
        assert get(m, "/mine", "").getJSONArray("rows").length() == 0 : "away";
        post(m, "/mine/none/movie/1726", "", null, 1);
        post(m, "/mine/book/movie/1726", "", IRON, 1);
        o = get(m, "/mine", "");
        assert o.getJSONArray("mylist").getString(0).equals("movie_1726") && o.getJSONArray("rows").getJSONArray(1)
            .getString(0).equals("My list") : "after Continue (Iron Man is in history)";
        assert Cub.Mine.parse(o.toString()).list().contains("movie_1726");
    }

    private static final String SEASONS = "[[1,3],[2,2]]";

    // A show's counts as /card gives them: its episodes [[season, count]] and the last one aired.
    private static LocalMine counted(String seasons, int lastS, int lastE) throws Exception {
        LocalMine m = new LocalMine();
        post(m, "/mine/history/tv/1399", "", SHOW, 1000);
        JSONArray a = new JSONArray(seasons);
        Workerless.attach(m, () -> { });
        Workerless.noteShow(1399, a, new JSONObject().put("season_number", lastS).put("episode_number", lastE));
        return m;
    }

    private static String next(LocalMine m) throws Exception {
        return get(m, "/mine", "").getJSONObject("next").optString("tv_1399", null);
    }

    // Up next needs the counts: a season's last goes on to the next season's first when it has aired, the last of
    // the last season and an unaired one say nothing, and without counts nothing is claimed.
    void testNextEpisode() throws Exception {
        LocalMine m = counted(SEASONS, 2, 1);
        post(m, "/timeline", point("11", 10, 10, 95, 5000, "tv_1399", 1, 2), null, LATER);
        assert "S1 E3 · up next".equals(next(m)) : next(m);
        post(m, "/timeline", point("12", 10, 10, 95, 5001, "tv_1399", 1, 3), null, LATER);
        assert "S2 E1 · up next".equals(next(m)) : "next season's first: " + next(m);
        JSONObject o = get(m, "/mine", "");
        assert o.getJSONObject("left").getString("tv_1399").equals("1 ep") : o.getJSONObject("left"); // S2 E1 aired
        post(m, "/timeline", point("13", 10, 10, 95, 5002, "tv_1399", 2, 1), null, LATER);
        assert next(m) == null && get(m, "/mine", "").getJSONArray("rows").length() == 0 && "viewed".equals(m.marks().get("tv_1399")) : "S2 E2 not aired: all that is out was watched";
        assert get(m, "/mine", "").getJSONObject("left").length() == 0;

        m = counted(SEASONS, 1, 3); // season 2 not begun: the next season's first has not aired
        post(m, "/timeline", point("12", 10, 10, 95, 5001, "tv_1399", 1, 3), null, LATER);
        assert next(m) == null : next(m);

        m = counted("[[1,3]]", 1, 3); // the last of the last season
        post(m, "/timeline", point("12", 10, 10, 95, 5001, "tv_1399", 1, 3), null, LATER);
        assert next(m) == null;

        m = counted("[]", 0, 0); // the counts unknown (an older store, no card read): no claim
        post(m, "/timeline", point("11", 10, 10, 95, 5000, "tv_1399", 1, 1), null, LATER);
        assert next(m) == null;
        m = counted(SEASONS, 2, 2);
        post(m, "/timeline", point("11", 10, 10, 95, 5000, "tv_1399", 1, 1), null, LATER);
        assert "S1 E2 · up next".equals(next(m));
        assert get(m, "/mine", "").getJSONObject("left").getString("tv_1399").equals("4 ep");
        LocalMine back = LocalMine.parse(m.json());
        assert back.shows().get(1399).lastE() == 2 && back.json().equals(m.json()) && next(back).equals(next(m));
        Workerless.attach(new LocalMine(), () -> { });
    }

    // The worker's started rule: a film is begun after 3 min, a series' episode after a minute; a debug build shortens it.
    void testStartedRule() throws Exception {
        LocalMine m = counted(SEASONS, 2, 1);
        post(m, "/mine/history/movie/1726", "", IRON, 2000);
        post(m, "/timeline", point("1", 100, 7200, 1, 3000, "movie_1726", 0, 0), null, LATER);
        post(m, "/timeline", point("2", 40, 1400, 3, 3001, "tv_1399", 1, 1), null, LATER);
        JSONObject o = get(m, "/mine", "");
        assert o.getJSONArray("rows").getJSONArray(0).getJSONArray(1).length() == 2 && o.getJSONObject("left").length() == 0
            && o.getJSONObject("next").length() == 0 : "a try: in Continue (Lampa's history), no time left";
        m.shorten(30);
        o = get(m, "/mine", "");
        assert o.getJSONObject("left").has("movie_1726") && o.getJSONObject("next").getString("tv_1399")
            .equals("S1 E1 · 23m left") : o;
        m = counted(SEASONS, 2, 1);
        post(m, "/timeline", point("2", 70, 1400, 5, 3001, "tv_1399", 1, 1), null, LATER);
        assert "S1 E1 · 22m left".equals(next(m)) : next(m);
        Workerless.attach(new LocalMine(), () -> { });
    }

    // History is the worker's: a title once for each day it was played, and one more row for a play since (a try).
    void testHistoryByDay() throws Exception {
        LocalMine m = new LocalMine();
        long day = 86_400_000L;
        post(m, "/mine/history/tv/1399", "", SHOW, 5 * day + 1000);
        post(m, "/timeline", point("1", 300, 1400, 20, 2 * day + 5, "tv_1399", 1, 1), null, LATER);
        post(m, "/timeline", point("2", 1300, 1400, 95, 2 * day + 9, "tv_1399", 1, 2), null, LATER);
        post(m, "/timeline", point("3", 100, 1400, 7, 4 * day + 9, "tv_1399", 1, 3), null, LATER);
        post(m, "/timeline", point("4", 20, 1400, 1, 5 * day + 5, "tv_1399", 1, 4), null, LATER);
        JSONArray items = get(m, "/mine/history", "tz=0").getJSONArray("items");
        assert items.length() == 3 : items;
        assert items.getJSONArray(0).getLong(0) == 5 * day + 1000 && items.getJSONArray(0).getInt(3) == -1
            && items.getJSONArray(0).getString(2).isEmpty() : "the try, at its history time: " + items.getJSONArray(0);
        assert items.getJSONArray(1).getString(2).equals("S1 E3") && items.getJSONArray(1).getInt(3) == 1300 : items;
        assert items.getJSONArray(2).getString(2).equals("S1 E1 and E2") && items.getJSONArray(2).getInt(3) == 0
            && items.getJSONArray(2).getJSONArray(5).length() == 2 : items;
        post(m, "/mine/history/tv/1399", "", SHOW, 4 * day + 100); // played again that day: no row for a try
        assert get(m, "/mine/history", "tz=0").getJSONArray("items").length() == 2;
    }

    void testEpisodesText() throws Exception {
        assert LocalMine.episodes(new JSONArray("[[1,6]]")).equals("S1 E6");
        assert LocalMine.episodes(new JSONArray("[[1,6],[1,7]]")).equals("S1 E6 and E7");
        assert LocalMine.episodes(new JSONArray("[[1,3],[1,4],[1,5],[1,6],[1,7]]")).equals("S1 E3 to E7");
        assert LocalMine.episodes(new JSONArray("[[1,1],[1,5],[2,1]]")).equals("S1 E1, E5 and S2 E1");
    }

    // The request trail: Net.open on a relative path reaches the store; a POST's body gets there.
    void testThroughNet() throws Exception {
        LocalMine m = new LocalMine();
        Workerless.attach(m, () -> { });
        try {
            Net.Answer a = Net.send(Net.open("/timeline", 1000), b(point("77", 30, 60, 50, 9, "movie_1", 0, 0)), "application/json");
            assert a.code() == 204 && a.body().isEmpty() : a;
            a = Net.send(Net.open("/timeline?hash=77", 1000), null, null);
            assert a.code() == 200 && a.body().contains("\"77\"") : a;
            assert Workerless.addHistory(IRON) == 204 && Workerless.post("/mine/unhistory/movie/1726", new byte[0]) == 204;
            assert Net.send(Net.open("/timeline", 1000), b("{}"), "application/json").code() == 400;
        } finally {
            Workerless.attach(new LocalMine(), () -> { });
        }
    }

    // A point stamped by a clock that was ahead is cut to now: the next normal report still wins.
    void testFutureStampDoesNotFreezeAPoint() throws Exception {
        LocalMine m = new LocalMine();
        assert post(m, "/timeline", point("42", 100, 7200, 1, 10_000_000_000L, "movie_1726", 0, 0), null, 1000).code() == 204;
        assert m.points().get("42").updated() == 1000 : "cut to now";
        assert post(m, "/timeline", "{\"timelines\":[{\"hash\":\"42\",\"time\":500,\"duration\":7200,\"percent\":7}]}", null, 2000)
            .code() == 204;
        assert m.points().get("42").time() == 500 : "a report with no stamp always lands";
        assert post(m, "/timeline", point("42", 900, 7200, 12, 1500, "movie_1726", 0, 0), null, 2100).code() == 204;
        assert m.points().get("42").time() == 500 : "an older one still loses";
    }

    // One bad element is skipped; the rest of the history, list and marks stay.
    void testParseSkipsABadElement() throws Exception {
        LocalMine m = new LocalMine();
        post(m, "/mine/history/movie/1726", "", IRON, 5);
        post(m, "/mine/viewed/movie/7", "", null, 6);
        post(m, "/timeline", point("42", 100, 7200, 1, 10, "movie_1726", 0, 0), null, 10);
        JSONObject o = new JSONObject(m.json());
        o.getJSONObject("points").put("bad", "x");
        o.getJSONArray("history").put("junk");
        o.getJSONObject("marks").put("movie_8", new JSONObject());
        LocalMine back = LocalMine.parse(o.toString());
        assert back.points().containsKey("42") && !back.points().containsKey("bad") : back.points();
        assert get(back, "/mine", "").getJSONObject("marks").has("movie_7");
        assert LocalMine.parse("not json").points().isEmpty();
    }

    // Workerless: a series recommendation (first_air_date only) is dated, a JSON null is no text.
    void testWorkerlessSeriesAndNulls() throws Exception {
        JSONObject tv = new JSONObject("{\"id\":1,\"name\":\"S\",\"first_air_date\":\"2020-05-01\",\"poster_path\":\"/p\"}");
        assert Workerless.released(tv).equals("2020-05-01") && Workerless.card(tv, "tv").getString(3).equals("2020");
        assert Workerless.released(new JSONObject("{\"id\":2}")).equals("9");
        assert Workerless.imdb(new JSONObject("{\"imdb_id\":null}")).isEmpty();
        assert Workerless.imdb(new JSONObject("{\"imdb_id\":null,\"external_ids\":{\"imdb_id\":\"tt1\"}}")).equals("tt1");
        assert Workerless.imdb(new JSONObject("{\"imdb_id\":\"tt2\"}")).equals("tt2");
        assert Film.text(new JSONObject("{\"air_date\":null}"), "air_date").isEmpty();
    }

    // A made-up dump in the shape the worker documents: oldest first, data as Lampa's card JSON text.
    private static String bm(int id, String type, int card, String kind, long time, String data) {
        return "{\"id\":" + id + ",\"type\":\"" + type + "\",\"card_id\":\"" + card + "\",\"card_type\":\"" + kind
            + "\",\"time\":" + time + ",\"data\":" + JSONObject.quote(data) + "}";
    }

    private static String lampa(int id, String title, String source) {
        return "{\"id\":" + id + ",\"title\":\"" + title + "\",\"name\":\"" + title + "\",\"release_date\":\"2010-07-16\","
            + "\"poster_path\":\"/p" + id + ".jpg\",\"vote_average\":8.4" + (source == null ? "" : ",\"source\":\"" + source + "\"") + "}";
    }

    private static JSONObject dump() throws Exception {
        return new JSONObject("{\"bookmarks\":[" + String.join(",",
            bm(1, "history", 27205, "movie", 1000, lampa(27205, "Inception", "tmdb")),
            bm(2, "history", 1399, "tv", 2000, lampa(1399, "Game", "cub")),
            bm(3, "history", 1399, "tv", 3000, lampa(1399, "Game", "cub")), // the same title again: once, the newer
            bm(4, "history", 555, "movie", 4000, lampa(555, "Elsewhere", "filmix")), // no TMDB id: out
            bm(5, "book", 603, "movie", 5000, lampa(603, "Matrix", "tmdb")),
            bm(6, "wath", 604, "movie", 6000, lampa(604, "Reloaded", "tmdb")),
            bm(7, "history", 1396, "tv", 7000, lampa(1396, "Breaking", "tmdb")),
            bm(8, "scheduled", 700, "movie", 8000, lampa(700, "Later", "tmdb")),
            bm(9, "viewed", 1396, "tv", 9000, lampa(1396, "Breaking", "tmdb"))) + "]}");
    }

    // The account's lists out of the dump: newest first, a title once, only TMDB cards, Lampa's bookmarks by kind (book,
    // like, wath), marks are CUB's.
    void testCloud() throws Exception {
        LocalMine.Cloud c = LocalMine.cloud(dump());
        assert LocalMine.cloud(new JSONObject("{\"error\":\"x\",\"code\":401}")) == null : "not a dump: the worker's 502";
        assert c.history().size() == 3 && c.history().get(0).card().id() == 1396 && c.history().get(1).t() == 3000
            && c.history().get(2).card().name().equals("Inception") : c.history();
        assert c.book().size() == 1 && c.book().get(0).card().id() == 603 && c.wath().size() == 1 && c.wath().get(0).card().id() == 604
            && c.like().isEmpty() && c.scheduled().size() == 1 : c;
        assert c.marks().get("tv_1396").equals("viewed") && c.marks().get("movie_700").equals("scheduled") && c.marks().size() == 2;
        assert c.history().get(0).card().poster().equals("/p1396.jpg") && c.history().get(0).card().score() == 84;
    }

    // Signed in, the worker's /mine and /mine/history: the account's rows, the device's own points, a series with none
    // continues as Lampa's history does, marks take a title out, Finish later is the Scheduled.
    void testCloudMine() throws Exception {
        LocalMine local = new LocalMine();
        post(local, "/mine/history/movie/1726", "", IRON, 5); // the device's own history shows with the account's (Drive)
        post(local, "/timeline", point("42", 600, 7200, 8, 50_000, "movie_27205", 0, 0), null, 60_000);
        LocalMine v = local.view(LocalMine.cloud(dump()));
        JSONObject o = get(v, "/mine", "");
        JSONArray rows = o.getJSONArray("rows");
        assert rows.length() == 3 && rows.getJSONArray(0).getString(0).equals("Continue browsing")
            && rows.getJSONArray(1).getString(0).equals("My list") && rows.getJSONArray(2).getString(0).equals("Finish later") : rows;
        JSONArray cont = rows.getJSONArray(0).getJSONArray(1); // Game, Inception (600 s in), the device's Iron Man; Breaking is Viewed
        assert cont.length() == 3 && cont.getJSONArray(0).getInt(0) == 1399 && cont.getJSONArray(1).getInt(0) == 27205
            && cont.getJSONArray(2).getInt(0) == 1726 : cont;
        assert o.getJSONObject("left").getInt("movie_27205") == 6600 && !o.getJSONObject("next").has("tv_1399");
        assert o.getJSONArray("mylist").length() == 2 && o.getJSONObject("marks").getString("tv_1396").equals("viewed");
        assert !local.json().contains("1396") : "the account's lists are not kept in the device's store";

        JSONObject page = get(v, "/mine/history", "tz=0");
        JSONArray items = page.getJSONArray("items");
        // a played title's row is at its play's time, the others at CUB's, the device's own after them by its time
        assert items.length() == 4 && items.getJSONArray(3).getJSONArray(1).getInt(0) == 1726 && items.getJSONArray(1).getLong(0) == 7000 && items.getJSONArray(1).getInt(3) == -1
            && items.getJSONArray(2).getLong(0) == 3000 : items;
        assert items.getJSONArray(0).getJSONArray(5).getString(0).equals("42") && items.getJSONArray(0).getInt(3) == 6600 : items;

        // a local mark overrides CUB's; the device's own points leave Continue as before
        post(local, "/mine/thrown/tv/1399", "", null, 9);
        JSONArray left = get(local.view(LocalMine.cloud(dump())), "/mine", "").getJSONArray("rows").getJSONArray(0).getJSONArray(1);
        assert left.length() == 2 && left.getJSONArray(0).getInt(0) == 27205 && left.getJSONArray(1).getInt(0) == 1726 : left;
    }

    private static final long DAY = 86_400_000L, NOON = 20_000 * DAY; // 2024-10-04

    private static JSONObject mineAt(LocalMine m, long now) throws Exception {
        return new JSONObject(m.handle(false, "/mine", "", new byte[0], null, now).body());
    }

    // Continue browsing's first card id and its "next", "" when it isn't there
    private static String going(JSONObject mine) throws Exception {
        JSONArray rows = mine.getJSONArray("rows");
        if (rows.isEmpty() || !rows.getJSONArray(0).getString(0).equals("Continue browsing")) return "";
        int id = rows.getJSONArray(0).getJSONArray(1).getJSONArray(0).getInt(0);
        return id + " " + mine.getJSONObject("next").optString("tv_" + id);
    }

    private static void airs(LocalMine m, int[][] seasons, String next, int ns, int ne, String last, int ls, int le) {
        m.air(1399, new LocalMine.Air(next, ns, ne, last, ls, le));
        m.note(1399, seasons, ls, le);
        m.caughtUp(SHOW);
    }

    // Watched it on a series: all that is out was watched, not "no more of it" (the owner's ask, 2026-12-29). Out of Continue browsing
    // and in the Schedule until an episode past the mark is out; then in Continue and the bell, until that one is watched.
    void testViewedSeriesComesBackWithANewEpisode() throws Exception {
        LocalMine m = new LocalMine();
        post(m, "/mine/history/tv/1399", "", SHOW, 5);
        post(m, "/timeline", point("11", 3000, 3000, 100, 6, "tv_1399", 1, 1), null, 6); // one watched here, the others elsewhere
        airs(m, new int[][] {{1, 3}, {2, 4}}, "2024-10-08", 2, 3, "2024-10-01", 2, 2);
        assert going(mineAt(m, NOON)).equals("1399 S1 E2 · up next");
        post(m, "/mine/viewed/tv/1399", "", SHOW, NOON);
        JSONObject o = mineAt(m, NOON);
        assert going(o).isEmpty() && o.getJSONArray("news").isEmpty() : o; // S2 E2 is of this week, and watched
        assert o.getJSONArray("coming").length() == 1 && o.getJSONArray("coming").getJSONArray(0).getString(2).equals("S2 E3") : o;
        assert m.series(9, NOON).size() == 1 : "its dates are asked for";

        airs(m, new int[][] {{1, 3}, {2, 4}}, "2024-10-15", 2, 4, "2024-10-08", 2, 3);
        for (LocalMine k : new LocalMine[] {m, LocalMine.parse(m.json())}) { // kept with the store
            o = mineAt(k, NOON + 5 * DAY);
            assert going(o).equals("1399 S2 E3 · up next") && o.getJSONObject("left").getString("tv_1399").equals("1 ep") : o;
            assert o.getJSONArray("news").getJSONArray(0).getString(2).equals("Game · S2 E3") && o.getJSONObject("marks").getString("tv_1399").equals("viewed") : o;
        }
        post(m, "/timeline", point("23", 3000, 3000, 95, NOON, "tv_1399", 2, 3), null, NOON + 6 * DAY);
        o = mineAt(m, NOON + 6 * DAY);
        assert going(o).isEmpty() && o.getJSONArray("news").isEmpty() : o;

        airs(m, new int[][] {{1, 3}, {2, 3}, {3, 8}}, "", 0, 0, "2025-10-01", 3, 1); // a new season
        assert going(mineAt(m, NOON + 400 * DAY)).equals("1399 S3 E1 · up next");
        post(m, "/mine/viewed/tv/1399", "", SHOW, NOON + 400 * DAY); // marked again: up to here
        assert going(mineAt(m, NOON + 400 * DAY)).isEmpty();
        post(m, "/mine/none/tv/1399", "", null, NOON + 400 * DAY); // off: by what was watched here
        assert going(mineAt(m, NOON + 400 * DAY)).equals("1399 S3 E1 · up next") : going(mineAt(m, NOON + 400 * DAY));
        for (String mark : new String[] {"thrown", "scheduled"}) {
            post(m, "/mine/viewed/tv/1399", "", SHOW, 7);
            post(m, "/mine/" + mark + "/tv/1399", "", null, 8);
            airs(m, new int[][] {{1, 3}, {2, 3}, {3, 8}}, "2025-10-15", 3, 3, "2025-10-08", 3, 2);
            o = mineAt(m, NOON + 370 * DAY);
            assert going(o).isEmpty() && o.getJSONArray("news").isEmpty() && o.getJSONArray("coming").isEmpty() && m.series(9, NOON).isEmpty() : mark + o;
        }
    }

    // The last episode out watched, played or marked by hand: the series is Watched it by itself; taken back, it isn't (the owner's ask, 2026-12-29)
    void testLastEpisodeWatchedMarksTheSeries() throws Exception {
        LocalMine m = new LocalMine();
        post(m, "/mine/history/tv/1399", "", SHOW, 5);
        airs(m, new int[][] {{1, 3}, {2, 4}}, "2024-10-08", 2, 3, "2024-10-01", 2, 2);
        post(m, "/timeline", point("21", 3000, 3000, 100, 6, "tv_1399", 2, 1), null, NOON);
        post(m, "/timeline", point("22", 2000, 3000, 66, 6, "tv_1399", 2, 2), null, NOON);
        assert m.marks().isEmpty() : "not to its end";
        post(m, "/timeline", point("22", 2800, 3000, 93, 7, "tv_1399", 2, 2), null, NOON);
        assert m.marks().equals(Map.of("tv_1399", "viewed")) && going(mineAt(m, NOON)).isEmpty() : m.marks();
        airs(m, new int[][] {{1, 3}, {2, 4}}, "", 0, 0, "2024-10-08", 2, 3);
        assert going(mineAt(m, NOON + 5 * DAY)).equals("1399 S2 E3 · up next");
        post(m, "/mine/unwatch", "{\"hashes\":[\"22\"]}", null, NOON + 5 * DAY);
        assert m.marks().size() == 1 : "not the last one any more";
        post(m, "/timeline", point("23", 0, 0, 100, NOON, "tv_1399", 2, 3), null, NOON + 5 * DAY);
        assert going(mineAt(m, NOON + 5 * DAY)).isEmpty();
        post(m, "/mine/unwatch", "{\"hashes\":[\"23\"]}", null, NOON + 6 * DAY);
        assert m.marks().isEmpty() && !going(mineAt(m, NOON + 6 * DAY)).isEmpty();

        long at = NOON;
        for (String mark : new String[] {"thrown", "scheduled"}) { // Not interested stays; Finish later is finished
            at += DAY;
            post(m, "/mine/" + mark + "/tv/1399", "", null, NOON);
            post(m, "/timeline", point("23", 0, 0, 100, at + 6 * DAY, "tv_1399", 2, 3), null, NOON + 9 * DAY);
            assert m.marks().get("tv_1399").equals(mark.equals("thrown") ? "thrown" : "viewed") : m.marks();
        }
        LocalMine film = new LocalMine();
        post(film, "/timeline", point("5", 100, 100, 100, 6, "movie_1726", 0, 0), null, NOON);
        assert film.marks().isEmpty();
    }

    // TMDB numbers One Piece on through its seasons (S3 = 9..11 here), the screens count each from 1; Lampa on the web keeps TMDB's
    // number in the shared file (the owner's ask, 2026-12-29)
    void testSeriesNumberedOnThroughItsSeasons() throws Exception {
        int[][] seasons = {{1, 5}, {2, 3}, {3, 3}};
        LocalMine m = new LocalMine();
        post(m, "/mine/history/tv/1399", "", SHOW, 5);
        airs(m, seasons, "2024-10-08", 3, 11, "2024-10-01", 3, 10);
        post(m, "/timeline", point("31", 3000, 3000, 100, 6, "tv_1399", 3, 1), null, NOON);
        JSONObject o = mineAt(m, NOON);
        assert m.marks().isEmpty() && going(o).equals("1399 S3 E2 · up next") && o.getJSONObject("left").getString("tv_1399").equals("1 ep") : o;
        assert o.getJSONArray("news").getJSONArray(0).getString(2).equals("Game · S3 E2") && o.getJSONArray("coming").getJSONArray(0).getString(2).equals("S3 E3") : o;
        assert java.util.Arrays.equals(m.fresh(SHOW, NOON), new int[] {3, 2}) && m.after(1399, 3, 2) == null : "E3 is not out";
        post(m, "/timeline", point("32", 0, 0, 100, 7, "tv_1399", 3, 2), null, NOON);
        assert m.marks().equals(Map.of("tv_1399", "viewed")) && going(mineAt(m, NOON)).isEmpty() : m.marks();
        assert new JSONObject(m.json()).getJSONArray("viewed").getJSONArray(0).getInt(3) == 10 : "TMDB's number for the shared file";

        airs(m, seasons, "", 0, 0, "2024-10-08", 3, 11);
        assert going(mineAt(m, NOON + 5 * DAY)).equals("1399 S3 E3 · up next");
        post(m, "/timeline", point("99", 0, 0, 100, 8, "tv_1399", 3, 11), null, NOON + 5 * DAY); // watched on the web
        assert going(mineAt(m, NOON + 5 * DAY)).isEmpty();
        airs(m, new int[][] {{1, 5}, {2, 3}, {3, 3}, {4, 2}}, "", 0, 0, "2024-10-15", 4, 12); // a new season
        assert going(mineAt(m, NOON + 12 * DAY)).equals("1399 S4 E1 · up next");

        LocalMine plain = new LocalMine(); // counted from 1, a source has an episode past TMDB's count: its number stays
        post(plain, "/mine/history/tv/1399", "", SHOW, 5);
        airs(plain, new int[][] {{1, 3}, {2, 3}}, "", 0, 0, "2024-10-01", 2, 3);
        post(plain, "/timeline", point("24", 3000, 3000, 100, 6, "tv_1399", 2, 4), null, NOON);
        assert plain.marks().equals(Map.of("tv_1399", "viewed")) : plain.marks();
    }

    // A new episode of a series watched up to it brings it to the front; what is played next goes before it (the owner's Tokyo Revengers)
    void testANewEpisodeMovesItsSeriesToTheFront() throws Exception {
        LocalMine m = new LocalMine();
        post(m, "/mine/history/tv/1399", "", SHOW, NOON - 30 * DAY);
        post(m, "/timeline", point("23", 2900, 3000, 97, 6, "tv_1399", 2, 3), null, NOON - 30 * DAY);
        for (int i = 0; i < 25; i++) post(m, "/mine/history/movie/" + (100 + i), "", new Home.Card(100 + i, "movie", "F" + i, "", "", 0, ""), NOON - 20 * DAY + i);
        int[][] seasons = {{1, 3}, {2, 4}};
        airs(m, seasons, "2024-10-03", 2, 4, "2024-08-01", 2, 3);
        post(m, "/mine/none/tv/1399", "", null, NOON - 29 * DAY); // still in the row's list, not Watched it
        assert !going(mineAt(m, NOON - 2 * DAY)).startsWith("1399");
        m.note(1399, seasons, 2, 4);
        m.air(1399, new LocalMine.Air("", 0, 0, "2024-10-04", 2, 4), NOON - 5000); // out today, seen at this start
        assert going(mineAt(m, NOON)).equals("1399 S2 E4 · up next") && going(mineAt(LocalMine.parse(m.json()), NOON)).startsWith("1399");
        post(m, "/mine/history/movie/200", "", new Home.Card(200, "movie", "Now", "", "", 0, ""), NOON); // another one played, the same day
        assert going(mineAt(m, NOON + DAY)).startsWith("200");
        for (int i = 0; i < 25; i++) post(m, "/mine/history/movie/" + (300 + i), "", new Home.Card(300 + i, "movie", "G" + i, "", "", 0, ""), NOON + i);
        JSONArray row = mineAt(m, NOON + DAY).getJSONArray("rows").getJSONArray(0).getJSONArray(1);
        assert row.length() == LocalMine.CONTINUE_MAX && row.getJSONArray(18).getInt(0) == 1399 : "in the row still, at its end: " + row;
        row = mineAt(m, NOON + 20 * DAY).getJSONArray("rows").getJSONArray(0).getJSONArray(1);
        assert row.length() == LocalMine.CONTINUE_MAX && row.getJSONArray(18).getInt(0) != 1399 : "old news";

        LocalMine half = new LocalMine(); // left half way: an airing series doesn't come to the front every week
        post(half, "/mine/history/tv/1399", "", SHOW, NOON - 30 * DAY);
        post(half, "/timeline", point("11", 2900, 3000, 97, 6, "tv_1399", 1, 1), null, NOON - 30 * DAY);
        post(half, "/mine/history/movie/100", "", IRON, NOON - 20 * DAY);
        airs(half, new int[][] {{1, 9}, {2, 4}}, "", 0, 0, "2024-10-03", 2, 4);
        assert going(mineAt(half, NOON)).startsWith("1726");
    }

    // An episode begun counts as being up to it, with none watched to the end here (the owner's Reincarnated as a Sword: S2 E10 at 28 %, E12
    // out: in the bell, not in the row)
    void testABegunEpisodeCountsForTheFront() throws Exception {
        for (int begun : new int[] {9, 10, 12}) {
            LocalMine m = new LocalMine();
            post(m, "/mine/history/tv/1399", "", SHOW, NOON - 30 * DAY);
            post(m, "/timeline", point("9", 400, 1440, 28, NOON - 30 * DAY, "tv_1399", 2, begun), null, NOON - 30 * DAY);
            for (int i = 0; i < 25; i++) post(m, "/mine/history/movie/" + (100 + i), "", new Home.Card(100 + i, "movie", "F" + i, "", "", 0, ""), NOON - 20 * DAY + i);
            airs(m, new int[][] {{1, 12}, {2, 12}}, "", 0, 0, "2024-10-03", 2, 12);
            JSONObject o = mineAt(m, NOON);
            assert o.getJSONArray("news").length() == 1 : o;
            assert (o.getJSONArray("rows").getJSONArray(0).getJSONArray(1).getJSONArray(0).getInt(0) == 1399) == begun > 9 : begun + ": " + o; // from E9 on there are four
        }
        LocalMine next = new LocalMine(); // a new season begun after the whole of the last: still a new season
        post(next, "/mine/history/tv/1399", "", SHOW, NOON - 30 * DAY);
        post(next, "/timeline", point("1", 1400, 1440, 97, 6, "tv_1399", 1, 12), null, NOON - 30 * DAY);
        post(next, "/timeline", point("2", 400, 1440, 28, 7, "tv_1399", 2, 1), null, NOON - 30 * DAY);
        post(next, "/mine/history/movie/100", "", IRON, NOON - 20 * DAY);
        airs(next, new int[][] {{1, 12}, {2, 12}}, "", 0, 0, "2024-10-03", 2, 12);
        assert going(mineAt(next, NOON)).startsWith("1399");
    }

    // Watched to the last episode by a version that didn't mark it, or before its dates were known: Watched it, one time
    void testSeriesWatchedBeforeAreJudgedOnce() throws Exception {
        String seen = "\"12\":[2900,3000,97,60,\"tv_1399\",1,2]", history = "\"history\":[[70,[1399,\"tv\",\"Game\",\"\",\"\",0,\"\"]]]";
        LocalMine m = LocalMine.parse("{\"points\":{" + seen + "}," + history + ",\"shows\":{\"1399\":[1,2,[[1,2]]]}}");
        assert going(mineAt(m, NOON)).startsWith("1399") && m.unjudged();
        assert m.judge() && !m.unjudged() && m.marks().equals(Map.of("tv_1399", "viewed")) && going(mineAt(m, NOON)).isEmpty() : m.marks();
        post(m, "/mine/none/tv/1399", "", null, NOON); // taken off by hand: it stays off
        LocalMine again = LocalMine.parse(m.json());
        assert !again.judge() && again.marks().isEmpty();
        airs(m, new int[][] {{1, 3}}, "", 0, 0, "2024-10-01", 1, 3);
        assert m.marks().isEmpty();

        LocalMine behind = LocalMine.parse("{\"points\":{" + seen + "}," + history + ",\"shows\":{\"1399\":[1,3,[[1,3]]]}}");
        assert !behind.judge() && behind.marks().isEmpty() : "one more is out";
        LocalMine thrown = LocalMine.parse("{\"points\":{" + seen + "},\"marks\":{\"tv_1399\":\"thrown\"},\"shows\":{\"1399\":[1,2,[[1,2]]]}}");
        assert !thrown.judge() && thrown.marks().get("tv_1399").equals("thrown");

        LocalMine unknown = new LocalMine(); // played before its card gave the dates
        post(unknown, "/timeline", point("12", 2900, 3000, 97, 6, "tv_1399", 1, 2), null, NOON);
        assert !unknown.judge() && unknown.unjudged();
        airs(unknown, new int[][] {{1, 2}}, "", 0, 0, "2024-10-01", 1, 2);
        assert unknown.marks().isEmpty() && unknown.judge() && unknown.marks().equals(Map.of("tv_1399", "viewed")) && !unknown.unjudged() : unknown.marks();

        LocalMine fresh = new LocalMine(); // a new device takes in what another one watched
        fresh.take("{\"points\":{" + seen + "}}", fresh.json());
        fresh.note(1399, new int[][] {{1, 2}}, 1, 2);
        assert fresh.judge() && fresh.marks().equals(Map.of("tv_1399", "viewed"));
        fresh.handle(true, "/mine/none/tv/1399", "", new byte[0], null, NOON);
        fresh.take(fresh.json(), fresh.json());
        assert !fresh.unjudged() : "taken off here: the same points again judge nothing";
    }

    // Marked by hand by a version that put nothing into the history: in Continue browsing once its card is known, one time (the owner's One Piece)
    void testASeriesMarkedByHandComesIntoContinue() throws Exception {
        String points = "\"11\":[0,0,100,150,\"tv_1399\",1,1],\"12\":[0,0,100,160,\"tv_1399\",1,2],\"13\":[0,0,0,170,\"tv_1399\",1,3],\"21\":[900,3000,30,70,\"tv_2\",1,1],\"31\":[0,0,100,80,\"tv_3\",1,1],\"41\":[0,0,100,90,\"movie_4\",0,0]";
        LocalMine m = LocalMine.parse("{\"points\":{" + points + "},\"history\":[[85,[3,\"tv\",\"Three\",\"\",\"\",0,\"\"]],[7,[1399,\"tv\",\"Game\",\"\",\"\",0,\"\"]]]}");
        assert m.owed().equals(java.util.List.of(1399)) : "played long ago, marked since, a mark taken back last; not the played, the one played after its marks, a film: " + m.owed();
        assert LocalMine.parse(m.json()).owed().equals(m.owed()) : "until its card comes";
        m.pay(SHOW);
        m.note(1399, new int[][] {{1, 3}}, 1, 3);
        assert going(mineAt(m, NOON)).equals("1399 S1 E3 · up next") && m.owed().isEmpty();
        post(m, "/mine/unhistory/tv/1399", "", null, NOON);
        LocalMine later = LocalMine.parse(m.json());
        later.pay(SHOW);
        assert later.owed().isEmpty() && !going(mineAt(later, NOON)).startsWith("1399") : "taken out by hand: it stays out";
    }

    // Many episodes marked by hand never push out where something was left, on the device or in Drive's file
    void testMarksByHandDontPushPlaysOut() throws Exception {
        LocalMine m = new LocalMine();
        for (int i = 0; i < 50; i++) post(m, "/timeline", point(String.valueOf(900_000 + i), 600, 3000, 20, 10 + i, "movie_" + (i + 1), 0, 0), null, NOON);
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < LocalMine.POINTS_MAX; i++) {
            all.append(i == 0 ? "" : ",").append("{\"hash\":\"").append(i + 1).append("\",\"time\":0,\"duration\":0,\"percent\":100,\"card\":\"tv_1399\",\"season\":1,\"episode\":").append(i + 1).append('}');
        }
        assert post(m, "/timeline", "{\"timelines\":[" + all + "]}", null, NOON).code() == 204;
        assert m.points().size() == LocalMine.POINTS_MAX && m.points().values().stream().filter(p -> p.time() == 600).count() == 50;
        LocalMine other = new LocalMine();
        for (int i = 0; i < 50; i++) post(other, "/timeline", point(String.valueOf(800_000 + i), 700, 3000, 23, 10 + i, "movie_" + (i + 100), 0, 0), null, NOON);
        other.take(DriveRows.merge("", other.json(), m.json()), other.json());
        assert other.points().values().stream().filter(p -> p.time() > 0).count() == 100 && other.points().size() == LocalMine.POINTS_MAX;
    }

    // The mark that comes by itself: what is known at that moment is where it starts, with no card too; CUB's Not interested stays;
    // a bookmarked series stays in My list
    void testTheMarkByItselfLosesNothing() throws Exception {
        LocalMine m = new LocalMine();
        m.air(1399, new LocalMine.Air("2024-10-08", 1, 3, "2024-10-01", 1, 2));
        m.note(1399, new int[][] {{1, 8}}, 1, 2);
        post(m, "/timeline", point("12", 0, 0, 100, NOON, "tv_1399", 1, 2), null, NOON); // in none of the lists
        m = LocalMine.parse(m.json());
        airs(m, new int[][] {{1, 8}}, "", 0, 0, "2024-10-08", 1, 3); // the first dates asked since: one more is out
        JSONObject o = mineAt(m, NOON + 5 * DAY);
        assert going(o).equals("1399 S1 E3 · up next") && o.getJSONArray("news").getJSONArray(0).getString(2).equals("Game · S1 E3") : o;

        LocalMine d = new LocalMine();
        airs(d, new int[][] {{1, 8}}, "", 0, 0, "2024-10-01", 1, 2);
        LocalMine.Cloud c = new LocalMine.Cloud(List.of(new LocalMine.Entry(5, SHOW)), List.of(), List.of(), List.of(), List.of(), Map.of("tv_1399", "thrown"));
        d.view(c);
        post(d, "/timeline", point("12", 0, 0, 100, NOON, "tv_1399", 1, 2), null, NOON);
        assert d.marks().isEmpty() && going(mineAt(d.view(c), NOON)).isEmpty() : d.marks();

        LocalMine b = new LocalMine();
        post(b, "/mine/book/tv/1399", "", SHOW, 5);
        post(b, "/mine/book/movie/1726", "", IRON, 6);
        airs(b, new int[][] {{1, 8}}, "", 0, 0, "2024-10-01", 1, 2);
        post(b, "/timeline", point("12", 0, 0, 100, NOON, "tv_1399", 1, 2), null, NOON);
        post(b, "/mine/viewed/movie/1726", "", null, NOON);
        JSONArray row = mineAt(b, NOON).getJSONArray("rows").getJSONArray(0);
        assert row.getString(0).equals("My list") && row.getJSONArray(1).length() == 1 && row.getJSONArray(1).getJSONArray(0).getInt(0) == 1399 : row;
    }

    // Marked without a play here (not in the history), and marks with no starting point (older ones, CUB's): from the first dates known
    void testViewedSeriesNeverPlayedHere() throws Exception {
        LocalMine m = new LocalMine();
        airs(m, new int[][] {{1, 8}}, "2024-10-08", 1, 3, "2024-10-01", 1, 2);
        post(m, "/mine/viewed/tv/1399", "", SHOW, NOON);
        post(m, "/mine/history/movie/1726", "", IRON, NOON + DAY);
        JSONObject o = mineAt(m, NOON + DAY);
        assert going(o).equals("1726 ") && o.getJSONArray("coming").length() == 1 && m.series(9, NOON).get(0).id() == 1399 : o;
        airs(m, new int[][] {{1, 8}}, "", 0, 0, "2024-10-08", 1, 3);
        assert going(mineAt(m, NOON + 5 * DAY)).equals("1399 S1 E3 · up next") : "before what was played earlier";

        LocalMine old = LocalMine.parse("{\"marks\":{\"tv_1399\":\"viewed\"}}");
        assert old.series(9, NOON).get(0).id() == 1399 && mineAt(old, NOON).getJSONArray("rows").isEmpty();
        airs(old, new int[][] {{1, 8}}, "", 0, 0, "2024-10-01", 1, 2);
        o = mineAt(old, NOON);
        assert o.getJSONArray("rows").isEmpty() && o.getJSONArray("news").isEmpty() : o;
        airs(old, new int[][] {{1, 8}}, "", 0, 0, "2024-10-08", 1, 3);
        assert going(mineAt(old, NOON + 5 * DAY)).equals("1399 S1 E3 · up next");

        LocalMine local = new LocalMine();
        LocalMine.Cloud c = new LocalMine.Cloud(List.of(), List.of(), List.of(), List.of(), List.of(), Map.of("tv_1399", "viewed"));
        assert local.view(c).series(9, NOON).size() == 1;
        airs(local, new int[][] {{1, 8}}, "", 0, 0, "2024-10-01", 1, 2);
        assert going(mineAt(local.view(c), NOON)).isEmpty();
        airs(local, new int[][] {{1, 8}}, "", 0, 0, "2024-10-08", 1, 3);
        assert going(mineAt(local.view(c), NOON + 5 * DAY)).equals("1399 S1 E3 · up next");
        LocalMine.Cloud off = new LocalMine.Cloud(List.of(), List.of(), List.of(), List.of(), List.of(), Map.of()); // taken off in Lampa
        local.view(off);
        local.view(c);
        airs(local, new int[][] {{1, 8}}, "", 0, 0, "2024-10-08", 1, 3);
        assert going(mineAt(local.view(c), NOON + 5 * DAY)).isEmpty() : "put again: from here";
    }

    // More marked series than a day asks for: the ones with a date ahead each day, the rest in turn
    void testViewedSeriesAreAskedInTurn() throws Exception {
        LocalMine m = new LocalMine();
        for (int id = 1; id <= 7; id++) post(m, "/mine/viewed/tv/" + id, "", new Home.Card(id, "tv", "T" + id, "", "", 0, ""), id);
        m.air(4, new LocalMine.Air("2024-10-08", 1, 3, "2024-10-01", 1, 2));
        java.util.Set<Integer> asked = new java.util.HashSet<>();
        for (int d = 0; d < 3; d++) {
            List<Home.Card> day = m.series(3, NOON + d * DAY);
            assert day.size() == 3 && day.get(0).id() == 4 : day;
            for (Home.Card c : day) asked.add(c.id());
        }
        assert asked.size() == 7 : asked;
    }

    // Drive: the starting point goes with the mark; a file another version wrote without it doesn't lose it
    void testViewedPointThroughDrive() throws Exception {
        LocalMine a = new LocalMine();
        airs(a, new int[][] {{1, 8}}, "", 0, 0, "2024-10-01", 1, 2);
        post(a, "/mine/viewed/tv/1399", "", SHOW, NOON);
        LocalMine b = new LocalMine();
        b.take(DriveRows.merge("", b.json(), a.json()), b.json());
        airs(b, new int[][] {{1, 8}}, "", 0, 0, "2024-10-08", 1, 3);
        assert going(mineAt(b, NOON + 5 * DAY)).equals("1399 S1 E3 · up next");
        b.take("{\"marks\":{\"tv_1399\":\"viewed\"}}", b.json());
        assert going(mineAt(b, NOON + 5 * DAY)).equals("1399 S1 E3 · up next");
        b.take("{\"marks\":{}}", b.json());
        assert mineAt(b, NOON + 5 * DAY).getJSONArray("rows").isEmpty();
    }

    // What goes to CUB for a play and a removal: the worker's bookmarks/add (over the list's bookmark, else id 0) and
    // bookmarks/remove (each bookmark of the card, with the card as CUB keeps it).
    void testCloudWrites() throws Exception {
        assert LocalMine.cubWrite("/mine/viewed/movie/1") == null && LocalMine.cubWrite("/mine/unbook/tv/7")[0].equals("unbook");
        java.util.List<String[]> add = LocalMine.sends(dump(), "history", "tv", 1399, "{\"x\":1}");
        assert add.size() == 1 && add.get(0)[0].equals("add") && add.get(0)[1].equals("history") && add.get(0)[2].equals("2")
            && add.get(0)[3].equals("{\"x\":1}") : "over the first history bookmark of the card";
        assert LocalMine.sends(dump(), "book", "movie", 1, "{}").get(0)[2].equals("0") : "none yet: a new one";
        java.util.List<String[]> rm = LocalMine.sends(dump(), "unhistory", "tv", 1399, "");
        assert rm.size() == 2 && rm.get(0)[0].equals("remove") && rm.get(0)[1].equals("history") && rm.get(0)[3].contains("\"Game\"") : rm;
        assert LocalMine.sends(dump(), "unwath", "movie", 604, "").get(0)[1].equals("wath") : "its own kind";
        assert LocalMine.sends(dump(), "unbook", "movie", 604, "").isEmpty() : "Later is not a Bookmark";
        assert LocalMine.cubWrite("/mine/like/tv/7")[0].equals("like") && LocalMine.cubWrite("/mine/unwath/tv/7")[0].equals("unwath");
        JSONObject tmdb = new JSONObject("{\"id\":603,\"title\":\"The Matrix\",\"poster_path\":\"/m.jpg\",\"vote_average\":8.2,"
            + "\"genres\":[{\"id\":28,\"name\":\"Action\"}],\"tagline\":\"dropped\",\"imdb_id\":null}");
        JSONObject card = LocalMine.lampaCard(tmdb);
        assert card.getString("source").equals("tmdb") && card.getJSONArray("genre_ids").getInt(0) == 28 && !card.has("tagline")
            && !card.has("imdb_id") && card.getString("img").equals("https://image.tmdb.org/t/p/w300/m.jpg") : card;
    }

    // Coming up and What's new (the owner's ask, 2026-12-09; the worker's are gone): from the air dates TMDB gave
    // for the series of the history. A coming episode within four weeks; an aired one of the last two weeks that
    // is past what was watched.
    void testComingAndNewsFromAirDates() throws Exception {
        long day = 86_400_000L, now = 20_000 * day; // 2024-10-04
        LocalMine m = counted(SEASONS, 2, 1);
        post(m, "/timeline", point("11", 10, 10, 95, 5000, "tv_1399", 1, 2), null, now);
        m.air(1399, new LocalMine.Air("2024-10-10", 2, 2, "2024-10-01", 2, 1));
        JSONObject o = new JSONObject(m.handle(false, "/mine", "", new byte[0], null, now).body());
        JSONArray coming = o.getJSONArray("coming"), news = o.getJSONArray("news");
        assert coming.length() == 1 && coming.getJSONArray(0).getString(0).equals("2024-10-10") : coming;
        assert coming.getJSONArray(0).getJSONArray(1).getInt(0) == 1399 && coming.getJSONArray(0).getString(2).equals("S2 E2");
        assert coming.getJSONArray(0).getString(3).equals("airs") && coming.getJSONArray(0).getJSONArray(4).getInt(1) == 2;
        assert news.length() == 1 && news.getJSONArray(0).getLong(0) == 19_997 * day : news;
        assert news.getJSONArray(0).getString(2).equals("Game · S2 E1") && news.getJSONArray(0).getString(3).equals("New episode");
        Cub.Mine parsed = Cub.Mine.parse(o.toString()); // as the screens read it
        assert parsed.coming().size() == 1 && parsed.news().size() == 1;

        LocalMine kept = LocalMine.parse(m.json()); // the dates are kept with the store
        assert new JSONObject(kept.handle(false, "/mine", "", new byte[0], null, now).body()).getJSONArray("news").length() == 1;

        post(m, "/timeline", point("13", 10, 10, 95, 5002, "tv_1399", 2, 1), null, now); // watched: nothing new
        assert new JSONObject(m.handle(false, "/mine", "", new byte[0], null, now).body()).getJSONArray("news").length() == 0;

        m.air(1399, new LocalMine.Air("2024-12-25", 2, 2, "2024-09-01", 2, 1)); // too far ahead, too long ago
        o = new JSONObject(m.handle(false, "/mine", "", new byte[0], null, now).body());
        assert o.getJSONArray("coming").length() == 0 && o.getJSONArray("news").length() == 0 : o;

        // In your voice (the device's own check of the source last played; not synced): the new episode is asked
        // about until it is found, then its line says so, with the time it was found, and the calendar's day is "out"
        LocalMine v = counted(SEASONS, 2, 1);
        post(v, "/timeline", point("11", 10, 10, 95, 5000, "tv_1399", 1, 2), null, now);
        v.air(1399, new LocalMine.Air("2024-10-10", 2, 2, "2024-10-01", 2, 1));
        assert java.util.Arrays.equals(v.fresh(SHOW, now), new int[] {2, 1});
        v.voiced(1399, 2, 1, now - 5, "LostFilm");
        assert v.fresh(SHOW, now) == null : "found: not asked again";
        JSONObject vo = new JSONObject(LocalMine.parse(v.json()).handle(false, "/mine", "", new byte[0], null, now).body());
        assert vo.getJSONArray("news").getJSONArray(0).getLong(0) == now - 5 : vo.getJSONArray("news");
        assert vo.getJSONArray("news").getJSONArray(0).getString(3).equals("Out in your voice · LostFilm");
        v.episodes(1399, java.util.List.of(new LocalMine.Ep("2024-10-01", 2, 1), new LocalMine.Ep("2024-10-10", 2, 2)));
        JSONArray days = new JSONObject(v.handle(false, "/mine", "", new byte[0], null, now).body()).getJSONArray("coming");
        assert days.getJSONArray(0).getString(3).equals("out") && days.getJSONArray(1).getString(3).equals("airs") : days;
        assert LocalMine.inVoice(java.util.List.of("LostFilm", "HDrezka Studio"), "LostFilm");
        assert !LocalMine.inVoice(java.util.List.of("HDrezka Studio"), "LostFilm") && !LocalMine.inVoice(java.util.List.of(), "");
        assert LocalMine.inVoice(java.util.List.of("One", "One"), "") && !LocalMine.inVoice(java.util.List.of("One", "Two"), "");

        // CUB's history, My list and marks folded into the device's for Drive (the owner's ask, 2026-12-09): a title
        // once, at its newer time; a mark the device has stays the device's
        LocalMine f = new LocalMine();
        Home.Card fa = new Home.Card(1, "tv", "One", "", "", 0, ""), fb = new Home.Card(2, "movie", "Two", "", "", 0, "");
        f.handle(true, "/mine/history/tv/1", "", new byte[0], fa, 5000);
        f.handle(true, "/mine/viewed/tv/1", "", new byte[0], null, 5000);
        f.fold(new LocalMine.Cloud(List.of(new LocalMine.Entry(9000, fb), new LocalMine.Entry(1000, fa)), List.of(new LocalMine.Entry(7000, fb)),
            List.of(), List.of(new LocalMine.Entry(6000, fa)), List.of(), Map.of("tv_1", "thrown", "movie_2", "viewed")));
        JSONObject fo = new JSONObject(f.json());
        JSONArray fh = fo.getJSONArray("history");
        assert fh.length() == 2 && fh.getJSONArray(0).getLong(0) == 9000 && fh.getJSONArray(1).getLong(0) == 5000 : fh;
        assert fo.getJSONArray("book").length() == 1 && fo.getJSONArray("wath").length() == 1 && fo.getJSONArray("like").isEmpty() : fo;
        assert fo.getJSONObject("marks").getString("tv_1").equals("viewed") && fo.getJSONObject("marks").getString("movie_2").equals("viewed") : fo;
        assert f.takeChanged();
        f.fold(new LocalMine.Cloud(List.of(new LocalMine.Entry(9000, fb)), List.of(), List.of(), List.of(), List.of(), Map.of()));
        assert !f.takeChanged(); // nothing new: the file is not written again

        // Signed in to CUB, the history shown is CUB's and the device's (Drive's titles from the other devices), once
        LocalMine g = new LocalMine();
        g.handle(true, "/mine/history/tv/1", "", new byte[0], fa, 8000);
        JSONArray gh = new JSONObject(g.view(new LocalMine.Cloud(List.of(new LocalMine.Entry(9000, fb), new LocalMine.Entry(1000, fa)),
            List.of(), List.of(), List.of(), List.of(), Map.of())).json()).getJSONArray("history");

        // Lampa's three bookmarks kept apart (the owner's ask, 2026-12-09): /mine says each one's titles and its row of
        // cards; My list on Home stays Bookmarks and Later together
        LocalMine k = new LocalMine();
        k.handle(true, "/mine/book/tv/1", "", new byte[0], fa, 1000);
        k.handle(true, "/mine/like/tv/1", "", new byte[0], fa, 2000);
        k.handle(true, "/mine/wath/movie/2", "", new byte[0], fb, 3000);
        JSONObject km = get(k, "/mine", "");
        assert km.getJSONObject("books").getJSONArray("book").getString(0).equals("tv_1")
            && km.getJSONObject("books").getJSONArray("like").length() == 1 && km.getJSONObject("books").getJSONArray("wath").getString(0).equals("movie_2") : km;
        assert km.getJSONArray("mylist").length() == 2 : km;
        JSONArray kb = km.getJSONArray("bookmarks");
        assert kb.length() == 3 && kb.getJSONArray(0).getString(0).equals("Bookmarks") && kb.getJSONArray(1).getString(0).equals("Like")
            && kb.getJSONArray(2).getJSONArray(1).getJSONArray(0).getInt(0) == 2 : kb;
        k.handle(true, "/mine/unlike/tv/1", "", new byte[0], null, 4000);
        assert get(k, "/mine", "").getJSONObject("books").getJSONArray("like").isEmpty();
        assert new JSONObject(k.json()).getJSONArray("wath").length() == 1;
        assert gh.length() == 2 && gh.getJSONArray(0).getLong(0) == 9000 && gh.getJSONArray(1).getLong(0) == 8000 : gh;

        // Drive's merge taken in: points, history, My list and marks are the merge's, the rest stays the device's
        LocalMine d = new LocalMine();
        d.air(5, new LocalMine.Air("2026-12-10", 1, 2, "", 0, 0));
        d.handle(true, "/mine/history/tv/9", "", new byte[0], new Home.Card(9, "tv", "Nine", "", "", 0, ""), now);
        d.take("{\"points\":{\"h\":[60,600,10,5,\"tv_1\",1,1]},\"history\":[[7,[1,\"tv\",\"One\",\"\",\"\",0,\"\"]]],"
            + "\"book\":[],\"marks\":{\"tv_1\":\"viewed\"}}", d.json());
        JSONObject took = new JSONObject(d.json());
        assert took.getJSONObject("points").has("h") && took.getJSONArray("history").length() == 1
            && took.getJSONArray("history").getJSONArray(0).getJSONArray(1).getInt(0) == 1 : took;
        assert took.getJSONObject("marks").getString("tv_1").equals("viewed") && took.getJSONObject("air").has("5") : took;
        assert d.takeChanged();

        // The month's calendar: with the airing season's dates known, every episode from the month's first day to
        // four weeks ahead, the aired ones too
        m.air(1399, new LocalMine.Air("2024-10-10", 2, 2, "2024-10-03", 2, 1));
        m.episodes(1399, java.util.List.of(new LocalMine.Ep("2024-09-26", 1, 3), new LocalMine.Ep("2024-10-03", 2, 1),
            new LocalMine.Ep("2024-10-10", 2, 2), new LocalMine.Ep("2024-11-20", 2, 3), new LocalMine.Ep("", 2, 4)));
        coming = new JSONObject(m.handle(false, "/mine", "", new byte[0], null, now).body()).getJSONArray("coming");
        assert coming.length() == 2 && coming.getJSONArray(0).getString(0).equals("2024-10-03") : coming;
        assert coming.getJSONArray(0).getString(3).equals("aired") && coming.getJSONArray(1).getString(3).equals("airs") : coming;
        coming = new JSONObject(LocalMine.parse(m.json()).handle(false, "/mine", "", new byte[0], null, now).body()).getJSONArray("coming");
        assert coming.length() == 2 : "kept with the store";

        LocalMine never = counted(SEASONS, 2, 1); // nothing watched of it: not "a series you watch"
        never.air(1399, new LocalMine.Air("2024-10-10", 2, 2, "2024-10-01", 2, 1));
        o = new JSONObject(never.handle(false, "/mine", "", new byte[0], null, now).body());
        assert o.getJSONArray("coming").length() == 0 && o.getJSONArray("news").length() == 0 : o;
    }

    private static String listOf(int from, int to) {
        StringBuilder out = new StringBuilder("{\"history\":[");
        for (int i = from; i < to; i++) out.append(i > from ? "," : "").append("[").append(1000 + i).append(",[").append(i).append(",\"movie\",\"T").append(i).append("\",\"\",\"\",0,\"\"]]");
        return out.append("]}").toString();
    }

    // A merged file that takes 10 or more of the history's titles away from this device leaves the device's own copy behind (one write, for the
    // owner to find): what the merge did is then not the only place the titles are in. Fewer is the user's own taking out, and is not kept
    void testAMergeThatDropsManyTitlesKeepsTheDevicesCopy() throws Exception {
        LocalMine m = LocalMine.parse(listOf(0, 30));
        String was = m.json();
        List<String> kept = new java.util.ArrayList<>();
        m.rescue = kept::add;
        m.take(listOf(21, 30), was); // 21 of 30 gone: the store is what the file says
        assert kept.equals(List.of(was)) : kept.size();
        assert m.json().contains("\"T29\"") && !m.json().contains("\"T5\"");
        kept.clear();
        LocalMine few = LocalMine.parse(listOf(0, 30));
        few.rescue = kept::add;
        few.take(listOf(9, 30), few.json()); // 9 gone
        assert kept.isEmpty();
        few.take(listOf(0, 30), few.json());
        assert kept.isEmpty() : "none gone, more come";
    }

    // The newest three stay: the first sync of two long lists leaves a copy too, and a real loss after it must still get its own
    void testTheNewestCopiesAreKept() throws Exception {
        java.io.File dir = new java.io.File(java.nio.file.Files.createTempDirectory("copies").toFile(), "dropped");
        for (long t = 1800000000001L; t <= 1800000000005L; t++) LocalMine.keepCopy(dir, "{\"n\":" + t + "}", t);
        String[] left = dir.list();
        java.util.Arrays.sort(left);
        assert List.of(left).equals(List.of("1800000000003.json", "1800000000004.json", "1800000000005.json")) : List.of(left);
        assert java.nio.file.Files.readString(new java.io.File(dir, left[2]).toPath()).equals("{\"n\":1800000000005}");
    }

    // What this device made since the last sync's copy is merged into the file by the plugin when there is one (on no lock of the store);
    // what it makes while the plugin works is merged in again by the app's own, and neither is lost
    void testTakeMergesWhatChangedMeanwhile() throws Exception {
        String was = LocalMine.parse(listOf(0, 3)).json(), filed = listOf(0, 3);
        LocalMine cur = LocalMine.parse(listOf(0, 4)); // a title more than the copy
        int[] asked = {0};
        Home.Card late = new Home.Card(77, "movie", "Late", "", "", 0, "");
        SyncRunner.source = () -> new SyncRunner("p", "P", true, new SyncPlugin() {
            @Override public String merge(String b, String s, String l, String r, String d, long n) throws Exception {
                if (asked[0]++ == 0) post(cur, "/mine/history/movie/77", "", late, 5000); // played while the plugin thinks
                return DriveRows.merge(b, s, l, r, d, n);
            }
        }, 1000);
        try {
            cur.take(filed, was);
        } finally {
            SyncRunner.source = () -> null;
        }
        String got = cur.json();
        assert asked[0] == 1 && got.contains("\"T3\"") && got.contains("\"Late\"") : asked[0] + " " + got;
    }
}
