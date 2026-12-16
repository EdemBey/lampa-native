package local.lampanative;

import static local.lampanative.TorBoxRows.DIRECT;
import static local.lampanative.TorBoxRows.Ep;
import static local.lampanative.TorBoxRows.Entry;
import static local.lampanative.TorBoxRows.TFile;
import static local.lampanative.TorBoxRows.entries;
import static local.lampanative.TorBoxRows.merge;
import static local.lampanative.TorBoxRows.parserEntries;
import static local.lampanative.TorBoxRows.episodes;
import static local.lampanative.TorBoxRows.page;
import static local.lampanative.TorBoxRows.pick;
import static local.lampanative.TorBoxRows.pickEpisode;
import static local.lampanative.TorBoxRows.redact;
import static local.lampanative.TorBoxRows.tbError;
import static local.lampanative.TorBoxRows.text;

import android.util.Log;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The TorBox routes (/streams, /play, /torbox) answered on the device with the user's own TorBox key: Torrentio and
 * the TorBox API are called directly, as the Lampa TorBox plugin's native mode does, and the answers are the JSON the
 * reference worker sent (sources, play, torboxAccount), so the screens parse nothing new. Not here: zamunda.life, the
 * audio table (their rows are null). The key never goes in a log line (redact) or a file but the app's private settings.
 */
final class TorBoxDirect {
    private TorBoxDirect() {}

    private static final String TORRENTIO = "https://torrentio.strem.fun/";
    private static final String COMET = "https://cometfortheweebs.midnightignite.me/"; // the owner's own Comet instance
    private static final String API = "https://api.torbox.app/v1/api/";
    // An episode's playlist: the pack's links fetched 8 at a time, for at most 12 s (the plugin's buildPlaylist); the
    // ones not in by then are left out
    private static final int PLAYLIST_THREADS = 8;
    private static final long PLAYLIST_MS = 12_000;
    private static final long LISTED_FOR = 600_000;
    private static final String[] PLANS = {"Free", "Essential", "Pro", "Standard"};

    private static volatile Filmix.Store prefs;

    // How a playlist's links come along (done, total; total 0: the episodes still looked for), for the screen that
    // waits on /play (Playback). One play at a time (Main.asking).
    static volatile java.util.function.BiConsumer<Integer, Integer> progress;

    private static void tell(int done, int total) {
        java.util.function.BiConsumer<Integer, Integer> p = progress;
        if (p != null) p.accept(done, total);
    }

    // Once at start, with the app's private settings (FilmixPrefs); without it there is no key.
    static void install(Filmix.Store settings) {
        prefs = settings;
    }

    private static String key() {
        Filmix.Store p = prefs;
        String k = p == null ? null : p.get("torbox_key");
        return k == null ? "" : k;
    }

    static boolean hasKey() {
        return !key().isEmpty();
    }

    // Empty forgets it; else checked once with TorBox (as set-torbox-key.sh) and kept. null: done, else why not.
    // Off the UI thread.
    static String setKey(String k) {
        Filmix.Store p = prefs;
        if (p == null) return Lang.t("Not ready yet.");
        if (k.isEmpty()) {
            p.put("torbox_key", null);
            LISTED.clear();
        KEPT_TIO.clear();
            return null;
        }
        try {
            JSONObject me = api(k, "user/me", null);
            if (me.optJSONObject("data") == null) return Lang.t("TorBox refused the key.");
        } catch (IOException | JSONException e) {
            return Lang.t("TorBox didn't answer.");
        }
        p.put("torbox_key", k);
        LISTED.clear();
        return null;
    }

    // The TorBox plugin's own key (LampaX Mobile: its Lampa.Storage field, handed over as the Torrents button opens
    // this list), kept where Settings → TorBox key keeps it. Empty: nothing is written. Not checked with TorBox: the
    // plugin's settings did, and a refused key says so in the list.
    static void pluginKey(String k) {
        Filmix.Store p = prefs;
        if (p == null) return;
        // junk an earlier LampaX Mobile kept from an empty plugin field (Torrentio then answered "Invalid TorBox ApiKey"
        // and its releases went): gone, so Torrentio lists them without a key again
        String have = key();
        if (!have.isEmpty() && !have.matches("[A-Za-z0-9._-]+")) {
            p.put("torbox_key", null);
            LISTED.clear();
        }
        if (k == null || k.isEmpty() || k.equals(key())) return;
        p.put("torbox_key", k);
        LISTED.clear();
    }

