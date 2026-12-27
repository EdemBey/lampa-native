package local.lampanative;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The /streams answer: one film's (or episode's) TorBox sources. Tested on the Mac (SourcesTest). */
final class Sources {
    static final int VISION = 0xff6a1b9a, HDR = 0xffa86400, REMUX = 0xff2e7d32, AUDIO = 0xff1565c0, PLAIN = 0xff455a64;

    /** cached: 1 TorBox has it (plays at once), 0 it doesn't, -1 unknown. audio: its tracks read from its file, null =
     *  not read yet; maxvol: as MaxVol lists them (its ffprobe), null = not there. */
    record Source(String hash, int fileIdx, String title, List<String> badges, String size, int seeders, String tracker,
                  List<String> languages, int cached, List<Track> audio, List<Track> maxvol, String raw, String extra,
                  Releases.Release release) {
        // extra: a parser row's own fields as JSON (TorBoxRows.extra), "" none
        // raw: Torrentio's whole title (👤/💾/⚙️ line, flags) for ReleaseTags; "" where a row lacks it
        // release: the plugin's release, when the row came from the torrents plugin (the tags and facts are its own)
        Source(String hash, int fileIdx, String title, List<String> badges, String size, int seeders, String tracker,
               List<String> languages, int cached, List<Track> audio, List<Track> maxvol) {
            this(hash, fileIdx, title, badges, size, seeders, tracker, languages, cached, audio, maxvol, "", "", null);
        }

        Source(String hash, int fileIdx, String title, List<String> badges, String size, int seeders, String tracker,
               List<String> languages, int cached, List<Track> audio, List<Track> maxvol, String raw) {
            this(hash, fileIdx, title, badges, size, seeders, tracker, languages, cached, audio, maxvol, raw, "", null);
        }

        Source(String hash, int fileIdx, String title, List<String> badges, String size, int seeders, String tracker,
               List<String> languages, int cached, List<Track> audio, List<Track> maxvol, String raw, String extra) {
            this(hash, fileIdx, title, badges, size, seeders, tracker, languages, cached, audio, maxvol, raw, extra, null);
        }

        String tagged() { // what the tags are read from: the plugin reads Torrentio's title, else the file name
            return raw.isEmpty() ? title : raw;
        }

        Source withAudio(List<Track> tracks) {
            return new Source(hash, fileIdx, title, badges, size, seeders, tracker, languages, cached, tracks, maxvol, raw, extra, release);
        }
    }

    /** A row's audio chips and where they come from: "file" (read from it), "MaxVol", or "file = MaxVol" when both
     *  say the same. Both shown side by side for now, to see which one tells the truth. */
    record Heard(String from, List<String> chips) {}

    /** An audio track read from the release's file: lang the app's code (RU, UA, EN; "" not
     *  said), codec (TrueHD, DTS-HD, DTS, DD+, DD, AAC…), channels, Atmos (TrueHD's 16 channels or E-AC-3's
     *  objects, from its first frame), and its name ("Дубляж Red Head Sound"). */
    record Track(String lang, String codec, int channels, boolean atmos, String name) {}

    record Language(String code, int releases) {}

    /** next: ask from=next for the rest, 0 when there is no more. */
    record Page(List<Source> streams, int next, int total, List<Language> languages) {}

    private Sources() {}

    // season 0 = a film. langs: "RU,UA", "" = every language.
    static String url(String imdb, int season, int episode, String langs, int from) {
        return path(imdb, season, episode, langs, from);
    }

    static String path(String imdb, int season, int episode, String langs, int from) {
        String what = season > 0 ? "series/" + imdb + "/" + season + "/" + episode : "movie/" + imdb;
        return "/streams/" + what + "?lang=" + langs + (from > 0 ? "&from=" + from : "");
    }

    // The row a source list focuses: the release asked for (Continue: the one last played), else the first.
    static int focus(List<Source> streams, String hash) {
        for (int i = 0; hash != null && i < streams.size(); i++) {
            if (streams.get(i).hash().equals(hash)) return i;
        }
        return 0;
    }

