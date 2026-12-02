package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The pure part of what the player is told of an Alloha episode: its voices (alloha.mjs /voiceovers) and its skip marks. */
final class AllohaVoices {
    private AllohaVoices() {}

    // alloha-sign.mjs bareLabel: a trailing number goes (Alloha renumbers a track between episodes).
    static String bare(String label) {
        return String.valueOf(label).replaceFirst("\\s+\\d+$", "");
    }

    // The track a player asked for by label: the exact one, else the same name without its number; null when neither.
    static AllohaSign.Source pick(List<AllohaSign.Source> sources, String label) {
        if (label == null || label.isEmpty()) return null;
        for (AllohaSign.Source s : sources) if (label.equals(s.label())) return s;
        for (AllohaSign.Source s : sources) if (s.label() != null && bare(s.label()).equals(bare(label))) return s;
        return null;
    }

    // sourceFor(): the asked track, else the default one, else the first.
    static AllohaSign.Source chosen(List<AllohaSign.Source> sources, String label) {
        AllohaSign.Source hit = pick(sources, label);
        for (AllohaSign.Source s : sources) if (hit == null && s.isDefault()) hit = s;
        return hit != null || sources.isEmpty() ? hit : sources.get(0);
    }

    private static int digits(String label) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{3,4})").matcher(label);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    // The track's qualities, best first.
    static List<String> labels(AllohaSign.Source s) {
        List<String> out = new ArrayList<>(s.qualities().keySet());
        out.sort((a, b) -> Integer.compare(digits(b), digits(a)));
        return out;
    }

    /**
     * /voiceovers of alloha.mjs: every labelled track as a stream with its own quality list, the asked one selected.
     * url(source, quality) is the proxy's address for that stream (null: not running, the entry is left out).
     */
    static String voiceovers(List<AllohaSign.Source> sources, AllohaSign.Source selected,
                             BiFunction<AllohaSign.Source, String, String> url) throws JSONException {
        JSONArray out = new JSONArray();
        for (AllohaSign.Source s : sources) {
            List<String> labels = labels(s);
            if (s.label() == null || labels.isEmpty()) continue;
            String best = url.apply(s, labels.get(0));
            if (best == null) continue;
            JSONArray qualities = new JSONArray();
            for (String q : labels) qualities.put(new JSONObject().put("name", q.matches("\\d+") ? q + "p" : q).put("url", url.apply(s, q)));
            out.put(new JSONObject().put("id", bare(s.label())).put("name", s.label()).put("selected", s == selected)
                .put("url", best).put("qualities", qualities));
        }
        return new JSONObject().put("voiceovers", out).toString();
    }

    /**
     * The row's own opening and ending as an X-DDD-Segments entry, {"segments":[...]}: the same marks DDD would read
     * from alloha.mjs /skips (skipsOf), with its url reader's filters (a mark under 5 s, or an ending from 0, is dropped).
     * "" when there are none.
     */
    @SuppressWarnings("unchecked")
    static String segments(Map<String, Object> skips) throws JSONException {
        JSONArray out = new JSONArray();
        for (String[] kind : new String[][] {{"intro", "op"}, {"credits", "ed"}}) {
            Object list = skips == null ? null : skips.get(kind[0]);
            for (Object o : list instanceof List<?> l ? l : List.of()) {
                Map<String, Object> m = (Map<String, Object>) o;
                long a = ((Number) m.get("start_ms")).longValue();
                long b = ((Number) m.get("end_ms")).longValue();
                if (b - a < 5000 || ("ed".equals(kind[1]) && a == 0)) continue;
                out.put(new JSONObject().put("type", kind[1]).put("startTime", a / 1000.0).put("endTime", b / 1000.0));
            }
        }
        return out.length() == 0 ? "" : new JSONObject().put("segments", out).toString();
    }
}
