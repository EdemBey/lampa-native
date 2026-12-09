package local.lampanative;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

class TurboRowsTest {
    private static String marker(char c) {
        return "//" + Base64.getEncoder().encodeToString((c + "/" + c + "/" + c).getBytes(StandardCharsets.UTF_8));
    }

    // Junk, then base64 of the config with the markers spliced in: decode gives the config back.
    void testDecodeSplicedPage() throws Exception {
        String cfg = "{\"lang\":\"en\",\"file\":[{\"title\":\"Season 1\",\"folder\":[{\"title\":\"(RU) DUB\","
            + "\"file\":\"[720p]https://cdn-x.obrut.show/stream/a,[Auto]https://cdn-x.obrut.show/stream/b\"}]}]}";
        String b64 = Base64.getEncoder().encodeToString(cfg.getBytes(StandardCharsets.UTF_8));
        String spliced = b64.substring(0, 20) + marker('t') + b64.substring(20, 50) + marker('b')
            + b64.substring(50, 90) + marker('r') + b64.substring(90);
        String html = "<script>new Player(\"H2wqmz4r3rISXWjHIMxh9cH89lMKhZJJBemTlYNNruYYezRhPCl3UceA9oDXGZAjxfZXFJKd5"
            + spliced + "\");</script>";
        assert TurboRows.decode(html).similar(new JSONObject(cfg));
    }

    void testDecodeWithoutPlaylist() {
        assert TurboRows.decode("<html>verify</html>") == null;
    }

    // "auto" first, then the qualities highest first, a label without a number last.
    void testRowsQualitiesDescending() {
        JSONArray file = new JSONArray(List.of(new JSONObject().put("title", "Voice A").put("file",
            "[480p]https://a.obrut.show/1,[1080p]https://a.obrut.show/2,[hd]https://a.obrut.show/5,"
            + "[Auto]https://a.obrut.show/3,[720]https://a.obrut.show/4")));
        List<Online.Row> rows = TurboRows.rows(file, "https://obrut.show/e", "t", 1, 1);
        assert rows.size() == 5 : rows.size();
        assert List.of("Auto", "1080p", "720p", "480p", "hd").equals(rows.stream().map(Online.Row::quality).toList())
            : rows.stream().map(Online.Row::quality).toList();
    }

    // The episode is the number in its title (turbo's episodeNum), not its place in the list.
    void testEpisodeByTitleNumber() {
        JSONArray file = new JSONArray("[{\"title\":\"Season 1\",\"folder\":["
            + "{\"title\":\"Episode 3\",\"folder\":[{\"title\":\"A\",\"file\":\"[720]https://a.obrut.show/3\"}]},"
            + "{\"title\":\"Episode 4\",\"folder\":[{\"title\":\"A\",\"file\":\"[720]https://a.obrut.show/4\"}]},"
            + "{\"title\":\"Bonus\",\"folder\":[{\"title\":\"A\",\"file\":\"[720]https://a.obrut.show/3b\"}]}]}]");
        assert TurboRows.rows(file, "e", "t", 1, 4).get(0).url().endsWith("/4");
        assert TurboRows.rows(file, "e", "t", 1, 3).get(0).url().endsWith("/3"); // the first with that number
        assert TurboRows.rows(file, "e", "t", 1, 1).isEmpty(); // none has it
        assert TurboRows.rows(file, "e", "t", 0, 0).get(0).url().endsWith("/3"); // a film asked of a series: the first
        assert TurboRows.episodeNum(new JSONObject().put("title", "Bonus"), 2) == 3;
        // the seasons' span the plugin's seasonSpan gives hashOf: [min, max] of the numbers ("Bonus" is its place, 3)
        assert TurboRows.series(file) && java.util.Arrays.deepEquals(TurboRows.span(file), new int[][] {{3, 4}});
        assert !TurboRows.series(new JSONArray("[{\"title\":\"A\",\"file\":\"[720]https://a.obrut.show/f\"}]"));
    }

