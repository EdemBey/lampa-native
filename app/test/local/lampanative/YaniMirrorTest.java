package local.lampanative;

import java.util.Random;
import org.json.JSONArray;
import org.json.JSONObject;

/** Expected values come from plugin/yummyani.js's MIRROR-PURE block run in node; naruto's record file exists in the live mirror. */
class YaniMirrorTest {
    void testShards() {
        assert YaniMirror.fnv("naruto") == 1644739480L : YaniMirror.fnv("naruto");
        assert YaniMirror.recordFile("naruto").equals("a/408.json");
        assert YaniMirror.recordFile("one-piece-tv").equals("a/469.json");
        assert YaniMirror.recordFile("Ван-Пис-1").equals("a/315.json");
        assert YaniMirror.recordFile("x").equals("a/135.json");
        assert YaniMirror.recsFile(54321).equals("r/049.json");
        assert YaniMirror.indexFile("kp", 123457).equals("i/kp/57.json");
        assert YaniMirror.indexFile("sh", 5).equals("i/sh/05.json");
        assert YaniMirror.normTitle("Ёж Наруто! ナルト 1").equals("ежнарутоナルト1");
        assert YaniMirror.searchFile(YaniMirror.normTitle("Ёж Наруто")).equals("s/04350436043d.json");
        assert YaniMirror.searchFile("ab").isEmpty();
        assert YaniMirror.listFile("status=ongoing&sort=views&sort_forward=false").equals("l/status-ongoing-sort-views-sort_forward-false.json");
    }

    void testPlan() {
        YaniMirror.Plan p = YaniMirror.plan("/anime?limit=20&offset=40&status=ongoing&sort=views&sort_forward=false");
        assert p.kind().equals("list") && p.limit() == 20 && p.offset() == 40 && p.file().equals("l/status-ongoing-sort-views-sort_forward-false.json");
        p = YaniMirror.plan("/anime?limit=1&sort=random");
        assert p.kind().equals("random") && p.file().equals("random.json") && p.limit() == 1;
        p = YaniMirror.plan("/anime?kp_ids=77&limit=1");
        assert p.kind().equals("index") && p.file().equals("i/kp/77.json") && p.key().equals("77");
        assert YaniMirror.plan("/anime?shikimori_ids=20").file().equals("i/sh/20.json");
        p = YaniMirror.plan("/anime/naruto?need_videos=false");
        assert p.kind().equals("record") && p.file().equals("a/408.json") && p.key().equals("naruto");
        p = YaniMirror.plan("/anime/123/recommendations?from_ai=true");
        assert p.kind().equals("recs") && p.file().equals("r/123.json") && p.ai();
        p = YaniMirror.plan("/search?q=%D0%9D%D0%B0%D1%80%D1%83%D1%82%D0%BE+x&limit=5");
        assert p.kind().equals("search") && p.file().equals("s/043d04300440.json") && p.key().equals("нарутоx") && p.limit() == 5;
        assert YaniMirror.plan("/feed").file().equals("feed.json");
        assert YaniMirror.plan("/anime/naruto/videos") == null;
        assert YaniMirror.plan("/anime/12?need_videos=false") == null; // a numeric id is not a url
        assert YaniMirror.plan("/anime?kp_ids=1,2") == null;
        assert YaniMirror.plan("/anime?limit=5") == null;
        assert YaniMirror.plan("/search?q=ab") == null;
    }

    void testAnswer() throws Exception {
        long now = 1_800_000_000L;
        Random rnd = new Random(1);
        String file = "{\"a\":{\"_t\":" + (now - 100) + ",\"anime_status\":{\"alias\":\"ongoing\"}},\"b\":{\"_t\":" + (now - 200000) + ",\"anime_status\":{\"alias\":\"ongoing\"}},"
            + "\"c\":{\"_t\":" + (now - 100000) + ",\"anime_status\":{\"alias\":\"released\"}}}";
        assert YaniMirror.answer(YaniMirror.plan("/anime/a?need_videos=false"), file, now, rnd) != null;
        assert YaniMirror.answer(YaniMirror.plan("/anime/b?need_videos=false"), file, now, rnd) == null; // airing and stale
        assert YaniMirror.answer(YaniMirror.plan("/anime/c?need_videos=false"), file, now, rnd) != null;
        assert YaniMirror.answer(YaniMirror.plan("/anime/zz?need_videos=false"), file, now, rnd) == null;
        // a list: the head only, an empty or short answer falls through; recommendations answer even when empty
        String l = "[1,2,3]";
        assert new JSONArray(YaniMirror.answer(YaniMirror.plan("/anime?limit=2&offset=1&sort=top"), l, now, rnd)).length() == 2;
        assert YaniMirror.answer(YaniMirror.plan("/anime?limit=2&offset=2&sort=top"), l, now, rnd) == null;
        assert YaniMirror.answer(YaniMirror.plan("/anime/5/recommendations?from_ai=false"), "{\"5\":{\"ai\":[1],\"users\":[]}}", now, rnd).equals("[]");
        assert YaniMirror.answer(YaniMirror.plan("/anime/6/recommendations?from_ai=false"), "{\"5\":{}}", now, rnd) == null;
        assert YaniMirror.answer(YaniMirror.plan("/anime?limit=2&sort=random"), "[1,2,3]", now, rnd).length() == 5;
        String s = "[[\"naruto\",2002,\"tv\",\"Наруто\",\"наруто\"],[\"x\",1,\"ova\",\"Y\",\"нет\"]]";
        JSONObject o = new JSONArray(YaniMirror.answer(YaniMirror.plan("/search?q=%D0%9D%D0%B0%D1%80%D1%83&limit=5"), s, now, rnd)).getJSONObject(0);
        assert o.getString("anime_url").equals("naruto") && o.getJSONObject("type").getString("alias").equals("tv");
        assert YaniMirror.indexUrl(YaniMirror.plan("/anime?kp_ids=77"), "{\"77\":\"naruto\"}").equals("naruto");
        assert YaniMirror.indexUrl(YaniMirror.plan("/anime?kp_ids=78"), "{\"77\":\"naruto\"}") == null;
        assert YaniMirror.manifestFresh("{\"generatedAt\":" + (now - 86400) + "}", now);
        assert !YaniMirror.manifestFresh("{\"generatedAt\":" + (now - 15 * 86400) + "}", now);
        assert !YaniMirror.manifestFresh("", now);
    }
}
