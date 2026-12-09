package local.lampanative;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

class AniLibriaRowsTest {
    // Real answers of api.anilibria.app, trimmed to the fields the code reads.
    private static final String SEARCH_KIMI = """
        [{"id":6826,"type":{"value":"MOVIE"},"year":2016,"name":{"main":"Твоё имя","english":"Kimi no Na wa","alternative":null}},
         {"id":8292,"type":{"value":"MOVIE"},"year":2018,"name":{"main":"Я хочу съесть твою поджелудочную","english":"Kimi no Suizou wo Tabetai","alternative":null}},
         {"id":8362,"type":{"value":"TV"},"year":2013,"name":{"main":"Город, в котором ты живёшь","english":"Kimi no Iru Machi ","alternative":null}}]""";
    private static final String SEARCH_TODOKE = """
        [{"id":8697,"year":2009,"name":{"main":"Достучаться до тебя","english":"Kimi ni Todoke","alternative":null}},
         {"id":9650,"year":2011,"name":{"main":"Достучаться до тебя 2","english":"Kimi ni Todoke 2nd Season","alternative":"дотянуться"}}]""";
    private static final String BEBOP = """
        {"id":8443,"type":{"value":"TV"},"year":1998,"is_blocked_by_geo":false,"is_blocked_by_copyrights":false,"episodes":[
         {"name":"Блюз малых планет","ordinal":1,"hls_480":"https://cache.libria.fun/videos/media/ts/8443/1/480/a.m3u8?x=1","hls_720":"https://cache.libria.fun/videos/media/ts/8443/1/720/b.m3u8?x=1","hls_1080":"https://cache.libria.fun/videos/media/ts/8443/1/1080/c.m3u8?x=1"},
         {"name":"Звёздный путь","ordinal":2,"hls_480":"https://cache.libria.fun/videos/media/ts/8443/2/480/d.m3u8","hls_720":"https://cache.libria.fun/videos/media/ts/8443/2/720/e.m3u8","hls_1080":null}]}""";
    private static final String KIMI_MOVIE = """
        {"id":6826,"type":{"value":"MOVIE"},"year":2016,"is_blocked_by_geo":false,"is_blocked_by_copyrights":false,"episodes":[
         {"name":null,"ordinal":1,"hls_480":"https://cache.libria.fun/videos/media/ts/6826/1/480/f.m3u8","hls_720":"https://cache.libria.fun/videos/media/ts/6826/1/720/g.m3u8","hls_1080":null}]}""";

    void testRequests() {
        assert AniLibriaRows.searchUrl("Твоё имя").equals("https://api.anilibria.app/api/v1/app/search/releases?query=%D0%A2%D0%B2%D0%BE%D1%91%20%D0%B8%D0%BC%D1%8F");
        assert AniLibriaRows.releaseUrl(8443).equals("https://api.anilibria.app/api/v1/anime/releases/8443");
    }

    void testNormalizeIsThePlugins() {
        assert AniLibriaRows.norm("  Ёлка: Kimi-no  Na wa! ").equals("елка kimi-no na wa");
        assert AniLibriaRows.norm("a–b").equals("a-b");
    }

    void testPickByOriginalAndShownTitle() {
        JSONArray kimi = new JSONArray(SEARCH_KIMI);
        assert AniLibriaRows.pick(kimi, List.of("Kimi no Na wa"), "Твоё имя", 2016).optInt("id") == 6826;
        // the shown title alone, year a year off
        assert AniLibriaRows.pick(kimi, List.of(), "Твоё имя", 2017).optInt("id") == 6826;
        // nothing of the answer names the card: no guess
        assert AniLibriaRows.pick(kimi, List.of("Attack on Titan"), "Атака титанов", 2013) == null;
        // "Kimi ni Todoke" is contained in the 2nd season's name too: the equal name and the year decide
        JSONArray todoke = new JSONArray(SEARCH_TODOKE);
        assert AniLibriaRows.pick(todoke, List.of("Kimi ni Todoke"), "Достучаться до тебя", 2009).optInt("id") == 8697;
        assert AniLibriaRows.pick(todoke, List.of("Kimi ni Todoke 2nd Season"), "Достучаться до тебя 2", 2011).optInt("id") == 9650;
        // two releases left with equal names and the same year: the plugin lists them, the app gives none
        JSONArray twins = new JSONArray("[{\"id\":1,\"year\":2020,\"name\":{\"main\":\"Тест\"}},{\"id\":2,\"year\":2020,\"name\":{\"main\":\"Тест\"}}]");
        assert AniLibriaRows.pick(twins, List.of(), "Тест", 2020) == null;
        // a year far off: not the same anime
        assert AniLibriaRows.pick(todoke, List.of("Kimi ni Todoke"), "Достучаться до тебя", 2022) == null;
    }

