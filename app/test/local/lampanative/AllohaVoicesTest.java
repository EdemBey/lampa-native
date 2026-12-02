package local.lampanative;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

class AllohaVoicesTest {
    private static AllohaSign.Source src(String label, boolean def, String... qs) {
        Map<String, String> q = new LinkedHashMap<>();
        for (String x : qs) q.put(x, "https://cdn.test/" + label + "/" + x);
        return new AllohaSign.Source(label, null, def, q);
    }

    // Every labelled track, qualities best first, the asked one selected; the own track keeps the plain address.
    void testVoiceovers() {
        AllohaSign.Source a = src("Дубляж", false, "480", "1080", "720");
        AllohaSign.Source b = src("Original (English) 10", true, "720");
        AllohaSign.Source none = src(null, false, "720");
        String json = AllohaVoices.voiceovers(List.of(a, b, none), a, (s, q) -> (s == a ? "own" : "alt") + "/" + q);
        JSONArray v = new JSONObject(json).getJSONArray("voiceovers");
        assert v.length() == 2 : json;
        JSONObject first = v.getJSONObject(0);
        assert first.getBoolean("selected") && !v.getJSONObject(1).getBoolean("selected") : json;
        assert first.getString("url").equals("own/1080") : json;
        assert first.getJSONArray("qualities").getJSONObject(2).getString("name").equals("480p") : json;
        assert v.getJSONObject(1).getString("id").equals("Original (English)") : json; // survives a renumbering
    }

    // The asked label, the same name without its number, else the default track.
    void testChosen() {
        AllohaSign.Source a = src("Original (English) 9", false, "720");
        AllohaSign.Source b = src("Дубляж", true, "720");
        assert AllohaVoices.chosen(List.of(a, b), "Original (English) 10") == a;
        assert AllohaVoices.chosen(List.of(a, b), "nothing") == b;
        assert AllohaVoices.chosen(List.of(a, b), null) == b;
        assert AllohaVoices.pick(List.of(a, b), "nothing") == null;
    }

    // bnsi.skipTime "90-180,1300-1400" as DDD's inline segments (seconds); 0-0 and short marks vanish.
    void testSegments() {
        String json = AllohaVoices.segments(AllohaSign.skipsOf("90-180,1300-1400"));
        JSONArray s = new JSONObject(json).getJSONArray("segments");
        assert s.length() == 2 : json;
        assert s.getJSONObject(0).getString("type").equals("op") && s.getJSONObject(0).getDouble("startTime") == 90
            && s.getJSONObject(0).getDouble("endTime") == 180 : json;
        assert s.getJSONObject(1).getString("type").equals("ed") && s.getJSONObject(1).getDouble("endTime") == 1400 : json;
        assert AllohaVoices.segments(AllohaSign.skipsOf("0-0,1345-1441")).contains("\"ed\"");
        assert AllohaVoices.segments(AllohaSign.skipsOf("0-0,0-0")).isEmpty();
        assert AllohaVoices.segments(AllohaSign.skipsOf("10-12,0-60")).isEmpty(); // under 5 s; an ending from 0
        assert AllohaVoices.segments(AllohaSign.skipsOf("")).isEmpty();
    }
}