    // The paths it answers. Without a key Torrentio still lists the releases and /play hands the player a magnet (the
    // owner's call, 2026-12-04); the account (/torbox) needs the key.
    static boolean serves(String path) {
        return path.startsWith("/streams/") || path.startsWith("/play/") || hasKey() && path.equals("/torbox");
    }

    // The route's answer, built off the UI thread (Workerless.Local asks when the body is read).
    static LocalMine.Result answer(String url) {
        int q = url.indexOf('?');
        String path = q < 0 ? url : url.substring(0, q), query = q < 0 ? "" : url.substring(q + 1);
        boolean list = path.startsWith("/streams/");
        try {
            if (path.equals("/torbox")) return account();
            return list ? streams(path, query) : play(path.substring("/play/".length()), query);
        } catch (IOException | JSONException e) {
            Log.w(Main.TAG, "torbox " + path + ": " + redact(String.valueOf(e)));
            // 503 for the list, 502 for a play
            return list ? new LocalMine.Result(503, Lang.t("Torrentio unavailable.")) : new LocalMine.Result(502, Lang.t("TorBox unavailable."));
        }
    }

    // ---- HTTP

    // TorBox's JSON, an error's too (its 4xx carry {detail}); form: a POST's urlencoded body (the plugin's native mode
    // sends FormData that way). A 5xx or a page that isn't JSON is an IOException.
    private static JSONObject api(String key, String path, String form) throws IOException, JSONException {
        HttpURLConnection c = Net.open(API + path, 20000);
        c.setInstanceFollowRedirects(false); // the key goes in the header: never on to wherever a redirect points
        c.setRequestProperty("Authorization", "Bearer " + key);
        Net.Answer a = Net.send(c, form == null ? null : form.getBytes(StandardCharsets.UTF_8), "application/x-www-form-urlencoded");
        if (a.code() >= 500) throw new IOException("TorBox " + a.code());
        return new JSONObject(a.body());
    }

    private static JSONObject api(String path, String form) throws IOException, JSONException {
        return api(key(), path, form);
    }

    // ---- /streams

    private static final Map<String, Integer> KITSU = new ConcurrentHashMap<>(); // MAL id -> Kitsu's (0: none), for the run

    // Kitsu's id for a MAL id (TorBoxRows.kitsuOf); 0: none or Kitsu didn't answer (asked again next time)
    static int kitsu(String mal) {
        if (mal == null || !mal.matches("\\d+")) return 0;
        Integer kept = KITSU.get(mal);
        if (kept != null) return kept;
        try {
            int k = TorBoxRows.kitsuOf(new JSONObject(new String(Net.read(TorBoxRows.kitsuUrl(Integer.parseInt(mal))), StandardCharsets.UTF_8)));
            KITSU.put(mal, k);
            return k;
        } catch (IOException | JSONException | NumberFormatException e) {
            Log.w(Main.TAG, "kitsu " + mal + ": " + e);
            return 0;
        }
    }

    private record Listed(long at, List<Entry> list) {}

    private static final Map<String, Listed> KEPT_TIO = new ConcurrentHashMap<>(); // Torrentio's and Comet's part, kept to re-ask the parsers alone

    private static final Map<String, Listed> LISTED = new ConcurrentHashMap<>(); // Torrentio's list per id: the second page's