    void testQualitiesBestFirst() {
        JSONObject bebop = new JSONObject(BEBOP);
        JSONObject one = AniLibriaRows.episode(bebop, 1, 1);
        List<Online.Track> q = AniLibriaRows.qualities(one);
        assert q.size() == 3 && q.get(0).label().equals("1080p") && q.get(2).label().equals("480p") : q;
        // 1080 is null on the second one: two qualities
        assert AniLibriaRows.qualities(AniLibriaRows.episode(bebop, 1, 2)).size() == 2;
    }

    void testEpisodeByOrdinalAndFilms() {
        JSONObject bebop = new JSONObject(BEBOP);
        assert AniLibriaRows.episode(bebop, 1, 2).optString("name").startsWith("Звёзд");
        assert AniLibriaRows.episode(bebop, 1, 9) == null;
        // a film of the app against a series release: its first episode
        assert AniLibriaRows.episode(bebop, 0, 0).optInt("ordinal") == 1;
        // a one-episode series release is not episode 5
        assert AniLibriaRows.episode(new JSONObject("{\"type\":{\"value\":\"TV\"},\"episodes\":[{\"ordinal\":1}]}"), 1, 5) == null;
        // a movie release: its one episode whatever the numbers
        assert AniLibriaRows.episode(new JSONObject(KIMI_MOVIE), 1, 5).optInt("ordinal") == 1;
    }

    void testALaterSeasonOnlyFromItsOwnRelease() {
        // AniLibria numbers each season's release from 1: season 2 episode 10 is not the first release's 10th (the owner's
        // report, 2026-12-09, «О моём перерождении в меч» S2E10 played S1E10)
        String eps = ",\"type\":{\"value\":\"TV\"},\"episodes\":[{\"ordinal\":10}]}";
        JSONObject first = new JSONObject("{\"name\":{\"main\":\"О моём перерождении в меч\",\"english\":\"Tensei shitara Ken deshita\",\"alternative\":null}" + eps);
        JSONObject second = new JSONObject("{\"name\":{\"main\":\"О моём перерождении в меч 2\",\"english\":\"Tensei shitara Ken deshita 2nd Season\",\"alternative\":null}" + eps);
        JSONObject roman = new JSONObject("{\"name\":{\"main\":\"Сага II\",\"english\":null,\"alternative\":null}" + eps);
        assert AniLibriaRows.episode(first, 1, 10) != null && AniLibriaRows.episode(first, 2, 10) == null;
        assert AniLibriaRows.episode(second, 2, 10) != null && AniLibriaRows.episode(second, 3, 10) == null;
        assert AniLibriaRows.episode(roman, 2, 10) != null;
        // a release with no names at all says nothing of its season
        assert AniLibriaRows.episode(new JSONObject(BEBOP), 2, 1) == null;
    }

    void testRowsAQualityOneVoice() {
        List<Online.Row> rows = AniLibriaRows.rows(AniLibriaRows.episode(new JSONObject(BEBOP), 1, 1), "Cowboy Bebop");
        assert rows.size() == 3 && rows.get(0).quality().equals("1080p") && rows.get(0).voice().equals("AniLibria");
        assert rows.get(0).provider().equals("AniLibria.top") && rows.get(1).url().contains("/720/");
        assert AniLibriaRows.rows(null, "x").isEmpty();
    }

    void testBlocked() {
        assert AniLibriaRows.blocked(new JSONObject("{\"is_blocked_by_geo\":true}")) == AniLibriaRows.BLOCKED_GEO;
        assert AniLibriaRows.blocked(new JSONObject("{\"is_blocked_by_copyrights\":true}")) == AniLibriaRows.BLOCKED_COPYRIGHT;
        assert AniLibriaRows.blocked(new JSONObject(BEBOP)) == null;
    }

    // A release whose english name is an alternative title of the card, not its single original, is the release.
    void testPickByAnAlternativeTitle() {
        JSONArray items = new JSONArray("[{\"id\":7,\"year\":2020,\"name\":{\"main\":\"Вымысел\",\"english\":\"Made Up\",\"alternative\":null}}]");
        assert AniLibriaRows.pick(items, List.of("Nope"), "Нет", 2020) == null;
        assert AniLibriaRows.pick(items, List.of("Nope", "Made Up"), "Нет", 2020).optInt("id") == 7;
    }
}
