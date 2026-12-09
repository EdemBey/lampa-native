package local.lampanative;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Watched marks and resume points of a series' episodes through the user's own Simkl account (the owner's ask,
 * 2026-12-09), the way online_mod.js does it through Trakt (trakt, lines 23699-23965): signed in on the TV with a
 * code, Lampa's numbers going out as TMDB's. Simkl stands in for Trakt because its device sign-in needs no client
 * secret and a free account is not held to one connected app. Simkl's API has Trakt's shapes (scrobble/pause,
 * scrobble/stop, sync/playback), so each method names the plugin's line it follows. No android.* here.
 */
final class SimklRows {
    private SimklRows() {}

    static final String API = "https://api.simkl.com";
    // The app's own id at Simkl (app 8277901, "TV, devices & command line"): public by Simkl's rules ("Client IDs are
    // public and safe on GitHub"), there is no secret to keep. Not a key of the reference plugins (PluginKeys).
    static final String CLIENT = "2ab1b1b04edb01e046d3d008ca9686abf3e74d5329a6d759a52a8100696731f9";

    // Every request carries the app's id, name and version (api.simkl.org/conventions/headers).
    static String url(String path, String version) {
        return API + path + (path.contains("?") ? "&" : "?") + "client_id=" + CLIENT + "&app-name=lampax&app-version=" + Url.enc(version);
    }

    // POST /oauth2/device: write access asked by name, without it the token only reads
    static String deviceForm() {
        return "client_id=" + CLIENT + "&scope=" + Url.enc("media:read media:write");
    }

    // POST /oauth2/token while the code waits to be approved
    static String tokenForm(String device) {
        return "grant_type=" + Url.enc("urn:ietf:params:oauth:grant-type:device_code") + "&client_id=" + CLIENT + "&device_code=" + Url.enc(device);
    }

    static String refreshForm(String refresh) {
        return "grant_type=refresh_token&client_id=" + CLIENT + "&refresh_token=" + Url.enc(refresh);
    }

    static String revokeForm(String token) {
        return "client_id=" + CLIENT + "&token=" + Url.enc(token);
    }

    record Code(String user, String device, String site, int expires, int interval) {}

    // trakt.login (23783): the code to show, where to enter it, how long it lives and how often to ask
    static Code code(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        return new Code(o.getString("user_code"), o.getString("device_code"),
            o.optString("verification_uri", "https://simkl.com/pin").replaceFirst("^https?://", ""),
            o.optInt("expires_in", 900), Math.max(1, o.optInt("interval", 5)));
    }

    /** The sign-in as kept on the device: the access token (a week) and the one that renews it (180 days). */
    record Auth(String access, String refresh) {
        // trakt.auth (23716): null unless there is a token
        static Auth of(String json) {
            try {
                JSONObject o = new JSONObject(json == null ? "" : json);
                String a = o.optString("access_token");
                return a.isEmpty() ? null : new Auth(a, o.optString("refresh_token"));
            } catch (JSONException e) {
                return null;
            }
        }

        String save() {
            try {
                return new JSONObject().put("access_token", access).put("refresh_token", refresh).toString();
            } catch (JSONException e) {
                throw new AssertionError(e); // strings only
            }
        }
    }

    enum Poll { WAIT, SLOW, EXPIRED, FAILED }

    // trakt.login's poll (23817-23827) by Simkl's answers: not approved yet, asked too often (5 s more), a dead code,
    // a refused client. Anything that is not Simkl's own answer is asked again.
    static Poll poll(int http, String body) {
        String error;
        try {
            error = new JSONObject(body).optString("error");
        } catch (JSONException e) {
            return Poll.WAIT;
        }
        return switch (error) {
            case "slow_down" -> Poll.SLOW;
            case "expired_token" -> Poll.EXPIRED;
            case "authorization_pending", "" -> Poll.WAIT;
            default -> http == 400 || http == 401 || http == 403 ? Poll.FAILED : Poll.WAIT;
        };
    }

    record Call(String path, String body) {}

