package local.lampanative;

import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

class OnlineSkipsTest {
    static String skips = "";
    static java.util.function.Function<Online.Row, OnlineSkips.Ids> ids; // what the provider says of its row's anime
    static final Online.Provider P = new Online.Provider() {
        public String name() { return "t"; }
        public List<Online.Row> find(String t, int s, int e) { return List.of(); }
        public String link(Online.Row r) { return ""; }
        public String skips(Online.Row r) { return skips; }
        public OnlineSkips.Ids anime(Online.Row r) { return ids == null ? null : ids.apply(r); }
    };
    static final Online.Row ROW = new Online.Row("t", "x", "AniDUB", "", "", "u", "", Map.of());

    static Film film(String imdb) {
        return new Film("n", "o", "", "", List.of(), List.of(), imdb, List.of(), "", List.of(), "", List.of());
    }

    static Home.Card card(String type, int id, Boolean anime) {
        return new Home.Card(id, type, "n", "2020", "", 0, "", anime);
    }

    void testSeriesEntry() throws Exception {
        skips = "";
        OnlineSkips.forget();
        ids = null;
        JSONObject o = new JSONObject(OnlineSkips.entry(film("tt123"), card("tv", 5, false), 2, 3, P, ROW));
        JSONArray u = o.getJSONArray("url");
        assert u.getString(0).equals("https://api.theintrodb.org/v4/media?tmdb_id=5&season=2&episode=3") : u;
        assert u.getString(1).equals("https://api.introdb.app/segments?imdb_id=tt123&season=2&episode=3") : u;
        assert OnlineSkips.entry(film(""), card("tv", 5, false), 1, 1, P, ROW).contains("\"url\":\"https://api.theintrodb.org");
    }

    void testNoneCases() throws Exception {
        skips = "";
        OnlineSkips.forget();
        ids = null;
        assert OnlineSkips.entry(film("tt1"), card("movie", 5, false), 0, 0, P, ROW).isEmpty();
        assert OnlineSkips.entry(film("tt1"), card("tv", 5, false), 0, 1, P, ROW).isEmpty() : "special";
        assert OnlineSkips.entry(film("tt1"), card("tv", 0, false), 1, 1, P, ROW).isEmpty() : "not a tmdb id";
        assert OnlineSkips.entry(film("tt1"), card("tv", 5, true), 1, 1, P, ROW).contains("theintrodb") : "the Japan-only card flag is not the plugin's test";
    }

    void testAnimeAniskip() throws Exception {
        skips = "";
        OnlineSkips.forget();
        ids = r -> new OnlineSkips.Ids("", "123", "");
        JSONObject o = new JSONObject(OnlineSkips.entry(film("tt1"), card("tv", 5, false), 1, 1, P, ROW));
        JSONArray a = o.getJSONArray("aniskip");
        assert a.length() == 1 : a; // never a neighbour: its opening showed as a second one (Devils' Crest S1E9)
        assert a.getString(0).startsWith("https://api.aniskip.com/v2/skip-times/123/1?types[]=op") && a.getString(0).endsWith("&episodeLength=0");
        assert !o.has("url") && !o.has("segments");
        a = new JSONObject(OnlineSkips.entry(film(""), card("tv", 5, false), 1, 4, P, ROW)).getJSONArray("aniskip");
        assert a.length() == 1 && a.getString(0).contains("/123/4?") : a;
        ids = r -> new OnlineSkips.Ids("", "123", "", 1); // S1E12 is the second entry's first (Naruto Based)
        assert new JSONObject(OnlineSkips.entry(film(""), card("tv", 5, false), 1, 12, P, ROW)).getJSONArray("aniskip").getString(0).contains("/123/1?");
        ids = null;
    }

    void testProviderWins() throws Exception {
        skips = "{\"url\":\"https://h/skips\"}";
        ids = r -> new OnlineSkips.Ids("", "123", "");
        assert OnlineSkips.entry(film("tt1"), card("tv", 5, false), 1, 1, P, ROW).equals(skips);
        ids = null;
        // TheIntroDB after the balancer's own marks, and only where they have no opening
        JSONArray urls = new JSONObject(OnlineSkips.entry(film("tt1"), card("tv", 5, false), 1, 2, P, ROW)).getJSONArray("url");
        assert urls.length() == 3 && urls.getString(0).equals("https://h/skips") && urls.getString(1).contains("theintrodb") : urls;
        assert OnlineSkips.entry(film("tt1"), card("movie", 5, false), 0, 0, P, ROW).equals(skips) : "a film";
        SearchTitles.fetch = url -> "{\"name\":\"n\",\"original_language\":\"ja\",\"genres\":[{\"id\":16}]}";
        assert OnlineSkips.entry(film("tt1"), card("tv", 918273, false), 1, 2, P, ROW).equals(skips) : "anime the balancer has no id for";
        SearchTitles.fetch = null;
        skips = "{\"segments\":[{\"type\":\"ed\",\"startTime\":2443,\"endTime\":2515}]}";
        JSONObject o = new JSONObject(OnlineSkips.entry(film(""), card("tv", 5, false), 1, 2, P, ROW));
        assert o.getJSONArray("segments").length() == 1 && o.getJSONArray("url").getString(0).contains("theintrodb") : o;
        skips = "{\"segments\":[{\"type\":\"op\",\"startTime\":1,\"endTime\":60}]}";
        assert OnlineSkips.entry(film("tt1"), card("tv", 5, false), 1, 2, P, ROW).equals(skips) : "its own opening is enough";
        skips = "";
        OnlineSkips.forget();
    }

