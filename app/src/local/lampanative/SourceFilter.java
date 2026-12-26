package local.lampanative;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The torrent list's Filter and Sort as the plugin has them (torbox-lampa-plugin.js: sortVariants ~1621, defaultFilters
 * ~1630, applyFiltersSort ~3541, buildFilter ~3777). No android.* here: tested on the Mac (SourceFilterTest).
 */
final class SourceFilter {
    private SourceFilter() {}

    /** The plugin's sortVariants: its Store key, its label (English), and whether the list is turned over after the sort. */
    record Sort(String key, String title, boolean reverse) {}

    static final List<Sort> SORTS = List.of(new Sort("seeders", "Seeders (desc)", true), new Sort("size_desc", "Size (desc)", true),
        new Sort("size_asc", "Size (asc)", false), new Sort("age", "Recently added", true));
    static final String DEFAULT_SORT = "seeders";

    /** Filter keys in the menu's order, with their titles (the plugin's torbox_filter_*). */
    static final Map<String, String> KEYS = new LinkedHashMap<>();
    static {
        KEYS.put("quality", "Quality");
        KEYS.put("video_type", "Video type");
        KEYS.put("translation", "Voiceover");
        KEYS.put("lang", "Audio language");
        KEYS.put("video_codec", "Video codec");
        KEYS.put("audio_codec", "Audio codec");
        KEYS.put("tracker", "Tracker");
    }

    /** What the plugin's toViewItem (~2245) computes per row. A Torrentio row has no ffprobe and no info.*: video type
     *  "unknown", no voices, no audio codecs, 0 peers, no date (age 0). tags: the release tags (parseReleaseTags). */
    record Facts(String quality, String videoType, List<String> voices, List<String> langs, String codec,
                 List<String> audioCodecs, List<String> trackers, double bytes, int seeders, int peers, long age,
                 ReleaseTags.Tags tags) {}

    record Row(Sources.Source s, Facts f) {}

    static Row row(Sources.Source s) {
        if (s.release() != null) { // the plugin's release: its tags and facts, parsed there
            Releases.Release r = s.release();
            Releases.Tags t = r.tags();
            List<String> langs = new ArrayList<>(t.audio());
            langs.remove("MULTI");
            List<String> trackers = new ArrayList<>();
            for (String y : r.tracker().split(",\\s*")) if (!y.trim().isEmpty()) trackers.add(y.trim());
            ReleaseTags.Tags tags = new ReleaseTags.Tags(t.res(), t.hdr(), t.codec(), t.bit10(), t.source(), t.audio(),
                t.voice(), t.sound(), t.subs(), t.studios());
            String type = t.type().toLowerCase(Locale.ROOT);
            double b = r.bytes() > 0 ? r.bytes() : bytes(r.size());
            return new Row(s, new Facts(t.quality(), type.isEmpty() ? "unknown" : type, t.studios(), langs, t.videoCodec(),
                t.audioCodecs(), trackers, b, r.seeders(), r.peers(), date(r.date()), tags));
        }
        JSONObject x;
        try {
            x = s.extra().isEmpty() ? new JSONObject() : new JSONObject(s.extra());
        } catch (JSONException e) {
            x = new JSONObject();
        }
        JSONArray probe = x.optJSONArray("probe") == null ? new JSONArray() : x.optJSONArray("probe");
        List<String> voices = new ArrayList<>();
        JSONArray vs = x.optJSONArray("voices");
        for (int i = 0; vs != null && i < vs.length(); i++) if (!vs.optString(i).isEmpty()) voices.add(vs.optString(i));
        ReleaseTags.Tags t = ReleaseTags.parse(s.tagged(), probe, x.optString("type", ""), voices);
        List<String> langs = new ArrayList<>(t.audio());
        langs.remove("MULTI");
        List<String> audioCodecs = new ArrayList<>();
        String videoCodec = t.codec();
        for (int i = 0; i < probe.length(); i++) {
            JSONObject st = probe.optJSONObject(i);
            if (st == null) continue;
            if (st.optString("codec_type").equals("audio") && !st.optString("codec_name").isEmpty()) {
                String c = st.optString("codec_name").toUpperCase(Locale.ROOT);
                if (!audioCodecs.contains(c)) audioCodecs.add(c);
            }
        }
        for (int i = 0; i < probe.length(); i++) { // plugin: video_codec = ffprobe's codec_name || the tag's
            JSONObject st = probe.optJSONObject(i);
            if (st != null && st.optString("codec_type").equals("video")) {
                if (!st.optString("codec_name").isEmpty()) videoCodec = st.optString("codec_name");
                break;
            }
        }
        List<String> trackers = new ArrayList<>();
        for (String y : s.tracker().split(",\\s*")) if (!y.trim().isEmpty()) trackers.add(y.trim());
        String type = x.optString("type", "").toLowerCase(Locale.ROOT);
        double bytes = x.has("bytes") ? x.optDouble("bytes", 0) : bytes(s.size());
        return new Row(s, new Facts(ReleaseTags.quality(s.tagged(), x.optString("quality", "")), type.isEmpty() ? "unknown" : type,
            voices, langs, videoCodec, audioCodecs, trackers, bytes, s.seeders(), x.optInt("peers", 0), date(x.optString("date", "")),
            t));
    }