    static Page parse(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        JSONArray rows = o.getJSONArray("streams"), langs = o.getJSONArray("languages");
        List<Source> streams = new ArrayList<>(rows.length());
        for (int i = 0; i < rows.length(); i++) {
            JSONArray r = rows.getJSONArray(i);
            JSONArray audio = r.optJSONArray(9), maxvol = r.optJSONArray(10); // null: not read yet, not on MaxVol
            streams.add(new Source(r.getString(0), r.getInt(1), r.getString(2), strings(r.getJSONArray(3)),
                r.getString(4), r.getInt(5), r.getString(6), strings(r.getJSONArray(7)), r.getInt(8),
                audio == null ? null : tracks(audio), maxvol == null ? null : tracks(maxvol),
                r.isNull(11) ? "" : r.getString(11), r.isNull(12) ? "" : r.getString(12),
                r.length() > 13 && !r.isNull(13) ? release(r.optJSONObject(13)) : null)); // 11-13: TorBoxRows' rows
        }
        List<Language> languages = new ArrayList<>(langs.length());
        for (int i = 0; i < langs.length(); i++) {
            languages.add(new Language(langs.getJSONArray(i).getString(0), langs.getJSONArray(i).getInt(1)));
        }
        return new Page(streams, o.getInt("next"), o.getInt("total"), languages);
    }

    // [[lang, codec, channels, atmos, name], ...] (a /streams row's).
    static List<Track> tracks(JSONArray a) throws JSONException {
        List<Track> out = new ArrayList<>(a.length());
        for (int i = 0; i < a.length(); i++) {
            JSONArray t = a.getJSONArray(i);
            out.add(new Track(t.getString(0), t.getString(1), t.getInt(2), t.getInt(3) == 1, t.optString(4)));
        }
        return out;
    }

    static final List<String> NAMED_AUDIO = List.of("Atmos", "TrueHD", "DTS", "DD+", "DD");

    // Whether the row's tracks were read from its file: only then its name's audio guesses give way (MaxVol's ffprobe
    // can't see Atmos, so a "TrueHD.Atmos" name heard only by MaxVol keeps its Atmos chip).
    static boolean fileRead(Source s) {
        return s.audio() != null && !s.audio().isEmpty();
    }

    // A row's own chips (4K, DV, REMUX, HEVC…), and what its name says of its audio (Atmos, TrueHD, DTS, DD+, DD: some,
    // for any language) unless its file's tracks are read (fileRead; heard()'s chips follow then).
    static List<String> badges(Source s, boolean heard) {
        if (!heard) return s.badges();
        List<String> out = new ArrayList<>();
        for (String b : s.badges()) if (!NAMED_AUDIO.contains(b)) out.add(b);
        return out;
    }

    // Its audio chips (audioChips') from the file and from MaxVol: one group when they agree, else each with its own.
    static List<Heard> heard(Source s, String langs) {
        List<String> file = audioChips(s.audio(), langs), maxvol = audioChips(s.maxvol(), langs);
        List<Heard> out = new ArrayList<>();
        if (!file.isEmpty()) out.add(new Heard(file.equals(maxvol) ? "file = MaxVol" : "file", file));
        if (!maxvol.isEmpty() && !maxvol.equals(file)) out.add(new Heard("MaxVol", maxvol));
        return out;
    }

    // Whether a row asks to read its file's audio: cached, not read yet, while the list's
    // reads last (reads: the ones left), and not the release autoplay plays (Play reads that one itself).
    static boolean readsAudio(Source s, boolean autoplay, String prefer, int reads) {
        return s.cached() == 1 && s.audio() == null && !s.badges().contains("Disc") // no MKV or MP4 to read
            && !(autoplay && s.hash().equals(prefer)) && reads > 0;
    }

    // "RU DD+ 7.1", "EN TrueHD Atmos": per language, the picked ones in their order then English (the original),
    // its best track: Atmos, then more channels, then the better codec. Commentaries left out. langs "" (every
    // language): the release's first language and English. Not read (null): none.
    static List<String> audioChips(List<Track> audio, String langs) {
        if (audio == null) return List.of();
        List<String> order = codes(langs);
        if (order.isEmpty()) for (Track t : audio) if (!t.lang().isEmpty() && !commentary(t)) {
            order.add(t.lang());
            break;
        }
        if (!order.contains("EN")) order.add("EN");
        List<String> chips = new ArrayList<>();
        for (String lang : order) {
            Track best = null;
            for (Track t : audio) {
                if (t.lang().equals(lang) && !commentary(t) && (best == null || better(t, best))) best = t;
            }
            if (best != null) chips.add(lang + " " + best.codec() + " " + (best.atmos() ? "Atmos" : layout(best.channels())));
        }
        return chips;
    }

