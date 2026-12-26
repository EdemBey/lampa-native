package local.lampanative;

import static local.lampanative.TorBoxRows.DIRECT;
import static local.lampanative.TorBoxRows.Ep;
import static local.lampanative.TorBoxRows.Known;
import static local.lampanative.TorBoxRows.TFile;
import static local.lampanative.TorBoxRows.episodes;
import static local.lampanative.TorBoxRows.pick;
import static local.lampanative.TorBoxRows.pickEpisode;
import static local.lampanative.TorBoxRows.redact;
import static local.lampanative.TorBoxRows.text;

import android.util.Log;
import java.io.IOException;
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
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The TorBox routes (/streams, /play, /torbox) answered on the device: the torrents' two plugins (Torrents finds the
 * releases, TorBox turns one into a link with the user's own key) are asked, and the answers are the JSON the reference
 * worker sent (sources, play, torboxAccount), so the screens parse nothing new. Without a key DDD gets the magnet. The
 * key belongs to the TorBox plugin's option and never goes in a log line (redact).
 */
final class TorBoxDirect {
    private TorBoxDirect() {}

    // An episode's playlist: the pack's links fetched 8 at a time, for at most 12 s; the ones not in by then are left out
    private static final int PLAYLIST_THREADS = 8;
    private static final long PLAYLIST_MS = 12_000;
    private static final long LISTS_MS = 8_000; // the other episodes' lists, all asked at once
    private static final long LAZY_FOR = 3 * 3_600_000L; // kept per hash and file; the player may open one again for hours

    static final String PARSERS_KEY = "torbox_parsers", COMET_KEY = "torbox_comet"; // the Torrents plugin's options (the old names)

    private static volatile SettingsStore prefs;

    // How a playlist's links come along (done, total; total 0: the episodes still looked for), for the screen that
    // waits on /play (Playback). One play at a time (Main.asking).
    static volatile java.util.function.BiConsumer<Integer, Integer> progress;

    private static void tell(int done, int total) {
        java.util.function.BiConsumer<Integer, Integer> p = progress;
        if (p != null) p.accept(done, total);
    }

    // Once at start, with the app's private settings (SettingsPrefs); without it there is no key before a plugin loads.
    static void install(SettingsStore settings) {
        prefs = settings;
    }

    private static PluginSource finder() {
        return Online.finder();
    }

    private static PluginSource service() {
        return Online.service();
    }

    private static String key() {
        PluginSource s = service();
        if (s != null) return s.key();
        SettingsStore p = prefs;
        String k = p == null ? null : p.get("torbox_key");
        return k == null ? "" : k;
    }

    static boolean hasKey() {
        return !key().isEmpty();
    }

    // Empty forgets it; else checked once with TorBox and kept. null: done, else why not. Off the UI thread.
    static String setKey(String k) {
        PluginSource s = service();
        if (s == null) return Lang.t("Not ready yet.");
        Plugin.Done d = s.act("torbox_key", k.isEmpty() ? Map.of() : Map.of("", k));
        if (d == null) return Lang.t("TorBox didn't answer.");
        String ok = Lang.t(k.isEmpty() ? "TorBox key forgotten" : "TorBox key saved");
        return ok.equals(d.text()) ? null : d.text().isEmpty() ? Lang.t("TorBox didn't answer.") : d.text();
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
        if (!have.isEmpty() && !have.matches("[A-Za-z0-9._-]+")) p.put("torbox_key", null);
        if (k != null && !k.isEmpty() && !k.equals(key())) p.put("torbox_key", k);
        PluginSource s = service();
        if (s != null) s.shown();
    }

    // The settings changed: the Torrents plugin's kept lists are keyed by them, and the app keeps nothing to drop.
    static void forget() {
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
        } catch (IOException | JSONException | Plugin.Problem e) {
            Log.w(Main.TAG, "torbox " + path + ": " + redact(String.valueOf(e)));
            // 503 for the list, 502 for a play
            return list ? new LocalMine.Result(503, Lang.t("Torrentio unavailable.")) : new LocalMine.Result(502, Lang.t("TorBox unavailable."));
        }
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

