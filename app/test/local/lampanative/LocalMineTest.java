package local.lampanative;

import java.nio.charset.StandardCharsets;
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
        assert get(m, "/mine", "").getJSONArray("rows").length() == 0 : "away";
        post(m, "/mine/book/movie/1726", "", IRON, 1);
        o = get(m, "/mine", "");
        assert o.getJSONArray("mylist").getString(0).equals("movie_1726") && o.getJSONArray("rows").getJSONArray(0)
            .getString(0).equals("My list");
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
        assert next(m) == null && get(m, "/mine", "").getJSONArray("rows").length() == 0 : "S2 E2 not aired";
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
        assert get(m, "/mine", "").getJSONArray("rows").length() == 0 : "a try: not in Continue";
        m.shorten(30);
        JSONObject o = get(m, "/mine", "");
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

    // The request trail: Net.open on a relative path, no worker, reaches the store; a POST's body gets there.
    void testThroughNet() throws Exception {
        String was = Home.worker;
        Home.worker = "";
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
            Home.worker = was;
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
}