    void testHosts() {
        assert TurboRows.cdn("lucky.z.superdupercdn.com") && TurboRows.cdn("superdupercdn.com");
        assert !TurboRows.cdn("superdupercdn.com.evil.com") && !TurboRows.cdn("evilsuperdupercdn.com");
        assert TurboRows.obrut("cdn-x.obrut.show") && TurboRows.obrut("obrut.show");
        assert !TurboRows.obrut("obrut.show.evil.com") && !TurboRows.obrut("xobrut.show");
    }

    void testTrustedEmbed() {
        assert TurboRows.trusted("https://obrut.show/embed/x");
        assert !TurboRows.trusted("http://obrut.show/embed/x");
        assert !TurboRows.trusted("https://obrut.show.evil.com/embed/x");
        assert !TurboRows.trusted("https://evil.com/");
        assert !TurboRows.trusted("not a url");
    }

    private static List<Online.Row> twoVoices() {
        JSONArray file = new JSONArray(List.of(
            new JSONObject().put("title", "Dub").put("file", "[480p]https://a.obrut.show/d4,[1080p]https://a.obrut.show/d10,[Auto]https://a.obrut.show/da"),
            new JSONObject().put("title", "Orig").put("file", "[720p]https://a.obrut.show/o7")));
        return TurboRows.rows(file, "https://obrut.show/e", "t", 1, 1);
    }

    // dddVoiceovers(): auto (else the best quality) is a voice's stream, the voice holding u is selected.
    void testVoiceovers() {
        List<Online.Row> rows = twoVoices();
        assert TurboRows.voices(rows) == 2;
        JSONArray v = new JSONObject(TurboRows.voiceovers(rows, "https://a.obrut.show/o7", x -> "P:" + x)).getJSONArray("voiceovers");
        assert v.length() == 2 && !v.getJSONObject(0).getBoolean("selected") && v.getJSONObject(1).getBoolean("selected") : v;
        assert v.getJSONObject(0).getString("url").equals("P:https://a.obrut.show/da");
        assert v.getJSONObject(0).getJSONArray("qualities").getJSONObject(0).getString("name").equals("1080p");
        assert v.getJSONObject(1).getString("url").equals("P:https://a.obrut.show/o7"); // no auto: the best quality
        JSONArray none = new JSONObject(TurboRows.voiceovers(rows, "unknown", x -> x)).getJSONArray("voiceovers");
        assert none.getJSONObject(0).getBoolean("selected");
    }

    // Two voices of one name (Goliath S3 "TVShows", English and Russian) stay two voices, each with its own qualities.
    void testSameNamedVoices() {
        JSONArray file = new JSONArray(List.of(
            new JSONObject().put("title", "TVShows").put("file", "[720p]https://a.obrut.show/en"),
            new JSONObject().put("title", "TVShows").put("file", "[720p]https://a.obrut.show/ru")));
        List<Online.Row> rows = TurboRows.rows(file, "https://obrut.show/e", "t", 1, 1);
        assert TurboRows.voices(rows) == 2 && rows.get(0).voice().equals("TVShows") && rows.get(1).voice().equals("TVShows 2") : rows;
        JSONArray v = new JSONObject(TurboRows.voiceovers(rows, "https://a.obrut.show/ru", x -> x)).getJSONArray("voiceovers");
        assert v.length() == 2 && v.getJSONObject(1).getBoolean("selected") && v.getJSONObject(1).getString("url").endsWith("/ru") : v;
    }

    // proxyPlaylist() without the CDN hop: relative lines and URI="" attributes become absolute.
    void testAbsolute() {
        String out = TurboRows.absolute("#EXTM3U\n#EXT-X-MEDIA:URI=\"a/b.m3u8\"\n#EXTINF:6,\nseg1.ts\nhttps://x.test/s2.ts\n",
            "https://lucky.z.superdupercdn.com/p/q/hls.m3u8?t=1");
        assert out.equals("#EXTM3U\n#EXT-X-MEDIA:URI=\"https://lucky.z.superdupercdn.com/p/q/a/b.m3u8\"\n#EXTINF:6,\n"
            + "https://lucky.z.superdupercdn.com/p/q/seg1.ts\nhttps://x.test/s2.ts\n") : out;
    }