    // trakt.send (23864-23872): from 80 % Simkl marks the episode watched; below 1 % no resume point is worth it.
    // season, number: TMDB's (WatchPlaceStore.tmdbOf).
    // Simkl keeps a percent and no seconds, so the place goes out to its two decimals: the other device counts the
    // seconds back from it (apply).
    static Call scrobble(int tmdb, int season, int number, double percent) {
        java.math.BigDecimal p = java.math.BigDecimal.valueOf(Math.max(0, Math.min(100, percent)))
            .setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros();
        if (p.doubleValue() < 1) return null;
        // season 0: a film (the owner's ask, 2026-12-09; the plugin's trakt sends series only)
        String what = season == 0 ? "{\"movie\":{\"ids\":{\"tmdb\":" + tmdb + "}}"
            : "{\"show\":{\"ids\":{\"tmdb\":" + tmdb + "}},\"episode\":{\"season\":" + season + ",\"number\":" + number + "}";
        return new Call(p.doubleValue() >= 80 ? "/scrobble/stop" : "/scrobble/pause", what + ",\"progress\":" + p.toPlainString() + "}");
    }

    // POST /sync/history: the episodes the player went through before the one it stopped on, in one request (Simkl
    // takes one write a second, and the plugin's one stop per episode would be several at once here).
    static String history(int tmdb, List<WatchPlace.Place> episodes) {
        Map<Integer, List<Integer>> bySeason = new java.util.TreeMap<>();
        for (WatchPlace.Place e : episodes) bySeason.computeIfAbsent(e.season(), s -> new ArrayList<>()).add(e.episode());
        StringBuilder s = new StringBuilder("{\"shows\":[{\"ids\":{\"tmdb\":").append(tmdb).append("},\"seasons\":[");
        boolean first = true;
        for (Map.Entry<Integer, List<Integer>> e : bySeason.entrySet()) {
            s.append(first ? "" : ",").append("{\"number\":").append(e.getKey()).append(",\"episodes\":[");
            for (int i = 0; i < e.getValue().size(); i++) s.append(i > 0 ? "," : "").append("{\"number\":").append(e.getValue().get(i)).append('}');
            s.append("]}");
            first = false;
        }
        return s.append("]}]}").toString();
    }

    /** An episode's mark at Simkl, by TMDB's numbers: its percent and when it was made (ms; 0 unknown). */
    record Mark(int season, int number, double percent, long at) {}

    // trakt.pull (23911-23915): GET /sync/playback/episodes, this show's resume points; film: /sync/playback/movies,
    // this film's, as a mark of season 0
    static List<Mark> playback(String json, int tmdb, boolean film) throws JSONException {
        List<Mark> out = new ArrayList<>();
        JSONArray list = json.trim().startsWith("[") ? new JSONArray(json) : new JSONArray();
        for (int i = 0; i < list.length(); i++) {
            JSONObject it = list.optJSONObject(i);
            JSONObject show = it == null ? null : title(it, film);
            JSONObject ep = it == null || film ? null : it.optJSONObject("episode");
            JSONObject ids = show == null ? null : show.optJSONObject("ids");
            if (ids == null || ep == null && !film || !String.valueOf(tmdb).equals(ids.optString("tmdb"))) continue;
            out.add(new Mark(film ? 0 : ep.optInt("season"), film ? 0 : ep.optInt("number"), it.optDouble("progress", 0),
                ms(it.optString("paused_at"))));
        }
        return out;
    }

    // POST /sync/watched?extended=episodes: Simkl's place for Trakt's /shows/{id}/progress/watched (23917); a TMDB id
    // of a series needs its type
    static String watchedBody(int tmdb, boolean film) {
        return "[{\"type\":\"" + (film ? "movie" : "show") + "\",\"ids\":{\"tmdb\":" + tmdb + "}}]";
    }

    // The same answer for a film: watched when it is in Simkl's "completed" list
    static List<Mark> watchedFilm(String json) throws JSONException {
        JSONArray list = json.trim().startsWith("[") ? new JSONArray(json) : new JSONArray();
        JSONObject film = list.optJSONObject(0);
        if (film == null || !"completed".equals(film.optString("list"))) return List.of();
        return List.of(new Mark(0, 0, 100, ms(film.optString("last_watched_at"))));
    }

