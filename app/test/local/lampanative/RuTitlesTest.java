package local.lampanative;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

class RuTitlesTest {
    private static final String BE = Workerless.API + "trending/all/week?language=be&page=1";
    private static final String BODY = "{\"results\":["
        + "{\"id\":1,\"name\":\"薬屋\",\"original_name\":\"薬屋\",\"original_language\":\"ja\"},"
        + "{\"id\":1,\"title\":\"Дзюна\",\"original_title\":\"Dune\",\"original_language\":\"en\"},"
        + "{\"id\":2,\"title\":\"Heat\",\"original_title\":\"Heat\",\"original_language\":\"en\"}],"
        + "\"credits\":{\"cast\":[{\"id\":2,\"name\":\"Al\",\"original_name\":\"Al\"}]}}";

    private static byte[] utf(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    void testOnlyUntranslatedTitlesAreRussian() throws Exception {
        List<String> asked = new ArrayList<>();
        String ru = BODY.replace("\"name\":\"薬屋\"", "\"name\":\"Монолог\"").replace("Дзюна", "Дюна").replace("\"title\":\"Heat\"", "\"title\":\"Схватка\"")
            .replace("\"name\":\"Al\"", "\"name\":\"Аль\"");
        JSONObject o = new JSONObject(new String(RuTitles.fill(BE, utf(BODY), u -> {
            asked.add(u);
            return utf(ru);
        }), StandardCharsets.UTF_8));
        JSONArray r = o.getJSONArray("results");
        assert asked.equals(List.of(Workerless.API + "trending/all/week?language=ru&page=1")) : asked;
        assert r.getJSONObject(0).getString("name").equals("Монолог") && r.getJSONObject(0).getString("original_name").equals("薬屋");
        assert r.getJSONObject(1).getString("title").equals("Дзюна"); // the film with the series' id keeps its own
        assert r.getJSONObject(2).getString("title").equals("Схватка");
        assert o.getJSONObject("credits").getJSONArray("cast").getJSONObject(0).getString("name").equals("Al"); // a person
    }

    void testTheAnswerStaysWithoutARussianOne() {
        byte[] body = utf(BODY);
        assert RuTitles.fill(BE, body, u -> {
            throw new IOException("no net");
        }) == body;
    }

    void testNothingIsAskedInVain() {
        RuTitles.Read never = u -> {
            throw new AssertionError(u);
        };
        byte[] body = utf(BODY), done = utf("{\"results\":[{\"id\":3,\"title\":\"Брат\",\"original_title\":\"Брат\",\"original_language\":\"ru\"}]}");
        assert RuTitles.fill(BE.replace("=be", "=uk"), body, never) == body;
        assert RuTitles.fill("https://example.org/?language=be", body, never) == body;
        assert RuTitles.fill(BE, done, never) == done;
    }
}