    // What TorBox has of an episode's releases: the cached hashes (null: it can't say) and the files of those with a list.
    private record Stock(Set<String> has, Map<String, List<TFile>> files) {}

    private static final Map<String, Stock> STOCK = new ConcurrentHashMap<>(); // per episode id, for its second page

    private static List<TFile> convert(List<Debrid.File> fs) {
        List<TFile> out = new ArrayList<>(fs == null ? 0 : fs.size());
        for (Debrid.File f : fs == null ? List.<Debrid.File>of() : fs) out.add(new TFile((int) f.id(), f.path(), f.name(), f.size()));
        return out;
    }

    private static Stock stock(List<String> hashes) {
        if (!hasKey()) return new Stock(null, Map.of());
        PluginSource s = service();
        if (s == null) return new Stock(null, Map.of());
        try {
            Map<String, List<Debrid.File>> got = s.call(0, () -> s.debrid.cached(hashes, true));
            if (got == null) return new Stock(null, Map.of());
            Set<String> has = new HashSet<>();
            Map<String, List<TFile>> files = new HashMap<>();
            for (Map.Entry<String, List<Debrid.File>> e : got.entrySet()) {
                String h = e.getKey().toLowerCase(Locale.ROOT);
                has.add(h);
                if (e.getValue() != null && !e.getValue().isEmpty()) files.put(h, convert(e.getValue()));
            }
            return new Stock(has, files);
        } catch (IOException | Plugin.Problem e) {
            Log.w(Main.TAG, "torbox stock: " + redact(String.valueOf(e)));
            return new Stock(null, Map.of());
        }
    }

    // The hashes TorBox has cached; null when it can't say (the rows then read unknown).
    private static Set<String> cached(List<String> hashes) {
        if (hashes.isEmpty() || !hasKey()) return null;
        PluginSource s = service();
        if (s == null) return null;
        try {
            Map<String, List<Debrid.File>> got = s.call(0, () -> s.debrid.cached(hashes, false));
            if (got == null) return null;
            Set<String> out = new HashSet<>();
            for (String h : got.keySet()) out.add(h.toLowerCase(Locale.ROOT));
            return out;
        } catch (IOException | Plugin.Problem e) {
            Log.w(Main.TAG, "torbox cached: " + redact(String.valueOf(e)));
            return null;
        }
    }

    // GET /streams/movie/<imdb> or /streams/series/<imdb>/<season>/<episode> ?lang=RU,UA&from=: the worker's page.
    private static LocalMine.Result streams(String path, String query) throws IOException, JSONException, Plugin.Problem {
        String[] p = path.split("/"); // "", streams, movie|series, imdb[, season, episode]
        boolean series = p[2].equals("series");
        int season = series ? Integer.parseInt(p[4]) : 0, episode = series ? Integer.parseInt(p[5]) : 0;
        String rawId = p[3];
        String imdb = "";
        int kitsu = 0;
        if (rawId.startsWith("kitsu:")) {
            String[] kk = rawId.split(":");
            kitsu = Integer.parseInt(kk[1]);
        } else {
            imdb = rawId;
        }
        String k = param(query, "kitsu");
        if (k.matches("\\d+")) kitsu = Integer.parseInt(k);
        String pq = param(query, "pq");
        String asked = "", first = "";
        if (pq.startsWith("?")) first = pq.substring(1);
        else asked = pq;
        PluginSource svc = service();
        String svcName = svc == null ? "" : svc.service(), svcKey = svc == null ? "" : svc.key();
        Releases.Query req = new Releases.Query(imdb, kitsu, season, episode, param(query, "q"), param(query, "y"), asked, first,
            svcName, svcKey, TorBoxDirect::names);
        PluginSource f = finder();
        if (f == null) throw new IOException("no torrents plugin");
        List<Releases.Release> all = f.call(0, () -> f.releases.find(req));
        if (all == null) all = List.of();
        Set<String> wanted = new HashSet<>();
        for (String code : param(query, "lang").split(",")) if (!code.isEmpty()) wanted.add(code);
        int from;
        try {
            from = Integer.parseInt(param(query, "from"));
        } catch (NumberFormatException e) {
            from = 0;
        }
        Function<List<String>, Set<String>> has = TorBoxDirect::cached;
        if (series) {
            // the first page asks, the second reads the same answer: both must cut the same list, and the files are large
            String id = p[3] + ":" + p[4] + ":" + p[5];
            Stock stock = from > 0 ? STOCK.get(id) : null;
            if (stock == null) {
                List<String> hashes = new ArrayList<>();
                for (Releases.Release e : all) hashes.add(e.hash());
                STOCK.put(id, stock = stock(hashes));
            }
            all = TorBoxRows.withEpisode(all, stock.files(), season, episode);
            Set<String> known = stock.has();
            has = h -> known;
        }
        return new LocalMine.Result(200, TorBoxRows.page(all, wanted, from, has));
    }

