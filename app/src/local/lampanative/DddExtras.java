package local.lampanative;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What the online plugin hands DDD besides the link, as it builds it (online_mod.js buildQualityList, attachQualityHeader):
 * the quality list as the X-DDD-Quality header's JSON. No android.*: tested on the Mac (DddExtrasTest).
 */
final class DddExtras {
    private DddExtras() {}

    static final String QUALITY = "X-DDD-Quality";

    // [{"name","url"}] of the usable (http) links once each, "Auto" first when the link played is none of them (DDD
    // names the playing quality by its url); null for fewer than two: nothing to switch between.
    static String qualityJson(List<Online.Track> qualities, String current) {
        List<Online.Track> list = new ArrayList<>();
        for (Online.Track t : qualities) {
            String url = url(t.url());
            if (url.isEmpty() || list.stream().anyMatch(x -> x.url().equals(url))) continue;
            String label = t.label() == null ? "" : t.label().replace("​", "");
            list.add(new Online.Track(label.isEmpty() ? "Quality" : label, url));
        }
        String now = url(current);
        if (list.isEmpty()) return null;
        if (!now.isEmpty() && list.stream().noneMatch(x -> x.url().equals(now))) list.add(0, new Online.Track("Auto", now));
        if (list.size() < 2) return null;
        JSONArray a = new JSONArray();
        try {
            for (Online.Track t : list) a.put(new JSONObject().put("name", t.label()).put("url", t.url()));
        } catch (JSONException e) {
            throw new AssertionError(e); // strings only
        }
        return a.toString();
    }

    private static String url(String u) {
        if (u == null) return "";
        u = u.trim();
        return u.startsWith("//") ? "https:" + u : u.startsWith("http") ? u : "";
    }

    // The link's headers with the quality list added (DDD strips it before asking the server).
    static Map<String, String> withQuality(Map<String, String> headers, String json) {
        if (json == null) return headers;
        Map<String, String> h = new LinkedHashMap<>(headers);
        h.put(QUALITY, json);
        return h;
    }
}
