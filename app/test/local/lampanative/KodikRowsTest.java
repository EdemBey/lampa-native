package local.lampanative;

import java.util.Base64;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

class KodikRowsTest {
    // Shapes of kodik-api.com's /search answers (with_episodes=true), trimmed to the fields the code reads; made-up ids.
    private static final String SERIES = """
        [{"id":"serial-1-aa","title":"Тест","title_orig":"Test","year":2020,"imdb_id":"tt0000001","kinopoisk_id":"111","shikimori_id":"900",
          "quality":"WEB-DL 720p","translation":{"id":610,"title":"AniLibria"},"link":"//kodik.info/serial/1/aa/720p",
          "seasons":{"1":{"link":"//kodik.info/season/1","episodes":{"1":"//kodik.info/seria/11/a/720p","2":"//kodik.info/seria/12/a/720p"}}}},
         {"id":"serial-1-bb","title":"Тест","title_orig":"Test","year":2020,"imdb_id":"tt0000001","kinopoisk_id":"111","shikimori_id":"900",
          "quality":"BDRip 720p","translation":{"id":609,"title":"AniDub"},"link":"//kodik.info/serial/1/bb/720p",
          "seasons":{"1":{"episodes":{"1":"//kodik.info/seria/21/b/720p"}},"2":{"episodes":{"1":"//kodik.info/seria/22/b/720p"}}}},
         {"id":"serial-1-cc","title":"Тест","title_orig":"Test","year":2020,"imdb_id":"tt0000001","kinopoisk_id":"111","shikimori_id":"900",
          "quality":"WEB-DL 720p","translation":{"id":610,"title":"AniLibria"},"link":"//kodik.info/serial/1/cc/480p",
          "seasons":{"1":{"episodes":{"1":"//kodik.info/seria/31/c/480p"}}}},
         {"id":"serial-2-dd","title":"Другое","title_orig":"Other","year":2011,"imdb_id":"tt0000002","shikimori_id":"901",
          "translation":{"id":610,"title":"AniLibria"},"link":"//kodik.info/serial/2/dd/720p","seasons":{"1":{"episodes":{"1":"//kodik.info/seria/41/d/720p"}}}}]""";
    private static final String MOVIES = """
        [{"id":"movie-3-ee","title":"Фильм","title_orig":"Film","year":2015,"imdb_id":"tt0000003","kinopoisk_id":"333","quality":"BDRip 1080p",
          "translation":{"id":1,"title":"Дубляж"},"link":"//kodik.info/video/3/e/720p"},
         {"id":"movie-3-ff","title":"Фильм","title_orig":"Film","year":2015,"imdb_id":"tt0000003","kinopoisk_id":"333",
          "translation":{"id":2,"title":"Original"},"link":"//kodik.info/video/3/f/720p"}]""";

    // Made-up player page and script in the shape the plugin reads.
    private static final String PAGE = "<html><script>\nvar urlParams = '{\"d\":\"x.example\",\"d_sign\":\"s1\",\"pd\":\"kodik.info\",\"pd_sign\":\"s2\",\"ref\":\"\",\"ref_sign\":\"s3\"}';\n"
        + "videoInfo.type = 'seria';\nvideoInfo.hash = 'abc123';\nvideoInfo.id = '777';\n</script>\n"
        + "<script type=\"text/javascript\" src=\"/assets/js/app.player_single.0123abcd.js\"></script></html>";

