package local.lampanative;

import java.util.Arrays;

// Ported from alloha-sign.test.mjs: the Node worker and the app must sign the same bytes.
class AllohaSignTest {
    private static final String VIEWPORT = "GrQENotW5DxG1cVJ52p1B1LlmVkUT2W2GGXc1tMw1tUhZtl68w3HRyWqaaZdWGWk2TTTX30HceQVVWVcNMOaMMNW";

    // Captured from a live player page together with the Borth it sent.
    void testBorthMatchesThePlayerByteForByte() {
        String signed = "cGlWWW16NkQ1M2t8MTc5NTMwMTE5OXw3a3pDc01HeHNLQmtRVVVxVkUyWUo2VThWc21GaWZqa2tBZGtGdGJ1WXlr";
        assert (AllohaSign.YB + "|" + signed).equals(AllohaSign.borthFor(VIEWPORT)) : AllohaSign.borthFor(VIEWPORT);
    }

    void testSignatureIsAPermutationAtAnyLength() {
        for (String viewport : new String[] {"a", "abc", VIEWPORT, "x".repeat(64)}) {
            String signed = AllohaSign.borthFor(viewport).substring(AllohaSign.YB.length() + 1);
            assert signed.length() == viewport.length() : viewport;
            char[] a = signed.toCharArray();
            char[] b = viewport.toCharArray();
            Arrays.sort(a);
            Arrays.sort(b);
            assert Arrays.equals(a, b) : viewport;
        }
    }

    // episodeKey separates films but ignores cache-busting params.
    void testEpisodeKey() {
        String a = "https://lutheran-as.stravers.live/?token_movie=aaa&token=t&translation=197&season=1&episode=4";
        String b = "https://lutheran-as.stravers.live/?token_movie=aaa&token=t&translation=197&season=1&episode=5";
        String c = "https://lutheran-as.stravers.live/?token_movie=bbb&token=t&translation=197&season=1&episode=4";
        assert !AllohaSign.episodeKey(a).equals(AllohaSign.episodeKey(b));
        assert !AllohaSign.episodeKey(a).equals(AllohaSign.episodeKey(c));
        assert AllohaSign.episodeKey(a).equals(AllohaSign.episodeKey(a + "&x=1"));
        assert !AllohaSign.episodeKey("https://x.live/embed?id=1").equals(AllohaSign.episodeKey("https://x.live/embed?id=2"));
    }

    // A series' page asks for the picked episode; a film's page is left alone.
    void testWithEpisode() {
        String page = "https://x.live/?token_movie=a&token=t&translation=197";
        assert AllohaSign.withEpisode(page, 1, 3).equals(page + "&season=1&episode=3");
        assert AllohaSign.withEpisode(page + "&season=1&episode=1", 2, 5).equals(page + "&season=2&episode=5");
        assert AllohaSign.withEpisode(page, 0, 0).equals(page);
    }

    // An origin is serialised in lower case with a default port dropped, as a browser does.
    void testOriginIsLowerCase() {
        assert AllohaSign.originOf("https://Lutheran-as.stravers.live/?token_movie=a&token=b").equals("https://lutheran-as.stravers.live");
        assert AllohaSign.originOf("HTTPS://Example.com:443/x").equals("https://example.com");
        assert AllohaSign.originOf("https://example.com:8443/x").equals("https://example.com:8443");
    }

    // An address with no host must not widen the allow-list: a name with a space or an underscore, a data: line.
    void testEmptyHostIsNeverTrusted() {
        java.util.Set<String> hosts = new java.util.HashSet<>();
        for (String line : new String[] {"data:text/plain,x", "https://bad host/x", "https://a_b.example/x", "x y"}) {
            AllohaSign.trust(hosts, line);
        }
        assert hosts.isEmpty() : hosts;
        assert !AllohaSign.cdn(hosts, "https://a_b.attacker.com/x");
        AllohaSign.trust(hosts, "https://cdn.example/seg");
        assert AllohaSign.cdn(hosts, "https://cdn.example/a.ts");
        assert !AllohaSign.cdn(hosts, "https://a_b.example/");
        assert !AllohaSign.cdn(hosts, "http://cdn.example/a.ts");
    }

    // The page memory is bounded by a cap, not by an episode's idle time: a page is still there after any pause.
    void testPagesCapKeepsWhatFits() {
        java.util.Map<String, String> pages = new java.util.concurrent.ConcurrentHashMap<>();
        for (int i = 0; i < 5; i++) pages.put("k" + i, "page" + i);
        AllohaSign.cap(pages, 5);
        assert pages.size() == 5 : pages;
        AllohaSign.cap(pages, 3);
        assert pages.size() == 3 : pages;
    }
}