    // The plugin's parseTorrentioSize: "69.35 GB" as bytes (powers of 1024); 0 when there is none.
    static double bytes(String size) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([\\d.]+)\\s*(TB|GB|MB|KB)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(size);
        if (!m.find()) return 0;
        try {
            return Math.round(Double.parseDouble(m.group(1)) * Math.pow(1024, "KMGT".indexOf(Character.toUpperCase(m.group(2).charAt(0))) + 1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // A publish date (ISO, with or without an offset) as milliseconds; 0 when there is none or it can't be read.
    static long date(String iso) {
        if (iso.isEmpty()) return 0;
        try {
            return java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli();
        } catch (java.time.format.DateTimeParseException e) {
            try {
                return java.time.LocalDateTime.parse(iso).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
            } catch (java.time.format.DateTimeParseException e2) {
                return 0;
            }
        }
    }

    // The plugin's Utils.formatAge: "5m ago", "3d ago"; "n/a" with no date.
    static String age(long date, long now) {
        if (date <= 0) return Lang.t("n/a");
        long diff = (now - date) / 1000, m = diff / 60, h = m / 60;
        if (diff < 60) return Lang.f("{value}s ago", "value", String.valueOf(diff));
        if (m < 60) return Lang.f("{value}m ago", "value", String.valueOf(m));
        if (h < 24) return Lang.f("{value}h ago", "value", String.valueOf(h));
        return Lang.f("{value}d ago", "value", String.valueOf(h / 24));
    }

    static Map<String, String> defaults() {
        Map<String, String> m = new LinkedHashMap<>();
        for (String k : KEYS.keySet()) m.put(k, "all");
        return m;
    }

    // The plugin's loadFilters: the stored JSON, the defaults when it is bad.
    static Map<String, String> load(String json) {
        Map<String, String> m = defaults();
        try {
            JSONObject o = new JSONObject(json);
            for (String k : KEYS.keySet()) if (o.has(k)) m.put(k, o.getString(k));
        } catch (JSONException e) {
            return defaults();
        }
        return m;
    }

    static String save(Map<String, String> filters) {
        return new JSONObject(filters).toString();
    }

    private static List<String> of(Facts f, String key) {
        return switch (key) {
            case "quality" -> List.of(f.quality());
            case "video_type" -> List.of(f.videoType());
            case "translation" -> f.voices();
            case "lang" -> f.langs();
            case "video_codec" -> f.codec().isEmpty() ? List.of() : List.of(f.codec().toUpperCase(Locale.ROOT));
            case "audio_codec" -> f.audioCodecs();
            default -> f.trackers();
        };
    }

    // The values a filter's sheet lists after "All": those found in the list, by name.
    static List<String> values(List<Row> all, String key) {
        TreeSet<String> out = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Row r : all) out.addAll(of(r.f(), key));
        return new ArrayList<>(out);
    }

    // The plugin's rules (~3562): "all" passes; the codec by name without case, the others as is.
    static boolean passes(Facts f, Map<String, String> filters) {
        for (Map.Entry<String, String> e : filters.entrySet()) {
            String want = e.getValue();
            if (want.equals("all")) continue;
            boolean has = false;
            for (String v : of(f, e.getKey())) has |= e.getKey().equals("video_codec") ? v.equalsIgnoreCase(want) : v.equals(want);
            if (!has) return false;
        }
        return true;
    }

    // The plugin's preferenceScore with its defaults (Store: torbox_pref_quality_order "4K,FHD,HD,SD"; no preferred audio
    // languages or codecs, so those scores are the same for every row).
    private static int quality(Facts f) {
        int at = List.of("4K", "FHD", "HD", "SD").indexOf(f.quality().toUpperCase(Locale.ROOT));
        return at < 0 ? 5 : at;
    }

    // The plugin's applyFiltersSort: filter, sort ascending by the field (ties: the quality order, then the list's own),
    // then turn the list over for a "reverse" sort.
    static List<Row> apply(List<Row> all, Map<String, String> filters, String sort) {
        Sort by = SORTS.get(0);
        for (Sort s : SORTS) if (s.key().equals(sort)) by = s;
        List<Integer> at = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) if (passes(all.get(i).f(), filters)) at.add(i);
        String key = by.key();
        Comparator<Integer> c = Comparator.comparingDouble((Integer i) -> field(all.get(i).f(), key))
            .thenComparingInt(i -> quality(all.get(i).f())).thenComparingInt(i -> i);
        at.sort(c);
        if (by.reverse()) Collections.reverse(at);
        List<Row> out = new ArrayList<>(at.size());
        for (int i : at) out.add(all.get(i));
        return out;
    }

    private static double field(Facts f, String key) {
        return switch (key) {
            case "seeders" -> f.seeders();
            case "size_desc", "size_asc" -> f.bytes();
            default -> f.age(); // Torrentio gives no date: 0
        };
    }
}
