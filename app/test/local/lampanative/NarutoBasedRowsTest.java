package local.lampanative;

import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

class NarutoBasedRowsTest {
    // The shapes the plugin's code reads (/api/series/<slug>, /api/catalog, /api/player/based); values are made up.
    private static final String SERIES = """
        {"ok":true,"data":{"series":{"slug":"jjk","titleRussian":"Магическая битва","titleEnglish":"Jujutsu Kaisen","seasons":[
           {"slug":"s1","aliases":["s1b"],"year":2020},{"slug":"s2","year":2023},{"slug":"s3"}]},
         "episodes":[
           {"slug":"e1","seasonSlug":"s1","episodeNumber":1,"malId":"40748","mirrors":[
             {"sourceCode":4,"token":"t4","language":"sub"},{"sourceCode":"14","token":"t14","language":"dub"},
             {"sourceCode":4,"token":"t4","language":"sub"},{"sourceCode":99,"token":"x","language":"sub"}]},
           {"slug":"e1","seasonSlug":"s1","episodeNumber":9,"mirrors":[]},
           {"slug":"e2","seasonSlug":"s1b","episodeNumber":2,"mirrors":[{"sourceCode":"5","token":"t5","language":"sub"}]},
           {"slug":"e3","seasonSlug":"s2","episodeNumber":1,"malId":"51009","mirrors":[{"sourceCode":"4","token":"***","language":"sub"},{"sourceCode":"26","token":"t26","language":"sub"}]},
           {"slug":"e4","seasonSlug":"s3","episodeNumber":1,"mirrors":[{"sourceCode":"4","token":"***","language":"sub"}]}]}}""";

    void testUrls() {
        assert NarutoBasedRows.catalogUrl("Магическая битва").equals("https://anime.home.kopenkin.tech/api/catalog?page=1&q=%D0%9C%D0%B0%D0%B3%D0%B8%D1%87%D0%B5%D1%81%D0%BA%D0%B0%D1%8F%20%D0%B1%D0%B8%D1%82%D0%B2%D0%B0");
        assert NarutoBasedRows.seriesUrl("a b/c").equals("https://anime.home.kopenkin.tech/api/series/a%20b%2Fc");
        assert NarutoBasedRows.proxied("https://x/y?a=1").equals("https://r.jina.ai/https%3A%2F%2Fx%2Fy%3Fa%3D1");
        assert NarutoBasedRows.payload(new JSONObject("{\"ok\":false,\"data\":{}}")) == null;
        assert NarutoBasedRows.payload(new JSONObject("{\"series\":[]}")).has("series") && NarutoBasedRows.payload(new JSONObject("{\"data\":{\"a\":1}}")).has("a");
        assert NarutoBasedRows.jsonText("Markdown: {\"a\":2} end").getInt("a") == 2;
        boolean threw = false;
        try {
            NarutoBasedRows.jsonText("no json");
        } catch (org.json.JSONException e) {
            threw = true;
        }
        assert threw;
    }

    void testSeasonsAndRows() {
        JSONObject p = NarutoBasedRows.series(new JSONObject(SERIES));
        // s3 has only a starred token: not a playable season; the second "e1" slug is a duplicate and dropped
        assert p != null && NarutoBasedRows.seasons(p).size() == 2;
        List<Online.Row> r = NarutoBasedRows.rows(p, 1, 1, "JJK");
        assert r.size() == 2 && r.get(0).voice().equals("Subtitles") && r.get(1).voice().equals("Dub") : r;
        assert r.get(0).url().equals("https://anime.home.kopenkin.tech/api/lampa/play/e1?language=sub") && r.get(0).quality().equals("auto");
        // the same source pair once, only the language's own mirrors, the anime id and number of the episode
        assert r.get(0).page().equals("https://anime.home.kopenkin.tech/api/player/based?source=4%3At4&malId=40748&episode=1") : r.get(0).page();
        assert r.get(1).page().endsWith("source=14%3At14&malId=40748&episode=1") && NarutoBasedRows.malId(r.get(0).page()).equals("40748");
        // season 1 episode 2 sits in the season by an alias, has only "sub"; season 0 / episode 0: the first ones
        assert NarutoBasedRows.rows(p, 1, 2, "JJK").size() == 1 && NarutoBasedRows.rows(p, 1, 2, "JJK").get(0).page().endsWith("source=5%3At5");
        assert NarutoBasedRows.rows(p, 0, 0, "JJK").size() == 2;
        assert NarutoBasedRows.rows(p, 2, 1, "JJK").get(0).url().endsWith("/e3?language=sub") && NarutoBasedRows.rows(p, 3, 1, "JJK").isEmpty();
        assert NarutoBasedRows.rows(p, 1, 5, "JJK").isEmpty();
        assert NarutoBasedRows.series(new JSONObject("{\"series\":{},\"episodes\":[]}")) == null;
    }