    // kitsu: the same episode by Kitsu's id ("" none), asked too and merged by hash (TorBoxRows.malFor)
    // name, year: the title's, for a title with no IMDb id ("" otherwise): only the parsers are asked, by them
    // asked: the query the Sources screen's "Search" sheet chose ("" none): the parsers are asked by it alone, with no title
    // match, even when Settings has them off; Torrentio's part of an earlier list is kept
    private static List<Entry> listed(String kind, String id, String kitsu, String name, String year, String asked) throws IOException, JSONException {
        String at = TorBoxRows.torrentioAt(kind, id);
        String held = (kitsu.isEmpty() ? at : at + "|" + kitsu) + (name.isEmpty() ? "" : "|" + name + "|" + year);
        long now = System.currentTimeMillis();
        Listed l = LISTED.get(held + "|asked|" + asked);
        if (l != null && now - l.at() < LISTED_FOR) return l.list();
        LISTED.values().removeIf(x -> now - x.at() >= LISTED_FOR);
        KEPT_TIO.values().removeIf(x -> now - x.at() >= LISTED_FOR);
        Listed kept = asked.isEmpty() ? null : KEPT_TIO.get(held);
        // The plugin's searchPublicTrackers: Torrentio and the parsers at once, merged by hash. A Torrentio that fails
        // (a bad key's "TB error" too) leaves the parsers' rows; none from either throws Torrentio's error.
        // the third-party parsers only when Settings turns them on (off by default), and by an IMDb id (not an OVA's Kitsu one)
        boolean byName = !name.isEmpty() && !id.startsWith("tt") && !id.startsWith("kitsu:");
        int season = id.contains(":") && id.split(":").length > 1 ? Integer.parseInt(id.split(":")[1]) : 0;
        FutureTask<List<Entry>> parsers = new FutureTask<>(() -> {
            if (!asked.isEmpty() && !asked.startsWith("?")) return parsed(asked, List.of(), season);
            if (!Prefs.flag(PARSERS_KEY, false)) return List.<Entry>of();
            if (asked.startsWith("?")) { // Auto for a CIS title: kp<id> first, the rest as without it when it finds nothing
                List<Entry> first = parsed(asked.substring(1), List.of(), season);
                if (!first.isEmpty()) return first;
            }
            if (byName) return parsed(TorBoxRows.parserQuery("", name, year), List.of(name), season);
            if (!id.startsWith("tt")) return List.<Entry>of();
            List<String> names = names(id.split(":")[0]);
            List<Entry> rows = parsed(id.split(":")[0], names, season);
            // the indexers don't know a new title's IMDb id yet (Тяжёлый люкс, tt52720249: 0 by id, 25 by name): by its
            // names then (TMDB's for that id, the card's own when given), each once, until one answers
            List<String> tried = new ArrayList<>();
            List<String> by = new ArrayList<>(names);
            if (!name.isEmpty()) by.add(0, name);
            for (String n : by) {
                if (!rows.isEmpty() || tried.size() >= 2) break;
                if (n.isEmpty() || tried.contains(n)) continue;
                tried.add(n);
                List<String> also = new ArrayList<>(names);
                if (!also.contains(n)) also.add(n);
                rows = parsed(TorBoxRows.parserQuery("", n, year), also, season);
            }
            return rows;
        });
        new Thread(parsers, "parsers").start();
        // Comet beside Torrentio, by the same id (the owner's call, 2026-12-09); one that fails leaves Torrentio's rows
        FutureTask<List<Entry>> comet = new FutureTask<>(() -> kept != null || byName || !Prefs.flag(COMET_KEY, true) ? List.<Entry>of() : comet(at));
        new Thread(comet, "comet").start();
        List<Entry> tio = List.of();
        IOException failed = null;
        try {
            if (kept != null) tio = kept.list();
            else if (byName) failed = new IOException("no IMDb id: the parsers only"); // Torrentio knows titles by IMDb id alone
            else tio = torrentio(at);
        } catch (IOException e) {
            failed = e;
        }
        if (!kitsu.isEmpty() && kept == null) {
            try {
                tio = merge(tio, torrentio(kitsu));
            } catch (IOException e) {
                Log.w(Main.TAG, "torrentio " + kitsu + ": " + e); // IMDb's list stays
            }
        }
        List<Entry> found;
        try {
            found = parsers.get();
        } catch (InterruptedException | java.util.concurrent.ExecutionException e) {
            found = List.of();
        }
        try {
            tio = merge(tio, comet.get());
        } catch (InterruptedException | java.util.concurrent.ExecutionException e) {
            Log.w(Main.TAG, "comet " + at + ": " + redact(String.valueOf(e.getCause())));
        }
        if (kept == null && failed == null) KEPT_TIO.put(held, new Listed(now, tio));
        List<Entry> list = TorBoxRows.dedupe(merge(found, tio));
        if (list.isEmpty() && failed != null) throw failed;
        LISTED.put(held + "|asked|" + asked, new Listed(now, list));
        return list;
    }

