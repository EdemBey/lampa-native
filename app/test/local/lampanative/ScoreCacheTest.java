package local.lampanative;

import java.util.HashMap;
import java.util.Map;

class ScoreCacheTest {
    void testRoundTripDropsOldAndKeepsNewest() {
        Map<String, ScoreCache.Entry> m = new HashMap<>();
        m.put("tv_1", new ScoreCache.Entry(1000, 7.5, 1));
        m.put("old", new ScoreCache.Entry(1, 5, 0));
        m.put("tv_2", new ScoreCache.Entry(2000, 8, 0));
        Map<String, ScoreCache.Entry> back = ScoreCache.parse(ScoreCache.json(m), 1500, 1000, 1);
        assert back.keySet().equals(java.util.Set.of("tv_2")) : back; // old by ttl, tv_1 by max
        assert ScoreCache.parse(ScoreCache.json(m), 1500, 10_000, 10).get("tv_1").a() == 7.5;
        assert ScoreCache.parse("nonsense", 1, 1, 1).isEmpty();
    }

    void testKinopoiskIdRidesAlongAndOldRowsStayReadable() {
        Map<String, ScoreCache.Entry> m = new java.util.HashMap<>();
        m.put("tv_1", new ScoreCache.Entry(1000, 7.5, 1, 4321));
        m.put("tv_2", new ScoreCache.Entry(1000, 8, 0));
        String json = ScoreCache.json(m);
        assert ScoreCache.parse(json, 1500, 10_000, 10).get("tv_1").kp() == 4321;
        assert ScoreCache.parse(json, 1500, 10_000, 10).get("tv_2").kp() == 0;
        assert ScoreCache.parse("{\"x\":[1000,6.5,7.5]}", 1500, 10_000, 10).get("x").b() == 7.5; // written before the id
        assert !json.contains("[1000,8,0,"); // a row without an id keeps its three items
    }

    void testEncodeAndText() {
        assert "a%20b%26c".equals(ScoreCache.enc("a b&c"));
        assert "".equals(ScoreCache.text(0)) && "8.4".equals(ScoreCache.text(8.42)) && "7.0".equals(ScoreCache.text(7));
    }
}
