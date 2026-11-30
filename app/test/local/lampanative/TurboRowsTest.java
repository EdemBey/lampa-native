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
}