    private static final Pattern COMMENTARY = Pattern.compile("(?iu)comment|коммент");
    // Lossless first, then by how much each carries
    private static final List<String> CODECS = List.of("TrueHD", "DTS-HD", "FLAC", "PCM", "DD+", "DTS", "DD", "AAC",
        "Opus");

    private static boolean commentary(Track t) {
        return COMMENTARY.matcher(t.name()).find();
    }

    private static boolean better(Track a, Track b) {
        if (a.atmos() != b.atmos()) return a.atmos();
        if (a.channels() != b.channels()) return a.channels() > b.channels();
        return rank(a.codec()) < rank(b.codec());
    }

    private static int rank(String codec) {
        int i = CODECS.indexOf(codec);
        return i < 0 ? CODECS.size() : i;
    }

    static String layout(int channels) {
        return switch (channels) {
            case 8 -> "7.1";
            case 7 -> "6.1";
            case 6 -> "5.1";
            case 2 -> "2.0";
            case 1 -> "1.0";
            default -> channels + "ch";
        };
    }

    private static List<String> list(JSONArray a) {
        if (a == null) return List.of();
        List<String> out = new ArrayList<>(a.length());
        for (int i = 0; i < a.length(); i++) out.add(a.optString(i, ""));
        return out;
    }

    // The plugin's release as JSON (row 13 of /streams), for the screens: its tags and facts come parsed once.
    // Without its link: that holds the user's key, and only the player gets it (TorBoxRows.DIRECT).
    static JSONObject encode(Releases.Release r) throws JSONException {
        Releases.Tags t = r.tags();
        JSONObject tags = new JSONObject().put("quality", t.quality()).put("res", t.res()).put("hdr", new JSONArray(t.hdr()))
            .put("codec", t.codec()).put("bit10", t.bit10()).put("source", t.source()).put("type", t.type())
            .put("audio", new JSONArray(t.audio())).put("voice", new JSONArray(t.voice())).put("sound", new JSONArray(t.sound()))
            .put("subs", new JSONArray(t.subs())).put("studios", new JSONArray(t.studios())).put("videoCodec", t.videoCodec())
            .put("audioCodecs", new JSONArray(t.audioCodecs())).put("pack", t.pack());
        return new JSONObject().put("hash", r.hash()).put("file", r.file()).put("name", r.name()).put("title", r.title())
            .put("size", r.size()).put("bytes", r.bytes()).put("seeders", r.seeders()).put("peers", r.peers())
            .put("tracker", r.tracker()).put("date", r.date()).put("languages", new JSONArray(r.languages()))
            .put("badges", new JSONArray(r.badges())).put("tags", tags).put("lacks", r.lacks());
    }

    // The older reader's extra field for a plugin release (bytes, peers, date, quality, type, voices, no ffprobe).
    static String meta(Releases.Release r) throws JSONException {
        Releases.Tags t = r.tags();
        return new JSONObject().put("bytes", r.bytes()).put("peers", r.peers()).put("date", r.date())
            .put("quality", t.quality()).put("type", t.type()).put("voices", new JSONArray(t.studios()))
            .put("probe", new JSONArray()).toString();
    }

    private static Releases.Release release(JSONObject o) {
        if (o == null) return null;
        JSONObject t = o.optJSONObject("tags");
        Releases.Tags tags = new Releases.Tags(t == null ? "" : t.optString("quality", ""), t == null ? "" : t.optString("res", ""),
            list(t == null ? null : t.optJSONArray("hdr")), t == null ? "" : t.optString("codec", ""), t != null && t.optBoolean("bit10"),
            t == null ? "" : t.optString("source", ""), t == null ? "" : t.optString("type", ""),
            list(t == null ? null : t.optJSONArray("audio")), list(t == null ? null : t.optJSONArray("voice")),
            list(t == null ? null : t.optJSONArray("sound")), list(t == null ? null : t.optJSONArray("subs")),
            list(t == null ? null : t.optJSONArray("studios")), t == null ? "" : t.optString("videoCodec", ""),
            list(t == null ? null : t.optJSONArray("audioCodecs")), t != null && t.optBoolean("pack"));
        return new Releases.Release(o.optString("hash"), o.optInt("file", -1), o.optString("name"), o.optString("title"),
            o.optString("size"), o.optDouble("bytes", 0), o.optInt("seeders"), o.optInt("peers"), o.optString("tracker"),
            o.optString("date"), list(o.optJSONArray("languages")), list(o.optJSONArray("badges")), tags,
            o.optBoolean("lacks"), "");
    }