    // trakt.pull watched (23916-23923): the watched episodes as full marks; no specials, as the plugin asks Trakt
    static List<Mark> watched(String json) throws JSONException {
        List<Mark> out = new ArrayList<>();
        JSONArray list = json.trim().startsWith("[") ? new JSONArray(json) : new JSONArray();
        JSONObject show = list.optJSONObject(0);
        JSONArray seasons = show == null ? null : show.optJSONArray("seasons");
        for (int i = 0; seasons != null && i < seasons.length(); i++) {
            JSONObject s = seasons.getJSONObject(i);
            JSONArray episodes = s.optJSONArray("episodes");
            if (s.optInt("number") <= 0 || episodes == null) continue;
            for (int j = 0; j < episodes.length(); j++) {
                JSONObject e = episodes.getJSONObject(j);
                if (e.optBoolean("watched")) out.add(new Mark(s.optInt("number"), e.optInt("number"), 100, ms(e.optString("last_watched_at"))));
            }
        }
        return out;
    }

    // A resume point's title: a film's "movie"; a series' "show", or "anime" as Simkl names an anime's series
    private static JSONObject title(JSONObject it, boolean film) {
        if (film) return it.optJSONObject("movie");
        JSONObject show = it.optJSONObject("show");
        return show != null ? show : it.optJSONObject("anime");
    }

    private static long ms(String iso) {
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (DateTimeParseException e) {
            return 0; // the plugin's Date.parse(...) || 0
        }
    }

    // trakt.pull apply (23892-23895): the newer side wins, the same mark is not written again, a finished episode is
    // not lowered (old marks have no time of their own)
    static boolean takes(Timeline.Point local, int percent, long at) {
        long updated = local == null ? 0 : local.updated();
        int was = local == null ? 0 : local.percent();
        if (updated >= at || Math.abs(was - percent) < 1) return false;
        return !(was >= 90 && percent < was);
    }

    // trakt.pull apply (23888-23909) over Simkl's marks of one series: each placed on Lampa's season and episode
    // (lampaOf), the ones Simkl is newer for put into `out` by their key and returned as the device's POST /timeline
    // body ("" none). The seconds are the percent of the duration the device knows, else of the episode's runtime
    // (seconds; the plugin's card.episode_run_time, here asked per mark); 0: the percent alone.
    static String apply(List<Mark> marks, WatchPlaceStore.WatchCard wc, String card, Function<String, Timeline.Point> local,
                        java.util.function.ToIntFunction<Mark> runtime, Map<String, Timeline.Point> out) {
        return apply(marks, wc, wc.originalTitle(), card, local, runtime, out);
    }

    // A film's marks: its one key, by the original title
    static String apply(List<Mark> marks, String original, String card, Function<String, Timeline.Point> local,
                        java.util.function.ToIntFunction<Mark> runtime, Map<String, Timeline.Point> out) {
        return apply(marks, null, original, card, local, runtime, out);
    }

    private static String apply(List<Mark> marks, WatchPlaceStore.WatchCard wc, String original, String card,
                                Function<String, Timeline.Point> local, java.util.function.ToIntFunction<Mark> runtime,
                                Map<String, Timeline.Point> out) {
        JSONArray list = new JSONArray();
        try {
            for (Mark k : marks) {
                WatchPlace.Place p = wc == null ? new WatchPlace.Place(0, 0) : WatchPlaceStore.lampaOf(wc, k.season(), k.number());
                String key = Timeline.key(original, p.season(), p.episode());
                Timeline.Point was = out.containsKey(key) ? out.get(key) : local.apply(key);
                int percent = (int) Math.round(k.percent());
                // the same mark kept without its seconds (no runtime was known then) gets them now: Home's row
                // shows a begun episode only by its seconds
                boolean bare = was != null && was.duration() == 0 && percent < 90 && Math.abs(was.percent() - percent) < 1;
                if (!takes(was, percent, k.at()) && !bare) continue;
                int duration = was != null && was.duration() > 0 ? was.duration() : runtime.applyAsInt(k);
                if (bare && duration == 0) continue;
                Timeline.Point now = new Timeline.Point((int) Math.round(duration * k.percent() / 100), duration, percent, k.at());
                out.put(key, now);
                list.put(new JSONObject().put("hash", key).put("time", now.time()).put("duration", duration).put("percent", percent)
                    .put("updated", k.at()).put("card", card).put("season", p.season()).put("episode", p.episode()));
            }
            return list.length() == 0 ? "" : new JSONObject().put("timelines", list).toString();
        } catch (JSONException e) {
            throw new AssertionError(e); // numbers and strings only
        }
    }

