package local.lampanative;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The pure part of CDNVideoHub (online_mod.js cdnvideohub, lines 13109-13545): the two requests, the playlist's
 * voices, seasons and episodes as rows, and a video's mp4 links best first.
 */
final class CdnVideoHubRows {
    private CdnVideoHubRows() {}

    static final String NAME = "CDNVideoHub";
    // line 2340: the plugin's Chrome user agent
    static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/153.0.0.0 Safari/537.36";
    static final String BASE = "https://plapi.cdnvideohub.com/api/v1/player/sv/"; // line 13122
    static final String QUALITY = "360p ~ 1080p"; // line 13255: what a row says before its video is asked
    static final String DOWN = "CDNVideoHub doesn't answer";
    static final String NO_LINK = "CDNVideoHub: no link for this one";

    // The card's year, 0 when it has none.
    static int year(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (RuntimeException e) {
            return 0;
        }
    }

    // search() line 13152: an empty answer (the API's 204 for an id it does not know) or a 500 with no body is "nothing found",
    // not a failure; any other error status is. Net.send gives "{}" for an error without a body.
    static JSONObject playlist(int code, String body) throws IOException, JSONException {
        boolean bare = body == null || body.isBlank() || body.trim().equals("{}");
        if (code == 500 && bare) return new JSONObject();
        if (code >= 400) throw new IOException("HTTP " + code);
        return bare ? new JSONObject() : new JSONObject(body);
    }

    // nb557 online_mod.js cdnvideohub(), headers (the owner's call, 2026-12-10, in place of our plugin's empty ones): the
    // API answers 403 to a video asked with no Origin or with its own site's, and the player's site, as nb557 names it.
    static final String ORIGIN = "https://b1.loftfilm3.link";

    // nb557 online_mod.js cdnvideohub() this.search: pub=2058, aggr=kp, inct=true.
    static String playlistUrl(String kp) {
        return BASE + "playlist?pub=2058&aggr=kp&id=" + kp + "&inct=true";
    }

    // nb557 online_mod.js cdnvideohub() getStream(): the playlist's vt, when it gave one.
    static String videoUrl(String vkId, String vt) {
        String u = BASE + "video/" + vkId;
        return vt == null || vt.isBlank() ? u : u + "?vt=" + vt.trim();
    }

    // line 13232: the studio, else the kind of voice-over.
    static String voice(JSONObject item) {
        String s = text(item, "voiceStudio");
        return s.isEmpty() ? text(item, "voiceType") : s;
    }

    private static String text(JSONObject o, String k) {
        return o.isNull(k) ? "" : o.optString(k, "");
    }

    // The plugin's parse(): the items by season, episode, voice, then vk id.
    static List<JSONObject> sorted(JSONObject playlist) {
        JSONArray a = playlist == null ? null : playlist.optJSONArray("items");
        List<JSONObject> items = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) if (a.optJSONObject(i) != null) items.add(a.optJSONObject(i));
        items.sort(Comparator.<JSONObject>comparingInt(x -> x.optInt("season"))
            .thenComparingInt(x -> x.optInt("episode"))
            .thenComparing(CdnVideoHubRows::voice)
            .thenComparingLong(x -> x.optLong("vkId")));
        return items;
    }

    // filtred(): a series (items with a season) gives the asked episode of the asked season, a row a voice; a film
    // gives a row an item. season/episode 0: the first season, its first episode (a film asked of a series).
    static List<Online.Row> rows(JSONObject playlist, int season, int episode, String film) {
        List<JSONObject> items = sorted(playlist);
        List<Online.Row> rows = new ArrayList<>();
        boolean series = false;
        for (JSONObject x : items) series |= !x.isNull("season") && x.has("season");
        if (!series) {
            for (JSONObject x : items) {
                String v = voice(x);
                addRow(rows, x, v.isEmpty() ? titleName(playlist, film) : v, film, text(playlist, "vt"));
            }
            return rows;
        }
        int sid = season;
        if (sid <= 0) { // the lowest season; the items are sorted by it
            for (JSONObject x : items) if (!x.isNull("season")) { sid = x.optInt("season"); break; }
        }
        int ep = episode;
        if (ep <= 0) {
            ep = Integer.MAX_VALUE;
            for (JSONObject x : items) if (!x.isNull("season") && x.optInt("season") == sid) ep = Math.min(ep, x.optInt("episode"));
        }
        List<String> seen = new ArrayList<>();
        for (JSONObject x : items) {
            if (x.isNull("season") || x.optInt("season") != sid || x.optInt("episode") != ep || seen.contains(voice(x))) continue;
            seen.add(voice(x));
            addRow(rows, x, voice(x), film, text(playlist, "vt"));
        }
        return rows;
    }

    // parse(): json.titleName || json.title_name || the shown title.
    private static String titleName(JSONObject playlist, String film) {
        String t = text(playlist, "titleName");
        if (t.isEmpty()) t = text(playlist, "title_name");
        return t.isEmpty() ? film : t;
    }

    // An item without a video id has nothing to ask for: the plugin says "no link" on it, the app leaves it out. The
    // row's page carries the playlist's vt for videoUrl.
    private static void addRow(List<Online.Row> rows, JSONObject x, String voice, String film, String vt) {
        String id = x.isNull("vkId") ? "" : x.optString("vkId", "");
        if (id.matches("\\d+")) rows.add(new Online.Row(NAME, film, voice, QUALITY, "", id, vt, Map.of()));
    }

    private static final String[][] KEYS = { // extractItems, line 13296: the plugin's labels (its 4K and 2K keys are swapped)
        {"mpeg2kUrl", "4K"}, {"mpeg4kUrl", "2K"}, {"mpegQhdUrl", "1440p"}, {"mpegFullHdUrl", "1080p"},
        {"mpegHighUrl", "720p"}, {"mpegMediumUrl", "480p"}, {"mpegLowUrl", "360p"}, {"mpegLowestUrl", "240p"}, {"mpegTinyUrl", "144p"}};

    // A video's links best first; the HLS one only when there is no mp4.
    static List<Online.Track> qualities(JSONObject video) {
        List<Online.Track> out = new ArrayList<>();
        JSONObject s = video == null ? null : video.optJSONObject("sources");
        if (s == null) return out;
        for (String[] k : KEYS) {
            String u = https(text(s, k[0]));
            if (!u.isEmpty()) out.add(new Online.Track(k[1], u));
        }
        String hls = https(text(s, "hlsUrl"));
        if (out.isEmpty() && !hls.isEmpty()) out.add(new Online.Track("HLS", hls));
        return out;
    }

    // The best height the video lists ("4K" 2160, "2K" 1440), 0 when it lists none or only HLS: "Where to watch" asks it
    // for every voice it draws, as it asks Alloha's (the owner's call, 2026-12-10; not in online_mod.js).
    static int best(JSONObject video) {
        List<Online.Track> q = qualities(video);
        return q.isEmpty() ? 0 : Math.max(0, OnlineList.number(q.get(0).label()));
    }

    // fixLinkProtocol(link, prefer_http, true).
    private static String https(String u) {
        String f = Prefs.fix(u, Prefs.HTTP);
        return Prefs.playable(f) ? f : "";
    }
}