    void testWithoutUrls() throws Exception {
        assert OnlineSkips.withoutUrls("{\"url\":\"u\"}").isEmpty();
        assert new JSONObject(OnlineSkips.withoutUrls("{\"url\":\"u\",\"aniskip\":[\"a\"]}")).has("aniskip");
    }

    void testKodikTimings() throws Exception {
        JSONArray v = new JSONArray("[{\"number\":\"2\",\"data\":{\"player\":\"Kodik\",\"dubbing\":\"AniDUB Online\"},\"skips\":{\"opening\":{\"time\":10,\"length\":90}}},"
            + "{\"number\":\"2\",\"data\":{\"player\":\"Kodik\",\"dubbing\":\"AniDUB\"},\"skips\":{\"opening\":{\"time\":5,\"length\":80},\"ending\":{\"time\":1300,\"length\":60}}},"
            + "{\"number\":\"3\",\"data\":{\"player\":\"Kodik\",\"dubbing\":\"AniDUB\"},\"skips\":{}}]");
        JSONArray out = OnlineSkips.kodikTimings(v, 2, "Озвучка AniDUB");
        assert out.length() == 2 && out.getJSONObject(0).getDouble("startTime") == 5 && out.getJSONObject(0).getDouble("endTime") == 85 : out;
        assert out.getJSONObject(1).getString("type").equals("ed") && out.getJSONObject(1).getDouble("endTime") == 1360;
        assert OnlineSkips.kodikTimings(v, 2, "ab").length() == 0;
        assert OnlineSkips.kodikTimings(v, 3, "AniDUB").length() == 0;
    }

    void testAnimeByShikimoriLooksUpYani() throws Exception {
        skips = "";
        OnlineSkips.forget();
        ids = r -> new OnlineSkips.Ids("9", "", "AniDUB");
        OnlineSkips.yaniFetch = url -> SearchTitles.fetch.get(url);
        SearchTitles.fetch = url -> url.endsWith("/videos")
            ? "{\"response\":[{\"number\":1,\"data\":{\"player\":\"Kodik\",\"dubbing\":\"AniDUB\"},\"skips\":{\"opening\":{\"time\":1,\"length\":89}}}]}"
            : "{\"response\":[{\"anime_id\":77,\"remote_ids\":{\"myanimelist_id\":\"555\"}}]}";
        JSONObject o = new JSONObject(OnlineSkips.entry(film(""), card("tv", 5, true), 1, 1, P, ROW));
        assert o.getJSONArray("aniskip").getString(0).contains("/555/1?") : o;
        assert o.getJSONArray("segments").getJSONObject(0).getDouble("endTime") == 90 : o;
        OnlineSkips.forget();
        SearchTitles.fetch = url -> { throw new java.io.IOException("down"); };
        assert OnlineSkips.entry(film(""), card("tv", 5, true), 1, 1, P, ROW).isEmpty();
        SearchTitles.fetch = null;
        ids = null;
    }

    private static final String YANI_BASE = "{\"response\":[{\"anime_id\":77,\"anime_url\":\"slug\",\"remote_ids\":{\"myanimelist_id\":\"555\"}}]}";

    // A TMDB card (original_language, genres, seasons) and yani answers, for the cards below; urls recorded in `seen`.
    static final List<String> seen = new java.util.ArrayList<>();

    static void net(String tmdb, String full) {
        Workerless.install(new PluginKeys.Loader() {
            public String await() { return "k"; }
            public void invalidate() {}
        });
        seen.clear();
        OnlineSkips.forget();
        OnlineSkips.yaniFetch = url -> SearchTitles.fetch.get(url);
        SearchTitles.fetch = url -> {
            seen.add(url);
            if (url.startsWith(Workerless.API)) return tmdb;
            if (url.contains("need_videos=false")) return full;
            return YANI_BASE;
        };
    }

    static String card(String lang, boolean animated, String seasons) {
        return "{\"original_language\":\"" + lang + "\",\"genres\":[{\"id\":" + (animated ? 16 : 18) + "}],\"seasons\":" + seasons + "}";
    }