    // The title's names from TMDB's find by the IMDb id (original and English), for the parsers; none when TMDB can't say.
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

    // ---- /torbox

    // GET /torbox -> {plan, torrents} (the worker's torboxAccount).
    private static LocalMine.Result account() throws IOException, JSONException {
        PluginSource s = service();
        if (s == null) throw new IOException("no service");
        try {
            Debrid.Account a = s.call(0, () -> s.debrid.account());
            if (a == null) throw new IOException("no account");
            return new LocalMine.Result(200, new JSONObject().put("plan", a.plan()).put("torrents", a.torrents()).toString());
        } catch (Plugin.Problem e) {
            throw new IOException(e.getMessage());
        }
    }

    // ---- /play

    private record Got(Debrid.Torrent torrent, List<TFile> files, TFile file, String link, LocalMine.Result stop) {
        static Got stop(int code, String body) {
            return new Got(null, null, null, null, new LocalMine.Result(code, body));
        }
    }

    // The torrent into the account (one already there is found in the list), its file, and TorBox's link (the worker's
    // torboxLink + linkIn). cachedOnly: TorBox adds it only if it has it cached (a lazy item of a playlist never starts a download).
    private static Got link(String hash, int fileIdx, String name, int season, int episode, boolean cachedOnly) throws IOException, JSONException {
        PluginSource svc = service();
        if (svc == null) return Got.stop(502, Lang.t("TorBox unavailable."));
        Debrid.Torrent t;
        try {
            t = svc.call(0, () -> svc.debrid.add(hash, cachedOnly));
        } catch (Plugin.Problem p) {
            String why = p.getMessage() == null ? "" : p.getMessage();
            return Got.stop(502, Lang.t(why.isEmpty() ? "TorBox refused it." : why));
        }
        if (t == null) return Got.stop(502, Lang.t("TorBox unavailable."));
        if (!t.ready()) return Got.stop(202, new JSONObject().put("progress", t.progress()).toString());
        List<TFile> files = convert(t.files());
        TFile file = season > 0 ? pickEpisode(files, season, episode, name) : pick(files, fileIdx, name);
        if (file == null) return Got.stop(404, season > 0 ? Lang.f("No S{s}E{e} in this release.", "s", String.valueOf(season), "e", String.valueOf(episode)) : Lang.t("No video in it."));
        String link;
        try {
            Debrid.File db = new Debrid.File(file.id(), file.name(), file.shortName(), file.size());
            link = svc.call(0, () -> svc.debrid.link(t, db));
        } catch (Plugin.Problem p) {
            String why = p.getMessage() == null ? "" : p.getMessage();
            return Got.stop(502, Lang.t(why.isEmpty() ? "TorBox refused it." : why));
        }
        return link == null || link.isEmpty() ? Got.stop(502, Lang.t("No link.")) : new Got(t, files, file, link, null);
    }

