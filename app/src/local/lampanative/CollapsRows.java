package local.lampanative;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The pure part of Collaps (online_mod.js collaps, lines 7033-7400): the two embed requests' urls and headers, the
 * makePlayer({...}) object of the answer, and the episodes (or the film) as rows with their stream and subtitle links.
 * Collaps (DASH) is the same balancer with prefer_dash (line 19300). Deviating from the plugin on purpose (the owner's call, 2026-12-10): each audio name is a voice row of its own.
 */
final class CollapsRows {
    private CollapsRows() {}

    static final String NAME = "Collaps";
    static final String NAME_DASH = "Collaps (DASH)";
    static final String DOWN = "Collaps doesn't answer";
    static final String NO_LINK = "Collaps: no link for this one";
    private static final String HOST = "https://api.nextembed.ws"; // line 7042
    // The plugin's Chrome user agent (Utils.baseUserAgent, line 2341)
    static final String UA = CdnVideoHubRows.UA;
    private static final String EMBED = "//api.nextembed.ws/embed/"; // line 7045; the scheme follows prefer_http
    private static final String EMBED2 = "//api.kinogram.best/embed/"; // line 7046
    private static final Pattern PLAYER = Pattern.compile("makePlayer\\((\\{.*?\\})\\);");

    // collaps_api_search: kp/<id> when there is a Kinopoisk id, else imdb/<id>.
    static String api(int kp, String imdb) {
        return kp > 0 ? "kp/" + kp : "imdb/" + imdb;
    }

    static String url(String api, boolean second) {
        return (Prefs.http() ? "http:" : "https:") + (second ? EMBED2 : EMBED) + api;
    }

    // play_headers (line 7062): no proxy, not Lampa's player, Android - which the app counts as.
    static Map<String, String> headers() {
        return Map.of("User-Agent", UA, "Origin", HOST, "Referer", HOST + "/");
    }

    // collaps_api_search's error test: a 404 with no body (Net.send gives "{}" for none) or one saying the video is unavailable.
    static boolean unavailable(int code, String body) {
        return code == 404 && (body == null || body.isBlank() || body.trim().equals("{}") || body.contains("видео недоступно"));
    }

    // The live page's p2p block holds a JS function and `300 * 1000`, which org.json cannot read and nothing here uses.
    // shortcut: brace counting ignores braces inside strings; upgrade if the site puts one in p2p.
    static String noP2p(String js) {
        Matcher m = Pattern.compile(",?\\s*p2p\\s*:\\s*\\{").matcher(js);
        if (!m.find()) return js;
        int depth = 1, i = m.end();
        while (i < js.length() && depth > 0) {
            char c = js.charAt(i++);
            if (c == '{') depth++;
            else if (c == '}') depth--;
        }
        return js.substring(0, m.start()) + js.substring(i);
    }

    // parse(): the makePlayer({...}) object, its seasons sorted by number; null when there is none. The plugin evals it as
    // a JS literal; org.json reads the JSON-like rest (unquoted keys, single quotes) once p2p is cut.
    static JSONObject player(String text) {
        Matcher m = PLAYER.matcher((text == null ? "" : text).replace("\n", ""));
        if (!m.find()) return null;
        try {
            JSONObject json = new JSONObject(noP2p(m.group(1)));
            JSONObject pl = json.optJSONObject("playlist");
            JSONArray seasons = pl == null ? null : pl.optJSONArray("seasons");
            if (seasons != null) {
                List<JSONObject> list = new ArrayList<>();
                for (int i = 0; i < seasons.length(); i++) list.add(seasons.optJSONObject(i));
                list.sort(Comparator.comparingDouble(s -> s == null ? 0 : s.optDouble("season", 0)));
                pl.put("seasons", new JSONArray(list));
            }
            return json;
        } catch (JSONException e) {
            return null;
        }
    }

    // fixUrl(url, add): "&vp" (atob('JnZw')) on a link, then fixLinkProtocol(url, prefer_http, true).
    static String fixUrl(String url, boolean add) {
        String u = url == null ? "" : url;
        if (!u.isEmpty() && add) u += "&vp";
        return Prefs.fix(u, Prefs.HTTP);
    }

    private static String text(JSONObject o, String k) {
        return o == null || o.isNull(k) ? "" : o.optString(k, "");
    }

    // fixUrl(prefer_dash && (dasha || dash) || hls || '', true)
    private static String file(JSONObject o, boolean dash) {
        String f = dash ? text(o, "dasha").isEmpty() ? text(o, "dash") : text(o, "dasha") : "";
        if (f.isEmpty()) f = text(o, "hls");
        return fixUrl(f, true);
    }

    // The "cc" subtitles of the episode (or the film) whose stream link this is; `cc ? map : false`.
    static List<Online.Track> subtitles(JSONObject json, String link, boolean dash) {
        List<JSONObject> items = new ArrayList<>();
        JSONObject pl = json == null ? null : json.optJSONObject("playlist");
        JSONArray seasons = pl == null ? null : pl.optJSONArray("seasons");
        for (int i = 0; seasons != null && i < seasons.length(); i++) {
            JSONObject s = seasons.optJSONObject(i);
            JSONArray eps = s == null ? null : s.optJSONArray("episodes");
            for (int k = 0; eps != null && k < eps.length(); k++) items.add(eps.optJSONObject(k));
        }
        if (json != null && json.optJSONObject("source") != null) items.add(json.optJSONObject("source"));
        List<Online.Track> out = new ArrayList<>();
        for (JSONObject o : items) {
            JSONArray cc = o == null || !file(o, dash).equals(link) ? null : o.optJSONArray("cc");
            for (int i = 0; cc != null && i < cc.length(); i++) {
                JSONObject c = cc.optJSONObject(i);
                if (c != null) out.add(new Online.Track(text(c, "name"), fixUrl(text(c, "url"), false)));
            }
            if (cc != null) break;
        }
        return out;
    }

    // filtred(): a playlist gives the asked episode of the asked season (season / episode 0: the first, as for a film asked
    // of a series), a source gives the film. The row's url is the stream link; one without a link is left out (the plugin
    // shows it and says "no link" on the press).
    static List<Online.Row> rows(JSONObject json, int season, int episode, String film, boolean dash) {
        List<Online.Row> rows = new ArrayList<>();
        if (json == null) return rows;
        JSONObject pl = json.optJSONObject("playlist");
        if (pl != null) {
            JSONArray seasons = pl.optJSONArray("seasons");
            for (int i = 0; seasons != null && i < seasons.length(); i++) {
                JSONObject s = seasons.optJSONObject(i);
                if (s == null || (season > 0 ? s.optInt("season") != season : i != 0)) continue;
                JSONArray eps = s.optJSONArray("episodes");
                int first = Integer.MAX_VALUE;
                for (int k = 0; eps != null && k < eps.length(); k++) first = Math.min(first, number(eps.optJSONObject(k)));
                for (int k = 0; eps != null && k < eps.length(); k++) {
                    JSONObject e = eps.optJSONObject(k);
                    if (e == null || number(e) != (episode > 0 ? episode : first)) continue;
                    add(rows, e, text(e, "title"), "360p ~ " + (dash ? "1080p" : "720p"), dash);
                }
            }
            return rows;
        }
        JSONObject source = json.optJSONObject("source");
        if (source == null) return rows;
        int max = 0;
        JSONObject by = json.optJSONObject("qualityByWidth");
        for (java.util.Iterator<String> it = by == null ? List.<String>of().iterator() : by.keys(); it.hasNext(); ) {
            int q = by.optInt(it.next(), 0);
            if (!dash && q > 720) q = 0;
            max = Math.max(max, q);
        }
        String title = text(json, "title");
        add(rows, source, title.isEmpty() ? film : title, max > 0 ? max + "p" : "360p ~ " + (dash ? "1080p" : "720p"), dash);
        return rows;
    }

    // parseInt(episode.episode)
    private static int number(JSONObject e) {
        try {
            return Integer.parseInt(text(e, "episode").trim());
        } catch (RuntimeException x) {
            return 0;
        }
    }

    private static void add(List<Online.Row> rows, JSONObject o, String title, String quality, boolean dash) {
        String file = file(o, dash);
        if (file.isEmpty()) return;
        String provider = dash ? NAME_DASH : NAME;
        List<String> names = audio(o), seen = new ArrayList<>();
        if (names.isEmpty()) {
            rows.add(new Online.Row(provider, title, "", quality, "", file, "", headers()));
            return;
        }
        JSONArray raw = o.optJSONObject("audio").optJSONArray("names"); // audio() found it
        for (String n : names) {
            if (seen.contains(n)) continue; // a name twice: the first track
            seen.add(n);
            int pick = 0;
            while (!n.equals(raw.optString(pick, null))) pick++;
            String entry;
            try {
                entry = new JSONObject().put("names", raw).put("pick", pick).toString();
            } catch (JSONException e) {
                throw new AssertionError(e); // an array and a number only
            }
            rows.add(new Online.Row(provider, title, n, quality, "", file, "", headers(), entry));
        }
    }

    // audio_infos (lines 7273-7287): audio.names sorted by audio.order (a name without one: 1000), "delete" and empty
    // dropped. The plugin reads audio.names unguarded; an answer without it gives no names here.
    static List<String> audio(JSONObject o) {
        JSONObject a = o.optJSONObject("audio");
        JSONArray names = a == null ? null : a.optJSONArray("names");
        JSONArray order = a == null ? null : a.optJSONArray("order");
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; names != null && i < names.length(); i++) idx.add(i);
        idx.sort(Comparator.comparingDouble(i -> order != null && i < order.length() && !order.isNull(i) ? order.optDouble(i, 1000) : 1000));
        List<String> out = new ArrayList<>();
        for (int i : idx) {
            String n = names.isNull(i) ? "" : names.optString(i, "");
            if (!n.isEmpty() && !n.equals("delete")) out.add(n);
        }
        return out;
    }
}
