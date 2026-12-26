package local.lampanative;

import static local.lampanative.TorBoxRows.DIRECT;
import static local.lampanative.TorBoxRows.Ep;
import static local.lampanative.TorBoxRows.Known;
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
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.function.IntFunction;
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

    private static volatile SettingsStore prefs;

    // How a playlist's links come along (done, total; total 0: the episodes still looked for), for the screen that
    // waits on /play (Playback). One play at a time (Main.asking).
    static volatile java.util.function.BiConsumer<Integer, Integer> progress;

    private static void tell(int done, int total) {
        java.util.function.BiConsumer<Integer, Integer> p = progress;
        if (p != null) p.accept(done, total);
    }

    // Once at start, with the app's private settings (SettingsPrefs); without it there is no key.
    static void install(SettingsStore settings) {
        prefs = settings;
    }

    private static String key() {
        SettingsStore p = prefs;
        String k = p == null ? null : p.get("torbox_key");
        return k == null ? "" : k;
    }

    static boolean hasKey() {
        return !key().isEmpty();
    }

    // Empty forgets it; else checked once with TorBox (as set-torbox-key.sh) and kept. null: done, else why not.
    // Off the UI thread.
    static String setKey(String k) {
        SettingsStore p = prefs;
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
        SettingsStore p = prefs;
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
        return torrentio(at, hasKey());
    }

    // keyed: with the TorBox key in the path (its links and cached marks); without, Torrentio's plain list (infoHash and
    // fileIdx kept, no links): all a release's other episodes need.
    private static List<Entry> torrentio(String at, boolean keyed) throws IOException, JSONException {
        HttpURLConnection c = Net.open(TORRENTIO + (keyed ? "torbox=" + Url.enc(key()) + "/" : "") + "stream/" + at + ".json", 10000);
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
        Function<List<String>, Set<String>> has = TorBoxDirect::cached;
        if (p[2].equals("series")) {
            // the first page asks, the second reads the same answer: both must cut the same list, and the files are large
            Stock stock = from > 0 ? STOCK.get(id) : null;
            if (stock == null) STOCK.put(id, stock = stock(all.stream().map(Entry::hash).collect(Collectors.toList())));
            all = TorBoxRows.withEpisode(all, stock.files(), Integer.parseInt(p[4]), Integer.parseInt(p[5]));
            Set<String> known = stock.has();
            has = h -> known;
        }
        return new LocalMine.Result(200, page(all, wanted, from, has));
    }

    // What TorBox has of an episode's releases: the cached hashes (null: it can't say) and the files of those with a list.
    private record Stock(Set<String> has, Map<String, List<TFile>> files) {}

    private static final Map<String, Stock> STOCK = new ConcurrentHashMap<>(); // per series id, for its second page

    private static Stock stock(List<String> hashes) {
        if (!hasKey()) return new Stock(null, Map.of());
        Set<String> has = new HashSet<>();
        Map<String, List<TFile>> files = new HashMap<>();
        try {
            for (int i = 0; i < hashes.size(); i += 100) {
                JSONObject o = api("torrents/checkcached?hash=" + String.join(",", hashes.subList(i, Math.min(hashes.size(), i + 100)))
                    + "&format=list&list_files=true", null);
                JSONArray data = o.optJSONArray("data");
                if (data == null) return new Stock(cached(hashes), Map.of());
                for (int j = 0; j < data.length(); j++) {
                    JSONObject t = data.optJSONObject(j);
                    String hash = text(t, "hash").toLowerCase(Locale.ROOT);
                    has.add(hash);
                    List<TFile> of = files(t == null ? null : t.optJSONArray("files"));
                    if (!of.isEmpty()) files.put(hash, of);
                }
            }
            return new Stock(has, files);
        } catch (IOException | JSONException e) {
            return new Stock(cached(hashes), Map.of()); // the answer with files is large: at least what is cached
        }
    }

    private static List<TFile> files(JSONArray fs) throws JSONException {
        List<TFile> files = new ArrayList<>();
        for (int i = 0; fs != null && i < fs.length(); i++) {
            JSONObject f = fs.getJSONObject(i);
            files.add(new TFile(f.optInt("id", -1), text(f, "name"), text(f, "short_name"), f.optLong("size")));
        }
        return files;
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
    // cachedOnly: TorBox adds it only if it has it cached (a lazy item of a playlist never starts a download).
    // details=true: createtorrent answers with the torrent as mylist does (files, download_present) so the extra mylist
    // call goes; an answer without them is read the old way. Assumed from the owner's note, not measured (no key here).
    private static Got link(String hash, int fileIdx, String name, int season, int episode, boolean cachedOnly) throws IOException, JSONException {
        // with opentrackr: the peers of a release are not always in the DHT
        JSONObject made = api("torrents/createtorrent", "magnet=" + Url.enc(TorBoxRows.magnet(hash, -1, "")) + "&details=true"
            + (cachedOnly ? "&add_only_if_cached=true" : ""));
        JSONObject d = made.optJSONObject("data");
        int id = d == null ? -1 : d.has("torrent_id") ? d.optInt("torrent_id", -1) : d.optInt("id", -1);
        JSONArray given = d == null ? null : d.optJSONArray("files");
        JSONObject t = id >= 0 && given != null && given.length() > 0 && d.has("download_present") ? d : null;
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
        if (t == null) t = api("torrents/mylist?id=" + id + "&bypass_cache=true", null).optJSONObject("data");
        if (t == null) return Got.stop(502, Lang.t("TorBox lost it."));
        if (!t.optBoolean("download_present")) {
            return Got.stop(202, new JSONObject().put("progress", Math.round(t.optDouble("progress", 0) * 100)).toString());
        }
        List<TFile> files = files(t.optJSONArray("files"));
        TFile file = season > 0 ? pickEpisode(files, season, episode, name) : pick(files, fileIdx, name);
        if (file == null) return Got.stop(404, season > 0 ? Lang.f("No S{s}E{e} in this release.", "s", String.valueOf(season), "e", String.valueOf(episode)) : Lang.t("No video in it."));
        String link = download(id, file.id());
        return link == null ? Got.stop(502, Lang.t("No link.")) : new Got(id, files, file, link, null);
    }

    // ---- a playlist item's link, asked when the player opens it (TorBoxRoute: /torbox/<hash>/<file>?s=&e=)

    private record Lazy(String link, long at) {}

    private static final long LAZY_FOR = 3 * 3_600_000L; // kept per hash and file; the player may open one again for hours
    private static final Map<String, Lazy> LAZY = new ConcurrentHashMap<>();
    private static final Map<String, Object> LAZY_LOCKS = new ConcurrentHashMap<>();

    // 302 with the CDN link as the body, or the code and a line of why. One ask per item at a time (the player opens a
    // file more than once). The key never leaves here: not in the address the player got, not in a log line.
    static LocalMine.Result lazyLink(String hash, String name, int season, int episode) {
        String k = hash + "|" + name + "|" + season + "|" + episode;
        synchronized (LAZY_LOCKS.computeIfAbsent(k, x -> new Object())) {
            Lazy kept = LAZY.get(k);
            if (kept != null && System.currentTimeMillis() - kept.at() < LAZY_FOR) return new LocalMine.Result(302, kept.link());
            try {
                Got got = link(hash, -1, name, season, episode, true);
                if (got.stop() != null) {
                    Log.w(Main.TAG, "torbox lazy S" + season + "E" + episode + ": HTTP " + got.stop().code());
                    return new LocalMine.Result(got.stop().code() == 202 ? 503 : got.stop().code(), "not ready");
                }
                LAZY.put(k, new Lazy(got.link(), System.currentTimeMillis()));
                return new LocalMine.Result(302, got.link());
            } catch (IOException | JSONException e) {
                Log.w(Main.TAG, "torbox lazy S" + season + "E" + episode + ": " + redact(String.valueOf(e)));
                return new LocalMine.Result(502, "failed");
            }
        }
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
        String lower = hash.toLowerCase(Locale.ROOT), name = param(query, "name");
        // An episode that is a torrent of its own: its release's other episodes are looked for at once, beside the link
        // by: one deadline for the finder's own work (the chosen row, the lists) and for whoever waits on it
        long by = System.currentTimeMillis() + LISTS_MS;
        FutureTask<Release> finding = series.isEmpty() || season < 1 ? null
            : new FutureTask<>(() -> find(lower, season, episode, number(param(query, "last")), param(query, "imdb"), by));
        if (finding != null) {
            tell(0, 0);
            new Thread(finding, "release").start();
        }
        if (!hasKey()) { // no TorBox: the release itself, the player (DDD) fetches it; a list of magnets when the finder has more
            String magnet = TorBoxRows.magnet(lower, idx, name);
            JSONObject out = new JSONObject().put("url", magnet).put("time", time).put("percent", percent);
            Release r = await(finding, by);
            if (r != null) {
                JSONArray list = playlist(series, season, episode, item(series, season, episode, leaf(name), magnet, ""), r.before(), r.after(),
                    k -> TorBoxRows.magnet(k.hash(), k.fileIdx(), leaf(k.name())));
                Log.i(Main.TAG, "torbox release: " + r.before().size() + " before, " + r.after().size() + " after, magnets, lists " + r.ms()
                    + " ms, " + list.length() + " in the playlist");
                if (list.length() > 1) out.put("playlist", list);
            }
            return new LocalMine.Result(200, out.toString());
        }
        String direct = DIRECT.get(hash);
        if (direct != null && series.isEmpty() && season < 1) {
            return new LocalMine.Result(200, new JSONObject().put("url", direct).put("time", time).put("percent", percent).toString());
        }
        long t0 = System.currentTimeMillis();
        Got got;
        try {
            got = link(lower, idx, name, season, episode, false);
        } catch (IOException | JSONException e) {
            if (finding != null) finding.cancel(true); // up to 24 lists in flight for nothing
            throw e;
        }
        if (got.stop() != null) {
            if (finding != null) finding.cancel(true);
            return got.stop();
        }
        long linkMs = System.currentTimeMillis() - t0;
        JSONObject out = new JSONObject().put("url", got.link()).put("time", time).put("percent", percent);
        List<Ep> eps = series.isEmpty() ? List.of() : episodes(got.files(), got.file());
        if (eps.size() > 1) { // a pack of episodes; a torrent of one goes on to the same release's next ones
            // only the link tells it is a pack (the finder's title check can't: a pack's title may name an episode)
            if (finding != null) finding.cancel(true);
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
        } else if (finding != null) {
            Release r = await(finding, by);
            String base = PlayProxy.address();
            if (r != null && base != null) {
                // one checkcached for all: an uncached episode ends its side (opening it would start a download)
                long t1 = System.currentTimeMillis();
                List<String> hashes = new ArrayList<>();
                for (Known k : r.before()) hashes.add(k.hash());
                for (Known k : r.after()) hashes.add(k.hash());
                Set<String> has = cached(hashes);
                List<Known> before = TorBoxRows.cachedRun(r.before(), has), after = TorBoxRows.cachedRun(r.after(), has);
                JSONArray list = playlist(series, season, episode, item(series, season, episode, got.file().leaf(), got.link(), ""), before, after,
                    k -> TorBoxRows.lazyUrl(base, k.hash(), leaf(k.name()), season, k.episode()));
                Log.i(Main.TAG, "torbox release: " + r.before().size() + " before, " + r.after().size() + " after, " + (before.size() + after.size())
                    + " cached, lists " + r.ms() + " ms, cache check " + (System.currentTimeMillis() - t1) + " ms, link " + linkMs + " ms, "
                    + list.length() + " in the playlist");
                if (list.length() > 1) out.put("playlist", list);
            }
        }
        return new LocalMine.Result(200, out.toString());
    }

    // ---- a release's other episodes (the owner's call, 2026-12-16): each its own torrent, played as one playlist

    private static final long LISTS_MS = 8_000; // the other episodes' lists, all asked at once
    private static final int LISTS_AT_ONCE = 24; // a season's episodes
    private static final Pattern LISTED_AT = Pattern.compile("series/(tt\\d+):(\\d+):(\\d+)(\\|.*)?");

    // before: the episodes before this one, nearest first; after: the ones after it, up to the last aired
    private record Release(List<Known> before, List<Known> after, long ms) {}

    // The release's playlist as /play sends it: the earlier episodes in order, the chosen one, the later ones. urlOf: what
    // the player is given for an episode that is not the chosen one.
    private static JSONArray playlist(String series, int season, int episode, JSONArray chosen, List<Known> before, List<Known> after,
                                      java.util.function.Function<Known, String> urlOf) {
        JSONArray out = new JSONArray();
        for (int i = before.size() - 1; i >= 0; i--) out.put(item(series, season, before.get(i).episode(), leaf(before.get(i).name()),
            urlOf.apply(before.get(i)), before.get(i).hash()));
        out.put(chosen);
        for (Known k : after) out.put(item(series, season, k.episode(), leaf(k.name()), urlOf.apply(k), k.hash()));
        return out;
    }

    private static String leaf(String name) {
        return name.substring(name.lastIndexOf('/') + 1);
    }

    // The finder's answer, waited for; null: none (not a one-episode release, nothing listed, or too late)
    private static Release await(FutureTask<Release> finding, long by) {
        if (finding == null) return null;
        try {
            return finding.get(Math.max(0, by - System.currentTimeMillis()) + 1_500, TimeUnit.MILLISECONDS); // it returns what it has at by
        } catch (Exception e) { // NOPMD: a playlist that fails is no playlist; the chosen episode plays
            finding.cancel(true);
            Log.w(Main.TAG, "torbox release: " + redact(String.valueOf(e)));
            return null;
        }
    }

    // The chosen torrent's row among its episode's list (kept from the sources screen; else asked again by the title's
    // IMDb id, for a play whose list isn't kept: Continue, after a restart): its title, and the IMDb id it is listed under.
    private static Object[] chosenRow(String hash, int season, int episode, String asked) {
        for (Map.Entry<String, Listed> l : LISTED.entrySet()) {
            Matcher m = LISTED_AT.matcher(l.getKey());
            if (!m.matches() || number(m.group(2)) != season || number(m.group(3)) != episode) continue;
            for (Entry e : l.getValue().list()) if (e.hash().equalsIgnoreCase(hash)) return new Object[] {m.group(1), e};
        }
        if (asked.matches("tt\\d+")) {
            try {
                for (Entry e : torrentio("series/" + asked + ":" + season + ":" + episode, false)) {
                    if (e.hash().equalsIgnoreCase(hash)) return new Object[] {asked, e};
                }
            } catch (IOException | JSONException x) {
                Log.w(Main.TAG, "torbox release list: " + redact(String.valueOf(x)));
            }
        }
        return null;
    }

    // One episode's torrent among the same release's others (TorBoxRows.sameRelease on the raw rows). Every other episode
    // of the season up to the last aired is asked of Torrentio at once, with no key in the path, and not the ones found
    // before (TorBoxRows.MEMORY: a repeat play asks only what is missing). Each side ends at the first episode without
    // the release, or at one that is the chosen torrent. Torrentio alone: with Comet and the parsers (jacred, 5 s and
    // more) a list took over the time (the owner, 2026-12-16: «очень долго»). null: not a one-episode release, or no list.
    private static Release find(String hash, int season, int episode, int last, String asked, long by) {
        Object[] row = chosenRow(hash, season, episode, asked);
        if (row == null) return null;
        String imdb = (String) row[0];
        Entry from = (Entry) row[1];
        if (TorBoxRows.release(from.title()).isEmpty()) return null; // a pack: its own files are the playlist
        Map<Integer, Known> kept = TorBoxRows.MEMORY.computeIfAbsent(TorBoxRows.memoryKey(imdb, season, from.title()), k -> new ConcurrentHashMap<>());
        kept.put(episode, TorBoxRows.known(episode, from));
        List<Integer> back = TorBoxRows.before(episode), ahead = TorBoxRows.after(episode, last);
        long t0 = System.currentTimeMillis(), until = by;
        List<Integer> todo = new ArrayList<>(TorBoxRows.unknown(ahead, kept)); // the next ones first: the most watched
        todo.addAll(TorBoxRows.unknown(back, kept));
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Math.min(todo.size(), LISTS_AT_ONCE)));
        try {
            Map<Integer, Future<List<Entry>>> lists = new HashMap<>();
            for (int n : todo) lists.put(n, pool.submit(() -> torrentio("series/" + imdb + ":" + season + ":" + n, false)));
            IntFunction<Known> at = n -> {
                Known k = kept.get(n);
                if (k != null) return k;
                try {
                    Entry e = TorBoxRows.sameRelease(lists.get(n).get(Math.max(0, until - System.currentTimeMillis()), TimeUnit.MILLISECONDS), from.title());
                    if (e == null) return null;
                    k = TorBoxRows.known(n, e);
                    kept.put(n, k);
                    return k;
                } catch (Exception x) { // NOPMD: an episode not listed in time ends its side
                    Log.w(Main.TAG, "torbox release S" + season + "E" + n + ": " + redact(String.valueOf(x)));
                    return null;
                }
            };
            List<Known> before = TorBoxRows.side(back, at, hash), after = TorBoxRows.side(ahead, at, hash);
            return new Release(before, after, System.currentTimeMillis() - t0);
        } finally {
            pool.shutdownNow();
        }
    }

    // A playlist's item as Timeline reads it: season, episode, its key, file name, link, its torrent ("" the one played).
    private static JSONArray item(String series, int season, int episode, String leaf, String link, String hash) {
        return new JSONArray().put(season).put(episode).put(Timeline.key(series, season, episode)).put(leaf).put(link).put(hash);
    }

}