    // What trakt.send's watch.tmdbOf (834) needs of a series, as one line the device keeps: Lampa's split of TMDB's
    // only season, its parts' episode counts ("12,12"); "" when Lampa's numbers are TMDB's. The plugin keeps the
    // card in memory (trakt.cards); here the app is often killed behind the player, and a memory of this run is gone
    // when the player answers.
    static String split(WatchPlaceStore.WatchCard wc) {
        if (!WatchPlaceStore.isSplit(wc)) return "";
        java.util.StringJoiner out = new java.util.StringJoiner(",");
        for (int n : new java.util.TreeMap<>(WatchPlaceStore.splitOf(wc)).values()) out.add(String.valueOf(n));
        return out.toString();
    }

    // tmdbOf (834) by that line: a split season's episode counted back into TMDB's season 1
    static WatchPlace.Place tmdbOf(String split, int season, int episode) {
        if (split == null || split.isEmpty()) return new WatchPlace.Place(season, episode);
        String[] parts = split.split(",");
        int n = episode;
        try {
            for (int i = 1; i < season && i <= parts.length; i++) n += Integer.parseInt(parts[i - 1]);
        } catch (NumberFormatException e) {
            return new WatchPlace.Place(season, episode); // a damaged line: Lampa's numbers as they are
        }
        return new WatchPlace.Place(1, n);
    }

    private static final Pattern TV = Pattern.compile("^tv_(\\d{1,9})$"), MOVIE = Pattern.compile("^movie_(\\d{1,9})$");

    // A film's card: its TMDB id; 0 otherwise
    static int film(String card) {
        Matcher m = MOVIE.matcher(card == null ? "" : card);
        return m.matches() ? Integer.parseInt(m.group(1)) : 0;
    }


    // trakt.track (23851): only a series' card has episodes to send; 0 otherwise
    static int tmdb(String card) {
        Matcher m = TV.matcher(card == null ? "" : card);
        return m.matches() ? Integer.parseInt(m.group(1)) : 0;
    }

    /** A title Simkl has a resume point of: its newest (ms). */
    record Started(boolean film, int id, long at) {
        String card() {
            return (film ? "movie_" : "tv_") + id;
        }
    }

    /** What CUB's titles send: a /sync/history body and a /sync/add-to-list body, each null when empty. */
    record FromCub(String history, String lists) {}