    private record Lazy(String link, long at) {}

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
        FutureTask<Neighbors> finding = series.isEmpty() || season < 1 ? null
            : new FutureTask<>(() -> find(lower, season, episode, number(param(query, "last")), param(query, "imdb"), by));
        if (finding != null) {
            tell(0, 0);
            new Thread(finding, "release").start();
        }
        if (!hasKey()) { // no TorBox: the release itself, the player (DDD) fetches it; a list of magnets when the finder has more
            String magnet = TorBoxRows.magnet(lower, idx, name);
            JSONObject out = new JSONObject().put("url", magnet).put("time", time).put("percent", percent);
            Neighbors r = await(finding, by);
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
            PluginSource svc = service();
            Debrid.Torrent torrent = got.torrent();
            ExecutorService pool = Executors.newFixedThreadPool(PLAYLIST_THREADS);
            List<Future<String>> links = new ArrayList<>();
            for (Ep e : eps) {
                links.add(e.file().id() == got.file().id() ? pool.submit(got::link)
                    : pool.submit(() -> {
                        if (svc == null) return null;
                        try {
                            Debrid.File db = new Debrid.File(e.file().id(), e.file().name(), e.file().shortName(), e.file().size());
                            return svc.call(0, () -> svc.debrid.link(torrent, db));
                        } catch (IOException | Plugin.Problem x) {
                            throw new IOException(redact(String.valueOf(x)));
                        }
                    }));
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
            Neighbors r = await(finding, by);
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

    // before: the episodes before this one, nearest first; after: the ones after it, up to the last aired
    private record Neighbors(List<Known> before, List<Known> after, long ms) {}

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
    private static Neighbors await(FutureTask<Neighbors> finding, long by) {
        if (finding == null) return null;
        try {
            return finding.get(Math.max(0, by - System.currentTimeMillis()) + 1_500, TimeUnit.MILLISECONDS); // it returns what it has at by
        } catch (Exception e) { // NOPMD: a playlist that fails is no playlist; the chosen episode plays
            finding.cancel(true);
            Log.w(Main.TAG, "torbox release: " + redact(String.valueOf(e)));
            return null;
        }
    }

    // One episode's torrent among the same release's others, asked of the Torrents plugin (it merges the rows, checks the
    // release's name and keeps what it found of this title for the run). null: not a one-episode release, or no list.
    private static Neighbors find(String hash, int season, int episode, int last, String asked, long by) {
        PluginSource f = finder();
        if (f == null) return null;
        long t0 = System.currentTimeMillis();
        try {
            Releases.Query q = new Releases.Query(asked, 0, season, episode, "", "", "", "", "", "", null);
            Map<Integer, Releases.Release> got = f.call(0, () -> f.releases.run(q, hash, last, by));
            if (got == null || got.isEmpty()) return null;
            List<Known> before = new ArrayList<>(), after = new ArrayList<>();
            for (Map.Entry<Integer, Releases.Release> e : got.entrySet()) {
                if (e.getKey() < episode) before.add(TorBoxRows.known(e.getKey(), e.getValue()));
                else if (e.getKey() > episode) after.add(TorBoxRows.known(e.getKey(), e.getValue()));
            }
            if (before.isEmpty() && after.isEmpty()) return null;
            return new Neighbors(before, after, System.currentTimeMillis() - t0);
        } catch (IOException | Plugin.Problem e) {
            Log.w(Main.TAG, "torbox release list: " + redact(String.valueOf(e)));
            return null;
        }
    }

    // A playlist's item as Timeline reads it: season, episode, its key, file name, link, its torrent ("" the one played).
    private static JSONArray item(String series, int season, int episode, String leaf, String link, String hash) {
        return new JSONArray().put(season).put(episode).put(Timeline.key(series, season, episode)).put(leaf).put(link).put(hash);
    }
}