    // The other qualities sit beside the resolved one, on the same audio track.
    void testDerived() {
        assert TurboRows.derived("https://e.test/p/q/hls-v1-a3.m3u8?t=1/2", 720).equals("https://e.test/p/q/720.mp4:hls:manifest-v1-a3.m3u8");
        assert TurboRows.derived("https://e.test/p/q/hls.m3u8", 480).equals("https://e.test/p/q/480.mp4:hls:manifest.m3u8");
    }

    private static JSONArray series() {
        return new JSONArray("[{\"title\":\"Season 1\",\"folder\":["
            + "{\"title\":\"Episode 1\",\"folder\":[{\"title\":\"A\",\"file\":\"[720]https://a.obrut.show/1a\"},{\"title\":\"B\",\"file\":\"[720]https://a.obrut.show/1b\"}]},"
            + "{\"title\":\"Episode 2\",\"folder\":[{\"title\":\"A\",\"file\":\"[720]https://a.obrut.show/2a\"}]}]}]");
    }

    // A series row carries its place (from 0) for /turbo/voiceovers; a film's row none.
    void testRowPlace() {
        List<Online.Row> rows = TurboRows.rows(series(), "e", "t", 1, 2);
        assert rows.size() == 1 && rows.get(0).size().equals("0:1") : rows;
        assert java.util.Arrays.equals(TurboRows.place("0:1"), new int[] {0, 1});
        assert TurboRows.place("") == null && TurboRows.place("x:1") == null;
        assert TurboRows.rows(new JSONArray("[{\"title\":\"A\",\"file\":\"[720]https://a.obrut.show/f\"}]"), "e", "t", 0, 0).get(0).size().isEmpty();
    }

    // The request's own s and ep (or the link u) name the episode, no memory of an earlier find needed.
    void testEpisodeFromRequest() {
        assert TurboRows.episodeVoices(series(), 0, 0).length() == 2;
        assert TurboRows.episodeVoices(series(), 0, 2) == null && TurboRows.episodeVoices(series(), 1, 0) == null;
        assert TurboRows.episodeVoices(series(), -1, 0) == null;
        assert TurboRows.episodeOf(series(), "https://a.obrut.show/2a").length() == 1;
        assert TurboRows.episodeOf(series(), "https://a.obrut.show/nope") == null && TurboRows.episodeOf(series(), "") == null;
        List<Online.Row> rows = TurboRows.voiceRows(TurboRows.episodeVoices(series(), 0, 0), "e", "t", "0:0");
        assert TurboRows.voices(rows) == 2;
    }

    // The owner's link: by the Kinopoisk id, else the IMDb id; nothing without a setting or an id.
    void testOwnEmbed() {
        assert TurboRows.ownEmbed("148624aa", "4YjM", 6712328, "tt1").equals("https://148624aa.obrut.show/embed/4YjM/kinopoisk/6712328");
        assert TurboRows.ownEmbed("https://148624aa.obrut.show/", "4YjM", 0, "tt0944947")
            .equals("https://148624aa.obrut.show/embed/4YjM/imdb/tt0944947");
        assert TurboRows.ownEmbed("148624aa", "", 6712328, null).isEmpty();
        assert TurboRows.ownEmbed("148624aa", "4YjM", 0, "").isEmpty();
        assert TurboRows.trusted(TurboRows.ownEmbed("148624aa", "4YjM", 1, null));
    }

