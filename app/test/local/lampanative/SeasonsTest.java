package local.lampanative;

import java.util.HashMap;
import java.util.Map;
import org.json.JSONObject;

class SeasonsTest {
    static final String SERIES = "{\"seasons\":[{\"season_number\":0,\"episode_count\":3},{\"season_number\":1,"
        + "\"episode_count\":12},{\"season_number\":2,\"episode_count\":10}],\"last_episode_to_air\":"
        + "{\"season_number\":2,\"episode_number\":5}}";

    void testRunningSeasonShowsProgress() throws Exception {
        Seasons.Rec r = Seasons.compact(new JSONObject(SERIES), 1);
        assert "S2 5/10".equals(r.label()) : r.label();
        assert !r.complete();
    }

    // CUB's anime rows are Russian whatever the interface says: the poster takes TMDB's name in it from the same answer
    void testNameKeptAndCached() throws Exception {
        Seasons.Rec r = Seasons.compact(new JSONObject(SERIES.replace("{\"seasons\"", "{\"name\":\"Jujutsu Kaisen\",\"seasons\"")), 1);
        assert r.name().equals("Jujutsu Kaisen") : r;
        assert Seasons.lampa(new Seasons.Rec(1, 1, 30, 59, "JJK"), new int[][] {{1, 24}, {2, 35}}).name().equals("JJK");
        Map<Integer, Seasons.Rec> m = new HashMap<>();
        m.put(7, r);
        assert Seasons.parse(Seasons.json(m), 2).get(7).name().equals("Jujutsu Kaisen");
        assert Seasons.parse("{\"7\":[1,1,2,3]}", 2).isEmpty(); // a record of before names: asked again
        assert Seasons.compact(new JSONObject("{\"name\":\"Upcoming\"}"), 1).name().equals("Upcoming"); // no badge, a name
    }

    void testFinishedSeasonShowsTick() throws Exception {
        Seasons.Rec r = Seasons.compact(new JSONObject(SERIES.replace("\"episode_number\":5", "\"episode_number\":10")), 1);
        assert "S2 ✓".equals(r.label()) : r.label();
    }

    // Jujutsu Kaisen: TMDB's one season of 59, Lampa's air-date split 24 + 23 + 12 once the card was opened
    void testSplitSeasonShowsLampasSeason() {
        int[][] parts = {{1, 24}, {2, 23}, {3, 12}};
        assert "S3 ✓".equals(Seasons.lampa(new Seasons.Rec(1, 1, 59, 59), parts).label());
        assert "S3 5/12".equals(Seasons.lampa(new Seasons.Rec(1, 1, 52, 59), parts).label());
        assert "S2 3/23".equals(Seasons.lampa(new Seasons.Rec(1, 1, 27, 59), parts).label());
        // TMDB lags: the last part keeps the overflow
        assert "S3 ✓".equals(Seasons.lampa(new Seasons.Rec(1, 1, 60, 60), parts).label());
        Seasons.Rec two = new Seasons.Rec(1, 2, 5, 10);
        assert Seasons.lampa(two, parts) == two; // a season of its own on TMDB: no split
        assert Seasons.lampa(new Seasons.Rec(1, 1, 59, 59), null).label().equals("S1 ✓"); // not opened yet
        assert Seasons.lampa(new Seasons.Rec(1, 1, 59, 59), new int[][] {{1, 59}}).label().equals("S1 ✓");
    }

    void testSpecialsAndMissingDataGiveNoBadge() throws Exception {
        assert Seasons.compact(new JSONObject("{}"), 1).label() == null;
        assert Seasons.compact(new JSONObject(SERIES.replace("\"season_number\":2,\"episode_number\"",
            "\"season_number\":0,\"episode_number\"")), 1).label() == null;
    }

    void testCacheRoundTripDropsOldAndKeepsNewest() {
        Map<Integer, Seasons.Rec> m = new HashMap<>();
        m.put(1, new Seasons.Rec(1000, 1, 2, 3));
        m.put(2, new Seasons.Rec(1000 + Seasons.TTL, 1, 3, 3));
        Map<Integer, Seasons.Rec> back = Seasons.parse(Seasons.json(m), 1000 + Seasons.TTL + 5);
        assert back.size() == 1 && back.get(2).complete() : back; // id 1 is older than a day
        for (int i = 0; i < Seasons.MAX + 20; i++) m.put(10 + i, new Seasons.Rec(5000 + i, 1, 1, 2));
        Map<Integer, Seasons.Rec> kept = Seasons.prune(m);
        assert kept.size() == Seasons.MAX && kept.containsKey(10 + Seasons.MAX + 19) && !kept.containsKey(1);
        assert Seasons.parse("garbage", 0).isEmpty();
    }
}
