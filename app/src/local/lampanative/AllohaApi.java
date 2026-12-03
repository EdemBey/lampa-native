package local.lampanative;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** The answers of alloha.mjs's HTTP layer that are decided without a network: what it reads of bnsi, and the route bodies. No android.*. */
final class AllohaApi {
    private AllohaApi() {}

    private static final Pattern IFRAME_HOST = Pattern.compile("(.+\\.)?stravers\\.live", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUBTITLE_HOST = Pattern.compile("(.+\\.)?userplay\\.live", Pattern.CASE_INSENSITIVE);

    // isAllowedIframe(): https on stravers.live only.
    static boolean isAllowedIframe(String u) {
        Web.Url x = u == null ? null : Web.parse(u);
        return x != null && x.scheme().equals("https") && IFRAME_HOST.matcher(x.host()).matches();
    }

    // The /sub.vtt rule: only Alloha's CDN (https, no port, userplay.live), since the helper must not fetch arbitrary hosts.
    static boolean isSubtitleHost(String u) {
        Web.Url x = u == null ? null : Web.parse(u);
        return x != null && x.scheme().equals("https") && x.port().isEmpty() && SUBTITLE_HOST.matcher(x.host()).matches();
    }

    // The plugin's filter (alloha, l.16245): a serial's seasons and their episodes as the player page's fileList.all lists them
    // (all[season][episode][voice]), numeric keys only, ascending; empty for a film or a page without the list.
    static Map<Integer, List<Integer>> seasons(JSONObject fileList) {
        Map<Integer, List<Integer>> out = new java.util.TreeMap<>();
        JSONObject all = fileList == null || !"serial".equals(fileList.optString("type")) ? null : fileList.optJSONObject("all");
        for (java.util.Iterator<String> s = all == null ? java.util.Collections.emptyIterator() : all.keys(); s.hasNext(); ) {
            String sk = s.next();
            JSONObject eps = all.optJSONObject(sk);
            if (!sk.matches("\\d+") || eps == null) continue;
            List<Integer> list = new ArrayList<>();
            for (java.util.Iterator<String> e = eps.keys(); e.hasNext(); ) {
                String ek = e.next();
                if (ek.matches("\\d+")) list.add(Integer.parseInt(ek));
            }
            list.sort(null);
            if (!list.isEmpty()) out.put(Integer.parseInt(sk), list);
        }
        return out;
    }

    private static boolean truthy(Object v) {
        if (v == null || v == JSONObject.NULL) return false;
        if (v instanceof String s) return !s.isEmpty();
        if (v instanceof Number n) return n.doubleValue() != 0;
        if (v instanceof Boolean b) return b;
        return true;
    }

    // bnsi.hlsSource as resolveInfo() of alloha.mjs reads it: the first link of each quality, and only tracks that have one.
    static List<AllohaSign.Source> sources(JSONArray hlsSource) {
        List<AllohaSign.Source> out = new ArrayList<>();
        for (int i = 0; hlsSource != null && i < hlsSource.length(); i++) {
            JSONObject x = hlsSource.optJSONObject(i);
            if (x == null) continue;
            Map<String, String> qualities = new LinkedHashMap<>();
            JSONObject q = x.optJSONObject("quality");
            List<String> labels = new ArrayList<>();
            for (java.util.Iterator<String> it = q == null ? java.util.Collections.emptyIterator() : q.keys(); it.hasNext(); ) {
                labels.add(it.next());
            }
            for (String label : labels) {
                String link = "";
                for (String part : String.valueOf(q.opt(label)).split(" or ", -1)) {
                    if (!part.isEmpty()) {
                        link = part;
                        break;
                    }
                }
                if (!link.isEmpty()) qualities.put(label, link);
            }
            if (qualities.isEmpty()) continue;
            String label = truthy(x.opt("label")) ? String.valueOf(x.opt("label")) : null;
            Object id = x.opt("audioId");
            out.add(new AllohaSign.Source(label, id == null || id == JSONObject.NULL ? null : String.valueOf(id),
                truthy(x.opt("default")), qualities));
        }
        return out;
    }

    // bnsi.tracks: the subtitle tracks that have a link and a label.
    static List<AllohaSign.Subtitle> subtitles(JSONArray tracks) {
        List<AllohaSign.Subtitle> out = new ArrayList<>();
        for (int i = 0; tracks != null && i < tracks.length(); i++) {
            JSONObject x = tracks.optJSONObject(i);
            if (x == null || !truthy(x.opt("src")) || !truthy(x.opt("label"))) continue;
            out.add(new AllohaSign.Subtitle(String.valueOf(x.opt("label")), truthy(x.opt("default")), String.valueOf(x.opt("src"))));
        }
        return out;
    }

    // The search's query as the plugin's alloha search asks it: the Kinopoisk id, else the IMDb id; "" with neither.
    static String query(int kp, String imdb) {
        return kp > 0 ? "kinopoisk=" + kp : imdb == null || imdb.isEmpty() ? "" : "imdb=" + Url.enc(imdb);
    }

    // The second ask: only after a Kinopoisk answer with no player, and only when an IMDb id (not the same number) exists.
    static String again(int kp, String imdb) {
        return kp > 0 && imdb != null && !imdb.isEmpty() && !imdb.equals(String.valueOf(kp)) ? "imdb=" + Url.enc(imdb) : "";
    }

    // "Something" in the plugin's alloha_api_search: a data entry of type Alloha with an iframeUrl.
    static boolean hasPlayer(String body) {
        try {
            JSONArray data = new JSONObject(body).optJSONArray("data");
            for (int i = 0; data != null && i < data.length(); i++) {
                JSONObject p = data.optJSONObject(i);
                if (p != null && "Alloha".equals(p.optString("type")) && !p.optString("iframeUrl").isEmpty()) return true;
            }
        } catch (org.json.JSONException e) {
            // an answer that isn't the JSON is nothing
        }
        return false;
    }
}
