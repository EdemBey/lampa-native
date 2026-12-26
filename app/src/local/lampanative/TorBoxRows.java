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

    static final Map<String, String> DIRECT = new ConcurrentHashMap<>(); // hash → Torrentio's own link of that row (holds the key)

    static final int FIRST = 6, MAX = 1000; // the first page; the most listed (the app cuts to the plugin's 300 after sorting)

    private static final Pattern HEX = Pattern.compile("[0-9a-f]{40}");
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

    private static final Pattern SIZE = Pattern.compile("([\\d.]+)\\s*(TB|GB|MB|KB)");

    // A release's bytes for the list's order: a parser's exact ones, else its "69.35 GB" (powers of 1000, as the plugin reads it).
    private static double sortBytes(Releases.Release r) {
        if (r.bytes() > 0) return r.bytes();
        Matcher m = SIZE.matcher(r.size());
        if (!m.find()) return 0;
        try {
            return Double.parseDouble(m.group(1)) * Math.pow(1000, "KMGT".indexOf(m.group(2).charAt(0)) + 1);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static boolean disc(Releases.Release r) {
        return r.badges().contains("Disc");
    }

    // The worker's /streams answer: the wanted languages' releases (none wanted: all), discs last, biggest first, 100 at
    // most; the first FIRST at once, then from=FIRST the rest; cached: the hashes TorBox has (null: unknown, -1).
    static String page(List<Releases.Release> all, Set<String> wanted, int from, Function<List<String>, Set<String>> cached)
            throws JSONException {
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<Releases.Release> shown = new ArrayList<>();
        for (Releases.Release e : all) {
            for (String code : e.languages()) counts.merge(code, 1, Integer::sum);
            if (wanted.isEmpty() || e.languages().stream().anyMatch(wanted::contains)) shown.add(e);
        }
        shown.sort(Comparator.comparing(TorBoxRows::disc).thenComparing(Comparator.comparingDouble(TorBoxRows::sortBytes).reversed())); // stable
        if (shown.size() > MAX) shown = shown.subList(0, MAX);
        int end = Math.min(from > 0 ? MAX : FIRST, shown.size());
        List<Releases.Release> batch = from < end ? shown.subList(from, end) : List.of();
        List<String> hashes = new ArrayList<>();
        for (Releases.Release e : batch) hashes.add(e.hash());
        Set<String> has = cached.apply(hashes);
        JSONArray rows = new JSONArray();
        for (Releases.Release e : batch) {
            // the plugin's cached = cached || a link of Torrentio's
            int state = !e.link().isEmpty() || has != null && has.contains(e.hash()) ? 1 : has == null ? -1 : 0;
            if (!e.link().isEmpty()) DIRECT.put(e.hash(), e.link());
            rows.put(new JSONArray().put(e.hash()).put(e.file()).put(e.name().isEmpty() ? e.title() : e.name()).put(new JSONArray(e.badges())).put(e.size())
                .put(e.seeders()).put(e.tracker()).put(new JSONArray(e.languages())).put(state)
                .put(JSONObject.NULL).put(JSONObject.NULL).put(e.title()).put(Sources.meta(e)).put(Sources.encode(e)));
        } // no audio, no MaxVol (null: "not read", "not there"), then the release title, its extra for an older reader, and the release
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

    // A series' releases that can play this episode: by the files where TorBox has them cached (the same pick as on
    // opening), else by what the name admits. A row Torrentio named a file for is this episode's whatever its name says.
    static List<Releases.Release> withEpisode(List<Releases.Release> all, Map<String, List<TFile>> files, int season, int episode) {
        if (season < 1) return all;
        List<Releases.Release> has = new ArrayList<>();
        for (Releases.Release e : all) {
            List<TFile> f = files == null ? null : files.get(e.hash());
            if (f != null ? pickEpisode(f, season, episode, e.name()) != null
                : !e.name().isEmpty() || e.file() >= 0 || !e.lacks()) has.add(e);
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


    // ---- one release's other episodes (the owner's call, 2026-12-16): found, remembered, played as a playlist

    // An episode of the release found: its torrent, Torrentio's file in it and the file's name.
    record Known(int episode, String hash, int fileIdx, String name) {}

    static Known known(int episode, Releases.Release e) {
        return new Known(episode, e.hash().toLowerCase(Locale.ROOT), e.file(), e.name());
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

    // What the OVA's sources list asks as its film's "IMDb id": Kitsu's first episode.
    // shortcut: episode 1 only (most OVAs are one); an OVA of several episodes would need an episode list here
    static String kitsuFilm(int kitsu) {
        return "kitsu:" + kitsu + ":1";
    }
}