    // Mushoku Tensei as the site has it: a season per MAL entry, a special between them; TMDB has 23, 24 and 14 episodes
    private static final int[][] MUSHOKU = {{39535, 11}, {45576, 12}, {55818, 1}, {51179, 12}, {55888, 12}, {59193, 14}};

    private static JSONObject mushoku() {
        JSONArray seasons = new JSONArray(), eps = new JSONArray();
        for (int[] s : MUSHOKU) {
            seasons.put(new JSONObject().put("slug", "m" + s[0]));
            for (int e = s[1]; e > 0; e--) eps.put(new JSONObject().put("slug", s[0] + "-" + e).put("seasonSlug", "m" + s[0]).put("episodeNumber", e)
                .put("malId", s[0]).put("mirrors", new JSONArray("[{\"sourceCode\":26,\"token\":\"t\",\"language\":\"dub\"}]")));
        }
        return new JSONObject().put("series", new JSONObject().put("seasons", seasons)).put("episodes", eps);
    }

    private static WatchPlaceStore.WatchCard card(int... episodes) {
        List<WatchPlaceStore.TmdbSeason> s = new java.util.ArrayList<>();
        for (int i = 0; i < episodes.length; i++) s.add(new WatchPlaceStore.TmdbSeason(i + 1, episodes[i]));
        return new WatchPlaceStore.WatchCard("tmdb_94664", 94664, "無職転生", true, s.size(), s, null);
    }

    private static String slug(WatchPlaceStore.WatchCard c, Map<Integer, Integer> arm, int season, int episode) {
        JSONObject p = mushoku();
        // 0: arm has no TMDB season for the entry; missing: the lookup failed
        WatchPlaceRow.Placed all = WatchPlaceRow.placeAll(c, NarutoBasedRows.NAME, NarutoBasedRows.elements(p), null, true, mal -> {
            Integer s = arm.get(Integer.parseInt(mal));
            return s == null ? new WatchPlace.Arm(0, 0, 0, true, false) : s == 0 ? new WatchPlace.Arm(0, 0, 0, true, true) : new WatchPlace.Arm(0, 94664, s, false, false);
        });
        int[] at = NarutoBasedRows.siteOf(c, all, MUSHOKU.length, season, episode);
        List<Online.Row> r = at == null ? List.of() : NarutoBasedRows.rows(p, at[0], at[1], "x");
        return r.isEmpty() ? "" : r.get(0).url().replaceAll(".*/play/|\\?.*", "");
    }