    private static List<Entry> torrentio(String at) throws IOException, JSONException {
        // no key: Torrentio's plain list (infoHash and fileIdx kept, no links)
        HttpURLConnection c = Net.open(TORRENTIO + (hasKey() ? "torbox=" + Url.enc(key()) + "/" : "") + "stream/" + at + ".json", 10000);
        c.setInstanceFollowRedirects(false);
        Net.Answer a = Net.send(c, null, "");
        if (a.code() != 200) throw new IOException("Torrentio HTTP " + a.code());
        JSONArray streams = new JSONObject(a.body()).optJSONArray("streams");
        if (streams == null) streams = new JSONArray();
        String bad = tbError(streams);
        if (bad != null) throw new IOException("Torrentio: " + bad); // a bad or expired key: one "TB error" stream
        return entries(streams);
    }

    private static List<Entry> comet(String at) throws IOException, JSONException {
        HttpURLConnection c = Net.open(COMET + TorBoxRows.cometConfig(key()) + "/stream/" + at + ".json", 10000);
        c.setInstanceFollowRedirects(false);
        Net.Answer a = Net.send(c, null, "");
        if (a.code() != 200) throw new IOException("Comet HTTP " + a.code()); // not the URL: it holds the key
        JSONArray streams = new JSONObject(a.body()).optJSONArray("streams");
        return TorBoxRows.cometEntries(streams == null ? new JSONArray() : streams);
    }

    // The plugin's PUBLIC_PARSERS (~70), tried in turn: the first with a valid hash answers. No key goes to them.
    private static final String[] PARSERS = {"jr.maxvol.pro", "jacred.xyz"};
    private static final long PARSER_COOLDOWN = 15 * 60_000, PARSER_TIMEOUT = 5_000; // plugin CONST ~55
    // shortcut: kept in memory, the plugin keeps it in localStorage (ParserHealth); a restart forgets a cooldown
    private static final Map<String, Long> COOLING = new ConcurrentHashMap<>();

    // The plugin's searchParsers: GET https://<host>/api/v2.0/indexers/all/results?Query=<imdb> (it asks by IMDb id when it has
    // one, and we always do); a timeout, 5xx or network error cools that parser down 15 min, a 4xx doesn't. Never throws.
    // query: an IMDb id, else "<name> <year>"; names: the title's, to keep its rows (TorBoxRows.ofThis)
    private static List<Entry> parsed(String query, List<String> names, int season) {
        long now = System.currentTimeMillis();
        List<String> active = new ArrayList<>();
        for (String p : PARSERS) if (COOLING.getOrDefault(p, 0L) <= now) active.add(p);
        if (active.isEmpty()) active.addAll(List.of(PARSERS)); // all cooling: the plugin tries them all
        for (String p : active) {
            try {
                HttpURLConnection c = Net.open("https://" + p + "/api/v2.0/indexers/all/results?Query=" + Url.enc(query), (int) PARSER_TIMEOUT);
                c.setInstanceFollowRedirects(false);
                Net.Answer a = Net.send(c, null, "");
                if (a.code() >= 500) {
                    COOLING.put(p, System.currentTimeMillis() + PARSER_COOLDOWN);
                    continue;
                }
                if (a.code() != 200) continue;
                JSONArray results = new JSONObject(a.body()).optJSONArray("Results");
                List<Entry> rows = parserEntries(results == null ? new JSONArray() : results, names, season);
                if (!rows.isEmpty()) {
                    COOLING.remove(p);
                    return rows;
                }
            } catch (IOException | JSONException e) {
                COOLING.put(p, System.currentTimeMillis() + PARSER_COOLDOWN);
                Log.w(Main.TAG, "parser " + p + ": " + e);
            }
        }
        return List.of();
    }

    // The title's names from TMDB's find by the IMDb id (original and English), for ofThis; none when TMDB can't say.
    static final String PARSERS_KEY = "torbox_parsers";
    static final String COMET_KEY = "torbox_comet"; // on by default

    // the lists kept: asked again (the parsers setting changed)
    static void forget() {
        LISTED.clear();
    }

    private static final Map<String, List<String>> NAMES = new ConcurrentHashMap<>();