    private static List<String> strings(JSONArray a) throws JSONException {
        List<String> out = new ArrayList<>(a.length());
        for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        return out;
    }

    // Seeders only matter when TorBox has to download it; a cached one streams from TorBox's own copy. The languages
    // unless audio chips say them (then the line fits).
    static String details(Source s, boolean languages) {
        String seeders = s.cached() == 1 ? "" : Lang.f("{n} seeders", "n", String.valueOf(s.seeders())) + " · ";
        String langs = s.languages().isEmpty() || !languages ? "" : " · " + String.join(" ", s.languages());
        return size(s.size()) + " · " + seeders + s.tracker() + langs;
    }

    // Torrentio's "4.5 GB" with the unit in the interface language (Lampa's size_gb …)
    static String size(String s) {
        int at = s.lastIndexOf(' ');
        return at < 0 ? s : s.substring(0, at + 1) + Lang.t(s.substring(at + 1));
    }

    // ⚡ from the symbols font (U+FE0E asks for the plain glyph): the color emoji one costs 18 MB on the stick for the
    // rest of the session (the emoji font read in, an 8 MB color glyph texture; measured).
    static final String BOLT = "⚡\uFE0E";

    static String cachedLabel(int cached) {
        return switch (cached) {
            case 1 -> BOLT + " " + Lang.t("Cached");
            case 0 -> Lang.t("Not cached");
            default -> "";
        };
    }

    // ▶ Play's release (Settings → Play picks: Best cached): the first cached one, the list being biggest first; never
    // a whole disc (DDD can't play one). null: none cached.
    static Source best(List<Source> streams) {
        for (Source s : streams) if (s.cached() == 1 && !s.badges().contains("Disc")) return s;
        return null;
    }

    private static final List<String> PICTURE = List.of("4K", "1080p", "720p", "DV", "HDR", "HDR10+", "REMUX");

    // A release's picture badges (4K, DV, HDR, REMUX): what "Plays …" shows; codecs and sound left out.
    static List<String> picture(Source s) {
        List<String> out = new ArrayList<>();
        for (String b : s.badges()) if (PICTURE.contains(b)) out.add(b);
        return out;
    }

    // The same in one line of plain text (≡ on a poster): "4K DV · RU · ⚡ cached, 74.3 GB".
    static String playsText(Source s, String langs) {
        String picture = String.join(" ", picture(s));
        return (picture.isEmpty() ? "" : picture + " · ") + tracks(s.languages(), langs) + " · " + BOLT + " " + Lang.t("cached") + ", "
            + size(s.size());
    }

    // A release's audio on one line: all of a few; of many, the picked ones it has (none: its first three) and how
    // many more, "RU UA +25" (a remux can carry 27).
    static String tracks(List<String> all, String langs) {
        if (all.size() <= 4) return String.join(" ", all);
        List<String> shown = new ArrayList<>();
        for (String code : all) if (selected(langs, code)) shown.add(code);
        if (shown.isEmpty()) shown = all.subList(0, 3);
        return String.join(" ", shown) + " +" + (all.size() - shown.size());
    }

    static int badgeColor(String badge) {
        return switch (badge) {
            case "DV" -> VISION;
            case "HDR", "HDR10+" -> HDR;
            case "REMUX" -> REMUX;
            default -> NAMED_AUDIO.contains(badge) || badge.contains(" ") ? AUDIO : PLAIN; // " ": "RU DD+ 7.1"
        };
    }

    // The language setting, "RU,UA" by default: adds the code or takes it out. Nothing left = every language.
    static String toggle(String langs, String code) {
        List<String> list = codes(langs);
        if (!list.remove(code)) list.add(code);
        return String.join(",", list);
    }

    static boolean selected(String langs, String code) {
        return codes(langs).contains(code);
    }

    // DDD's audio_lang for the picked languages: Russian first (then Ukrainian) when picked; "" = DDD's own setting.
    static String audio(String langs) {
        List<String> picked = codes(langs), audio = new ArrayList<>(2);
        if (picked.contains("RU")) audio.add("ru");
        if (picked.contains("UA")) audio.add("uk");
        return String.join(",", audio);
    }

    static List<String> codes(String langs) {
        List<String> list = new ArrayList<>(Arrays.asList(langs.split(",")));
        list.remove(""); // "".split(",") is [""]
        return list;
    }
}
