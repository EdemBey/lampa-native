package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * What a torrent list can tell about a release before playing it: the plugin's parseReleaseTags (torbox-lampa-plugin.js,
 * @module release-tags, ~432-560): from the title, and from ffprobe and info.videotype/voices when a parser row has them
 * (Torrentio's have none). No android.* here: tested on the Mac (ReleaseTagsTest).
 */
final class ReleaseTags {
    private ReleaseTags() {}

    record Tags(String res, List<String> hdr, String codec, boolean bit10, String source, List<String> audio,
                List<String> voice, List<String> sound, List<String> subs, List<String> studios) {}

    private static final int F = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Map<String, String> ISO = Map.ofEntries(Map.entry("rus", "RU"), Map.entry("eng", "EN"),
        Map.entry("ukr", "UK"), Map.entry("jpn", "JA"), Map.entry("jap", "JA"), Map.entry("kor", "KO"), Map.entry("chi", "ZH"),
        Map.entry("zho", "ZH"), Map.entry("fre", "FR"), Map.entry("fra", "FR"), Map.entry("ger", "DE"), Map.entry("deu", "DE"),
        Map.entry("spa", "ES"), Map.entry("ita", "IT"), Map.entry("pol", "PL"), Map.entry("por", "PT"), Map.entry("tur", "TR"),
        Map.entry("hin", "HI"), Map.entry("ara", "AR"), Map.entry("kaz", "KK"), Map.entry("bel", "BE"), Map.entry("ua", "UK"));
    private static final Map<String, String> FLAG = Map.of("GB", "EN", "US", "EN", "UA", "UK", "JP", "JA", "KR", "KO",
        "CN", "ZH", "TW", "ZH", "MX", "ES", "BR", "PT", "IN", "HI");
    private static final Map<String, String> FLAG2 = Map.of("KZ", "KK", "BY", "BE");
    private static final String LANGS = "rus|eng|ukr|ua|jpn|jap|kor|chi|fre|fra|ger|deu|spa|ita|pol|por|tur|kaz";
    private static final Pattern TOKEN = Pattern.compile("(?:^|[^a-z])(" + LANGS + ")(?![a-z])", F);
    private static final Pattern SUBS = Pattern.compile("(?:^|[^a-z])(?:sub(?:s|titles?)?|субт\\w*)(?![a-z])\\s*[:(]?\\s*((?:(?:"
        + LANGS + ")[\\s,/+&]*)*)\\)?", F);
    private static final Pattern FLAGS = Pattern.compile("([\\x{1F1E6}-\\x{1F1FF}])([\\x{1F1E6}-\\x{1F1FF}])");

    private static final Map<String, String> PROBE_CODEC = Map.of("truehd", "TrueHD", "eac3", "DD+", "ac3", "DD", "dts", "DTS",
        "aac", "AAC", "flac", "FLAC", "opus", "Opus");

    private static String type(JSONObject st) {
        return st.optString("codec_type", "");
    }

    private static String name(JSONObject st) {
        return st.optString("codec_name", "");
    }

    private static String tag(JSONObject st, String key) { // tags.language or tags.LANGUAGE
        JSONObject tags = st.optJSONObject("tags");
        return tags == null ? "" : tags.optString(key, tags.optString(key.toUpperCase(Locale.ROOT), ""));
    }

    private static boolean has(String re, String s) {
        return Pattern.compile(re, F).matcher(s).find();
    }

    private static void add(List<String> list, String v) {
        if (!v.isEmpty() && !list.contains(v)) list.add(v);
    }

    private static String langOf(String code) {
        String c = code.toLowerCase(Locale.ROOT);
        if (c.isEmpty() || c.equals("und") || c.equals("mul")) return "";
        String iso = ISO.get(c);
        return iso != null ? iso : c.length() == 2 ? c.toUpperCase(Locale.ROOT) : "";
    }

    private static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        Matcher m = TOKEN.matcher(s);
        while (m.find()) out.add(langOf(m.group(1)));
        return out;
    }

    static Tags parse(String title) {
        return parse(title, new JSONArray(), "", List.of());
    }

    // probe: raw.ffprobe (its streams), videotype: raw.info.videotype, studios: raw.info.voices
    static Tags parse(String title, JSONArray probe, String videotype, List<String> studios) {
        String t = title == null ? "" : title;
        List<String> audio = new ArrayList<>(), subs = new ArrayList<>(), voice = new ArrayList<>(), sound = new ArrayList<>();

        // Subtitles first, so "Sub (Rus, Eng)" is not read as audio languages.
        StringBuilder rest = new StringBuilder();
        Matcher sm = SUBS.matcher(t);
        int last = 0;
        while (sm.find()) {
            rest.append(t, last, sm.start()).append(' ');
            last = sm.end();
            List<String> found = tokens(" " + sm.group(1));
            for (String l : found) add(subs, l);
            if (found.isEmpty()) add(subs, "SUB");
        }
        rest.append(t.substring(last));
        String r = rest.toString();
        if (has("multi[\\s.-]?subs?", t)) add(subs, "MULTI");

        // Torrentio marks languages with flag emoji.
        Matcher fm = FLAGS.matcher(r);
        while (fm.find()) {
            String cc = "" + (char) (fm.group(1).codePointAt(0) - 0x1f1e6 + 65) + (char) (fm.group(2).codePointAt(0) - 0x1f1e6 + 65);
            add(audio, FLAG.getOrDefault(cc, FLAG2.getOrDefault(cc, cc)));
        }
        for (String l : tokens(r)) add(audio, l);

        String[][] voices = {
            {"(?:^|[^a-z])dub(?:bed)?(?![a-z])|дубл", "Dubbed"}, {"(?:^|[^a-z])mvo(?![a-z])|многоголос", "MVO"},
            {"(?:^|[^a-z])dvo(?![a-z])|двухголос", "DVO"}, {"(?:^|[^a-z])avo(?![a-z])|авторск", "AVO"},
            {"(?:^|[^a-z])vo(?![a-z])|одноголос", "VO"}};
        // "Dub (Ukr)" names its language; a bare Dub/MVO is the Russian tracker convention.
        for (String[] v : voices) {
            Matcher m = Pattern.compile(v[0], F).matcher(r);
            if (!m.find()) continue;
            add(voice, v[1]);
            Matcher after = Pattern.compile("^[a-zа-я]*\\s*\\(([^)]*)\\)", F).matcher(r.substring(m.end()));
            List<String> langs = after.find() ? tokens(" " + after.group(1)) : List.of();
            if (langs.isEmpty()) add(audio, "RU");
            else for (String l : langs) add(audio, l);
        }
        if (has("(?:^|[^a-z])original(?![a-z])|оригинал", r)) add(voice, "Original");
        if (has("multi[\\s.-]?audio|(?:^|[^a-z])multi(?![a-z.-]?subs?)", r)) add(audio, "MULTI");
        // ffprobe beats guesses from the title.
        for (int i = 0; i < probe.length(); i++) {
            JSONObject st = probe.optJSONObject(i);
            if (st == null) continue;
            String lang = langOf(tag(st, "language"));
            if (type(st).equals("audio")) add(audio, lang);
            if (type(st).equals("subtitle")) add(subs, lang.isEmpty() ? "SUB" : lang);
        }
        if (subs.size() > 1) subs.remove("SUB");

        // Sound format
        if (has("atmos", t)) add(sound, "Atmos");
        if (has("true[\\s.-]?hd", t)) add(sound, "TrueHD");
        if (has("dts[\\s.:-]?x(?![a-z])", t)) add(sound, "DTS:X");
        else if (has("dts[\\s.-]?hd", t)) add(sound, "DTS-HD");
        else if (has("(?:^|[^a-z])dts(?![a-z])", t)) add(sound, "DTS");
        if (has("dd\\+|ddp|e-?ac-?3", t)) add(sound, "DD+");
        else if (has("(?:^|[^a-z])(?:ac-?3|dd)(?![a-z+])", t)) add(sound, "DD");
        if (has("(?:^|[^a-z])aac(?![a-z])", t)) add(sound, "AAC");
        if (has("flac", t)) add(sound, "FLAC");
        int channels = 0;
        for (int i = 0; i < probe.length(); i++) {
            JSONObject st = probe.optJSONObject(i);
            if (st == null || !type(st).equals("audio")) continue;
            String c = PROBE_CODEC.get(name(st).toLowerCase(Locale.ROOT));
            boolean dts = sound.stream().anyMatch(x -> x.startsWith("DTS"));
            if (c != null && !(c.equals("DTS") && dts)) add(sound, c);
            channels = Math.max(channels, st.optInt("channels", 0));
        }
        Matcher ch = Pattern.compile("(?:^|\\D)([2-9])[\\s.]([01])(?!\\d|\\s*[gmkt]i?b)", F).matcher(t);
        Matcher ch2 = Pattern.compile("(?:^|[^a-z\\d])([68])ch(?![a-z])", F).matcher(t);
        if (ch.find()) add(sound, ch.group(1) + "." + ch.group(2));
        else if (ch2.find()) add(sound, ch2.group(1).equals("8") ? "7.1" : "5.1");
        else if (channels >= 8) add(sound, "7.1");
        else if (channels >= 6) add(sound, "5.1");

        // Video
        JSONObject v = null;
        for (int i = 0; i < probe.length() && v == null; i++) {
            JSONObject st = probe.optJSONObject(i);
            if (st != null && type(st).equals("video")) v = st;
        }
        int w = v == null ? 0 : v.optInt("width", 0);
        String res = w >= 3000 || has("2160p|(?:^|[^a-z\\d])(?:4k|uhd)(?![a-z])", t) ? "4K"
            : w >= 1800 || has("1080[pi]", t) ? "1080p" : w >= 1200 || has("720p", t) ? "720p"
            : w > 0 ? (v.optInt("height", 0) > 0 ? v.optInt("height") : w) + "p" : has("(?:480|576)p", t) ? "SD" : "";
        boolean dv = has("(?:^|[^a-z])(?:dv|dovi)(?![a-z])|dolby[\\s.]?vision", t) || has("dovi|vision", videotype);
        String hdr = has("hdr10\\+|hdr10plus", t) ? "HDR10+" : has("hdr10", t) ? "HDR10" : has("hdr", t) || has("hdr", videotype) ? "HDR" : "";
        List<String> hdrs = new ArrayList<>();
        if (dv) hdrs.add("DV");
        if (!hdr.isEmpty()) hdrs.add(hdr);
        String codecName = v == null ? "" : name(v).toLowerCase(Locale.ROOT);
        String codec = codecName.equals("hevc") || has("hevc|[hx][\\s.]?265", t) ? "HEVC"
            : codecName.equals("av1") || has("(?:^|[^a-z])av1(?![a-z\\d])", t) ? "AV1"
            : codecName.equals("h264") || has("(?:^|[^a-z])avc(?![a-z])|[hx][\\s.]?264", t) ? "AVC"
            : codecName.isEmpty() ? "" : codecName.toUpperCase(Locale.ROOT);
        String[][] sources = {
            {"remux", "Remux"}, {"bd-?rip|br-?rip", "BDRip"}, {"blu-?ray|(?:^|[^a-z])bd(?:25|50|66|100)?(?![a-z])", "BluRay"},
            {"web-?dl", "WEB-DL"}, {"web-?rip", "WEBRip"}, {"(?:^|[^a-z])web(?![a-z])", "WEB"}, {"hdtv", "HDTV"},
            {"dvd", "DVD"}, {"cam-?rip|(?:^|[^a-z])(?:cam|ts|tc|telesync|telecine)(?![a-z])", "CAM"}};
        String source = "";
        for (String[] s : sources) {
            if (has(s[0], t)) {
                source = s[1];
                break;
            }
        }
        boolean bit10 = has("10[\\s.-]?bit|hi10", t) || v != null && has("10le|p010", v.optString("pix_fmt", ""));
        List<String> studio = new ArrayList<>();
        for (String x : studios) if (x != null && !x.isEmpty()) studio.add(x);
        return new Tags(res, hdrs, codec, bit10, source, audio, voice, sound, subs, studio);
    }

    // The plugin's Utils.getQualityLabel (~281) without raw.info.quality: the [4K]/[FHD]/[HD]/[SD] of the info line.
    static String quality(String title) {
        return quality(title, "");
    }

    static String quality(String title, String info) { // info: raw.info.quality
        String n = info.replaceAll("[^0-9a-zA-Z.+-]", "").toUpperCase(Locale.ROOT);
        if (n.equals("UHD") || n.equals("4K")) return "4K";
        if (n.matches("\\d{3,4}P")) return n;
        if (n.matches("\\d{3,4}")) return n + "P";
        if (n.equals("FHD") || n.equals("HD") || n.equals("SD")) return n;
        return has("2160p|4k|uhd", title) ? "4K" : has("1080p|fhd", title) ? "FHD" : has("720p|hd", title) ? "HD" : "SD";
    }

    // The plugin's pack mark (~2293): a season or a whole series. Not when the release names its episode (S03E09): the
    // plugin's test took "Kusuriya no Hitorigoto 3rd Season", a show's own name, for a pack (the owner's call, 2026-12-16).
    static boolean isPack(String title) {
        return !has("\\bS\\d{1,2}E\\d", title) && has("(сезон|season|complete|серии из|\\bS\\d{1,2}\\b(?!E\\d))", title);
    }
}