    private static List<String> names(String imdb) {
        List<String> kept = NAMES.get(imdb);
        if (kept != null) return kept;
        List<String> out = new ArrayList<>();
        try {
            JSONObject o = Workerless.tmdb("find/" + imdb, "&external_source=imdb_id");
            for (String k : new String[] {"movie_results", "tv_results"}) {
                JSONObject m = o.optJSONArray(k) == null ? null : o.optJSONArray(k).optJSONObject(0);
                if (m == null) continue;
                for (String f : new String[] {"original_title", "title", "original_name", "name"}) {
                    String n = text(m, f);
                    if (!n.isEmpty() && !out.contains(n)) out.add(n);
                }
            }
            NAMES.put(imdb, out);
        } catch (IOException | JSONException e) {
            Log.w(Main.TAG, "torbox names " + imdb + ": " + e);
        }
        return out;
    }

    // GET /streams/movie/<imdb> or /streams/series/<imdb>/<season>/<episode> ?lang=RU,UA&from=: the worker's page.
    private static LocalMine.Result streams(String path, String query) throws IOException, JSONException {
        String[] p = path.split("/"); // "", streams, movie|series, imdb[, season, episode]
        String id = p[2].equals("series") ? p[3] + ":" + p[4] + ":" + p[5] : p[3];
        String k = param(query, "kitsu");
        // Kitsu numbers each entry's episodes from 1: the screens' episode (a film: its one)
        String kitsu = !k.matches("\\d+") ? "" : "series/kitsu:" + k + ":" + (p[2].equals("series") ? p[5] : "1");
        List<Entry> all = listed(p[2], id, kitsu, param(query, "q"), param(query, "y"), param(query, "pq"));
        Set<String> wanted = new HashSet<>();
        for (String code : param(query, "lang").split(",")) if (!code.isEmpty()) wanted.add(code);
        int from;
        try {
            from = Integer.parseInt(param(query, "from"));
        } catch (NumberFormatException e) {
            from = 0;
        }
        return new LocalMine.Result(200, page(all, wanted, from, TorBoxDirect::cached));
    }