    // The inverse of decode, written apart from it: base64, then every letter moves 18 back.
    private static String encode(String plain) {
        String b = Base64.getEncoder().encodeToString(plain.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        StringBuilder out = new StringBuilder();
        for (char x : b.toCharArray()) {
            if (x >= 'a' && x <= 'z') out.append((char) ('a' + (x - 'a' + 8) % 26));
            else if (x >= 'A' && x <= 'Z') out.append((char) ('A' + (x - 'A' + 8) % 26));
            else out.append(x);
        }
        return out.toString();
    }

    void testRequests() {
        assert KodikRows.byIdUrl("T", 0, "tt1").equals("https://kodik-api.com/search?token=T&limit=100&imdb_id=tt1");
        assert KodikRows.byIdUrl("T", 5, "tt1").equals("https://kodik-api.com/search?token=T&limit=100&kinopoisk_id=5");
        assert KodikRows.byIdUrl("T", 0, "").isEmpty();
        // the card's own Shikimori id (YummyAnime's page), asked when the Kinopoisk and IMDb ids name nothing
        assert KodikRows.byShikimoriUrl("T", "40031").equals("https://kodik-api.com/search?token=T&limit=100&shikimori_id=40031");
        assert KodikRows.byShikimoriUrl("T", "").isEmpty() && KodikRows.byShikimoriUrl("T", "x1").isEmpty();
        assert KodikRows.byTitleUrl("T", "Тест 1").equals("https://kodik-api.com/search?token=T&limit=100&translation_type=voice&title=%D0%A2%D0%B5%D1%81%D1%82%201");
        JSONObject media = new JSONArray(SERIES).optJSONObject(0);
        assert KodikRows.detailUrl("T", media).equals("https://kodik-api.com/search?token=T&limit=100&with_episodes=true&shikimori_id=900");
        assert KodikRows.detailUrl("T", new JSONArray(MOVIES).optJSONObject(0)).endsWith("&kinopoisk_id=333");
    }

    void testLongestWord() {
        assert KodikRows.longestWord("Атака титанов: Финал").equals("титанов");
        assert KodikRows.longestWord("Тест").isEmpty(); // the whole title: the plugin asks nothing more
    }

    void testPickByIdAndTitle() {
        JSONArray all = new JSONArray(SERIES);
        // the IMDb id names the title: sure, whatever the names
        KodikRows.Pick p = KodikRows.pick(all, "tt0000001", 0, List.of(), "x", 2020);
        assert p.media() != null && p.media().optString("id").equals("serial-1-aa");
        // no ids: the original name, then the shown one, then equal names and a year within one
        p = KodikRows.pick(all, "", 0, List.of("Test"), "Тест", 2021);
        assert p.media() != null && p.media().optString("title").equals("Тест");
        // a year two off: not sure any more, the plugin lists it as a similar, the app takes none
        p = KodikRows.pick(all, "", 0, List.of("Test"), "Тест", 2023);
        assert p.media() == null && p.similars();
        // two titles fit (a shorter name inside both): similars
        p = KodikRows.pick(all, "", 0, List.of(), "т", 0);
        assert p.media() == null && p.similars();
        // nothing fits
        p = KodikRows.pick(all, "tt9", 0, List.of("Nope"), "Нет", 2020);
        assert p.media() == null && !p.similars();
        // the full-title search with nothing sure: every title it found to choose from
        KodikRows.Pick any = KodikRows.orAll(p, all);
        assert any.media() == null && any.left().size() == 2 : any.left().size(); // "Тест" and its other id
        assert KodikRows.orAll(KodikRows.pick(all, "tt0000001", 0, List.of(), "x", 2020), all).media() != null; // a sure pick stays
        assert !KodikRows.orAll(p, new JSONArray()).similars();
        assert KodikRows.pick(new JSONArray(), "tt1", 0, List.of(), "a", 0).media() == null;
    }

    void testEpisodeZero() {
        // an OVA Kodik keeps as episode 0 of a season (online_mod.js lists it as the season's "0"): asked only as 0
        JSONObject c = new JSONObject("{\"translation\":{\"id\":1,\"title\":\"AniDub\"},\"quality\":\"WEB-DL 720p\","
            + "\"seasons\":{\"1\":{\"episodes\":{\"0\":\"//kodik.info/seria/0\",\"1\":\"//kodik.info/seria/1\"}}}}");
        List<Online.Row> rows = KodikRows.zero(List.of(c), 1, "Тест");
        assert rows.size() == 1 && rows.get(0).url().equals("//kodik.info/seria/0") : rows;
        // a season without one: nothing (not its lowest episode, as episode 0 asks of a film)
        List<JSONObject> items = KodikRows.ofTitle(new JSONArray(SERIES), new JSONObject().put("title", "Тест"));
        assert KodikRows.zero(items, 1, "Тест").isEmpty();
    }

    void testSeriesRowsAVoiceEach() {
        List<JSONObject> items = KodikRows.ofTitle(new JSONArray(SERIES), new JSONObject().put("title", "Тест"));
        assert items.size() == 3;
        assert KodikRows.seasonIds(items).equals(List.of("1", "2"));
        List<Online.Row> rows = KodikRows.rows(items, 1, 1, "Тест");
        assert rows.size() == 2; // AniLibria's first row only (the second is the same voice, another quality)
        assert rows.get(0).voice().equals("AniLibria") && rows.get(0).quality().equals("WEB-DL 720p");
        assert rows.get(0).url().equals("//kodik.info/seria/11/a/720p");
        assert rows.get(1).voice().equals("AniDub") && rows.get(1).url().equals("//kodik.info/seria/21/b/720p");
        // episode 2: only the voice that has it
        rows = KodikRows.rows(items, 1, 2, "Тест");
        assert rows.size() == 1 && rows.get(0).voice().equals("AniLibria");
        // season 2: one voice; a season Kodik has not: nothing
        assert KodikRows.rows(items, 2, 1, "Тест").size() == 1;
        assert KodikRows.rows(items, 3, 1, "Тест").isEmpty();
        // a title with the one season "2" is the card's season 1 too (an anime Kodik numbers its own way)
        List<JSONObject> one = KodikRows.ofTitle(new JSONArray(SERIES), new JSONObject().put("title", "Другое"));
        assert KodikRows.rows(one, 1, 1, "Другое").size() == 1;
        // but not the card's season 5: that is another title the plugin never placed here
        assert KodikRows.rows(one, 5, 1, "Другое").isEmpty();
        // a film asked of a series: its first season, its first episode
        assert KodikRows.rows(items, 0, 0, "Тест").size() == 2;
    }

    void testFilmRowsEveryVoice() {
        List<JSONObject> items = KodikRows.ofTitle(new JSONArray(MOVIES), new JSONObject().put("title", "Фильм"));
        List<Online.Row> rows = KodikRows.rows(items, 0, 0, "Фильм");
        assert rows.size() == 2;
        assert rows.get(0).voice().equals("Дубляж") && rows.get(0).quality().equals("BDRip 1080p");
        assert rows.get(1).quality().equals("360p ~ 1080p"); // no quality named
    }

    void testPlayerPage() {
        KodikRows.Page p = KodikRows.page(PAGE);
        assert p != null && p.playerPath().equals("/assets/js/app.player_single.0123abcd.js");
        assert p.post().equals("d=x.example&d_sign=s1&pd=kodik.info&pd_sign=s2&ref=&ref_sign=s3&bad_user=true&cdn_is_working=true"
            + "&type=seria&hash=abc123&id=777&info=%7B%7D");
        assert KodikRows.page("<html>no player</html>") == null;
        assert KodikRows.page(PAGE.replace("{\"d\"", "{{")) == null; // urlParams that is not JSON
        String js = "$.ajax({type: \"POST\", url: atob(\"" + Base64.getEncoder().encodeToString("/ftor".getBytes()) + "\"), cache: !1";
        assert "/ftor".equals(KodikRows.linksPath(js));
        assert KodikRows.linksPath(js.replace("L2Z0b3I=", "aHR0cDovL3g=")) == null; // not a path
        assert KodikRows.linksPath("nothing") == null;
    }

    void testOriginAndProtocol() {
        assert KodikRows.https("//kodik.info/seria/1/a/720p").equals("https://kodik.info/seria/1/a/720p");
        assert KodikRows.origin("//kodik.info/seria/1/a/720p").equals("https://kodik.info");
        assert KodikRows.origin("https://kodikplayer.com/video/1").equals("https://kodikplayer.com");
        assert KodikRows.origin("nonsense").equals("https://kodikplayer.com");
    }

    void testDecodeIsThePlugins() {
        String url = "//cdn.example/path/720.mp4:hls:manifest.m3u8";
        assert KodikRows.decode(encode(url)).equals(url);
        assert KodikRows.decode("https://x/y.m3u8").equals("https://x/y.m3u8"); // a plain link stays
        assert KodikRows.decode("//x/y").equals("//x/y");
        assert KodikRows.decode("!!!").isEmpty(); // not base64: none
    }

    // A real links answer's 240 entry (a signed CDN link, expiring; no key in it): the plugin's decode gives the HLS url.
    void testDecodeARealLink() {
        String src = "iPZ0kPU6Tg9hi3sck29aj2ZrHO4cG29bT2NciE1tlPHhHFRxHFUdHuNqUEHpV2RtGECgHuHrUuUfUhtrVhU2HEGhHLptGrkfVODqG2Y4UA8eGrQ4"
            + "HrkeVBQ1Hro2UrtrVBs5VuG4GBpsVLU5V2DsUBwgULQ2UBMhULQfThQ0UK5bkLY6iOfhWu1pjutuHFV0Tu0hlBo";
        String url = KodikRows.decode(src);
        assert url.startsWith("https://sky.solodcdn.com/animetvseries/") && url.endsWith("/240.mp4:hls:manifest.m3u8") : url;
    }

    // The first result of a real answer for Hunter x Hunter, trimmed: its one season is numbered "2" (the remake is a
    // title of its own), and the title carries the Kinopoisk and IMDb ids.
    void testRealHunterXHunterShape() {
        JSONArray r = new JSONArray("""
            [{"id":"serial-10486","type":"anime-serial","link":"//kodikplayer.com/serial/10486/98882b0befd93af68c3a683a935abe87/720p",
              "title":"Охотник х Охотник [ТВ-2]","title_orig":"Hunter x Hunter","other_title":"Охотник х Охотник / Охотник х Охотник (2011) / Hunter x Hunter (2011)",
              "translation":{"id":608,"title":"Ancord","type":"voice"},"year":2011,"kinopoisk_id":"647602","imdb_id":"tt2098220","shikimori_id":"11061",
              "quality":"HDTVRip 720p","seasons":{"2":{"link":"//kodikplayer.com/season/37380/c2f","episodes":{"1":"//kodikplayer.com/seria/283239/582f93970b237b069b1d78ce3e10ea32/720p"}}}}]""");
        KodikRows.Pick p = KodikRows.pick(r, "tt2098220", 647602, List.of("Hunter x Hunter"), "Hunter x Hunter", 2011);
        assert p.media() != null;
        List<Online.Row> rows = KodikRows.rows(KodikRows.ofTitle(r, p.media()), 1, 1, "Hunter x Hunter");
        assert rows.size() == 1 && rows.get(0).voice().equals("Ancord") && rows.get(0).quality().equals("HDTVRip 720p");
        assert KodikRows.pick(r, "", 0, List.of("Hunter x Hunter"), "Hunter x Hunter", 2011).media() != null; // by names alone
    }

    void testQualitiesBestFirst() {
        JSONObject links = new JSONObject()
            .put("360", new JSONArray().put(new JSONObject().put("src", encode("//cdn.example/360.mp4:hls:manifest.m3u8"))))
            .put("720", new JSONArray().put(new JSONObject().put("src", encode("//cdn.example/720.mp4:hls:manifest.m3u8"))))
            .put("480", new JSONArray().put(new JSONObject().put("src", "https://cdn.example/480.m3u8")))
            .put("x", new JSONArray().put(new JSONObject().put("src", ""))); // no link: left out
        List<Online.Track> qs = KodikRows.qualities(links);
        assert qs.size() == 3;
        assert qs.get(0).label().equals("720p") && qs.get(0).url().equals("https://cdn.example/720.mp4:hls:manifest.m3u8");
        assert qs.get(1).label().equals("480p") && qs.get(2).label().equals("360p");
        assert KodikRows.qualities(null).isEmpty();
        assert KodikRows.hls("https://c/a/manifest.m3u8").equals("https://c/a/manifest.m3u8?");
        assert KodikRows.hls("https://c/a/manifest.m3u8?x=1").equals("https://c/a/manifest.m3u8?x=1");
    }

    void testOnlyHttpsKodikHostsAndHttpLinks() {
        assert KodikRows.trusted("https://kodik.info/seria/1/x/720p") && KodikRows.trusted("https://kodikplayer.com/a");
        assert !KodikRows.trusted("http://kodik.info/a") && !KodikRows.trusted("https://evil.com/a");
        assert !KodikRows.trusted("https://kodik.info@evil.com/a") && !KodikRows.trusted("https://kodik.info:99/a");
        JSONObject links = new JSONObject().put("720", new JSONArray().put(new JSONObject().put("src", "file:///data/x")))
            .put("480", new JSONArray().put(new JSONObject().put("src", "content://x/y")));
        assert KodikRows.qualities(links).isEmpty();
    }

    // A candidate named like an alternative title, not like the single original, is the card.
    void testPickByAnAlternativeTitle() {
        JSONArray all = new JSONArray("[{\"id\":\"movie-9-x\",\"kinopoisk_id\":\"9\",\"title\":\"Вымысел\",\"title_orig\":\"Made Up\",\"other_title\":\"\",\"year\":2010}]");
        assert KodikRows.pick(all, "", 0, List.of("Nope"), "Нет", 2010).media() == null;
        assert KodikRows.pick(all, "", 0, List.of("Nope", "Made Up"), "Нет", 2010).media() != null;
    }

    // The owner's call (2026-12-13): when the card has an id and no candidate matched it, never auto-pick by title alone —
    // list the candidates so the user picks (e.g. Phony 2026 vs Korean "Подмена" / Daerisuneung 2026).
    void testMissedIdListsCandidatesInsteadOfAutoPicking() {
        JSONArray all = new JSONArray("""
            [{"id":"serial-1","title":"Подмена","title_orig":"Switched","year":2018,"kinopoisk_id":"1179565","imdb_id":"tt8747882"},
             {"id":"serial-2","title":"Подмена","title_orig":"Daerisuneung","year":2026,"kinopoisk_id":"9825647","imdb_id":"tt50164002"}]""");
        KodikRows.Pick byKp = KodikRows.pick(all, "tt21952924", 14655108, List.of("Самозванка", "Phony"), "Подмена", 2026);
        assert byKp.media() == null && byKp.similars() && byKp.left().size() == 2 : byKp;
        KodikRows.Pick byImdbOnly = KodikRows.pick(all, "tt21952924", 0, List.of("Phony"), "Подмена", 2026);
        assert byImdbOnly.media() == null && byImdbOnly.similars() : byImdbOnly;
        // even a candidate with no ids of its own is offered to choose from when the card's id missed
        JSONArray noIds = new JSONArray("[{\"id\":\"serial-3\",\"title\":\"Подмена\",\"title_orig\":\"Phony\",\"year\":2026}]");
        KodikRows.Pick missed = KodikRows.pick(noIds, "tt21952924", 14655108, List.of("Phony"), "Подмена", 2026);
        assert missed.media() == null && missed.similars() && missed.left().size() == 1 : missed;
        // matching id still auto-picks
        assert KodikRows.pick(all, "tt50164002", 9825647, List.of("Daerisuneung"), "Подмена", 2026).media() != null;
    }

    void testSkipIds() {
        List<JSONObject> its = new java.util.ArrayList<>();
        JSONArray all = new JSONArray(SERIES);
        for (int i = 0; i < all.length(); i++) its.add(all.optJSONObject(i));
        List<Online.Row> rows = KodikRows.rows(its.subList(0, 3), 1, 2, "Тест");
        java.util.Map<String, OnlineSkips.Ids> ids = KodikRows.idsOf(its, rows);
        assert rows.size() == 1 && ids.size() == 1;
        OnlineSkips.Ids id = ids.get(rows.get(0).url());
        assert id.shikimori().equals("900") && id.mal().isEmpty() && id.voice().equals("AniLibria"); // skipOf: shikimori, malId '', kodik_voice
        List<Online.Row> film = KodikRows.rows(new java.util.ArrayList<>(List.of(new JSONArray(MOVIES).optJSONObject(0))), 0, 0, "Фильм");
        assert KodikRows.idsOf(its, film).isEmpty(); // a link no element has
    }
}