    // CUB's history and marks to Simkl (the owner's ask, 2026-12-09: "send what there is"; the plugin sends Trakt
    // only its own plays, line ~23866). CUB keeps titles, not episodes: Watched goes up as the whole film or series
    // watched, a series in the history with no mark goes to Simkl's Watching list (a film's history says nothing of
    // how far it went). simkl: GET /sync/all-items/shows, /anime, /movies: a title Simkl lists already is not put
    // on a list again, and one it has completed is not watched again.
    static FromCub fromCub(LocalMine.Cloud cub, List<String> simkl) throws JSONException {
        Map<String, String> known = new java.util.HashMap<>(); // "tv_1" -> Simkl's status
        for (String lists : simkl) {
            JSONObject o = lists.trim().startsWith("{") ? new JSONObject(lists) : new JSONObject();
            for (String kind : new String[] {"shows", "anime", "movies"}) {
                JSONArray a = o.optJSONArray(kind);
                for (int i = 0; a != null && i < a.length(); i++) {
                    JSONObject it = a.optJSONObject(i), of = it == null ? null : it.optJSONObject(kind.equals("movies") ? "movie" : "show");
                    JSONObject ids = of == null ? null : of.optJSONObject("ids");
                    int id = ids == null ? 0 : ids.optInt("tmdb");
                    if (id > 0) known.put((kind.equals("movies") ? "movie_" : "tv_") + id, it.optString("status"));
                }
            }
        }
        JSONArray movies = new JSONArray(), shows = new JSONArray(), watching = new JSONArray();
        for (Map.Entry<String, String> mark : new java.util.TreeMap<>(cub.marks()).entrySet()) {
            String[] k = mark.getKey().split("_");
            if (!mark.getValue().equals("viewed") || "completed".equals(known.get(mark.getKey())) || k.length != 2) continue;
            JSONObject one = new JSONObject().put("ids", new JSONObject().put("tmdb", Integer.parseInt(k[1])));
            (k[0].equals("movie") ? movies : shows).put(one);
        }
        for (LocalMine.Entry e : cub.history()) {
            String key = e.card().type() + "_" + e.card().id();
            if (!e.card().type().equals("tv") || cub.marks().containsKey(key) || known.containsKey(key)) continue;
            watching.put(new JSONObject().put("to", "watching").put("ids", new JSONObject().put("tmdb", e.card().id())));
        }
        JSONObject history = new JSONObject();
        if (movies.length() > 0) history.put("movies", movies);
        if (shows.length() > 0) history.put("shows", shows);
        return new FromCub(history.length() == 0 ? null : history.toString(),
            watching.length() == 0 ? null : new JSONObject().put("shows", watching).toString());
    }

    // GET /sync/playback (the owner's ask, 2026-12-09; the plugin reads Trakt only when a card opens): the titles
    // begun, each once by its newest point, the newest `max` of them, oldest first (the last one added to the
    // device's history is its first)
    // watching: GET /sync/all-items/shows/watching and .../anime/watching, the series with watched episodes (one
    // watched to the end leaves no resume point), by the time of the last one watched.
    static List<Started> started(String json, List<String> watching, int max) throws JSONException {
        Map<String, Started> by = new java.util.HashMap<>();
        for (String lists : watching) {
            JSONObject o = lists.trim().startsWith("{") ? new JSONObject(lists) : new JSONObject();
            for (String kind : new String[] {"shows", "anime"}) {
                JSONArray a = o.optJSONArray(kind);
                for (int i = 0; a != null && i < a.length(); i++) {
                    JSONObject it = a.optJSONObject(i), show = it == null ? null : it.optJSONObject("show");
                    JSONObject ids = show == null ? null : show.optJSONObject("ids");
                    int id = ids == null ? 0 : ids.optInt("tmdb");
                    if (id <= 0) continue;
                    Started now = new Started(false, id, ms(it.optString("last_watched_at")));
                    by.merge(now.card(), now, (x, y) -> x.at() >= y.at() ? x : y);
                }
            }
        }
        JSONArray list = json.trim().startsWith("[") ? new JSONArray(json) : new JSONArray();
        for (int i = 0; i < list.length(); i++) {
            JSONObject it = list.optJSONObject(i);
            if (it == null) continue;
            boolean film = it.has("movie");
            JSONObject of = title(it, film), ids = of == null ? null : of.optJSONObject("ids");
            int id = ids == null ? 0 : ids.optInt("tmdb");
            if (id <= 0 || !film && it.optJSONObject("episode") == null) continue;
            Started now = new Started(film, id, ms(it.optString("paused_at")));
            by.merge(now.card(), now, (a, b) -> a.at() >= b.at() ? a : b);
        }
        List<Started> out = new ArrayList<>(by.values());
        out.sort((a, b) -> Long.compare(b.at(), a.at()));
        if (out.size() > max) out = new ArrayList<>(out.subList(0, max));
        java.util.Collections.reverse(out);
        return out;
    }

    /** What goes to Simkl when the account is connected: history's body ("" none) and the resume points. */
    record Upload(String history, List<Call> pauses) {}