    void testAnimeTestIsPluginsRule() throws Exception {
        skips = "";
        OnlineSkips.forget();
        ids = null;
        int id = 9100;
        for (Object[] c : new Object[][] {{"zh", true, true}, {"ko", true, true}, {"ja", false, false}, {"ko", false, false}}) {
            net(card((String) c[0], (Boolean) c[1], "[]"), "");
            KpId.source = null;
            String e = OnlineSkips.entry(film(""), card("tv", ++id, false), 1, 1, P, ROW);
            assert e.contains("\"url\"") == !(Boolean) c[2] && (Boolean) c[2] == (e.contains("aniskip") || e.isEmpty()) : c[0] + " " + c[1] + " " + e;
        }
        SearchTitles.fetch = null;
    }

    void testKinopoiskFallbackUrl() throws Exception {
        skips = "";
        OnlineSkips.forget();
        ids = null;
        net(card("ja", true, "[]"), "");
        KpId.source = new KpId.Source() {
            public int cached(String t, int i) { return 4242; }
            public int resolve(String t, int i, String a, String b, int y, String m) { return 0; }
            public void forget(String t, int i) {}
        };
        JSONObject o = new JSONObject(OnlineSkips.entry(film(""), card("tv", 9200, false), 1, 3, P, ROW));
        assert seen.contains("/anime?limit=1&kp_ids=4242") : seen;
        assert o.getJSONArray("aniskip").getString(0).contains("/555/3?") : o;
        assert OnlineSkips.yaniQuery(new OnlineSkips.Ids("1", "2", ""), 5).equals("shikimori_ids=1");
        assert OnlineSkips.yaniQuery(new OnlineSkips.Ids("", "2", ""), 5).equals("mal_ids=2");
        assert OnlineSkips.yaniQuery(new OnlineSkips.Ids("", "", ""), 0).isEmpty();
        KpId.source = null;
        SearchTitles.fetch = null;
    }

    void testSeasonRule() throws Exception {
        skips = "";
        OnlineSkips.forget();
        ids = null;
        KpId.source = new KpId.Source() {
            public int cached(String t, int i) { return 4242; }
            public int resolve(String t, int i, String a, String b, int y, String m) { return 0; }
            public void forget(String t, int i) {}
        };
        String seasons = "[{\"season_number\":0,\"episode_count\":2},{\"season_number\":1,\"episode_count\":12},{\"season_number\":2,\"episode_count\":12}]";
        // one long yani entry (24 episodes): season 2 episode 3 is its episode 15
        net(card("ja", true, seasons), "{\"response\":{\"episodes\":{\"count\":24}}}");
        JSONObject o = new JSONObject(OnlineSkips.entry(film(""), card("tv", 9300, false), 2, 3, P, ROW));
        assert o.getJSONArray("aniskip").getString(0).contains("/555/15?") : o;
        assert seen.contains("/anime/slug?need_videos=false") : seen;
        // entry too short: the 2nd TV part of the viewing order, no MAL id, so no AniSkip url
        net(card("ja", true, seasons), "{\"response\":{\"episodes\":{\"count\":12},\"viewing_order\":[{\"anime_id\":1,\"type\":{\"alias\":\"tv\"}},"
            + "{\"anime_id\":8,\"type\":{\"alias\":\"movie\"}},{\"anime_id\":2,\"type\":{\"alias\":\"tv\"}}]}}");
        assert OnlineSkips.entry(film(""), card("tv", 9301, false), 2, 3, P, ROW).isEmpty();
        // season 1 and a named id never take the rule
        net(card("ja", true, seasons), "");
        assert OnlineSkips.entry(film(""), card("tv", 9302, false), 1, 3, P, ROW).contains("/555/3?");
        assert !seen.toString().contains("need_videos") : seen;
        KpId.source = null;
        SearchTitles.fetch = null;
    }

    // animeSkip.get's cache: a path asked twice goes out once, a failed one is remembered as failed, nothing expires.
    void testYaniCacheKeepsEverything() throws Exception {
        skips = "";
        OnlineSkips.forget();
        ids = r -> new OnlineSkips.Ids("9", "", "");
        int[] calls = {0};
        OnlineSkips.yaniFetch = url -> SearchTitles.fetch.get(url);
        SearchTitles.fetch = url -> { if (url.startsWith("/")) calls[0]++; return YANI_BASE; };
        for (int i = 0; i < 3; i++) OnlineSkips.entry(film(""), card("tv", 5, true), 1, 1, P, ROW);
        assert calls[0] == 1 : calls[0];
        for (int i = 0; i < 60; i++) { ids = r -> new OnlineSkips.Ids(String.valueOf(calls[0]), "", ""); OnlineSkips.entry(film(""), card("tv", 5, true), 1, 1, P, ROW); }
        int before = calls[0];
        ids = r -> new OnlineSkips.Ids("9", "", "");
        OnlineSkips.entry(film(""), card("tv", 5, true), 1, 1, P, ROW);
        assert calls[0] == before : "the first path was forgotten";
        OnlineSkips.forget();
        ids = null;
        SearchTitles.fetch = null;
    }
}
