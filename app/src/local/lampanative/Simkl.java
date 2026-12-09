package local.lampanative;

import static local.lampanative.Net.*;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.util.Log;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The user's Simkl account (SimklRows says why Simkl): the sign-in kept on the device, the calls with its token, an
 * episode's mark sent when the player comes back and Simkl's marks read when a series opens. online_mod.js trakt
 * (23699-23965), whose lines the methods name.
 */
final class Simkl {
    private Simkl() {}

    private static volatile String version;

    private static SharedPreferences kept(Context c) {
        return c.getSharedPreferences("simkl", Context.MODE_PRIVATE);
    }

    // trakt.auth (23716)
    static SimklRows.Auth auth(Context c) {
        return SimklRows.Auth.of(kept(c).getString("auth", ""));
    }

    static void save(Context c, SimklRows.Auth a) {
        kept(c).edit().putString("auth", a == null ? "" : a.save()).apply();
    }

    private static String version(Context c) {
        String v = version;
        if (v != null) return v;
        try {
            v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            v = null; // our own package: always there
        }
        return version = v == null ? "0" : v;
    }

    // Simkl asks every request for the app's name and version, in the address and as the agent
    private static HttpURLConnection open(Context c, String path) throws IOException {
        HttpURLConnection h = Net.open(SimklRows.url(path, version(c)), 15000); // the plugin's timeout
        h.setRequestProperty("User-Agent", "LampaX/" + version(c));
        return h;
    }

    // The sign-in calls (trakt.request's bare): a form, no token
    static Answer form(Context c, String path, String form) throws IOException {
        return send(open(c, path), form.getBytes(StandardCharsets.UTF_8), "application/x-www-form-urlencoded");
    }

    private static Answer call(Context c, String path, String json, SimklRows.Auth a) throws IOException {
        HttpURLConnection h = open(c, path);
        h.setRequestProperty("Authorization", "Bearer " + a.access());
        return send(h, json == null ? null : json.getBytes(StandardCharsets.UTF_8), "application/json");
    }

    // trakt.request (23724-23750): with the user's token; it lasts a week, so a 401 renews it once and asks again.
    // json null: a GET.
    static Answer request(Context c, String path, String json) throws IOException {
        SimklRows.Auth a = auth(c);
        if (a == null) throw new IOException("Simkl: signed out");
        Answer got = call(c, path, json, a);
        if (got.code() != 401) return got;
        SimklRows.Auth renewed = refresh(c, a);
        return renewed == null ? got : call(c, path, json, renewed);
    }

    // trakt.refresh (23752-23776): calls that met an expired token at once wait for one renewal (a second renewal
    // would cut off the first one's token); a refresh token Simkl no longer knows signs out.
    private static synchronized SimklRows.Auth refresh(Context c, SimklRows.Auth stale) throws IOException {
        SimklRows.Auth now = auth(c);
        if (now == null) return null; // signed out meanwhile
        if (!now.access().equals(stale.access())) return now; // renewed by the call before this one
        if (now.refresh().isEmpty()) return null;
        Answer a = form(c, "/oauth2/token", SimklRows.refreshForm(now.refresh()));
        SimklRows.Auth got = a.code() == 200 ? SimklRows.Auth.of(a.body()) : null;
        if (got != null) {
            if (got.refresh().isEmpty()) got = new SimklRows.Auth(got.access(), now.refresh());
            save(c, got);
            return got;
        }
        if (a.code() == 400 || a.code() == 401) save(c, null);
        return null;
    }

    // trakt.logout (23836-23840): the token is given back, the device forgets it either way
    static void logout(Main m) {
        SimklRows.Auth a = auth(m);
        save(m, null);
        if (a == null) return;
        m.async(() -> {
            try {
                form(m, "/oauth2/revoke", SimklRows.revokeForm(a.refresh().isEmpty() ? a.access() : a.refresh()));
            } catch (IOException e) {
                Log.w(Main.TAG, "Simkl revoke", e);
            }
        });
    }