    // The device's marks made before Simkl was connected (the owner's ask, 2026-12-09), from its GET /timeline:
    // watched ones (from 80 %, Simkl's own line) as history with their time, begun ones as resume points, the newest
    // `max`. Nothing of Simkl's is lowered: a point Simkl has that is as new or newer stays, and adding a watched
    // one changes nothing there when it is watched already. split: a series' kept split (tmdbOf), by its TMDB id.
    static Upload upload(String timelines, Function<Integer, String> split, String playback, int max) throws JSONException {
        Map<String, Long> theirs = new java.util.HashMap<>(); // "movie_1" / "tv_2 1x3" -> Simkl's point's time
        JSONArray list = playback.trim().startsWith("[") ? new JSONArray(playback) : new JSONArray();
        for (int i = 0; i < list.length(); i++) {
            JSONObject it = list.optJSONObject(i);
            if (it == null) continue;
            boolean film = it.has("movie");
            JSONObject of = title(it, film), ids = of == null ? null : of.optJSONObject("ids");
            JSONObject ep = it.optJSONObject("episode");
            if (ids == null || !film && ep == null) continue;
            theirs.merge((film ? "movie_" : "tv_") + ids.optString("tmdb") + (film ? "" : " " + ep.optInt("season") + "x" + ep.optInt("number")),
                ms(it.optString("paused_at")), Math::max);
        }
        JSONObject all = new JSONObject(timelines).optJSONObject("timelines");
        Map<Integer, JSONObject> movies = new java.util.TreeMap<>();
        Map<Integer, Map<Integer, JSONArray>> shows = new java.util.TreeMap<>();
        record Pause(long at, Call call) {}
        List<Pause> pauses = new ArrayList<>();
        for (java.util.Iterator<String> k = all == null ? java.util.Collections.emptyIterator() : all.keys(); k.hasNext();) {
            JSONObject t = all.optJSONObject(k.next());
            String card = t == null ? "" : t.optString("card");
            int movie = film(card), tv = tmdb(card);
            if (movie == 0 && (tv == 0 || t.optInt("season") <= 0)) continue;
            double percent = t.optDouble("duration", 0) > 0 ? t.optDouble("time", 0) * 100 / t.optDouble("duration") : t.optDouble("percent", 0);
            long at = t.optLong("updated");
            WatchPlace.Place ep = movie != 0 ? new WatchPlace.Place(0, 0) : tmdbOf(split.apply(tv), t.optInt("season"), t.optInt("episode"));
            Call call = scrobble(movie != 0 ? movie : tv, ep.season(), ep.episode(), percent);
            if (call == null) continue;
            if (call.path().equals("/scrobble/stop")) {
                JSONObject one = new JSONObject();
                if (at > 0) one.put("watched_at", Instant.ofEpochMilli(at / 1000 * 1000).toString());
                if (movie != 0) movies.put(movie, one.put("ids", new JSONObject().put("tmdb", movie)));
                else shows.computeIfAbsent(tv, x -> new java.util.TreeMap<>()).computeIfAbsent(ep.season(), x -> new JSONArray())
                    .put(one.put("number", ep.episode()));
                continue;
            }
            Long their = theirs.get(card + (movie != 0 ? "" : " " + ep.season() + "x" + ep.episode()));
            if (their == null || their < at) pauses.add(new Pause(at, call));
        }
        JSONObject history = new JSONObject();
        if (!movies.isEmpty()) history.put("movies", new JSONArray(movies.values()));
        JSONArray tvs = new JSONArray();
        for (Map.Entry<Integer, Map<Integer, JSONArray>> show : shows.entrySet()) {
            JSONArray seasons = new JSONArray();
            for (Map.Entry<Integer, JSONArray> season : show.getValue().entrySet()) {
                seasons.put(new JSONObject().put("number", season.getKey()).put("episodes", season.getValue()));
            }
            tvs.put(new JSONObject().put("ids", new JSONObject().put("tmdb", show.getKey())).put("seasons", seasons));
        }
        if (tvs.length() > 0) history.put("shows", tvs);
        pauses.sort((a, b) -> Long.compare(b.at(), a.at()));
        List<Call> out = new ArrayList<>();
        for (Pause q : pauses) if (out.size() < max) out.add(q.call());
        return new Upload(history.length() == 0 ? "" : history.toString(), out);
    }
}