    void testEpisodeIsPlacedByItsMalEntry() {
        Map<Integer, Integer> arm = Map.of(39535, 1, 45576, 1, 55818, 0, 51179, 2, 55888, 2, 59193, 3);
        WatchPlaceStore.WatchCard c = card(23, 24, 14);
        assert slug(c, arm, 2, 11).equals("51179-11") : slug(c, arm, 2, 11); // was 45576-11, season 1's second part
        assert slug(c, arm, 1, 11).equals("39535-11") && slug(c, arm, 1, 12).equals("45576-1") && slug(c, arm, 1, 23).equals("45576-12");
        assert slug(c, arm, 2, 13).equals("55888-1") && slug(c, arm, 2, 24).equals("55888-12") && slug(c, arm, 3, 1).equals("59193-1");
        assert slug(c, arm, 3, 15).isEmpty() && slug(c, arm, 4, 1).isEmpty();
        // arm down: season 1 by the site's numbers, no guess at a season the site splits its own way
        assert slug(c, Map.of(), 1, 3).equals("39535-3") && slug(c, Map.of(), 2, 11).isEmpty();
        // nothing fills TMDB's seasons, yet arm says the site's first one is season 3: not played as season 1 (Attack on Titan)
        assert slug(card(25, 25, 25), Map.of(39535, 3, 45576, 3, 55818, 0, 51179, 3, 55888, 3, 59193, 3), 1, 1).isEmpty();
        // as many seasons and the same length: the site's own number stands against arm's (Jujutsu Kaisen's third)
        assert slug(card(11, 9, 9, 9, 9, 14), Map.of(39535, 1, 45576, 1, 55818, 0, 51179, 1, 55888, 1, 59193, 1), 6, 2).equals("59193-2");
        // as many seasons as TMDB, two of them in arm's one: the later is not that season (Attack on Titan's finale as S4E1)
        assert slug(card(11, 9, 9, 9, 9, 28), Map.of(39535, 1, 45576, 6, 55818, 6, 51179, 6, 55888, 6, 59193, 6), 6, 1).isEmpty();
        // the skip marks are asked by the entry's own number
        String page = NarutoBasedRows.rows(mushoku(), 2, 1, "x").get(0).page();
        assert NarutoBasedRows.malId(page).equals("45576") && NarutoBasedRows.malEpisode(page) == 1 && NarutoBasedRows.malEpisode("") == 0;
        // as many seasons as TMDB: the site's own numbers; a page without the card: as asked
        assert slug(card(11, 12, 1, 12, 12, 14), Map.of(), 4, 2).equals("51179-2") && slug(null, Map.of(), 1, 2).equals("39535-2");
    }

    // Naruto's list also has Boruto (arm: another show) and films without a MAL id: neither is a season of Naruto
    void testForeignAndUnnamedSeasons() {
        JSONObject p = new JSONObject().put("series", new JSONObject().put("seasons", new JSONArray("[{\"slug\":\"a\"},{\"slug\":\"b\"},{\"slug\":\"c\"}]")));
        JSONArray m = new JSONArray("[{\"sourceCode\":26,\"token\":\"t\",\"language\":\"dub\"}]");
        p.put("episodes", new JSONArray().put(new JSONObject().put("slug", "film").put("seasonSlug", "a").put("episodeNumber", 1).put("mirrors", m))
            .put(new JSONObject().put("slug", "boruto").put("seasonSlug", "b").put("episodeNumber", 1).put("malId", 34566).put("mirrors", m))
            .put(new JSONObject().put("slug", "own").put("seasonSlug", "c").put("episodeNumber", 1).put("malId", 20).put("mirrors", m)));
        WatchPlaceStore.WatchCard c = card(52, 52, 54);
        WatchPlaceRow.Placed all = WatchPlaceRow.placeAll(c, NarutoBasedRows.NAME, NarutoBasedRows.elements(p), null, true,
            mal -> mal.equals("20") ? new WatchPlace.Arm(0, 94664, 0, false, false) : new WatchPlace.Arm(0, 70881, 1, false, false));
        assert NarutoBasedRows.siteOf(c, all, 3, 1, 1) == null && NarutoBasedRows.siteOf(c, all, 3, 2, 1) == null;
        assert NarutoBasedRows.siteOf(c, all, 3, 3, 1)[0] == 3;
    }

    // The catalog's substring hits for a short alternative title are not the card's: only a name of the card's counts
    void testNamed() {
        JSONArray found = new JSONArray("[{\"slug\":\"orphen\",\"titleEnglish\":\"Sorcerous Stabber Orphen\"},"
            + "{\"slug\":\"jjk\",\"titleRussian\":\"Магическая Битва\",\"titleRomaji\":\"Jujutsu Kaisen\"},{\"slug\":\"e\",\"showTitle\":\"Jujutsu  kaisen!\"}]");
        assert NarutoBasedRows.named(found, List.of("Breaking Bad", "BB", "Во все тяжкие")).length() == 0;
        JSONArray jjk = NarutoBasedRows.named(found, java.util.Arrays.asList("магическая битва", null, ""));
        assert jjk.length() == 1 && jjk.getJSONObject(0).getString("slug").equals("jjk");
        assert NarutoBasedRows.named(found, List.of("Jujutsu Kaisen")).length() == 2; // the series and an episode of it
        assert NarutoBasedRows.named(null, List.of("x")).length() == 0;
    }

