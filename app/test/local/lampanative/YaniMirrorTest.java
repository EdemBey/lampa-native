package local.lampanative;

import java.util.Random;
import org.json.JSONArray;
import org.json.JSONObject;

/** Expected values come from plugin/yummyani.js's MIRROR-PURE block run in node; the files named exist in the live mirror. */
class YaniMirrorTest {
    void testShards() {
        assert YaniMirror.fnv("naruto") == 1644739480L : YaniMirror.fnv("naruto");
        assert YaniMirror.fnv("naruto-2023") == 3570391106L;
        assert YaniMirror.recordFile("naruto").equals("a/408.json");
        assert YaniMirror.recordFile("naruto-2023").equals("a/066.json");
        assert YaniMirror.recordFile("one-piece-tv").equals("a/469.json");
        assert YaniMirror.recordFile("Ван-Пис-1").equals("a/315.json");
        assert YaniMirror.recordFile("x").equals("a/135.json");
        assert YaniMirror.recsFile(54321).equals("r/0049.json");
        assert YaniMirror.recsFile(11115).equals("r/0875.json");
        assert YaniMirror.videosFile(54321).equals("v/0049.json");
        assert YaniMirror.videosFile(11115).equals("v/0875.json");
        assert YaniMirror.indexFile("kp", 123457).equals("i/kp/57.json");
        assert YaniMirror.indexFile("sh", 5).equals("i/sh/05.json");
        assert YaniMirror.indexFile("id", 123457).equals("i/id/57.json");
        assert YaniMirror.normTitle("Ёж Наруто! ナルト 1").equals("ежнарутоナルト1");
        assert YaniMirror.searchFile(YaniMirror.normTitle("Ёж Наруто")).equals("s/04350436043d.json");
        assert YaniMirror.searchFile("ab").isEmpty();
        assert YaniMirror.listFile("status=ongoing&sort=views&sort_forward=false", 0).equals("l/status-ongoing-sort-views-sort_forward-false.0.json");
        assert YaniMirror.listFile("a=b&c", 250).equals("l/a-b-c.2.json");
        assert YaniMirror.listFile("x", 99).equals("l/x.0.json");
    }

    void testPlan() {
        YaniMirror.Plan p = YaniMirror.plan("/anime?limit=20&offset=40&status=ongoing&sort=views&sort_forward=false");
        assert p.kind().equals("list") && p.limit() == 20 && p.offset() == 40 && p.file().equals("l/status-ongoing-sort-views-sort_forward-false.0.json");
        p = YaniMirror.plan("/anime?limit=20&sort=top&sort_forward=true");
        assert p.file().equals("l/sort-top-sort_forward-true.0.json") && p.offset() == 0;
        assert YaniMirror.plan("/anime?limit=20&offset=80&sort=top&sort_forward=true").file().equals("l/sort-top-sort_forward-true.0.json");
        assert YaniMirror.plan("/anime?limit=20&offset=100&sort=top&sort_forward=true").file().equals("l/sort-top-sort_forward-true.1.json");
        assert YaniMirror.plan("/anime?limit=20&offset=120&sort=top&sort_forward=true").file().equals("l/sort-top-sort_forward-true.1.json");
        p = YaniMirror.plan("/anime?limit=1&sort=random");
        assert p.kind().equals("random") && p.file().equals("random.json") && p.limit() == 1;
        p = YaniMirror.plan("/anime?kp_ids=77&limit=1");
        assert p.kind().equals("index") && p.file().equals("i/kp/77.json") && p.key().equals("77") && !p.one();
        assert YaniMirror.plan("/anime?shikimori_ids=20").file().equals("i/sh/20.json");
        assert YaniMirror.plan("/anime?mal_ids=1535").file().equals("i/mal/35.json");
        p = YaniMirror.plan("/anime/naruto-2023?need_videos=false");
        assert p.kind().equals("record") && p.file().equals("a/066.json") && p.key().equals("naruto-2023");
        p = YaniMirror.plan("/anime/11115?need_videos=false"); // a numeric id: the index of ids, then the record
        assert p.kind().equals("index") && p.file().equals("i/id/15.json") && p.key().equals("11115") && p.one();
        p = YaniMirror.plan("/anime/11115/recommendations?from_ai=true");
        assert p.kind().equals("recs") && p.file().equals("r/0875.json") && p.ai();
        assert !YaniMirror.plan("/anime/11115/recommendations?from_ai=false").ai();
        p = YaniMirror.plan("/anime/11115/videos");
        assert p.kind().equals("videos") && p.file().equals("v/0875.json") && p.key().equals("11115");
        p = YaniMirror.plan("/search?q=%D0%BD%D0%B0%D1%80%D1%83%D1%82%D0%BE");
        assert p.kind().equals("search") && p.file().equals("s/043d04300440.json") && p.key().equals("наруто") && p.limit() == 10;
        p = YaniMirror.plan("/search?q=%D0%9D%D0%B0%D1%80%D1%83%D1%82%D0%BE+x&limit=5");
        assert p.file().equals("s/043d04300440.json") && p.key().equals("нарутоx") && p.limit() == 5;
        assert YaniMirror.plan("/feed").file().equals("feed.json");
        assert YaniMirror.plan("/anime/naruto/videos") == null;
        assert YaniMirror.plan("/anime?kp_ids=1,2") == null;
        assert YaniMirror.plan("/anime?limit=5") == null;
        assert YaniMirror.plan("/search?q=ab") == null;
    }

