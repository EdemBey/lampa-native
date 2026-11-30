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

    void testFinishedSeasonShowsTick() throws Exception {
        Seasons.Rec r = Seasons.compact(new JSONObject(SERIES.replace("\"episode_number\":5", "\"episode_number\":10")), 1);
        assert "S2 ✓".equals(r.label()) : r.label();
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
