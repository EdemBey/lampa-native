package local.lampanative;

import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;

// alloha-sign.test.mjs (skipsOf), the host rules and the bnsi reading.
class AllohaApiTest {
    private static Map<String, String> q(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    void testSkipsOf() {
        assert Json.write(AllohaSign.skipsOf("0-0,1345-1441")).equals("{\"intro\":[],\"credits\":[{\"start_ms\":1345000,\"end_ms\":1441000}]}");
        assert Json.write(AllohaSign.skipsOf("64-153,1338-1377")).equals(
            "{\"intro\":[{\"start_ms\":64000,\"end_ms\":153000}],\"credits\":[{\"start_ms\":1338000,\"end_ms\":1377000}]}");
        for (String none : new String[] {null, "", "junk"}) {
            assert Json.write(AllohaSign.skipsOf(none)).equals("{\"intro\":[],\"credits\":[]}") : none;
        }
    }

    void testIframeAndSubtitleHostRules() {
        assert AllohaApi.isAllowedIframe("https://lutheran-as.stravers.live/?token=t");
        assert !AllohaApi.isAllowedIframe("http://x.stravers.live/") && !AllohaApi.isAllowedIframe("https://stravers.live.evil.com/");
        assert !AllohaApi.isAllowedIframe(null) && !AllohaApi.isAllowedIframe("junk");
        assert AllohaApi.isSubtitleHost("https://cdn.userplay.live/a.vtt");
        assert !AllohaApi.isSubtitleHost("https://cdn.userplay.live:8443/a.vtt") && !AllohaApi.isSubtitleHost("https://evil.com/a.vtt");
    }

    void testBnsiReading() {
        var s = AllohaApi.sources(new JSONArray("[{\"label\":\"Dub\",\"audioId\":2,\"default\":true,\"quality\":{\"360\":\"u1 or u2\",\"720\":\"\"}},"
            + "{\"label\":\"\",\"quality\":{}},{\"quality\":{\"1080\":\"v\"}}]"));
        assert s.size() == 2 && s.get(0).label().equals("Dub") && s.get(0).audioId().equals("2") && s.get(0).isDefault();
        assert s.get(0).qualities().equals(q("360", "u1")) : s.get(0).qualities();
        assert s.get(1).label() == null && s.get(1).audioId() == null && !s.get(1).isDefault();
        var t = AllohaApi.subtitles(new JSONArray("[{\"label\":\"Ru\",\"src\":\"https://s\",\"default\":1},{\"label\":\"x\"},null]"));
        assert t.size() == 1 && t.get(0).isDefault() && t.get(0).src().equals("https://s");
    }

    void testSearchByIds() {
        assert AllohaApi.query(4300, "tt123").equals("kinopoisk=4300") && AllohaApi.query(0, "tt123").equals("imdb=tt123");
        assert AllohaApi.query(0, "").isEmpty() && AllohaApi.query(0, null).isEmpty();
        assert AllohaApi.again(4300, "tt123").equals("imdb=tt123");
        assert AllohaApi.again(4300, "").isEmpty() && AllohaApi.again(0, "tt123").isEmpty() && AllohaApi.again(4300, "4300").isEmpty();
        assert AllohaApi.hasPlayer("{\"data\":[{\"type\":\"Other\",\"iframeUrl\":\"u\"},{\"type\":\"Alloha\",\"iframeUrl\":\"u\"}]}");
        assert !AllohaApi.hasPlayer("{\"data\":[{\"type\":\"Alloha\",\"iframeUrl\":\"\"}]}") && !AllohaApi.hasPlayer("{}")
            && !AllohaApi.hasPlayer("junk");
    }
}
