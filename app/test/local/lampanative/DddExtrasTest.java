package local.lampanative;

import java.util.List;
import java.util.Map;

class DddExtrasTest {
    private static Online.Track t(String l, String u) {
        return new Online.Track(l, u);
    }

    void testPlayersDddFirstThenTheOthersOnce() {
        assert DddExtras.players(List.of("vimu", DddExtras.DDD, "vlc", "vimu", DddExtras.PLUS))
            .equals(List.of(DddExtras.PLUS, DddExtras.DDD, "vimu", "vlc"));
        assert DddExtras.players(List.of()).isEmpty();
        assert DddExtras.ddd(DddExtras.PLUS) && DddExtras.ddd(DddExtras.DDD) && !DddExtras.ddd("vimu");
    }

    void testListOfTwoQualities() {
        String j = DddExtras.qualityJson(List.of(t("1080p", "https://a/1"), t("720p", "//a/2")), "https://a/1");
        String plain = j.replace("\\/", "/"); // Android's org.json escapes slashes, the host's doesn't
        assert plain.equals("[{\"name\":\"1080p\",\"url\":\"https://a/1\"},{\"name\":\"720p\",\"url\":\"https://a/2\"}]") : j;
    }

    void testAutoWhenThePlayedLinkIsNotListed() {
        String j = DddExtras.qualityJson(List.of(t("1080p", "https://a/1"), t("720p", "https://a/2")), "https://a/m");
        assert j.startsWith("[{\"name\":\"Auto\"") : j;
    }

    void testOneOrNoneIsNoMenu() {
        assert DddExtras.qualityJson(List.of(t("1080p", "https://a/1"), t("720p", "https://a/1")), "https://a/1") == null;
        assert DddExtras.qualityJson(List.of(t("x", "ftp://a")), "https://a/1") == null;
        assert DddExtras.withQuality(Map.of("A", "b"), null).equals(Map.of("A", "b"));
    }

    private static DddExtras.Item item(String url, long pos, String key, String seg, Online.Track... q) {
        return new DddExtras.Item(url, List.of(q), pos, key, seg, "", "");
    }

    void testHeadersOfAPlaylist() {
        List<DddExtras.Item> items = List.of(
            item("https://a/1", 0, "k0", "", t("1080p", "https://a/1"), t("720p", "https://a/1b")),
            item("https://a/2", 734000, "k1", "{\"url\":\"https://s\"}", t("1080p", "https://a/2"), t("720p", "https://a/2b")),
            item("https://a/3", 0, "", ""));
        Map<String, String> h = DddExtras.headers(Map.of("Referer", "r"), items, 1, "/voiceovers");
        assert h.get("Referer").equals("r") && h.get("X-DDD-Voiceover-Path").equals("/voiceovers");
        assert h.get("X-DDD-Quality").contains("https:") && h.get("X-DDD-Quality").contains("a\\/2") || h.get("X-DDD-Quality").contains("a/2") : h;
        assert h.get("X-DDD-Item-Keys").replace("\\/", "/").equals("{\"0\":\"k0\",\"1\":\"k1\"}") : h;
        assert h.get("X-DDD-Positions").equals("{\"1\":734000}") : h;
        assert h.get("X-DDD-Segments").replace("\\/", "/").equals("{\"1\":{\"url\":\"https://s\"}}") : h;
        assert h.get("X-DDD-Quality-Sources").startsWith("{\"0\":[") && h.get("X-DDD-Quality-Sources").contains("\"1\":[")
            && !h.get("X-DDD-Quality-Sources").contains("\"2\"") : h;
    }

    // Naruto Based: an episode without its list yet names the address the player asks when it opens it (qualitySourceUrl)
    void testQualitySourceAddress() {
        DddExtras.Item lazy = new DddExtras.Item("https://a/2", List.of(), 0, "", "", "", "https://q/2");
        Map<String, String> h = DddExtras.headers(Map.of(), List.of(item("https://a/1", 0, "", "", t("a", "https://a/1"), t("b", "https://a/1b")), lazy), 0, "");
        org.json.JSONObject src = new org.json.JSONObject(h.get("X-DDD-Quality-Sources"));
        assert src.get("0") instanceof org.json.JSONArray && src.get("1").equals("https://q/2") : h;
        assert !DddExtras.headers(Map.of(), List.of(lazy), 0, "").containsKey("X-DDD-Quality-Sources");
    }

    void testOneItemSendsKeysAndPositionsNoSources() {
        Map<String, String> h = DddExtras.headers(Map.of(), List.of(item("https://a/1", 9000, "k", "", t("a", "https://a/1"), t("b", "https://a/2"))), 0, "");
        assert h.containsKey("X-DDD-Quality") && h.containsKey("X-DDD-Item-Keys") && h.containsKey("X-DDD-Positions");
        assert !h.containsKey("X-DDD-Quality-Sources") && !h.containsKey("X-DDD-Voiceover-Path") && !h.containsKey("X-DDD-Segments");
        assert DddExtras.headers(Map.of(), List.of(item("https://a/1", 0, "", "not json")), 0, null).isEmpty();
    }

    void testAudioByIndex() {
        List<DddExtras.Item> items = List.of(
            new DddExtras.Item("https://a/1", List.of(), 0, "", "", "{\"names\":[\"A\",\"B\"],\"pick\":1}", ""),
            new DddExtras.Item("https://a/2", List.of(), 0, "", "", "", ""),
            new DddExtras.Item("https://a/3", List.of(), 0, "", "", "not json", ""));
        Map<String, String> h = DddExtras.headers(Map.of(), items, 0, "");
        assert h.get("X-DDD-Audio").equals("{\"0\":{\"names\":[\"A\",\"B\"],\"pick\":1}}") : h;
        assert !DddExtras.headers(Map.of(), items.subList(1, 3), 0, "").containsKey("X-DDD-Audio");
        // Header values must be ASCII: DDD's okhttp refuses "Рус." and the stream fails to open.
        Map<String, String> ru = DddExtras.headers(Map.of(), List.of(
            new DddExtras.Item("https://a/1", List.of(), 0, "", "", "{\"names\":[\"Рус.\"],\"pick\":0}", "")), 0, "");
        assert ru.get("X-DDD-Audio").equals("{\"0\":{\"names\":[\"\\u0420\\u0443\\u0441.\"],\"pick\":0}}") : ru;
    }

    // A playlist whose quality links outgrow the player's intent plays without the other episodes' menus, not at all otherwise.
    void testHugeQualityListsAreLeftOut() {
        String q = "x".repeat(5000);
        List<DddExtras.Item> items = new java.util.ArrayList<>();
        for (int i = 0; i < 100; i++) items.add(item("https://a/" + i, 0, "", "", t("1080p", "https://a/" + i), t("720p", "https://b/" + q)));
        Map<String, String> h = DddExtras.headers(Map.of(), items, 0, "");
        assert !h.containsKey("X-DDD-Quality-Sources") && h.containsKey("X-DDD-Quality");
        assert DddExtras.headers(Map.of(), items.subList(0, 25), 0, "").containsKey("X-DDD-Quality-Sources");
    }
}
