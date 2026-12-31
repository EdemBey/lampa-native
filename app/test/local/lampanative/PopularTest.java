package local.lampanative;

import java.util.List;
import org.json.JSONObject;

class PopularTest {
    void testAskAndAnswer() throws Exception {
        JSONObject v = new JSONObject(Popular.body("SK", true, 3, 2016, 0)).getJSONObject("variables");
        assert v.getString("c").equals("SK") && v.getInt("o") == 40 && v.getInt("n") == 20 && v.getJSONObject("f").getJSONArray("objectTypes").getString(0).equals("SHOW") : v;
        assert v.getJSONObject("f").getJSONObject("releaseYear").toString().equals("{\"min\":2016}") && !Popular.body("SK", false, 1, 0, 0).contains("releaseYear");
        String answer = "{\"data\":{\"popularTitles\":{\"edges\":[{\"node\":{\"content\":{\"externalIds\":{\"tmdbId\":\"247718\"}}}},"
            + "{\"node\":{\"content\":{\"externalIds\":{\"tmdbId\":null}}}},{\"node\":{\"content\":{\"externalIds\":{\"tmdbId\":\"5920\"}}}},{\"node\":null}]}}}";
        assert Popular.paths(answer, true).equals(List.of("tv/247718", "tv/5920")) && !Popular.last(answer);
        assert Popular.last("{\"data\":{\"popularTitles\":{\"edges\":[]}}}");
        try {
            Popular.paths("{\"errors\":[{}]}", true);
            assert false : "an error is no empty list";
        } catch (org.json.JSONException e) {
            // said on the screen
        }
    }

    void testAPluginsSourceReplacesTheApps() throws Exception {
        String ok = "{\"url\":\"https://example.com/q\",\"query\":\"q($c)\",\"countries\":\"SK CZ\"}";
        try {
            Popular.use(List.of("junk", ok));
            assert Popular.source().url().equals("https://example.com/q") && Popular.body("SK", true, 1, 0, 0).contains("q($c)");
        } finally {
            Popular.use(List.of());
        }
        assert Popular.source().url().contains("justwatch");
        for (String bad : List.of(ok.replace("https", "http"), ok.replace("example.com/q", "u@example.com/q"), ok.replace("SK CZ", "sk"), ok.replace("$c", "c"))) assert Popular.parse(bad) == null : bad;
    }

    void testTheRowsRules() throws Exception {
        String old = "{\"url\":\"https://example.com/q\",\"query\":\"q($c)\",\"countries\":\"SK CZ\"";
        assert Popular.parse(old + "}").taste().equals(Popular.source().taste()) : "an older plugin's: the app's own";
        Popular.Taste t = Popular.parse(old + ",\"genres\":\"28 act,99 doc\",\"votes\":0,\"seen\":50,\"mirror\":{\"BY\":\"ru.json\"}}").taste();
        assert t.equals(new Popular.Taste(java.util.Map.of("28", "act", "99", "doc"), 0, 50, java.util.Map.of("BY", "ru.json"))) : t;
        for (String bad : List.of("\"genres\":\"28\"", "\"seen\":-1", "\"mirror\":{\"BY\":\"../x.json\"}", "\"mirror\":{\"by\":\"ru.json\"}", "\"mirror\":[]")) assert Popular.parse(old + "," + bad + "}") == null : bad;
        try {
            Popular.use(List.of(old + ",\"mirror\":{\"BY\":\"ru.json\"}}"));
            assert KpPopular.url("BY").equals("https://edembey.github.io/kp-mirror/lists/ru.json") && KpPopular.url("RU").isEmpty();
        } finally {
            Popular.use(List.of());
        }
        assert KpPopular.url("RU").endsWith("/ru.json") && KpPopular.url("US").isEmpty() && KpPopular.url("").isEmpty();
    }

    void testTheApksSource() throws Exception {
        PluginIndex i = PluginIndex.read(java.nio.file.Files.readString(java.nio.file.Path.of("app/assets/plugins/plugins.json")), PluginIndex.OUR_URL, PluginIndex.OUR_KEY);
        PluginIndex.Entry e = i.plugins().stream().filter(x -> x.part().equals(Popular.PART)).findFirst().orElseThrow();
        assert e.ours() && Popular.source().equals(Popular.parse(e.data())) : e.data();
    }
}