    // trakt.track and send (23843-23873): where the player stopped an episode, by TMDB's numbers; the episodes it
    // went through before that one are watched.
    // shortcut: sent when the player comes back, not every 30 s while it plays (the app has no timers); a playback
    // the app is killed behind and never returns from is not sent, send from Main.Progress if that shows up.
    static void track(Main m, Timeline.Playing p, double percent, List<Timeline.Episode> before) {
        int movie = SimklRows.film(p.card());
        if (movie != 0 && auth(m) != null) { // a film: the owner's ask (2026-12-09), the plugin sends series only
            SimklRows.Call film = SimklRows.scrobble(movie, 0, 0, percent);
            if (film != null) m.async(() -> {
                try {
                    said(film.path(), request(m, film.path(), film.body()));
                } catch (IOException e) {
                    Log.w(Main.TAG, "Simkl track", e);
                }
            });
            return;
        }
        int id = SimklRows.tmdb(p.card());
        if (id == 0 || p.season() <= 0 || auth(m) == null) return;
        // the series' split, kept when its page opened (pull): this process may have started behind the player
        String split = kept(m).getString("split " + id, "");
        WatchPlace.Place ep = SimklRows.tmdbOf(split, p.season(), p.episode());
        SimklRows.Call call = SimklRows.scrobble(id, ep.season(), ep.episode(), percent);
        List<WatchPlace.Place> through = new ArrayList<>();
        for (Timeline.Episode e : before) if (e.season() > 0) through.add(SimklRows.tmdbOf(split, e.season(), e.episode()));
        if (call == null && through.isEmpty()) return;
        m.async(() -> {
            try {
                if (call != null) said(call.path(), request(m, call.path(), call.body()));
                if (through.isEmpty()) return;
                if (call != null) Thread.sleep(1100); // Simkl takes one write a second from a user
                said("/sync/history", request(m, "/sync/history", SimklRows.history(id, through)));
            } catch (IOException e) {
                Log.w(Main.TAG, "Simkl track", e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private static void said(String path, Answer a) {
        if (a.code() >= 300) Log.w(Main.TAG, "Simkl " + path + ": HTTP " + a.code());
        else Log.i(Main.TAG, "Simkl " + path + ": HTTP " + a.code());
    }

    // trakt.pull (23875-23938): on opening a series, Simkl's resume points and watched episodes where Simkl's are
    // newer than the device's; they are kept on the device (/timeline) and the page's marks follow. A film too (the
    // owner's ask, 2026-12-09).
    static void pull(Main m, Film f, Home.Card c) {
        WatchPlaceStore.WatchCard wc = split(m, f, c);
        if (wc == null && !"movie".equals(c.type()) || auth(m) == null) return;
        m.load(null, "Simkl marks", () -> taken(m, f, c, wc), out -> {
            if (out.isEmpty()) return;
            Timeline.merge(m.marks, out, m.played);
            m.filmPage.remark();
            m.loadMine(); // Home's Continue browsing has it too, as after a play here (Playback.answered)
        }, () -> { }); // Simkl didn't answer: the device's marks stay
    }

    // A series' card with its split kept for track() (what tmdbOf needs, past this process); null: a film, or a
    // series TMDB's seasons are not known of
    private static WatchPlaceStore.WatchCard split(Context m, Film f, Home.Card c) {
        WatchPlaceStore.WatchCard wc = f.episodes().isEmpty() ? null : WatchPlaceStore.cardOf(c, f);
        if (wc == null) return null;
        String split = SimklRows.split(wc);
        if (split.isEmpty()) kept(m).edit().remove("split " + c.id()).apply();
        else kept(m).edit().putString("split " + c.id(), split).apply();
        return wc;
    }

    // Simkl's marks of one title (wc null: a film) that are newer than the device's, written to the device
    private static Map<String, Timeline.Point> taken(Main m, Film f, Home.Card c, WatchPlaceStore.WatchCard wc)
            throws IOException, org.json.JSONException {
        boolean film = wc == null;
        Answer mine = m.ask("/timeline?hash=" + Timeline.keys(f), null);
        Map<String, Timeline.Point> local = mine.code() == 200 ? Timeline.marks(mine.body()) : Map.of();
        List<SimklRows.Mark> marks = new ArrayList<>();
        String path = film ? "/sync/playback/movies" : "/sync/playback/episodes";
        Answer points = request(m, path, null);
        if (points.code() == 200) marks.addAll(SimklRows.playback(points.body(), c.id(), film));
        said(path, points);
        Answer watched = request(m, film ? "/sync/watched" : "/sync/watched?extended=episodes", SimklRows.watchedBody(c.id(), film));
        if (watched.code() == 200) marks.addAll(film ? SimklRows.watchedFilm(watched.body()) : SimklRows.watched(watched.body()));
        said("/sync/watched", watched);
        Map<String, Timeline.Point> out = new HashMap<>();
        // A resume point's seconds on a device that has not played it: of TMDB's runtime (whole minutes, so the
        // place is right to under a minute), an episode's season asked once
        Map<Integer, Film.SeasonDetail> seasons = new HashMap<>();
        java.util.function.ToIntFunction<SimklRows.Mark> runtime = k -> {
            if (k.percent() >= 90) return 0; // watched: nothing to resume
            if (film) return f.runtime() * 60;
            try {
                Film.SeasonDetail d = seasons.get(k.season());
                if (d == null) {
                    d = Film.parseTmdbSeason(new String(read(Film.tmdbSeasonUrl(c, k.season(), null)), StandardCharsets.UTF_8));
                    seasons.put(k.season(), d);
                }
                for (Film.Episode e : d.episodes()) if (e.number() == k.number()) return e.runtime() * 60;
            } catch (IOException | org.json.JSONException e) {
                Log.w(Main.TAG, "Simkl runtime", e);
            }
            return 0;
        };
        String body = film ? SimklRows.apply(marks, Timeline.original(f), Timeline.card(c), local::get, runtime, out)
            : SimklRows.apply(marks, wc, Timeline.card(c), local::get, runtime, out);
        if (!body.isEmpty()) m.ask("/timeline", body.getBytes(StandardCharsets.UTF_8));
        return out;
    }

    private static final int HOME_MAX = 20; // titles a start looks at: Home's row shows fewer
    private static final int PAUSES_MAX = 30; // resume points one synchronizing sends, a second each

    // At start (the owner's ask, 2026-12-09; the plugin reads Trakt only when a card opens): what was begun on
    // another device comes into Continue browsing. One request a start; a title's card and marks are asked only
    // when its point at Simkl is new to this device.
    static void home(Main m) {
        if (auth(m) == null) return;
        m.load(null, "Simkl home", () -> begun(m, false), any -> {
            if (any) m.loadMine();
        }, () -> { });
    }

    // all: Synchronize looks at every title again, also the ones whose point this device has seen
    private static boolean begun(Main m, boolean all) throws IOException, org.json.JSONException {
        Answer a = request(m, "/sync/playback", null);
        said("/sync/playback", a);
        if (a.code() != 200) return false;
        Cub.Account account = m.account();
        boolean any = false;
        List<String> watching = new ArrayList<>();
        for (String path : new String[] {"/sync/all-items/shows/watching", "/sync/all-items/anime/watching"}) {
            Answer w = request(m, path, null);
            said(path, w);
            if (w.code() == 200) watching.add(w.body());
        }
        for (SimklRows.Started s : SimklRows.started(a.body(), watching, HOME_MAX)) {
            if (!all && kept(m).getLong("at " + s.card(), -1) >= s.at()) continue;
            // only the id and the type are known: enough for the card's address, TMDB names the rest
            Home.Card c = new Home.Card(s.id(), s.film() ? "movie" : "tv", "", "", "", 0, "");
            Film f = Film.parse(new String(read(Film.url(c)), StandardCharsets.UTF_8));
            WatchPlaceStore.WatchCard wc = split(m, f, c);
            if (wc == null && !s.film()) continue;
            taken(m, f, c, wc);
            kept(m).edit().putLong("at " + s.card(), s.at()).apply();
            // into the history even when the point is here already (its card was opened, which adds none)
            String path = "/mine/history/" + c.type() + "/" + c.id(); // as a play here adds it (Main.addHistory)
            int code = account == null ? Workerless.post(path, new byte[0]) : post(path, account, new byte[0], "text/plain");
            if (code != 204) Log.w(Main.TAG, "Simkl history: HTTP " + code);
            any = true;
        }
        return any;
    }

    // Synchronize (the owner's ask, 2026-12-09): after the sign-in and by Settings' row, the device's marks made
    // without Simkl (before it was connected, or while it did not answer) go up, then Simkl's begun titles come
    // down. done: whether Simkl answered.
    // Signed in to CUB: its titles watched and its series begun (SimklRows.fromCub), by Simkl's lists of all titles
    private static void fromCub(Main m) throws IOException, InterruptedException, org.json.JSONException {
        LocalMine.Cloud cub = Workerless.cloud();
        if (cub == null) return;
        List<String> lists = new ArrayList<>();
        for (String kind : new String[] {"shows", "anime", "movies"}) {
            Answer a = request(m, "/sync/all-items/" + kind, null);
            said("/sync/all-items/" + kind, a);
            if (a.code() != 200) throw new IOException("Simkl: HTTP " + a.code()); // not knowing them, a list could be lowered
            lists.add(a.body());
        }
        SimklRows.FromCub up = SimklRows.fromCub(cub, lists);
        if (up.history() != null) {
            Thread.sleep(1100);
            said("/sync/history (CUB)", request(m, "/sync/history", up.history()));
        }
        if (up.lists() != null) {
            Thread.sleep(1100);
            said("/sync/add-to-list (CUB)", request(m, "/sync/add-to-list", up.lists()));
        }
    }

    static void sync(Main m, java.util.function.Consumer<Boolean> done) {
        if (auth(m) == null) return;
        m.load(null, "Simkl sync", () -> {
            Answer mine = m.ask("/timeline", null);
            if (mine.code() != 200) throw new IOException("timeline: HTTP " + mine.code());
            Answer theirs = request(m, "/sync/playback", null);
            if (theirs.code() != 200) throw new IOException("Simkl: HTTP " + theirs.code());
            // a series' split, for TMDB's numbers: kept when its page opened, else asked of TMDB now
            Map<Integer, String> splits = new HashMap<>();
            SimklRows.Upload up = SimklRows.upload(mine.body(), id -> splits.computeIfAbsent(id, x -> {
                Home.Card c = new Home.Card(id, "tv", "", "", "", 0, "");
                try {
                    if (Workerless.SHOWS.get(id) == null) split(m, Film.parse(new String(read(Film.url(c)), StandardCharsets.UTF_8)), c);
                } catch (IOException | org.json.JSONException e) {
                    Log.w(Main.TAG, "Simkl split", e);
                }
                return kept(m).getString("split " + id, "");
            }), theirs.body(), PAUSES_MAX);
            if (!up.history().isEmpty()) {
                Answer a = request(m, "/sync/history", up.history());
                said("/sync/history", a);
                if (a.code() >= 300) throw new IOException("Simkl: HTTP " + a.code());
            }
            for (SimklRows.Call call : up.pauses()) {
                Thread.sleep(1100); // Simkl takes one write a second from a user
                said(call.path(), request(m, call.path(), call.body()));
            }
            fromCub(m);
            return begun(m, true);
        }, any -> {
            if (any) m.loadMine();
            done.accept(true);
        }, () -> done.accept(false));
    }
}