    void testCandidates() {
        JSONArray series = new JSONArray("[{\"slug\":\"jjk\",\"titleRussian\":\"Магическая битва\",\"titleRomaji\":\"Jujutsu Kaisen\","
            + "\"seasons\":[{\"year\":\"2020\",\"episodesWithPayload\":24},{\"year\":2023,\"episodesWithPayload\":\"23\"}]}]");
        Online.Candidate c = NarutoBasedRows.seriesCandidates(series, "x").get(0);
        assert c.title().equals("Магическая битва") && c.year().equals("2023") && c.key().equals("jjk") && c.data().equals("jjk");
        assert c.info().equals("Jujutsu Kaisen / Seasons: 2 / Episodes: 47") : c.info();
        JSONArray eps = new JSONArray("[{\"slug\":\"a\",\"showTitleRussian\":\"Шоу\",\"episodeNumber\":3,\"title\":\"Имя\",\"releasedAt\":\"2021-06-15T12:00:00Z\"},{\"slug\":\"a\"}]");
        List<Online.Candidate> e = NarutoBasedRows.episodeCandidates(eps, "x");
        // one a slug; the key is empty so the choice is never kept; the title is "show · Episode n — name"
        assert e.size() == 1 && e.get(0).title().equals("Шоу · Episode 3 — Имя") && e.get(0).key().isEmpty() && e.get(0).data() instanceof JSONObject;
        assert e.get(0).info().equals("Имя / Seasons: 1 / Episodes: 1") && e.get(0).year().length() == 4;
    }

    void testQualities() {
        JSONObject p = new JSONObject("""
            {"ok":true,"data":{"sources":[
              {"quality":"720p","src":"//a/720.mp4","provider":"Mail.ru"},{"quality":"1080p","src":"/p/1080","provider":"dzen"},
              {"quality":"720p","src":"https://b/720.mp4","provider":"VK"},{"quality":"","src":"https://c/auto.mp4"},{"src":""}]}}""");
        JSONObject d = NarutoBasedRows.payload(p);
        Map<String, String> map = NarutoBasedRows.qualityMap(d);
        // best quality first, the preferred provider (vk before mail) takes a label; a relative link hangs off the site
        assert map.keySet().toString().equals("[1080p, 720p, auto]") && map.get("720p").equals("https://b/720.mp4") : map;
        assert map.get("1080p").equals("https://anime.home.kopenkin.tech/p/1080") && NarutoBasedRows.best(map).equals(map.get("1080p"));
        // the options: provider order (dzen, vk, mail, none), a label once
        assert NarutoBasedRows.options(d).stream().map(Online.Track::label).toList().equals(List.of("1080p", "720p", "auto")) : NarutoBasedRows.options(d);
        assert NarutoBasedRows.options(d).get(1).url().equals("https://b/720.mp4");
        // a lone src answer
        JSONObject one = new JSONObject("{\"src\":\"//x/y.mp4\",\"quality\":\"480p\",\"provider\":\"vk\"}");
        assert NarutoBasedRows.qualityMap(one).get("480p").equals("https://x/y.mp4") && NarutoBasedRows.options(one).size() == 1;
        assert NarutoBasedRows.best(NarutoBasedRows.qualityMap(new JSONObject("{}"))).isEmpty();
        // the best height for "Where to watch": 1080 here, 0 when only "auto" or nothing is listed
        assert NarutoBasedRows.height(map) == 1080 && NarutoBasedRows.height(Map.of("auto", "x")) == 0 && NarutoBasedRows.height(Map.of()) == 0;
    }
}
