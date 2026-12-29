package local.lampanative;

import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

class KindsTest {
    private static JSONObject kind(String id, boolean tv, String with, String without) throws Exception {
        return new JSONObject().put("id", id).put("name", id).put("tv", tv).put("with", with).put("without", without).put("keywords", id.equals("multtv") ? "7" : "");
    }

    private static JSONArray four() throws Exception {
        return new JSONArray().put(kind("movie", false, "", "16")).put(kind("tv", true, "", "16|5")).put(kind("multtv", true, "16", "")).put(kind("shows", true, "5|6", ""));
    }

    private static String data(JSONArray a) throws Exception {
        return new JSONObject().put("kinds", a).toString();
    }

    // A plugin's rules go where the app's were: the filter, the sections, the Catalog, Home; without it the app's are back.
    void testAPluginsRulesReplaceTheApps() throws Exception {
        try {
            Kinds.use(List.of("junk", data(four().put(kind("docs", true, "99", "")))));
            assert Kinds.all().size() == 5 && Kinds.shows().equals("5%7C6");
            assert new MenuLists.Filter("docs", "", Set.of(), Set.of(), "").url(1).contains("discover/tv?with_genres=99&");
            assert Categories.home("Popular TV shows").query().endsWith("with_genres=5%7C6") && Categories.home("Popular series").query().endsWith("without_genres=16%7C5");
            assert Person.Filters.START.tmdbUrl("", 1).contains("discover/") && Categories.rows("shows", java.time.LocalDate.of(2026, 12, 29)).get(0).query().contains("5%7C6");
        } finally {
            Kinds.use(List.of());
        }
        assert Kinds.shows().equals("10763%7C10764%7C10767") && Kinds.all().size() == 6;
        assert new MenuLists.Filter("docs", "", Set.of(), Set.of(), "").url(1).contains("discover/movie?") : "a type that went with its plugin: Movies";
    }

    void testAKindOfTwoGenresAsksForBoth() throws Exception {
        try {
            Kinds.use(List.of(data(four().put(kind("fun", true, "16,35", "")))));
            MenuLists.Filter f = new MenuLists.Filter("fun", "", Set.of(), Set.of(), "");
            assert f.url(1).contains("with_genres=16,35&") && f.keeps(new JSONObject("{\"genres\":[{\"id\":35},{\"id\":16}]}")) && !f.keeps(new JSONObject("{\"genres\":[{\"id\":16}]}"));
        } finally {
            Kinds.use(List.of());
        }
    }

    void testRulesThatCantBeUsedAreRefused() throws Exception {
        assert Kinds.parse(data(four())) != null;
        assert Kinds.parse("") == null && Kinds.parse("{}") == null && Kinds.parse(data(new JSONArray())) == null;
        JSONObject[] bad = {kind("x", true, "16&api_key=1", ""), kind("x y", true, "", ""), kind("movie", false, "", ""), kind("x", true, "", "").put("lang", "ja|en"),
            kind("x", true, "", "").put("keywords", "a"), kind("x", true, "", "").put("keywords", "1|2"), kind("x", true, "", "").put("name", " ")};
        for (JSONObject b : bad) assert Kinds.parse(data(four().put(b))) == null : b;
        for (int i = 0; i < 4; i++) { // each one the screens need
            JSONArray a = four();
            a.remove(i);
            assert Kinds.parse(data(a)) == null : i;
        }
    }

    // The plugin inside the APK is there, can be read, and says today what the app has built in.
    void testTheApksRules() throws Exception {
        PluginIndex i = PluginIndex.read(java.nio.file.Files.readString(java.nio.file.Path.of("app/assets/plugins/plugins.json")), PluginIndex.OUR_URL, PluginIndex.OUR_KEY);
        PluginIndex.Entry e = i.plugins().stream().filter(x -> x.part().equals(Kinds.PART)).findFirst().orElseThrow();
        assert !e.code() && e.ours() && Kinds.parse(e.data()).equals(Kinds.all()) : e.data();
    }
}