    void testAnswer() throws Exception {
        Random rnd = new Random(1);
        String file = "{\"a\":{\"title\":\"A\"}}";
        assert YaniMirror.answer(YaniMirror.plan("/anime/a?need_videos=false"), file, rnd).equals("{\"title\":\"A\"}");
        assert YaniMirror.answer(YaniMirror.plan("/anime/zz?need_videos=false"), file, rnd) == null;
        // a list file holds 100 rows: offset 120 reads from its row 20
        String l = "[1,2,3]";
        assert new JSONArray(YaniMirror.answer(YaniMirror.plan("/anime?limit=2&offset=1&sort=top"), l, rnd)).length() == 2;
        assert YaniMirror.answer(YaniMirror.plan("/anime?limit=2&offset=102&sort=top"), l, rnd).equals("[3]");
        assert YaniMirror.answer(YaniMirror.plan("/anime?limit=2&offset=140&sort=top"), l, rnd).equals("[]");
        assert YaniMirror.answer(YaniMirror.plan("/anime/5/recommendations?from_ai=false"), "{\"5\":{\"ai\":[1],\"users\":[]}}", rnd).equals("[]");
        assert YaniMirror.answer(YaniMirror.plan("/anime/5/recommendations?from_ai=true"), "{\"5\":{\"ai\":[1],\"users\":[]}}", rnd).equals("[1]");
        assert YaniMirror.answer(YaniMirror.plan("/anime/6/recommendations?from_ai=false"), "{\"5\":{}}", rnd) == null;
        assert YaniMirror.answer(YaniMirror.plan("/anime/5/videos"), "{\"5\":{\"v\":[{\"number\":\"1\"}],\"_t\":1}}", rnd).equals("[{\"number\":\"1\"}]");
        assert YaniMirror.answer(YaniMirror.plan("/anime/6/videos"), "{\"5\":{\"v\":[]}}", rnd) == null;
        assert YaniMirror.answer(YaniMirror.plan("/feed"), "{\"top_carousel\":{\"year\":26}}", rnd).equals("{\"top_carousel\":{\"year\":26}}");
        assert YaniMirror.answer(YaniMirror.plan("/feed"), "{}", rnd) == null;
        assert YaniMirror.answer(YaniMirror.plan("/anime?limit=2&sort=random"), "[1,2,3]", rnd).length() == 5;
        String s = "[[\"naruto\",2002,\"tv\",\"Наруто\",\"наруто\"],[\"x\",1,\"ova\",\"Y\",\"нет\"]]";
        JSONObject o = new JSONArray(YaniMirror.answer(YaniMirror.plan("/search?q=%D0%9D%D0%B0%D1%80%D1%83&limit=5"), s, rnd)).getJSONObject(0);
        assert o.getString("anime_url").equals("naruto") && o.getJSONObject("type").getString("alias").equals("tv");
        assert YaniMirror.answer(YaniMirror.plan("/search?q=%D0%9D%D0%B0%D1%80%D1%83&limit=5"), "[]", rnd).equals("[]");
        assert YaniMirror.indexUrl(YaniMirror.plan("/anime?kp_ids=77"), "{\"77\":\"naruto\"}").equals("naruto");
        assert YaniMirror.indexUrl(YaniMirror.plan("/anime?kp_ids=78"), "{\"77\":\"naruto\"}") == null;
        assert YaniMirror.answer(YaniMirror.plan("/feed"), "not json", rnd) == null; // a broken file is a miss
    }

    void testEmpty() {
        assert YaniMirror.empty(YaniMirror.plan("/anime/a?need_videos=false")).equals("null");
        assert YaniMirror.empty(YaniMirror.plan("/anime/11115?need_videos=false")).equals("null");
        assert YaniMirror.empty(YaniMirror.plan("/anime?kp_ids=77")).equals("[]");
        assert YaniMirror.empty(YaniMirror.plan("/anime?limit=20&sort=top")).equals("[]");
        assert YaniMirror.empty(YaniMirror.plan("/anime/11115/videos")).equals("[]");
        assert YaniMirror.empty(YaniMirror.plan("/feed")).equals("{}");
    }
}