    // The hashes TorBox has cached; null when it can't say (the rows then read unknown).
    private static Set<String> cached(List<String> hashes) {
        if (hashes.isEmpty() || !hasKey()) return null;
        Set<String> has = new HashSet<>();
        try {
            for (int i = 0; i < hashes.size(); i += 100) { // TorBox takes 100 hashes a call (plugin checkCached)
                JSONObject o = api("torrents/checkcached?hash=" + String.join(",", hashes.subList(i, Math.min(hashes.size(), i + 100)))
                    + "&format=list&list_files=false", null);
                JSONArray data = o.optJSONArray("data");
                if (data == null) return null;
                for (int j = 0; j < data.length(); j++) has.add(text(data.optJSONObject(j), "hash").toLowerCase(Locale.ROOT));
            }
            return has;
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    // ---- /torbox

    // GET /torbox -> {plan, torrents} (the worker's torboxAccount).
    private static LocalMine.Result account() throws IOException, JSONException {
        JSONObject me = api("user/me", null).optJSONObject("data");
        if (me == null) throw new IOException("no account");
        JSONArray list = api("torrents/mylist?bypass_cache=true", null).optJSONArray("data");
        int plan = me.optInt("plan", -1);
        return new LocalMine.Result(200, new JSONObject().put("plan", plan >= 0 && plan < PLANS.length ? PLANS[plan]
            : String.valueOf(plan)).put("torrents", list == null ? 0 : list.length()).toString());
    }

    // ---- /play

    private record Got(int id, List<TFile> files, TFile file, String link, LocalMine.Result stop) {
        static Got stop(int code, String body) {
            return new Got(0, null, null, null, new LocalMine.Result(code, body));
        }
    }

    // The torrent into the account (one already there is found in the list), its file, and TorBox's link (the worker's
    // torboxLink + linkIn).
    private static Got link(String hash, int fileIdx, String name, int season, int episode) throws IOException, JSONException {
        // with opentrackr: the peers of a release are not always in the DHT
        JSONObject made = api("torrents/createtorrent", "magnet=" + Url.enc(TorBoxRows.magnet(hash, -1, "")));
        JSONObject d = made.optJSONObject("data");
        int id = d == null ? -1 : d.has("torrent_id") ? d.optInt("torrent_id", -1) : d.optInt("id", -1);
        if (id < 0) { // already in the account (or refused): look for it there
            JSONArray all = api("torrents/mylist?bypass_cache=true", null).optJSONArray("data");
            for (int i = 0; all != null && i < all.length(); i++) {
                if (text(all.optJSONObject(i), "hash").equalsIgnoreCase(hash)) id = all.getJSONObject(i).optInt("id", -1);
            }
        }
        if (id < 0) {
            String why = !text(made, "detail").isEmpty() ? text(made, "detail") : text(made, "error");
            return Got.stop(502, why.isEmpty() ? Lang.t("TorBox refused it.") : why);
        }
        JSONObject t = api("torrents/mylist?id=" + id + "&bypass_cache=true", null).optJSONObject("data");
        if (t == null) return Got.stop(502, Lang.t("TorBox lost it."));
        if (!t.optBoolean("download_present")) {
            return Got.stop(202, new JSONObject().put("progress", Math.round(t.optDouble("progress", 0) * 100)).toString());
        }
        List<TFile> files = new ArrayList<>();
        JSONArray fs = t.optJSONArray("files");
        for (int i = 0; fs != null && i < fs.length(); i++) {
            JSONObject f = fs.getJSONObject(i);
            files.add(new TFile(f.optInt("id", -1), text(f, "name"), text(f, "short_name"), f.optLong("size")));
        }
        TFile file = season > 0 ? pickEpisode(files, season, episode, name) : pick(files, fileIdx, name);
        if (file == null) return Got.stop(404, season > 0 ? Lang.f("No S{s}E{e} in this release.", "s", String.valueOf(season), "e", String.valueOf(episode)) : Lang.t("No video in it."));
        String link = download(id, file.id());
        return link == null ? Got.stop(502, Lang.t("No link.")) : new Got(id, files, file, link, null);
    }

    // requestdl takes the key as a query parameter (it is built for browser redirects); the answer is read here only.
    private static String download(int torrent, int file) throws IOException, JSONException {
        JSONObject dl = api("torrents/requestdl?token=" + Url.enc(key()) + "&torrent_id=" + torrent + "&file_id=" + file, null);
        return dl.opt("data") instanceof String s ? s : null;
    }

    private static int number(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String param(String query, String name) {
        for (String p : query.split("&")) {
            int eq = p.indexOf('=');
            if (eq > 0 && p.substring(0, eq).equals(name)) return Url.dec(p.substring(eq + 1));
        }
        return "";
    }

    // GET /play/<hash>?file=&name=&tl=[&series=<original name>] -> {url, time, percent[, playlist]}, 202
    // {progress}, or a line of error (Timeline.link reads them). time, percent: the point kept on the device for tl.
    private static LocalMine.Result play(String hash, String query) throws IOException, JSONException {
        String tl = param(query, "tl");
        int time = 0, percent = 0;
        if (!tl.isEmpty()) {
            try {
                Timeline.Point p = Timeline.marks(new String(Net.read("/timeline?hash=" + Url.enc(tl)), StandardCharsets.UTF_8)).get(tl);
                if (p != null) {
                    time = p.time();
                    percent = p.percent();
                }
            } catch (IOException | JSONException e) {
                // no point: from the start
            }
        }
        int idx;
        try {
            idx = Integer.parseInt(param(query, "file"));
        } catch (NumberFormatException e) {
            idx = -1;
        }
        String series = param(query, "series");
        int season = number(param(query, "s")), episode = number(param(query, "e"));
        // The plugin's onTorrentClick: a film's row with Torrentio's link plays it as it is (it holds the key; only DDD
        // gets it); an episode goes through TorBox, as that link is tied to one file of a pack.
        if (!hasKey()) { // no TorBox: the release itself, the player (DDD) fetches it; no playlist
            String magnet = TorBoxRows.magnet(hash.toLowerCase(Locale.ROOT), idx, param(query, "name"));
            return new LocalMine.Result(200, new JSONObject().put("url", magnet).put("time", time).put("percent", percent).toString());
        }
        String direct = DIRECT.get(hash);
        if (direct != null && series.isEmpty() && season < 1) {
            return new LocalMine.Result(200, new JSONObject().put("url", direct).put("time", time).put("percent", percent).toString());
        }
        Got got = link(hash.toLowerCase(Locale.ROOT), idx, param(query, "name"), season, episode);
        if (got.stop() != null) return got.stop();
        JSONObject out = new JSONObject().put("url", got.link()).put("time", time).put("percent", percent);
        List<Ep> eps = series.isEmpty() ? List.of() : episodes(got.files(), got.file());
        if (eps.size() > 1) { // a pack of episodes; a torrent of one goes on to the same release's next ones
            // shortcut: links fetched up front expire in hours; a long binge past them needs a lazy fetch
            ExecutorService pool = Executors.newFixedThreadPool(PLAYLIST_THREADS);
            List<Future<String>> links = new ArrayList<>();
            for (Ep e : eps) {
                links.add(e.file().id() == got.file().id() ? pool.submit(got::link)
                    : pool.submit(() -> download(got.id(), e.file().id())));
            }
            pool.shutdown();
            long until = System.currentTimeMillis() + PLAYLIST_MS;
            JSONArray playlist = new JSONArray();
            for (int i = 0; i < eps.size(); i++) {
                tell(i, eps.size());
                String l = null;
                try {
                    l = links.get(i).get(Math.max(0, until - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
                } catch (Exception e) { // NOPMD: a link that failed or came late is left out, as the plugin's
                    Log.w(Main.TAG, "torbox playlist: " + redact(String.valueOf(e)));
                }
                if (l == null) continue;
                Ep e = eps.get(i);
                playlist.put(item(series, e.season(), e.episode(), e.file().leaf(), l, ""));
            }
            pool.shutdownNow(); // the late ones: no use any more
            if (playlist.length() > 1) out.put("playlist", playlist); // url stays the chosen episode's: DDD starts there
        } else if (!series.isEmpty() && season > 0) {
            JSONArray next = following(hash, series, season, episode, got, param(query, "imdb"));
            if (next.length() > 1) out.put("playlist", next);
        }
        return new LocalMine.Result(200, out.toString());
    }

    // A playlist's item as Timeline reads it: season, episode, its key, file name, link, its torrent ("" the one played).
    private static JSONArray item(String series, int season, int episode, String leaf, String link, String hash) {
        return new JSONArray().put(season).put(episode).put(Timeline.key(series, season, episode)).put(leaf).put(link).put(hash);
    }

    private static final long LISTS_MS = 8_000; // the other episodes' lists; their links get PLAYLIST_MS after
    private static final int AHEAD = 8; // the next episodes looked for; the ones before it all are
    private static final Pattern LISTED_AT = Pattern.compile("series/(tt\\d+):(\\d+):(\\d+)(\\|.*)?");

    private record Found(int episode, Entry entry) {}

    // One episode's torrent among the same release's others, each its own torrent (TorBoxRows.sameRelease; the owner's
    // call, 2026-12-16): every episode before it and AHEAD after. The list it was picked from gives its name and the
    // title's IMDb id; the other episodes' lists are asked at once. Each side runs out from the chosen episode while each
    // has the release, TorBox has it cached (an uncached one would start a download in the account) and its link comes
    // within the playlist's time. Just the chosen one: no playlist.
    // The other episodes are asked of Torrentio alone: with Comet and the parsers (jacred, 5 s and more) a list took
    // over the 8 s and the playlist came short (the owner, 2026-12-16: «очень долго»).
    // imdb: the title's, for a play whose list isn't kept (Continue, after a restart): this episode's list asked again
    private static JSONArray following(String hash, String series, int season, int episode, Got got, String asked) {
        JSONArray out = new JSONArray();
        tell(0, 0);
        String imdb = null;
        Entry from = null;
        for (Map.Entry<String, Listed> l : LISTED.entrySet()) {
            Matcher m = LISTED_AT.matcher(l.getKey());
            if (!m.matches() || number(m.group(2)) != season || number(m.group(3)) != episode) continue;
            for (Entry e : l.getValue().list()) {
                if (e.hash().equalsIgnoreCase(hash)) {
                    imdb = m.group(1);
                    from = e;
                }
            }
        }
        if (from == null && asked.matches("tt\\d+")) {
            try {
                for (Entry e : torrentio("series/" + asked + ":" + season + ":" + episode)) {
                    if (e.hash().equalsIgnoreCase(hash)) {
                        imdb = asked;
                        from = e;
                    }
                }
            } catch (IOException | JSONException x) {
                Log.w(Main.TAG, "torbox release list: " + redact(String.valueOf(x)));
            }
        }
        if (from == null) return out.put(item(series, season, episode, got.file().leaf(), got.link(), ""));
        String id = imdb, title = from.title();
        List<Integer> back = new ArrayList<>(), ahead = new ArrayList<>(); // each in the order it runs out
        for (int n = episode - 1; n >= 1; n--) back.add(n);
        for (int n = episode + 1; n <= episode + AHEAD; n++) ahead.add(n);
        long t0 = System.currentTimeMillis(), until = t0 + LISTS_MS;
        ExecutorService pool = Executors.newFixedThreadPool(PLAYLIST_THREADS);
        try {
            Map<Integer, Future<List<Entry>>> lists = new HashMap<>();
            for (List<Integer> side : List.of(ahead, back)) { // the next ones asked first: the ones most watched
                for (int n : side) lists.put(n, pool.submit(() -> torrentio("series/" + id + ":" + season + ":" + n)));
            }
            List<Found> before = run(back, lists, title, hash, until), after = run(ahead, lists, title, hash, until);
            List<String> hashes = new ArrayList<>();
            for (Found f : before) hashes.add(f.entry().hash().toLowerCase(Locale.ROOT));
            for (Found f : after) hashes.add(f.entry().hash().toLowerCase(Locale.ROOT));
            Set<String> has = cached(hashes);
            Map<Integer, Future<Got>> links = new HashMap<>();
            for (List<Found> side : List.of(after, before)) {
                for (Found f : side) {
                    Entry e = f.entry();
                    if (has == null || !has.contains(e.hash().toLowerCase(Locale.ROOT))) break;
                    links.put(f.episode(), pool.submit(() -> link(e.hash().toLowerCase(Locale.ROOT), e.fileIdx(), e.filename(), season, f.episode())));
                }
            }
            long t1 = System.currentTimeMillis();
            until = t1 + PLAYLIST_MS; // the links' own time, from when they are asked
            int[] done = {0};
            Runnable step = () -> tell(++done[0], links.size());
            List<JSONArray> earlier = items(before, links, series, season, until, step);
            for (int i = earlier.size() - 1; i >= 0; i--) out.put(earlier.get(i));
            out.put(item(series, season, episode, got.file().leaf(), got.link(), ""));
            for (JSONArray a : items(after, links, series, season, until, step)) out.put(a);
            Log.i(Main.TAG, "torbox release: " + before.size() + " before, " + after.size() + " after, " + links.size()
                + " cached, lists " + (t1 - t0) + " ms, links " + (System.currentTimeMillis() - t1) + " ms, " + out.length() + " in the playlist");
        } finally {
            pool.shutdownNow();
        }
        return out;
    }

    // The episodes of one side, from the chosen one out, while each lists the release in time.
    // hash: the chosen torrent's, which ends a side too (a two-episode release listed under its second).
    private static List<Found> run(List<Integer> side, Map<Integer, Future<List<Entry>>> lists, String title, String hash, long until) {
        List<Found> out = new ArrayList<>();
        for (int i = 0; i < side.size(); i++) {
            int n = side.get(i);
            Entry e;
            try {
                e = TorBoxRows.sameRelease(lists.get(n).get(Math.max(0, until - System.currentTimeMillis()), TimeUnit.MILLISECONDS), title);
            } catch (Exception x) { // NOPMD: an episode not listed in time ends the side
                Log.w(Main.TAG, "torbox release S?E" + n + ": " + redact(String.valueOf(x)));
                e = null;
            }
            if (e == null || e.hash().equalsIgnoreCase(hash)) {
                for (int rest : side.subList(i, side.size())) lists.get(rest).cancel(true); // the pool's threads to the links
                break;
            }
            out.add(new Found(n, e));
        }
        return out;
    }

    // One side's playlist items, from the chosen one out, while each link comes in time.
    private static List<JSONArray> items(List<Found> side, Map<Integer, Future<Got>> links, String series, int season, long until,
                                         Runnable step) {
        List<JSONArray> out = new ArrayList<>();
        for (Found f : side) {
            Future<Got> link = links.get(f.episode());
            if (link == null) break;
            Got g;
            try {
                g = link.get(Math.max(0, until - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
            } catch (Exception x) { // NOPMD: a link that failed or came late ends the side, as a pack's is left out
                Log.w(Main.TAG, "torbox release link: " + redact(String.valueOf(x)));
                g = null;
            }
            if (g == null || g.stop() != null) break;
            step.run();
            out.add(item(series, season, f.episode(), g.file().leaf(), g.link(), f.entry().hash().toLowerCase(Locale.ROOT)));
        }
        return out;
    }
}
