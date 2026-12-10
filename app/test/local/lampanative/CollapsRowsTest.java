package local.lampanative;

import java.util.List;
import org.json.JSONObject;

class CollapsRowsTest {
    // Shaped as the embed page's makePlayer call (the fields filtred() reads); the page has newlines inside.
    private static final String SERIES = "<script>\nmakePlayer({\"title\":\"Show\",\"playlist\":{\"seasons\":[\n"
        + "{\"season\":2,\"episodes\":[{\"episode\":\"1\",\"title\":\"S2E1\",\"hls\":\"//v.example/s2e1.m3u8\"}]},\n"
        + "{\"season\":1,\"episodes\":[{\"episode\":\"1\",\"title\":\"One\",\"hls\":\"https://v.example/1.m3u8\",\"dash\":\"https://v.example/1.mpd\","
        + "\"cc\":[{\"name\":\"Русский\",\"url\":\"//v.example/ru.vtt\"}],"
        + "\"audio\":{\"names\":[\"Eng\",\"delete\",\"Дубляж\",\"Дубляж\"],\"order\":[2,0,1]}},\n"
        + "{\"episode\":\"2\",\"title\":\"Two\",\"hls\":\"https://v.example/2.m3u8\",\"dasha\":\"https://v.example/2a.mpd\",\"dash\":\"https://v.example/2.mpd\"},\n"
        + "{\"episode\":\"3\",\"title\":\"No link\"}]}]}});</script>";
    private static final String FILM = "makePlayer({\"title\":\"Movie\",\"qualityByWidth\":{\"1920\":1080,\"1280\":720,\"640\":360},"
        + "\"source\":{\"hls\":\"https://v.example/f.m3u8\",\"dash\":\"https://v.example/f.mpd\"}});";

    void testUrlsAndHeaders() {
        assert CollapsRows.url(CollapsRows.api(61237, "tt1"), false).equals("https://api.nextembed.ws/embed/kp/61237");
        assert CollapsRows.url(CollapsRows.api(0, "tt1"), true).equals("https://api.kinogram.best/embed/imdb/tt1");
        assert CollapsRows.headers().get("Origin").equals("https://api.nextembed.ws") && CollapsRows.headers().get("Referer").equals("https://api.nextembed.ws/");
    }

    void testUnavailable() {
        assert CollapsRows.unavailable(404, "{}") && CollapsRows.unavailable(404, "<p>видео недоступно</p>");
        assert !CollapsRows.unavailable(404, "<p>other</p>") && !CollapsRows.unavailable(500, "{}");
    }

    void testSeasonsSortedAndEpisodeAsked() {
        JSONObject j = CollapsRows.player(SERIES);
        // season 0: the first season (sorted: season 1), its first episode; the stream link gets &vp
        List<Online.Row> r = CollapsRows.rows(j, 0, 0, "Show", false);
        assert r.size() == 2 && r.get(0).title().equals("One") && r.get(0).url().equals("https://v.example/1.m3u8&vp") : r;
        assert r.get(0).quality().equals("360p ~ 720p") && r.get(0).provider().equals("Collaps");
        assert CollapsRows.rows(j, 1, 2, "Show", false).get(0).url().equals("https://v.example/2.m3u8&vp");
        // a "//host" link gets https; the episode with no link is left out
        assert CollapsRows.rows(j, 2, 1, "Show", false).get(0).url().equals("https://v.example/s2e1.m3u8&vp");
        assert CollapsRows.rows(j, 1, 3, "Show", false).isEmpty() && CollapsRows.rows(j, 3, 1, "Show", false).isEmpty();
    }

    void testDashPrefersDashaThenDash() {
        JSONObject j = CollapsRows.player(SERIES);
        assert CollapsRows.rows(j, 1, 2, "Show", true).get(0).url().equals("https://v.example/2a.mpd&vp");
        List<Online.Row> one = CollapsRows.rows(j, 1, 1, "Show", true);
        assert one.get(0).url().equals("https://v.example/1.mpd&vp") && one.get(0).quality().equals("360p ~ 1080p")
            && one.get(0).provider().equals("Collaps (DASH)");
        // no dash: the HLS link
        assert CollapsRows.rows(j, 2, 1, "Show", true).get(0).url().equals("https://v.example/s2e1.m3u8&vp");
    }

    void testSubtitlesOfTheRow() {
        JSONObject j = CollapsRows.player(SERIES);
        List<Online.Track> s = CollapsRows.subtitles(j, "https://v.example/1.m3u8&vp", false);
        assert s.size() == 1 && s.get(0).label().equals("Русский") && s.get(0).url().equals("https://v.example/ru.vtt") : s;
        assert CollapsRows.subtitles(j, "https://v.example/2.m3u8&vp", false).isEmpty();
    }

    void testFilmQualityByWidth() {
        JSONObject j = CollapsRows.player(FILM);
        List<Online.Row> r = CollapsRows.rows(j, 0, 0, "Fallback", false);
        // without DASH the widths above 720 count for nothing
        assert r.size() == 1 && r.get(0).title().equals("Movie") && r.get(0).quality().equals("720p") && r.get(0).url().equals("https://v.example/f.m3u8&vp");
        List<Online.Row> d = CollapsRows.rows(j, 0, 0, "Fallback", true);
        assert d.get(0).quality().equals("1080p") && d.get(0).url().equals("https://v.example/f.mpd&vp");
        assert CollapsRows.rows(CollapsRows.player("makePlayer({\"source\":{\"hls\":\"x\"}});"), 0, 0, "Fallback", false).get(0).title().equals("Fallback");
    }

    // The live page's shape (2026-12-02): a function and an expression inside p2p
    void testLivePageP2p() {
        JSONObject j = CollapsRows.player("<script>makePlayer({ blocked: false , title: \"T\", source: { hls: \"https://v.example/f.m3u8\" },\n"
                + " qualityByWidth: {\"864\":480}, p2p: { geo: [\"DK\"], tracker: function () { if (a) b = false; return 1 },\n longDownload: 300 * 1000 } }\n);</script>");
        assert j != null && j.optString("title").equals("T") && !j.has("p2p");
        assert CollapsRows.rows(j, 0, 0, "x", false).size() == 1;
    }

    void testNothing() {
        assert CollapsRows.player("<html>no player</html>") == null && CollapsRows.player("") == null;
        assert CollapsRows.rows(null, 1, 1, "x", false).isEmpty();
    }

    // Deviation from online_mod.js (the owner's call, 2026-12-10): audio.names by audio.order (none: 1000), "delete" dropped,
    // a name twice once; each is a voice row whose audio entry carries the raw names and its index in them.
    void testAudioNamesAreVoices() {
        JSONObject j = CollapsRows.player(SERIES);
        List<Online.Row> r = CollapsRows.rows(j, 1, 1, "Show", false);
        assert r.size() == 2 && r.get(0).voice().equals("Дубляж") && r.get(1).voice().equals("Eng") : r;
        assert r.get(0).audio().equals("{\"names\":[\"Eng\",\"delete\",\"Дубляж\",\"Дубляж\"],\"pick\":2}") : r.get(0).audio();
        assert r.get(1).audio().endsWith("\"pick\":0}") && r.get(0).url().equals(r.get(1).url());
        assert CollapsRows.rows(j, 1, 2, "Show", false).size() == 1 && CollapsRows.rows(j, 1, 2, "Show", false).get(0).voice().isEmpty();
        assert CollapsRows.rows(CollapsRows.player(FILM), 0, 0, "x", false).get(0).audio().isEmpty();
    }
}