    // A kinobox Turbo iframe fills the user's fields: host and id out, null when the url is not that shape.
    void testOwnParts() {
        String[] q = TurboRows.ownParts("https://92d73433.obrut.show/embed/MjM/content/1gDO4ETM");
        assert q != null && q[0].equals("92d73433.obrut.show") && q[1].equals("MjM");
        // what ownParts saved opens the same obrut link
        assert TurboRows.ownEmbed(q[0], q[1], 6712328, null).equals("https://92d73433.obrut.show/embed/MjM/kinopoisk/6712328");
        assert TurboRows.ownParts("https://cdn-x.superdupercdn.com/stream/a") == null;
        assert TurboRows.ownParts("") == null;
    }

    // turbo.test.mjs: masterPlaylist, cdnProxyUrl, proxyPlaylist; slim() as /turbo/playlist answers.
    void testOwnServerPlaylists() throws Exception {
        String b = "https://lucky.z.superdupercdn.com/tvseries/abc/sig:2026/";
        java.util.List<TurboRows.Track> tracks = java.util.List.of(new TurboRows.Track(1, "TVShows"), new TurboRows.Track(3, "Original \"x\""));
        String master = String.join("\n",
            "#EXTM3U",
            "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aud\",NAME=\"TVShows\",DEFAULT=NO,AUTOSELECT=YES,URI=\"" + b + "240.mp4:hls:manifest-v1-a1.m3u8\"",
            "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aud\",NAME=\"Original  x\",DEFAULT=YES,AUTOSELECT=YES,URI=\"" + b + "240.mp4:hls:manifest-v1-a3.m3u8\"",
            "#EXT-X-STREAM-INF:BANDWIDTH=2892000,RESOLUTION=1280x720,AUDIO=\"aud\"",
            b + "720.mp4:hls:manifest-v1.m3u8",
            "#EXT-X-STREAM-INF:BANDWIDTH=5592000,RESOLUTION=1920x1080,AUDIO=\"aud\"",
            b + "1080.mp4:hls:manifest-v1.m3u8") + "\n";
        assert TurboRows.masterPlaylist(b, tracks, 3, new int[] {1080, 720}, 240).equals(master);
        assert TurboRows.masterPlaylist(b, tracks, 3, new int[] {720, 999, 1080}, 240).equals(master) : "unknown quality skipped";

        String pl = "https://lucky.z.superdupercdn.com/t/h/s:1/hls-v1-a3.m3u8";
        String pb = "https://helper.example";
        String via = pb + "/turbo/cdn/lucky.z.superdupercdn.com/t/h/s:1/";
        assert TurboRows.cdnProxyUrl(pl + "?x=1", pb).equals(via + "hls-v1-a3.m3u8?x=1");
        assert TurboRows.proxyPlaylist("#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:4,\n./seg1.ts\nhttps://other.example/x.m3u8\n"
            + "https://lucky.z.superdupercdn.com/t/h/s:1/seg2.ts\n", pl, pb)
            .equals("#EXTM3U\n#EXT-X-MAP:URI=\"" + via + "init.mp4\"\n#EXTINF:4,\n" + via + "seg1.ts\nhttps://other.example/x.m3u8\n" + via + "seg2.ts\n");
        assert TurboRows.proxyPlaylist("1080.mp4:hls:manifest-v1-a3.m3u8?t=1\n", pl, pb).equals(via + "1080.mp4:hls:manifest-v1-a3.m3u8?t=1\n");

        JSONArray slim = TurboRows.slim(new JSONArray("[{\"title\":\"S1\",\"poster\":\"x\",\"folder\":[{\"title\":\"E1\",\"t1\":\"a\",\"file\":\"[720p]u\",\"id\":7}]}]"));
        assert slim.getJSONObject(0).length() == 2 && slim.getJSONObject(0).getString("title").equals("S1");
        JSONObject e = slim.getJSONObject(0).getJSONArray("folder").getJSONObject(0);
        assert e.length() == 3 && e.getString("t1").equals("a") && e.getString("file").equals("[720p]u");
    }
}
