package local.lampanative;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * What the online plugin hands DDD besides the link, as it builds it (online_mod.js buildQualityList, attachQualityHeader):
 * the quality list as the X-DDD-Quality header's JSON. No android.*: tested on the Mac (DddExtrasTest).
 */
final class DddExtras {
    private DddExtras() {}

    // The players' packages: DDD Player Plus (the owner's fork, its own package since v1.12.1, 4PDA's rule for forks),
    // then DDD. Both keep DDD's Intent API (its extras' names, top.rootu.dddplayer.start_uri) and class names.
    static final String PLUS = "io.github.edembey.dddplayer", DDD = "top.rootu.dddplayer";

    static boolean ddd(String pkg) {
        return PLUS.equals(pkg) || DDD.equals(pkg);
    }

    // Every app that opens the video (found: Android's order, an app once per activity), Plus and DDD first.
    static List<String> players(List<String> found) {
        List<String> out = new ArrayList<>();
        for (String p : new String[] {PLUS, DDD}) if (found.contains(p)) out.add(p);
        for (String p : found) if (!out.contains(p)) out.add(p);
        return out;
    }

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

    // DDD sends its X-DDD-* headers through okhttp, which refuses a non-ASCII value and fails the stream ("Рус. Дублированный"
    // in X-DDD-Audio, seen on the TV 2026-12-10): JSON's \\uXXXX escape keeps the same text in ASCII.
    static String ascii(String json) {
        StringBuilder b = new StringBuilder(json.length());
        for (char c : json.toCharArray()) {
            if (c < 0x80) b.append(c);
            else b.append(String.format("\\u%04x", (int) c));
        }
        return b.toString();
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

    /** One item of what DDD plays: its link, quality menu, resume ms (0 none), player key ("" none), skip entry ("" none),
     *  X-DDD-Audio entry ("" none), the address its qualities are asked at when it opens ("" none). */
    record Item(String url, List<Online.Track> qualities, long positionMs, String key, String segments, String audio, String source) {}

    static final String SOURCES = "X-DDD-Quality-Sources", KEYS = "X-DDD-Item-Keys", POSITIONS = "X-DDD-Positions",
        SEGMENTS = "X-DDD-Segments", AUDIO = "X-DDD-Audio", VOICEOVER = "X-DDD-Voiceover-Path";

    // The headers startPlayer builds, in the plugin's order: the link's own (the first's), then X-DDD-Quality of the item that
    // starts, X-DDD-Voiceover-Path, X-DDD-Segments by index, and for a playlist (more than one) X-DDD-Quality-Sources, then
    // X-DDD-Item-Keys and X-DDD-Positions (attachResumeData; for one item too). Indexes count the items as DDD gets them.
    static Map<String, String> headers(Map<String, String> base, List<Item> items, int first, String voiceover) {
        Map<String, String> h = new LinkedHashMap<>(base);
        String menu = qualityJson(items.get(first).qualities(), items.get(first).url());
        if (menu != null) h.put(QUALITY, menu);
        if (voiceover != null && !voiceover.isEmpty()) h.put(VOICEOVER, voiceover);
        try {
            JSONObject seg = new JSONObject(), aud = new JSONObject(), src = new JSONObject(), keys = new JSONObject(), pos = new JSONObject();
            for (int i = 0; i < items.size(); i++) {
                Item it = items.get(i);
                if (!it.segments().isEmpty()) {
                    try { // an entry that is not JSON is none for that item
                        Object v = new JSONTokener(it.segments()).nextValue();
                        if (v instanceof JSONObject || v instanceof JSONArray) seg.put(String.valueOf(i), v);
                    } catch (JSONException e) {
                        // skipped
                    }
                }
                if (!it.audio().isEmpty()) { // {names, pick}: the audio track to select (not in the plugin)
                    try {
                        if (new JSONTokener(it.audio()).nextValue() instanceof JSONObject v) aud.put(String.valueOf(i), v);
                    } catch (JSONException e) {
                        // skipped
                    }
                }
                String q = items.size() > 1 ? qualityJson(it.qualities(), it.url()) : null;
                if (q != null) src.put(String.valueOf(i), new JSONArray(q));
                else if (items.size() > 1 && !it.source().isEmpty()) src.put(String.valueOf(i), it.source());
                if (!it.key().isEmpty()) keys.put(String.valueOf(i), it.key());
                if (it.positionMs() > 0) pos.put(String.valueOf(i), it.positionMs());
            }
            if (seg.length() > 0) h.put(SEGMENTS, seg.toString());
            if (aud.length() > 0) h.put(AUDIO, ascii(aud.toString()));
            String sources = src.toString();
            // more doesn't fit the intent (~1 MB, two bytes a character) and closes the app: the item that starts keeps its menu above
            if (src.length() > 0 && sources.length() <= 300_000) h.put(SOURCES, sources);
            if (keys.length() > 0) h.put(KEYS, keys.toString());
            if (pos.length() > 0) h.put(POSITIONS, pos.toString());
        } catch (JSONException e) {
            throw new AssertionError(e); // strings, numbers and parsed JSON only
        }
        return h;
    }

    // sanitizePlaylist: subtitles of every item past ~200000 characters keep only the item that starts (the intent's ~1 MB).
    static boolean dropsOtherSubs(List<List<Online.Track>> subs) {
        long size = 0;
        for (List<Online.Track> l : subs) for (Online.Track t : l) size += t.label().length() + t.url().length() + 24;
        return size > 200000;
    }
}
