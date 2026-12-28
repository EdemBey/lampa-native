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

    // alloha.test.mjs searchQuery/searchAnswer and the handler's /qualities, /audios, /subs: what the plugin reads.
    void testOwnServerAnswers() {
        assert AllohaApi.searchQuery("5512084", "tt1").equals("kp=5512084");
        assert AllohaApi.searchQuery(null, "tt123").equals("imdb=tt123");
        assert AllohaApi.searchQuery("1x", "123").isEmpty();
        assert AllohaApi.searchAnswer("{\"status\":\"success\",\"data\":{\"iframe\":\"https://a.b/?token=1\"}}")
            .equals("{\"data\":[{\"type\":\"Alloha\",\"iframeUrl\":\"https://a.b/?token=1\"}]}");
        for (String none : new String[] {"junk", "{\"status\":\"error\"}", "{\"status\":\"success\",\"data\":{\"iframe\":\"http://a\"}}"}) {
            assert AllohaApi.searchAnswer(none).equals("{\"data\":[]}") : none;
        }
        // /search of LampaX Mobile: both players, as kinobox lists them; the plugin picks by type.
        String players = "{\"data\":[{\"type\":\"Turbo\",\"iframeUrl\":\"https://x.obrut.show/embed/a/b\"},{\"type\":\"Alloha\",\"iframeUrl\":\"https://a.b/?t=1\"},{\"type\":\"Other\"}]}";
        assert AllohaApi.player(players, "Alloha").equals("https://a.b/?t=1");
        assert AllohaApi.player(players, "Turbo").equals("https://x.obrut.show/embed/a/b");
        assert AllohaApi.player(players, "Kodik").isEmpty() && AllohaApi.player("", "Alloha").isEmpty() && AllohaApi.player("junk", "Alloha").isEmpty();
        assert AllohaApi.playersAnswer("https://a.b/?t=1", "").equals("{\"data\":[{\"type\":\"Alloha\",\"iframeUrl\":\"https://a.b/?t=1\"}]}");
        assert AllohaApi.playersAnswer("https://a", "https://t").equals(
            "{\"data\":[{\"type\":\"Alloha\",\"iframeUrl\":\"https://a\"},{\"type\":\"Turbo\",\"iframeUrl\":\"https://t\"}]}");
        assert AllohaApi.playersAnswer("", "").equals("{\"data\":[]}");
        assert AllohaApi.qualitiesAnswer("http://127.0.0.1:1", "https://a.b/?x=1&y=2", java.util.List.of("360", "1080"))
            .equals("{\"360p\":\"http://127.0.0.1:1/play.m3u8?q=360&url=https%3A%2F%2Fa.b%2F%3Fx%3D1%26y%3D2\","
                + "\"1080p\":\"http://127.0.0.1:1/play.m3u8?q=1080&url=https%3A%2F%2Fa.b%2F%3Fx%3D1%26y%3D2\"}");
        assert AllohaApi.real(Map.of("720", "u", "2160", "u")).equals(java.util.List.of("720", "2160"));
        assert AllohaApi.audiosAnswer(java.util.List.of(new AllohaSign.Source("Дубляж 2", "7", true, Map.of())))
            .equals("[{\"label\":\"Дубляж 2\",\"audioId\":\"7\",\"default\":true}]");
        assert AllohaApi.subsAnswer(java.util.List.of(new AllohaSign.Subtitle("Русские", false, "https://x")))
            .equals("[{\"label\":\"Русские\",\"default\":false}]");
    }

    void testSkipsOf() {
        assert Json.write(AllohaSign.skipsOf("0-0,1345-1441")).equals("{\"intro\":[],\"credits\":[{\"start_ms\":1345000,\"end_ms\":1441000}]}");
        assert Json.write(AllohaSign.skipsOf("64-153,1338-1377")).equals(
            "{\"intro\":[{\"start_ms\":64000,\"end_ms\":153000}],\"credits\":[{\"start_ms\":1338000,\"end_ms\":1377000}]}");
        for (String none : new String[] {null, "", "junk"}) {
            assert Json.write(AllohaSign.skipsOf(none)).equals("{\"intro\":[],\"credits\":[]}") : none;
        }
    }

    void testPlayersAskLikeKinoboxPage() {
        assert AllohaApi.playersUrl("kinopoisk=5512084", 4754).equals("https://api.kinobox.tv/api/players?kinopoisk=5512084&ts=4754");
        assert AllohaApi.TS >= 0 && AllohaApi.TS < 10_000;
        long[] now = {0};
        TitleKept<String> kept = new TitleKept<>(() -> now[0]);
        int[] asked = {0};
        java.util.function.Function<String, String> ask = u -> { asked[0]++; return u.contains("imdb") ? "" : "{\"data\":[]}"; };
        assert AllohaApi.players("kinopoisk=1", kept, ask).equals("{\"data\":[]}");
        assert AllohaApi.players("kinopoisk=1", kept, ask).equals("{\"data\":[]}") && asked[0] == 1; // Turbo after Alloha: kept
        now[0] = AllohaApi.PLAYERS_LIFE;
        AllohaApi.players("kinopoisk=1", kept, ask);
        assert asked[0] == 2; // two hours on: asked again
        AllohaApi.players("imdb=tt1", kept, ask);
        AllohaApi.players("imdb=tt1", kept, ask);
        assert asked[0] == 4; // a failed answer is not kept
    }

    void testIframeAndSubtitleHostRules() {
        assert AllohaApi.isAllowedIframe("https://lutheran-as.stravers.live/?token=t");
        assert AllohaApi.isAllowedIframe("https://sansa.standoffyc.com/?token=t") && !AllohaApi.isAllowedIframe("https://evilstandoffyc.com/");
        assert !AllohaApi.isAllowedIframe("http://x.stravers.live/") && !AllohaApi.isAllowedIframe("https://stravers.live.evil.com/");
        assert !AllohaApi.isAllowedIframe(null) && !AllohaApi.isAllowedIframe("junk");
        assert AllohaApi.isSubtitleHost("https://cdn.userplay.live/a.vtt");
        assert !AllohaApi.isSubtitleHost("https://cdn.userplay.live:8443/a.vtt") && !AllohaApi.isSubtitleHost("https://evil.com/a.vtt");
    }

    void testHostNamedByTheSearch() {
        String next = "https://Sansa.next-domain.com/?token=t";
        assert !AllohaApi.isAllowedIframe(next);
        try {
            assert AllohaApi.trust(next) && !AllohaApi.trust(next) : "new once";
            assert AllohaApi.isAllowedIframe(next) && AllohaApi.isAllowedIframe("https://sansa.next-domain.com/?token=t&season=2");
            assert !AllohaApi.isAllowedIframe("http://sansa.next-domain.com/") && !AllohaApi.isAllowedIframe("https://other.next-domain.com/");
            assert !AllohaApi.trust("https://a.stravers.live/") : "known already";
            for (String bad : new String[] {null, "", "junk", "http://a.com/", "https://127.0.0.1/", "https://localhost/", "https://a.com:8443/", "https://[::1]/"}) {
                assert !AllohaApi.trust(bad) && !AllohaApi.isAllowedIframe(bad) : bad;
            }
        } finally {
            AllohaApi.NAMED_HOSTS.clear();
        }
    }

    void testBnsiReading() {
        var s = AllohaApi.sources(new JSONArray("[{\"label\":\"Dub\",\"audioId\":2,\"default\":true,\"quality\":{\"360\":\"u1 or u2\",\"720\":\"\"}},"
            + "{\"label\":\"\",\"quality\":{}},{\"quality\":{\"1080\":\"v\"}}]"));
        assert s.size() == 2 && s.get(0).label().equals("Dub") && s.get(0).audioId().equals("2") && s.get(0).isDefault();
        assert s.get(0).qualities().equals(q("360", "u1")) : s.get(0).qualities();
        assert s.get(1).label() == null && s.get(1).audioId() == null && !s.get(1).isDefault();
        // Goliath S3: two tracks named "TVShows" (one English, one Russian) must stay two voices.
        var d = AllohaApi.sources(new JSONArray("[{\"label\":\"TVShows\",\"default\":true,\"quality\":{\"720\":\"a\"}},"
            + "{\"label\":\"TVShows\",\"quality\":{\"720\":\"b\"}},{\"label\":\"TVShows\",\"quality\":{\"720\":\"c\"}}]"));
        assert d.get(0).label().equals("TVShows") && d.get(1).label().equals("TVShows 2") && d.get(2).label().equals("TVShows 3")
            : d;
        assert AllohaVoices.pick(d, "TVShows 2") == d.get(1) && AllohaVoices.pick(d, "TVShows") == d.get(0);
        var t = AllohaApi.subtitles(new JSONArray("[{\"label\":\"Ru\",\"src\":\"https://s\",\"default\":1},{\"label\":\"x\"},null]"));
        assert t.size() == 1 && t.get(0).isDefault() && t.get(0).src().equals("https://s");
    }

    void testSearchByIds() {
        assert AllohaApi.query(4300, "tt123").equals("kinopoisk=4300") && AllohaApi.query(0, "tt123").equals("imdb=tt123");
        assert AllohaApi.query(0, "").isEmpty() && AllohaApi.query(0, null).isEmpty();
        assert AllohaApi.again(4300, "tt123").equals("imdb=tt123");
        assert AllohaApi.again(4300, "").isEmpty() && AllohaApi.again(0, "tt123").isEmpty() && AllohaApi.again(4300, "4300").isEmpty();
        // kinobox's players list (onomovie's shape): the Alloha player's translations
        var k = AllohaApi.listed("{\"data\":[{\"type\":\"Turbo\",\"iframeUrl\":\"u\",\"translations\":[{\"name\":\"x\",\"iframeUrl\":\"https://t\"}]},"
            + "{\"type\":\"Alloha\",\"iframeUrl\":\"https://a\",\"translations\":[{\"name\":\"Дублированный\",\"quality\":\"WEB-DL\","
            + "\"iframeUrl\":\"https://a.stravers.live/?token_movie=m&translation=66&token=t\"},{\"name\":\"No page\",\"iframeUrl\":\"\"}]}]}");
        assert k.size() == 1 && k.get(0)[0].equals("Дублированный") && k.get(0)[1].equals("WEB-DL") : k;
        assert AllohaApi.listed("{\"data\":[{\"type\":\"Alloha\",\"iframeUrl\":null,\"translations\":[]}]}").isEmpty();
        assert AllohaApi.listed("Offline").isEmpty() && AllohaApi.listed("{}").isEmpty();
        // Alloha's own API with the user's token takes kp= where kinobox takes kinopoisk=
        assert AllohaApi.searchUrl("a b", "kinopoisk=1").equals("https://api.alloha.tv/?token=a+b&kp=1");
        assert AllohaApi.searchUrl("t", "imdb=tt1").equals("https://api.alloha.tv/?token=t&imdb=tt1");
        // the mirror, asked when api.alloha.tv is blocked: the same query
        assert AllohaApi.searchUrl(AllohaApi.MIRROR, "t", "kinopoisk=1").equals("https://api.apbugall.org/?token=t&kp=1");
        var t = AllohaApi.translations("{\"status\":\"success\",\"data\":{\"translation_iframe\":{\"66\":{\"name\":\"Дублированный\","
            + "\"quality\":\"WEB-DL\",\"iframe\":\"https://x.stravers.live/?token_movie=m&translation=66&token=t\"},"
            + "\"10\":{\"name\":\"No page\",\"iframe\":\"\"}}}}");
        assert t.size() == 1 && t.get(0)[0].equals("Дублированный") && t.get(0)[1].equals("WEB-DL") && t.get(0)[2].endsWith("&token=t") : t;
        assert AllohaApi.translations("{\"status\":\"error\",\"error_info\":\"not movie\"}").isEmpty();
        assert AllohaApi.translations("junk").isEmpty() && AllohaApi.translations("{}").isEmpty();
    }

    // The player page's fileList as Alloha sent it (TMDB 1845744's page, cut down): season 1 an array indexed by episode,
    // season 2 an object; S2E9 only in AniStar (t158), so Студийная Банда (95) is not offered there.
    void testSeasonsAndVoices() throws Exception {
        org.json.JSONObject fl = new org.json.JSONObject("{\"type\":\"serial\",\"all\":{"
            + "\"1\":[{\"t9\":{}},{\"t10\":{},\"t9\":{}}],"
            + "\"2\":{\"8\":{\"t95\":{},\"t79\":{}},\"9\":{\"t158\":{}},\"x\":{\"t1\":{}}}}}");
        Map<Integer, Map<Integer, java.util.Set<Integer>>> s = AllohaApi.seasons(fl);
        assert s.keySet().toString().equals("[1, 2]") : s;
        assert s.get(1).toString().equals("{0=[9], 1=[9, 10]}") : s;
        assert s.get(2).toString().equals("{8=[79, 95], 9=[158]}") : s;
        assert AllohaApi.seasons(new org.json.JSONObject("{\"type\":\"movie\",\"all\":{}}")).isEmpty();
        java.util.List<String[]> found = java.util.List.of(
            new String[] {"Студийная Банда", "", "https://a.stravers.live/?token_movie=m&translation=95"},
            new String[] {"AniStar", "", "https://a.stravers.live/?token_movie=m&translation=158"},
            new String[] {"?", "", "https://a.stravers.live/?token_movie=m"});
        java.util.List<String[]> kept = AllohaApi.voicedIn(found, s.get(2).get(9));
        assert kept.size() == 2 && kept.get(0)[0].equals("AniStar") && kept.get(1)[0].equals("?");
    }

    // The account token out of a kinobox Alloha iframe (token, not token_movie); "" when none.
    void testToken() {
        String body = "{\"data\":[{\"type\":\"Alloha\",\"iframeUrl\":\"https://sansa.stravers.live/"
            + "?token_movie=0fe003893283a129b2d6bf622aecfe&token=48ac5259825fb8f20103dac69a9029\"}]}";
        assert AllohaApi.token(body).equals("48ac5259825fb8f20103dac69a9029");
        assert AllohaApi.token("{\"data\":[]}").isEmpty();
    }

    // Season 1 with an episode 0 comes as an array (Harry Potter, TMDB 224377: its 4K voices read FHD, 2026-12-28), season 2 as an object.
    void testUhdMarks() throws Exception {
        String page = "https://a.stravers.live/?token_movie=m&translation=93&token=t", film = "https://a.stravers.live/?token_movie=f&token=t";
        Map<String, Boolean> s = AllohaApi.uhdMarks(new org.json.JSONObject("{\"type\":\"serial\",\"all\":{"
            + "\"1\":[{\"t93\":{\"id_translation\":93,\"uhd\":0}},{\"t66\":{\"id_translation\":66,\"uhd\":1},\"t85\":{\"id_translation\":85,\"uhd\":0}}],"
            + "\"2\":{\"8\":{\"t66\":{\"id_translation\":66,\"uhd\":1}}}}}"), page);
        String at = "https://a.stravers.live/?token_movie=m&token=t&translation=";
        assert s.size() == 4 : s;
        assert !s.get(AllohaSign.episodeKey(at + "93&season=1&episode=0")) : s;
        assert s.get(AllohaSign.episodeKey(at + "66&season=1&episode=1")) : s;
        assert !s.get(AllohaSign.episodeKey(at + "85&season=1&episode=1")) : s;
        assert s.get(AllohaSign.episodeKey(at + "66&season=2&episode=8")) : s;
        Map<String, Boolean> f = AllohaApi.uhdMarks(new org.json.JSONObject("{\"type\":\"movie\",\"all\":{\"theatrical\":{"
            + "\"t66\":{\"BDRip\":{\"id_translation\":66,\"uhd\":\"1\"}},\"t68\":{\"BDRip\":{\"id_translation\":68,\"uhd\":\"0\"}}}}}"), film);
        assert f.size() == 2 && f.get(AllohaSign.episodeKey(film + "&translation=66")) && !f.get(AllohaSign.episodeKey(film + "&translation=68")) : f;
    }

    void testListQualityFromTheUhdMark() {
        // online_mod.js alloha filtred(): a voice the list marks uhd reads «360p ~ 2160p», so its badge is 4K before it plays
        assert AllohaApi.listQuality("WEB-DLRip", true).equals("360p ~ 2160p / WEB-DLRip");
        assert AllohaApi.listQuality("", true).equals("360p ~ 2160p");
        assert AllohaApi.listQuality("WEB-DLRip", false).equals("WEB-DLRip");
        assert Where.badge(java.util.List.of(AllohaApi.listQuality("1080p", true)), 0).equals("4K");
    }

    void testIdCard() {
        String series = "{\"status\":\"success\",\"data\":{\"id_kp\":404900,\"seasons\":{\"1\":{}}}}";
        assert AllohaApi.idCard(series, "tv") == 404900 && AllohaApi.idCard(series, "movie") == 0;
        assert AllohaApi.idCard("{\"data\":{\"id_kp\":301}}", "movie") == 301 && AllohaApi.idCard("{\"data\":{\"id_kp\":null}}", "movie") == 0;
        assert AllohaApi.idCard("{\"status\":\"error\"}", "tv") == 0 && AllohaApi.idCard("", "tv") == 0;
    }

    void testMatched() {
        assert AllohaApi.matched("tt52720249", "tt\\d{1,10}").equals("tt52720249");
        assert AllohaApi.matched("tt1&kp=2", "tt\\d{1,10}").isEmpty() && AllohaApi.matched(null, "\\d{4}").isEmpty();
    }

    void testAnswered() {
        assert AllohaApi.answered("{\"status\":\"error\",\"error_info\":\"not movie\"}") && AllohaApi.answered("{\"status\":\"error\",\"error_info\":\"not movies\"}")
            && AllohaApi.answered("{\"status\":\"success\"}");
        assert !AllohaApi.answered("{\"status\":\"error\",\"error_info\":\"token\"}") && !AllohaApi.answered("<html>");
    }

    // A search by name gives the Kinopoisk id when Kinopoisk's own API is silent; only a title of the card's kind and ids
    void testNames() throws Exception {
        String body = "{\"status\":\"success\",\"data\":["
            + "{\"name\":\"Тяжёлый люкс\",\"original_name\":\"Тяжёлый люкс\",\"year\":2026,\"id_kp\":12643436,\"id_imdb\":null,\"category\":\"Сериал\"},"
            + "{\"name\":\"Тяжёлый люкс\",\"year\":2026,\"id_kp\":5,\"id_imdb\":\"tt9\",\"category\":\"Сериал\"},"
            + "{\"name\":\"Тяжёлый люкс\",\"year\":2026,\"id_kp\":6,\"category\":\"Фильм\"},"
            + "{\"name\":\"Тяжёлый люкс\",\"year\":2026,\"category\":\"Сериал\"}]}";
        org.json.JSONArray tv = AllohaApi.names(body, "tt52720249", 2026, "tv");
        assert tv.length() == 1 : tv;
        assert KpRatings.decide(tv, "tt52720249", java.util.List.of(), "Тяжёлый люкс", 2026, "tv").id() == 12643436;
        assert KpRatings.decide(tv, "tt52720249", java.util.List.of(), "Тяжёлый люкс", 2019, "tv").id() == 0;
        assert AllohaApi.names(body, "tt52720249", 2025, "tv").length() == 0;
        assert AllohaApi.names(body, "", 2026, "movie").length() == 1;
        assert AllohaApi.names(body, "", 2026, "yani").length() == 3; // an OVA may be filed as either
        assert AllohaApi.names("", "", 2026, "tv").length() == 0 && AllohaApi.names("{\"data\":{}}", "", 2026, "tv").length() == 0;
    }

    void testOvaKp() {
        assert AllohaApi.ovaKp(5332447, 5332447, () -> 0) == 0; // filed under its show's id: the show is not the OVA
        assert AllohaApi.ovaKp(5332447, 5332447, () -> 77) == 77; // its own, found by its title
        assert AllohaApi.ovaKp(0, 5332447, () -> 5332447) == 0; // the title found the show
        assert AllohaApi.ovaKp(88, 5332447, () -> 77) == 88;
        assert AllohaApi.ovaKp(88, 0, () -> 77) == 88; // the show's id unknown
    }
}
