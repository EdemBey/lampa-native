package local.lampanative;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What TorBoxDirect reads from Torrentio and TorBox, apart from the network: the rows (the worker's sources()), the file
 * a play takes and an episode's playlist (linkIn, episodesFrom). No android.* here: tested on the Mac (TorBoxRowsTest).
 */
final class TorBoxRows {
    private TorBoxRows() {}

    private static final Pattern SECRET = Pattern.compile("((?:torbox|token)=)[^&/\\s]+");

    // A line safe to log: the key in a Torrentio path or a requestdl query hidden.
    static String redact(String s) {
        return SECRET.matcher(s).replaceAll("$1***");
    }

    static String text(JSONObject o, String name) { // "" for none (Android's optString says "null" for JSON null)
        return o == null || o.isNull(name) ? "" : o.optString(name, "");
    }

    record Entry(String hash, int fileIdx, String title, List<String> badges, String size, int seeders, String tracker,
                 List<String> languages, double bytes, boolean disc, String filename, String direct, String raw, String extra) {}
    static final Map<String, String> DIRECT = new ConcurrentHashMap<>(); // hash → Torrentio's own link of that row (holds the key)

    static final int FIRST = 6, MAX = 1000; // the first page; the most listed (the app cuts to the plugin's 300 after sorting)

    // Torrentio's "TB error" stream (no hash): its text, else null.
    static String tbError(JSONArray streams) {
        for (int i = 0; i < streams.length(); i++) {
            JSONObject s = streams.optJSONObject(i);
            if (s != null && !s.has("infoHash") && text(s, "name").matches("(?is).*TB error.*")) {
                String t = text(s, "title");
                return t.isEmpty() ? "TB error" : t;
            }
        }
        return null;
    }

    private static final Pattern HEX = Pattern.compile("[0-9a-f]{40}");
    private static final Pattern BINGE = Pattern.compile("(?:torrentio|comet\\|[a-z]+)\\|([a-f0-9]{40})", Pattern.CASE_INSENSITIVE);
    private static final Pattern RESOLVE = Pattern.compile("/resolve/[^/]+/[^/]*/([a-f0-9]{40})", Pattern.CASE_INSENSITIVE);

    // With a TorBox key Torrentio strips infoHash: it is in the bingeGroup, or in the resolve URL. "" when none.
    static String hashOf(JSONObject st) {
        Matcher binge = BINGE.matcher(text(st.optJSONObject("behaviorHints"), "bingeGroup"));
        Matcher resolve = RESOLVE.matcher(text(st, "url"));
        String[] found = {text(st, "infoHash"), binge.find() ? binge.group(1) : "", resolve.find() ? resolve.group(1) : ""};
        for (String h : found) {
            String low = h.toLowerCase(Locale.ROOT);
            if (HEX.matcher(low).matches()) return low;
        }
        return "";
    }

    // One badge per group, the first that matches (the worker's BADGES): resolution, Dolby Vision, HDR, REMUX, codec, audio.
    private static final String[][][] BADGES = {
        {{"4K", "\\b(2160p|4k|uhd)\\b"}, {"1080p", "\\b1080p\\b"}, {"720p", "\\b720p\\b"}},
        {{"DV", "\\b(dv|dovi|dolby[ .]?vision)\\b"}},
        {{"HDR10+", "hdr10(\\+|plus)"}, {"HDR", "\\bhdr(10)?\\b"}},
        {{"REMUX", "remux"}},
        {{"HEVC", "\\b(hevc|[xh]\\.?265)\\b"}, {"AV1", "\\bav1\\b"}},
        {{"Atmos", "atmos"}},
        {{"TrueHD", "truehd"}},
        {{"DTS", "\\bdts"}},
        {{"DD+", "\\b(ddp|dd\\+|e-?ac-?3)"}, {"DD", "\\b(ac-?3|dd[ .]?[257]\\.[01])\\b"}},
    };

    private static boolean has(String re, String text) {
        return Pattern.compile(re, Pattern.CASE_INSENSITIVE).matcher(text).find();
    }

    // Whole Blu-ray discs don't play in DDD: listed last, badged "Disc" (the worker's isDisc: names only).
    static boolean isDisc(String text, double bytes, String filename) {
        if (has("\\.(mkv|mp4|avi|webm|mov)$", filename)) return false;
        return has("blu-?ray[ ._-]?disc|full[ ._-]?blu-?ray|complete[ ._-]+(uhd[ ._-]+)?blu-?ray|\\bbdmv\\b|\\bbd(25|50|66|100)\\b|\\.iso\\b", text)
            || bytes >= 15e9 && has("\\bblu-?ray\\b", text) && has("\\b(avc|hevc|vc-?1|mpeg-?2)\\b", text)
            && !has("remux|x26[45]|\\bweb|rip\\b", text);
    }

    static List<String> badges(String all, boolean disc) {
        List<String> badges = new ArrayList<>();
        if (disc) badges.add("Disc");
        for (String[][] group : BADGES) {
            for (String[] b : group) {
                if (has(b[1], all)) {
                    badges.add(b[0]);
                    break;
                }
            }
        }
        return badges;
    }

    // Torrentio marks audio languages with country flags (🇬🇧 for English); no flags = an English release.
    static List<String> languagesOf(String line) {
        Set<String> codes = new java.util.LinkedHashSet<>();
        int[] cp = new int[line.codePointCount(0, line.length())]; // not codePoints(): Android 6 has no String streams
        for (int i = 0, j = 0; j < cp.length; i += Character.charCount(cp[j++])) cp[j] = line.codePointAt(i);
        for (int i = 0; i + 1 < cp.length; i++) {
            if (cp[i] < 0x1F1E6 || cp[i] > 0x1F1FF || cp[i + 1] < 0x1F1E6 || cp[i + 1] > 0x1F1FF) continue;
            String code = "" + (char) (cp[i] - 0x1F1A5) + (char) (cp[i + 1] - 0x1F1A5);
            codes.add(code.equals("GB") ? "EN" : code);
            i++;
        }
        return codes.isEmpty() ? List.of("EN") : new ArrayList<>(codes);
    }

    private static final Pattern SIZE = Pattern.compile("💾\\s*(([\\d.]+)\\s*([KMGT])B)");
    private static final Pattern SEEDERS = Pattern.compile("👤\\s*(\\d+)");
    private static final Pattern TRACKER = Pattern.compile("⚙️?\\s*(.+)");

    // Torrentio's streams as the worker's rows (sources(), minus zamunda): title is "<torrent name>\n[<file>\n]👤 <seeders>
    // 💾 <size> ⚙️ <tracker>[\n<language flags>]". Each release once.
    static List<Entry> entries(JSONArray streams) {
        Map<String, Entry> out = new LinkedHashMap<>();
        for (int i = 0; i < streams.length(); i++) {
            JSONObject st = streams.optJSONObject(i);
            if (st == null) continue;
            String url = text(st, "url");
            if (!url.startsWith("http")) url = "";
            String hash = hashOf(st);
            if (hash.isEmpty()) continue; // the plugin drops what has no hash
            String[] lines = text(st, "title").split("\n", -1);
            int at = -1;
            for (int j = 0; j < lines.length && at < 0; j++) if (lines[j].contains("\uD83D\uDC64")) at = j;
            String stats = at >= 0 ? lines[at] : "";
            Matcher size = SIZE.matcher(stats), seeders = SEEDERS.matcher(stats), tracker = TRACKER.matcher(stats);
            String filename = text(st.optJSONObject("behaviorHints"), "filename");
            int idx = st.optInt("fileIdx", -1);
            Entry had = out.get(hash);
            if (had != null) { // a pack in several streams: the first keeps its own, later ones only fill what it lacks
                out.put(hash, new Entry(hash, had.fileIdx() >= 0 ? had.fileIdx() : idx, had.title(), had.badges(), had.size(),
                    had.seeders(), had.tracker(), had.languages(), had.bytes(), had.disc(),
                    had.filename().isEmpty() ? filename : had.filename(), had.direct().isEmpty() ? url : had.direct(), had.raw(), had.extra()));
                continue;
            }
            String all = text(st, "name") + " " + lines[0] + " " + filename;
            double bytes = 0;
            if (size.find()) {
                try {
                    bytes = Double.parseDouble(size.group(2)) * Math.pow(1000, "KMGT".indexOf(size.group(3)) + 1);
                } catch (NumberFormatException e) {
                    bytes = 0;
                }
            }
            boolean disc = isDisc(all, bytes, filename);
            List<String> badges = badges(all, disc);
            List<String> langs = new ArrayList<>(languagesOf(at >= 0 && at + 1 < lines.length ? lines[at + 1] : ""));
            langs.remove("BG"); // only zamunda's mean Bulgarian audio (the worker's flagged)
            int seeds = 0;
            if (seeders.find()) {
                try {
                    seeds = Integer.parseInt(seeders.group(1));
                } catch (NumberFormatException e) {
                    seeds = 0;
                }
            }
            out.put(hash, new Entry(hash, idx, lines[0], badges,
                size.reset().find() ? size.group(1) : "", seeds, tracker.find() ? tracker.group(1).trim() : "", langs, bytes, disc, filename, url, text(st, "title").isEmpty() ? text(st, "name") : text(st, "title"), ""));
        }
        return new ArrayList<>(out.values());
    }

    // Comet (a Stremio addon like Torrentio; the owner's call, 2026-12-09: the plugin doesn't ask it) takes its settings
    // as a base64 JSON config in its path: the user's TorBox key, or none ("": plain torrents with infoHash, played as a
    // magnet, as Torrentio's without a key). As the owner's own Comet link has them, but 50 releases a resolution:
    // unbounded, a film is ~1500 releases (2 MB of JSON) on a 1.7 GB stick.
    static String cometConfig(String key) {
        try {
            JSONArray debrid = key.isEmpty() ? new JSONArray()
                : new JSONArray().put(new JSONObject().put("service", "torbox").put("apiKey", key));
            JSONObject c = new JSONObject().put("maxResultsPerResolution", 50).put("maxSize", 0).put("cachedOnly", false)
                .put("removeTrash", true).put("deduplicateStreams", true).put("enableTorrent", key.isEmpty())
                .put("debridServices", debrid)
                .put("languages", new JSONObject().put("required", new JSONArray()).put("allowed", new JSONArray().put("en").put("ru"))
                    .put("exclude", new JSONArray()).put("preferred", new JSONArray().put("ru")));
            return java.util.Base64.getEncoder().encodeToString(c.toString().getBytes(StandardCharsets.UTF_8));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    // Comet's streams as Torrentio's for entries(): its description "📄 <file>\n[📹 …\n⭐ …\n]💾 <size> 🔎 <tracker>[\n<flags>]"
    // becomes "<file>\n👤 0 💾 <size> ⚙️ <tracker>\n<flags>\n<the rest>" (Comet gives no seeders). An uncached release
    // ([TB⬇️]) loses its link: TorBox's own check and download play it, as a parser's row.
    static List<Entry> cometEntries(JSONArray streams) throws JSONException {
        for (int i = 0; i < streams.length(); i++) {
            JSONObject st = streams.optJSONObject(i);
            if (st == null) continue;
            String[] d = text(st, "description").split("\n");
            String size = "", tracker = "", flags = "", rest = "";
            for (int j = 1; j < d.length; j++) {
                Matcher m = COMET_STATS.matcher(d[j]);
                if (m.find()) {
                    size = m.group(1);
                    tracker = m.group(2) == null ? "" : m.group(2).trim();
                } else if (d[j].startsWith("\uD83D\uDCF9") || d[j].startsWith("\u2B50")) rest += "\n" + d[j];
                else flags = d[j];
            }
            st.put("title", d[0].replaceFirst("^\uD83D\uDCC4\\s*", "")
                + "\n\uD83D\uDC64 0 \uD83D\uDCBE " + size + " \u2699\uFE0F " + tracker + "\n" + flags + rest);
            if (text(st, "name").contains("\u2B07")) st.remove("url");
            // without a key its "filename" is the release's title: no file's name, and over Torrentio's real one it made
            // DDD's start address match nothing, so a pack began at its first episode
            JSONObject hints = st.optJSONObject("behaviorHints");
            if (hints != null && !VIDEO.matcher(text(hints, "filename")).find()) hints.remove("filename");
        }
        return entries(streams);
    }

    private static final Pattern COMET_STATS = Pattern.compile("\uD83D\uDCBE\\s*([\\d.]+\\s*[KMGT]B)(?:\\s*\uD83D\uDD0E\\s*(.*))?");

    // ---- the parsers (the plugin's searchParsers/normalizeParserResults, ~1003 and ~1200)

    private static final Pattern BTIH = Pattern.compile("(?i)xt=urn:btih:([^&]+)");

    // A release as a magnet: opentrackr for the peers the DHT lacks, dn its name, so= (BEP 53) Torrentio's file of it
    // (-1: none). Without a TorBox key the player gets this itself (the owner's call, 2026-12-04: the plugin needs a key).
    static String magnet(String hash, int fileIdx, String name) {
        return "magnet:?xt=urn:btih:" + hash + (name.isEmpty() ? "" : "&dn=" + Url.enc(name))
            + "&tr=" + Url.enc("http://tracker.opentrackr.org:1337/announce") + (fileIdx >= 0 ? "&so=" + fileIdx : "");
    }

    // magnet()'s release, file index and name back, for DDD's start_uri: DDD 1.11 opens a magnet as a playlist of its
    // video files from the first and ignores so=; this names the episode's. null: no so= or no dn.
    static String[] magnetStart(String magnet) {
        String hash = "", idx = "", name = "";
        for (String p : magnet.substring(magnet.indexOf('?') + 1).split("&")) {
            int eq = p.indexOf('=');
            if (eq < 0) continue;
            String k = p.substring(0, eq), v = Url.dec(p.substring(eq + 1));
            if (k.equals("xt")) hash = v.substring(v.lastIndexOf(':') + 1).toLowerCase(Locale.ROOT);
            else if (k.equals("so")) idx = v;
            else if (k.equals("dn")) name = v;
        }
        return hash.isEmpty() || idx.isEmpty() || name.isEmpty() ? null : new String[] {hash, idx, name};
    }

    // The plugin's Utils.btihFromMagnetOrFields: the hash field (hex or base32), else the magnet's btih. "" when none.
    static String btih(JSONObject o) {
        for (String f : new String[] {"InfoHash", "infoHash", "Hash", "hash"}) {
            String h = norm(text(o, f));
            if (!h.isEmpty()) return h;
        }
        for (String f : new String[] {"MagnetUri", "magnet", "magnetUri"}) {
            Matcher m = BTIH.matcher(text(o, f).replace("%3A", ":"));
            if (m.find()) {
                String h = norm(m.group(1));
                if (!h.isEmpty()) return h;
            }
        }
        return "";
    }

    private static String norm(String raw) {
        String s = raw.trim();
        if (HEX.matcher(s.toLowerCase(Locale.ROOT)).matches()) return s.toLowerCase(Locale.ROOT);
        String up = s.toUpperCase(Locale.ROOT);
        if (!up.matches("[A-Z2-7]{32}")) return "";
        StringBuilder bits = new StringBuilder(), hex = new StringBuilder();
        for (char c : up.toCharArray()) bits.append(String.format("%5s", Integer.toBinaryString("ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(c))).replace(' ', '0'));
        for (int i = 0; i + 4 <= bits.length(); i += 4) hex.append(Integer.toHexString(Integer.parseInt(bits.substring(i, i + 4), 2)));
        return hex.substring(0, 40);
    }

    // The plugin's Utils.formatBytes.
    static String bytes(double b) {
        if (b <= 0) return "0 B";
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        int i = Math.min((int) Math.floor(Math.log(b) / Math.log(1024)), units.length - 1);
        return String.format(Locale.ROOT, "%.2f %s", b / Math.pow(1024, i), units[i]);
    }

    // What a parser row keeps for the list: bytes, peers, publish date, info.quality/videotype/voices and the ffprobe fields
    // the tags read. "" never: a row of a parser always has it.
    private static String extra(JSONObject o, double bytes) throws JSONException {
        JSONObject info = o.optJSONObject("info");
        JSONArray probe = new JSONArray(), src = o.optJSONArray("ffprobe");
        for (int i = 0; src != null && i < src.length(); i++) {
            JSONObject s = src.optJSONObject(i);
            if (s == null) continue;
            JSONObject t = new JSONObject();
            for (String k : new String[] {"codec_type", "codec_name", "channels", "width", "height", "pix_fmt"}) if (s.has(k) && !s.isNull(k)) t.put(k, s.get(k));
            JSONObject tags = s.optJSONObject("tags");
            String lang = tags == null ? "" : text(tags, "language").isEmpty() ? text(tags, "LANGUAGE") : text(tags, "language");
            if (!lang.isEmpty()) t.put("tags", new JSONObject().put("language", lang));
            probe.put(t);
        }
        JSONArray voices = new JSONArray();
        JSONArray vs = info == null ? null : info.optJSONArray("voices");
        for (int i = 0; vs != null && i < vs.length(); i++) if (!vs.isNull(i)) voices.put(vs.optString(i));
        return new JSONObject().put("bytes", bytes).put("peers", Math.max(o.optInt("Peers"), o.optInt("Leechers"))) // plugin: Peers || Leechers
            .put("date", text(o, "PublishDate")).put("quality", text(info, "quality")).put("type", text(info, "videotype"))
            .put("voices", voices).put("probe", probe).toString();
    }

    // A parser's Results as rows: each hash once (the first), the ones with no hash dropped. Plugin: Title is shown as is.
    static List<Entry> parserEntries(JSONArray results) throws JSONException {
        return parserEntries(results, List.of(), 0);
    }

    // names: the title's own names (TMDB's original and English; none: every row kept); season: an episode's (0: a film).
    static List<Entry> parserEntries(JSONArray results, List<String> names, int season) throws JSONException {
        Map<String, Entry> out = new LinkedHashMap<>();
        for (int i = 0; i < results.length(); i++) {
            JSONObject o = results.optJSONObject(i);
            if (o != null && !ofThis(o, names, season)) continue;
            String hash = o == null ? "" : btih(o);
            if (hash.isEmpty() || out.containsKey(hash)) continue;
            String title = text(o, "Title");
            double bytes = o.optDouble("Size", 0);
            if (Double.isNaN(bytes)) bytes = 0;
            boolean disc = isDisc(title, bytes, "");
            out.put(hash, new Entry(hash, -1, title.isEmpty() ? "No title" : title, badges(title, disc), bytes(bytes), o.optInt("Seeders", 0),
                text(o, "Tracker"), List.of(), bytes, disc, "", "", title, extra(o, bytes)));
        }
        return new ArrayList<>(out.values());
    }

    // A parser row of this title and season. MaxVol answers an IMDb id with a search by its Russian name (New Girl's
    // brought "Новенькая" of 2019 and 2026, and every season), which the plugin shows as it comes: kept only when its
    // name holds one of the title's names (as words), and when it says its seasons (info.seasons), the one asked for.
    static boolean ofThis(JSONObject o, List<String> names, int season) {
        JSONObject info = o.optJSONObject("info");
        JSONArray seasons = info == null ? null : info.optJSONArray("seasons");
        if (season > 0 && seasons != null && seasons.length() > 0) {
            boolean has = false;
            for (int i = 0; i < seasons.length(); i++) has |= seasons.optInt(i) == season;
            if (!has) return false;
        }
        if (names.isEmpty()) return true;
        String title = " " + words(text(o, "Title") + " " + (info == null ? "" : text(info, "originalname"))) + " ";
        for (String n : names) if (!words(n).isEmpty() && title.contains(" " + words(n) + " ")) return true;
        return false;
    }

    // lower case, accents dropped, anything but letters and digits one space (the worker's latinWords, any script)
    static String words(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
            .replaceAll("['’]", "").replace("&", " and ").replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    // The plugin's searchPublicTrackers merge: the parser's rows, Torrentio's added; on a hash both have, the parser's row
    // takes Torrentio's link, file index and file name (the only one that can play at once).
    static List<Entry> merge(List<Entry> parser, List<Entry> tio) {
        Map<String, Entry> out = new LinkedHashMap<>();
        for (Entry e : parser) out.put(e.hash(), e);
        for (Entry t : tio) {
            Entry p = out.get(t.hash());
            out.put(t.hash(), p == null ? t : new Entry(p.hash(), t.fileIdx() >= 0 ? t.fileIdx() : p.fileIdx(), p.title(), p.badges(),
                p.size(), p.seeders(), p.tracker(), p.languages(), p.bytes(), p.disc(), t.filename().isEmpty() ? p.filename() : t.filename(),
                t.direct().isEmpty() ? p.direct() : t.direct(), p.raw(), p.extra()));
        }
        return new ArrayList<>(out.values());
    }

    // One row per release (the owner's call, 2026-12-09): the same file and size under another hash (Torrentio's and
    // Comet's copies of it from other trackers) is a duplicate; the one with a link to play at once is kept, else the first.
    static List<Entry> dedupe(List<Entry> all) {
        Map<String, Entry> out = new LinkedHashMap<>();
        for (Entry e : all) {
            String name = (e.filename().isEmpty() ? e.title() : e.filename()).toLowerCase(Locale.ROOT);
            String k = e.bytes() > 0 ? name + "|" + Math.round(e.bytes() / 1e8) : e.hash(); // 0.1 GB: Comet rounds to it
            Entry had = out.get(k);
            if (had == null || had.direct().isEmpty() && !e.direct().isEmpty()) out.put(k, e);
        }
        return new ArrayList<>(out.values());
    }

    // The worker's /streams answer: the wanted languages' releases (none wanted: all), discs last, biggest first, 100 at
    // most; the first FIRST at once, then from=FIRST the rest; cached: the hashes TorBox has (null: unknown, -1).
    static String page(List<Entry> all, Set<String> wanted, int from, Function<List<String>, Set<String>> cached)
            throws JSONException {
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<Entry> shown = new ArrayList<>();
        for (Entry e : all) {
            for (String code : e.languages()) counts.merge(code, 1, Integer::sum);
            if (wanted.isEmpty() || e.languages().stream().anyMatch(wanted::contains)) shown.add(e);
        }
        shown.sort(Comparator.comparing(Entry::disc).thenComparing(Comparator.comparingDouble(Entry::bytes).reversed())); // stable
        if (shown.size() > MAX) shown = shown.subList(0, MAX);
        int end = Math.min(from > 0 ? MAX : FIRST, shown.size());
        List<Entry> batch = from < end ? shown.subList(from, end) : List.of();
        List<String> hashes = new ArrayList<>();
        for (Entry e : batch) hashes.add(e.hash());
        Set<String> has = cached.apply(hashes);
        JSONArray rows = new JSONArray();
        for (Entry e : batch) {
            // the plugin's cached = cached || a link of Torrentio's
            int state = !e.direct().isEmpty() || has != null && has.contains(e.hash()) ? 1 : has == null ? -1 : 0;
            if (!e.direct().isEmpty()) DIRECT.put(e.hash(), e.direct());
            rows.put(new JSONArray().put(e.hash()).put(e.fileIdx()).put(e.filename().isEmpty() ? e.title() : e.filename()).put(new JSONArray(e.badges())).put(e.size())
                .put(e.seeders()).put(e.tracker()).put(new JSONArray(e.languages())).put(state)
                .put(JSONObject.NULL).put(JSONObject.NULL).put(e.raw()).put(e.extra())); // plugin: Title = s.title || s.name
        } // no audio, no MaxVol (null: "not read", "not there"), then Torrentio's title for ReleaseTags and a parser row's own fields (extra, "" when none)
        List<Map.Entry<String, Integer>> langs = new ArrayList<>(counts.entrySet());
        langs.sort((a, b) -> b.getValue() - a.getValue());
        JSONArray languages = new JSONArray();
        for (Map.Entry<String, Integer> l : langs) languages.put(new JSONArray().put(l.getKey()).put(l.getValue()));
        return new JSONObject().put("streams", rows).put("next", from == 0 && shown.size() > FIRST ? FIRST : 0)
            .put("total", shown.size()).put("languages", languages).toString();
    }


    record TFile(int id, String name, String shortName, long size) {
        String leaf() {
            String n = shortName.isEmpty() ? name : shortName;
            return n.substring(n.lastIndexOf('/') + 1);
        }
    }

    private static final Pattern VIDEO = Pattern.compile("\\.(mkv|mp4|m4v|avi|mov|webm|ts|m2ts|wmv)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern SAMPLE = Pattern.compile("\\bsample\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern[] EPISODE = {
        Pattern.compile("S(\\d{1,2})[ ._-]?E(\\d{1,3})(?!\\d)", Pattern.CASE_INSENSITIVE),
        Pattern.compile("(?:^|[^\\d])(\\d{1,2})x(\\d{2,3})(?!\\d)", Pattern.CASE_INSENSITIVE),
        Pattern.compile("S(\\d{1,2})[ ._-]?EP(\\d{1,3})(?!\\d|\\s*-\\s*\\d)", Pattern.CASE_INSENSITIVE),
        Pattern.compile("\\bS(\\d{1,2}) - (\\d{1,3})(?![\\w-])", Pattern.CASE_INSENSITIVE),
    };

    private static final int ANY_CASE = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern NEXT_SEASON = Pattern.compile("s\\d{1,2}[\\s._]?e\\d{1,3}\\s*[-–]\\s*s\\d", ANY_CASE);
    private static final Pattern OTHER = Pattern.compile("(?:сезон|season|диск|disc|dvd|част)[a-zа-яё]*\\s*:?\\s*$", ANY_CASE); // «Сезоны: 1-3 из 5»
    private static final Pattern OTHER_AFTER = Pattern.compile("\\d*\\s*(?:сезон|season|диск|disc|dvd|част)", ANY_CASE);
    private static final Pattern[] RANGES = { // group 1 the first episode (may be empty), group 2 the last
        Pattern.compile("s\\d{1,2}[\\s._]?e(\\d{1,3})(?:\\s*[-–]\\s*e|[-–])(\\d{1,3})(?![\\da-zа-яё])", ANY_CASE),
        Pattern.compile("(\\d{1,3})\\s*[-–]\\s*(\\d{1,3})\\s*(?:сери[яий]\\s*)?(?:из|of)\\s*(?=\\d)", ANY_CASE),
        Pattern.compile("(?:серии|серия|эпизоды)\\s*:?\\s*(\\d{1,3})\\s*[-–]\\s*(\\d{1,3})(?!\\d)\\s*", ANY_CASE),
        Pattern.compile("\\[\\s*\\+()\\s*(\\d{1,3})\\s*серия\\s*\\]", ANY_CASE),
    };
    private static final Pattern SXXEYY = Pattern.compile("s\\d{1,2}[\\s._]?e(\\d{1,3})", ANY_CASE);
    private static final Pattern SECOND = Pattern.compile("[\\s._+&,-]*e\\d|\\s*[+&,]\\s*\\d{1,3}(?!\\d)", ANY_CASE);

    // The release's own name says it ends before this episode or is another single one (the plugin's lacksEpisode).
    // Anything unclear is not said: a release wrongly hidden is worse than one that fails to open.
    static boolean lacksEpisode(String name, int episode) {
        String title = name.split("\n", 2)[0];
        if (episode < 1 || NEXT_SEASON.matcher(title).find()) return false;
        int last = 0;
        for (Pattern range : RANGES) {
            Matcher m = range.matcher(title);
            while (m.find()) {
                if (OTHER.matcher(title.substring(0, m.start())).find() || OTHER_AFTER.matcher(title.substring(m.end())).lookingAt()) continue;
                int from = m.group(1).isEmpty() ? 0 : Integer.parseInt(m.group(1)), to = Integer.parseInt(m.group(2));
                if (to >= from) last = Math.max(last, to);
            }
        }
        if (last > 0) return last < episode;
        Matcher one = SXXEYY.matcher(title);
        if (!one.find()) return false;
        int only = Integer.parseInt(one.group(1)), end = one.end();
        return !one.find() && !SECOND.matcher(title.substring(end)).lookingAt() && only != episode;
    }

    // A series' releases that can play this episode: by the files where TorBox has them cached (the same pick as on
    // opening), else by what the name admits. A row Torrentio named a file for is this episode's whatever its name says.
    static List<Entry> withEpisode(List<Entry> all, Map<String, List<TFile>> files, int season, int episode) {
        if (season < 1) return all;
        List<Entry> has = new ArrayList<>();
        for (Entry e : all) {
            List<TFile> f = files == null ? null : files.get(e.hash());
            if (f != null ? pickEpisode(f, season, episode, e.filename()) != null
                : !e.filename().isEmpty() || e.fileIdx() >= 0 || !lacksEpisode(e.title(), episode)) has.add(e);
        }
        return has;
    }

    // {season, episode} the file name says (the worker's episodeOf), null when none.
    static int[] episodeOf(String name) {
        for (Pattern p : EPISODE) {
            Matcher m = p.matcher(name);
            if (m.find()) return new int[] {Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))};
        }
        return null;
    }

    private static List<TFile> videos(List<TFile> files) {
        List<TFile> v = new ArrayList<>();
        for (TFile f : files) if (VIDEO.matcher(f.name()).find() && !SAMPLE.matcher(f.name()).find()) v.add(f);
        return v;
    }

    // A film's file (the worker's linkIn): by name, else Torrentio's index, else the biggest video. null: none.
    static TFile pick(List<TFile> files, int fileIdx, String name) {
        for (TFile f : files) {
            if (!name.isEmpty() && (f.shortName().equals(name) || f.name().substring(f.name().lastIndexOf('/') + 1).equals(name))) return f;
        }
        for (TFile f : files) if (f.id() == fileIdx && VIDEO.matcher(f.name()).find()) return f;
        return videos(files).stream().max(Comparator.comparingLong(TFile::size)).orElse(null);
    }

    // The file of a season pack whose name carries this episode (the plugin's matchEpisodeFile: S01E02, 1x02, "серия 2",
    // "2 серия", a bracketed or dashed number that isn't 2.0 or 1080). null: none.
    static TFile matchEpisode(List<TFile> files, int season, int episode) {
        if (season < 1 || episode < 1) return null;
        String sep = "[\\s._\\-\\[\\](){}]";
        Pattern[] patterns = {
            Pattern.compile("s0?" + season + "[\\s._-]*e0?" + episode + "(?!\\d)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b0?" + season + "x0?" + episode + "\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("(?:серия|эпизод)[\\s._-]*0?" + episode + "(?!\\d)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("\\b0?" + episode + "\\s*(?:серия|эпизод)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            // a bare number, not the season's ("Season 2 - 01"), not 2.0, 02.5 or 1080/x265; "02.mkv" and "02v2" are episode 2
            Pattern.compile("(?:^|" + sep + ")0?" + episode + "(?:v\\d)?(?!\\d|[.,]\\d)(?:" + sep + "|$)", Pattern.CASE_INSENSITIVE),
        };
        Pattern seasonWord = Pattern.compile("(?:season|сезон)[\\s._]*\\d+", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        // folders tell seasons apart only when the pack has several ("Season 1/", "Season 2/"): one root folder ("S2",
        // "S01-04") filters nothing, its numbering may not be the card's
        Set<Integer> folders = new HashSet<>();
        for (TFile f : files) folders.add(folderSeason(f.name()));
        boolean byFolder = folders.size() > 1;
        // the most specific pattern across all the files: a later S01E02 beats an earlier bare 02
        for (int i = 0; i < patterns.length; i++) {
            for (TFile f : files) {
                int folder = folderSeason(f.name());
                if (byFolder && folder != 0 && folder != season) continue; // "Season 1/02.mkv" is not season 2's
                String base = f.name().substring(f.name().lastIndexOf('/') + 1);
                if (i == patterns.length - 1) base = seasonWord.matcher(base).replaceAll(" ");
                if (patterns[i].matcher(base).find()) return f;
            }
        }
        return null;
    }

    private static final Pattern FOLDER_SEASON = Pattern.compile(
        "(?:^|[^a-zа-яё0-9])(?:season|сезон|s)[\\s._-]*(\\d{1,3})(?!\\d)|(?:^|[^a-zа-яё0-9])(\\d{1,3})[\\s._-]*(?:season|сезон)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    // The season a file's own folder names ("Season 2/", "S02/", "2 сезон/"); 0: none, or several ("S01-S03/")
    static int folderSeason(String path) {
        int slash = path.lastIndexOf('/');
        if (slash < 0) return 0;
        Matcher m = FOLDER_SEASON.matcher(path.substring(path.lastIndexOf('/', slash - 1) + 1, slash));
        int found = 0;
        while (m.find()) {
            int n = Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(2));
            if (found != 0 && found != n) return 0;
            found = n;
        }
        return found;
    }

    // An episode's file (plugin: selectFile): the one the season and episode name, else Torrentio's wanted file name; a
    // pack of several videos with neither: null, never the first file. A single video plays.
    static TFile pickEpisode(List<TFile> files, int season, int episode, String name) {
        List<TFile> videos = videos(files);
        TFile m = matchEpisode(videos, season, episode);
        if (m != null) return m;
        for (TFile f : videos) if (!name.isEmpty() && f.leaf().equalsIgnoreCase(name)) return f;
        return videos.size() == 1 ? videos.get(0) : null;
    }

    record Ep(int season, int episode, TFile file) {}

    // The pack's episodes in order, the one asked for among them (the plugin's buildPlaylist hands the player the whole
    // pack; DDD starts on the item whose address it was started with); none when the file names say no episode.
    static List<Ep> episodes(List<TFile> files, TFile file) {
        if (episodeOf(file.leaf()) == null) return List.of();
        List<Ep> all = new ArrayList<>();
        for (TFile f : videos(files)) {
            int[] at = episodeOf(f.leaf());
            if (at != null) all.add(new Ep(at[0], at[1], f));
        }
        all.sort(Comparator.comparingInt(Ep::season).thenComparingInt(Ep::episode)
            .thenComparing(Comparator.comparingLong((Ep e) -> e.file().size()).reversed()));
        List<Ep> one = new ArrayList<>(); // two of one: the bigger
        for (Ep e : all) {
            if (one.isEmpty() || one.get(one.size() - 1).season() != e.season() || one.get(one.size() - 1).episode() != e.episode()) one.add(e);
        }
        for (Ep e : one) if (e.file().id() == file.id()) return one;
        return List.of();
    }


    // ---- one release's next episodes (the owner's call, 2026-12-16; the plugin has none): a group that puts each episode
    // out as its own torrent names them all alike but for the number, "[Cytox] … S03E09 1080p … x265" then "S03E10"

    private static final Pattern EPISODE_AT = Pattern.compile("(?i)\\bS(\\d{1,2})E\\d{1,4}\\b");

    // A release's name without its episode: the number, and an episode's own title up to the resolution
    // ("S03E09.Problems.Accumulate.1080p"), dropped, the season kept, separators folded; "" when it names no episode.
    static String release(String title) {
        Matcher m = EPISODE_AT.matcher(title);
        if (!m.find()) return "";
        String rest = title.substring(m.end()).replaceFirst("(?i)^.*?(?=\\b\\d{3,4}p\\b)", "");
        return (title.substring(0, m.start()) + " s" + Integer.parseInt(m.group(1)) + "e " + rest)
            .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    // Among another episode's rows, the one of the same release as title; the most seeded of several; null when none.
    // Not by tracker: Cytox's S03E07 is on nekoBT, E08 and E09 on NyaaSi.
    static Entry sameRelease(List<Entry> rows, String title) {
        String want = release(title);
        if (want.isEmpty()) return null;
        Entry best = null;
        for (Entry e : rows) {
            if (release(e.title()).equals(want) && (best == null || e.seeders() > best.seeders())) best = e;
        }
        return best;
    }

    // ---- one release's other episodes (the owner's call, 2026-12-16): found, remembered, played as a playlist

    // An episode of the release found: its torrent, Torrentio's file in it and the file's name.
    record Known(int episode, String hash, int fileIdx, String name) {}

    static Known known(int episode, Entry e) {
        return new Known(episode, e.hash().toLowerCase(Locale.ROOT), e.fileIdx(), e.filename());
    }

    // Found releases kept for the run: a repeat play asks only the episodes not found yet. Key: memoryKey.
    static final Map<String, Map<Integer, Known>> MEMORY = new ConcurrentHashMap<>();

    static String memoryKey(String imdb, int season, String title) {
        return imdb + "|" + season + "|" + release(title);
    }

    // One side's episodes from the chosen one out, in the order of `order`: while `at` finds the release (null: it has none,
    // or did not answer in time). The chosen torrent's own hash ends a side too (a two-episode release listed under its
    // second).
    static List<Known> side(List<Integer> order, IntFunction<Known> at, String chosenHash) {
        List<Known> out = new ArrayList<>();
        for (int n : order) {
            Known k = at.apply(n);
            if (k == null || k.hash().equalsIgnoreCase(chosenHash)) break;
            out.add(k);
        }
        return out;
    }

    // The episodes of `order` not in memory yet: the only ones Torrentio is asked about
    static List<Integer> unknown(List<Integer> order, Map<Integer, Known> memory) {
        List<Integer> out = new ArrayList<>();
        for (int n : order) if (memory == null || !memory.containsKey(n)) out.add(n);
        return out;
    }

    // The episodes before this one, nearest first
    static List<Integer> before(int episode) {
        List<Integer> out = new ArrayList<>();
        for (int n = episode - 1; n >= 1; n--) out.add(n);
        return out;
    }

    // The episodes after this one up to the last aired
    static List<Integer> after(int episode, int lastAired) {
        List<Integer> out = new ArrayList<>();
        for (int n = episode + 1; n <= lastAired; n++) out.add(n);
        return out;
    }

    // The season's last aired episode from `episode` on; next(e) is the aired episode after e as {season, episode} or null.
    static int lastAired(int season, int episode, Function<Integer, int[]> next) {
        int e = episode;
        for (int guard = 0; guard < 1000; guard++) {
            int[] n = next.apply(e);
            if (n == null || n[0] != season) break;
            e = n[1];
        }
        return e;
    }

    // A side from the chosen one out while TorBox has each cached: the first it lacks ends the side (a start would begin
    // a download in the account). has null (it could not say): none.
    static List<Known> cachedRun(List<Known> side, Set<String> has) {
        List<Known> out = new ArrayList<>();
        for (Known k : side) {
            if (has == null || !has.contains(k.hash())) break;
            out.add(k);
        }
        return out;
    }

    // The player's address for an item of the playlist, served by the app's own proxy and resolved only when asked (the
    // TorBox key never goes in it): <base>/torbox/<hash>/<file name>?s=&e=
    static String lazyUrl(String base, String hash, String name, int season, int episode) {
        return base + "/torbox/" + hash + "/" + Web.encodeURIComponent(name.isEmpty() ? "S" + season + "E" + episode : name)
            + "?s=" + season + "&e=" + episode;
    }

    // lazyUrl's path back: {hash, file name}; null for another path or a hash that isn't one.
    static String[] lazyPath(String path) {
        if (path == null || !path.startsWith("/torbox/")) return null;
        String rest = path.substring("/torbox/".length());
        if (rest.length() < 42 || rest.charAt(40) != '/' || !HEX.matcher(rest.substring(0, 40)).matches()) return null;
        String name = Web.decodeComponent(rest.substring(41));
        return name == null ? null : new String[] {rest.substring(0, 40), name};
    }

    // ---- an OVA's torrents by Kitsu (the owner's call, 2026-12-07: torbox-lampa-plugin.js asks by IMDb id only, and an OVA
    // has none; Torrentio knows anime by Kitsu's id, which Kitsu gives for the OVA's MAL id)

    static String kitsuUrl(int mal) {
        return "https://kitsu.app/api/edge/mappings?filter%5BexternalSite%5D=myanimelist/anime&filter%5BexternalId%5D=" + mal + "&include=item";
    }

    // the mapped anime's Kitsu id; 0: none
    static int kitsuOf(JSONObject mappings) {
        JSONArray inc = mappings == null ? null : mappings.optJSONArray("included");
        for (int i = 0; inc != null && i < inc.length(); i++) {
            JSONObject a = inc.optJSONObject(i);
            if (a != null && "anime".equals(a.optString("type")) && a.optString("id").matches("\\d+")) return Integer.parseInt(a.optString("id"));
        }
        return 0;
    }

    // An anime's torrents are asked by IMDb and by Kitsu at once, merged by hash (the owner's call, 2026-12-07: Torrentio files
    // many anime under Kitsu only, Mugyutto! Black Clover's 7 releases by Kitsu, 0 by IMDb). Kitsu has an entry per season: a
    // TMDB season is YummyAnime's TV part of the same place and size (alt's y and ys), else none; "" none.
    static String malFor(int[] parts, List<String> ids, Map<Integer, Integer> counts, int season) {
        if (parts == null || ids == null || season < 1 || parts.length != counts.size() || ids.size() < parts.length) return "";
        for (int i = 0; i < parts.length; i++) if (!Integer.valueOf(parts[i]).equals(counts.get(i + 1))) return "";
        String id = ids.get(season - 1);
        return id == null || !id.matches("\\d+") ? "" : id;
    }

    // the sources url with the Kitsu id that TorBoxDirect asks too (0: none)
    static String withKitsu(String url, int kitsu) {
        return kitsu > 0 ? url + "&kitsu=" + kitsu : url;
    }

    // A title TMDB knows no IMDb id of (a new Russian series, Одесса 2026): Torrentio can't be asked, the parsers are, by
    // its name and year (torbox-lampa-plugin.js searchParsers: Query `${searchTitle} ${searchYear}` without imdb_id).
    static String withTitle(String url, String imdb, String name, String year) {
        return imdb.isEmpty() && !name.isEmpty() ? url + "&q=" + Url.enc(name) + (year.isEmpty() ? "" : "&y=" + Url.enc(year)) : url;
    }

    // The parsers' Query: the IMDb id when there is one, else "<name> <year>" (searchParsers' qsCommon).
    static String parserQuery(String imdb, String name, String year) {
        return imdb.startsWith("tt") ? imdb : (name + " " + year).trim();
    }

    // What the OVA's sources list asks as its film's "IMDb id": Kitsu's first episode.
    // shortcut: episode 1 only (most OVAs are one); an OVA of several episodes would need an episode list here
    static String kitsuFilm(int kitsu) {
        return "kitsu:" + kitsu + ":1";
    }

    // Torrentio's path for /streams' kind and id: a Kitsu episode asked as a film goes as a series, whose answer names the
    // episode's file (fileIdx) inside a pack; its movie answer does not.
    static String torrentioAt(String kind, String id) {
        return kind.equals("movie") && id.matches("kitsu:\\d+:\\d+") ? "series/" + id : kind + "/" + id;
    }
}
