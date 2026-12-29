package local.lampanative;

// What the app's own part of Alloha reads: kinobox's list, Alloha's API for the ids, /search of LampaX Mobile. The source's own
// reading is tested with its plugin (lampax-plugins, test/AllohaTest.java).
class AllohaApiTest {
    // alloha.test.mjs searchQuery/searchAnswer: what the plugin reads.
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

    void testSearchByIds() {
        // Alloha's own API with the user's token takes kp= where kinobox takes kinopoisk=
        assert AllohaApi.searchUrl("a b", "kinopoisk=1").equals("https://api.alloha.tv/?token=a+b&kp=1");
        assert AllohaApi.searchUrl("t", "imdb=tt1").equals("https://api.alloha.tv/?token=t&imdb=tt1");
        // the mirror, asked when api.alloha.tv is blocked: the same query
        assert AllohaApi.searchUrl(Hosts.ALLOHA_MIRROR.url(), "t", "kinopoisk=1").equals("https://api.apbugall.org/?token=t&kp=1");
    }

    // The account token out of a kinobox Alloha iframe (token, not token_movie); "" when none.
    void testToken() {
        String body = "{\"data\":[{\"type\":\"Alloha\",\"iframeUrl\":\"https://sansa.stravers.live/"
            + "?token_movie=0fe003893283a129b2d6bf622aecfe&token=0123456789abcdef0123456789abcd\"}]}";
        assert AllohaApi.token(body).equals("0123456789abcdef0123456789abcd");
        assert AllohaApi.token("{\"data\":[]}").isEmpty();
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
}
