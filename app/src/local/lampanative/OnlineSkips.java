package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Skip marks for an online play, as the plugin hands them to the player in X-DDD-Segments (online_mod.js animeSkip.prepare).
 * DDD fetches {aniskip}/{url} itself and matches AniSkip by the video's length, so only the YummyAnime timings of the
 * Kodik upload ({segments}) are read here. Network goes through SearchTitles.fetch (ExtraScores installs it).
 */
final class OnlineSkips {
    private OnlineSkips() {}

    // What a balancer's row knows of the title's anime ids (the plugin's skipOf: shikimori, malId, kodik_voice); "" unknown. episode: its number in that
    // anime entry when the row says it (Naruto Based: a TMDB season may be two entries, each from 1), 0: the asked one.
    record Ids(String shikimori, String mal, String voice, int episode) {
        Ids(String shikimori, String mal, String voice) {
            this(shikimori, mal, voice, 0);
        }
    }

    // What asks a skip-marks plugin (SkipRunner): its entry cleaned, "" it knows there are none, null no answer; budgetMs: the most it may take.
    interface Outside {
        String skips(SkipPlugin.Ask ask, long budgetMs);
    }

    // The plugins that are running and on, someone else's before ours (as the rules do); set by ExtraScores at start. None: the code below answers.
    static volatile java.util.function.Supplier<List<? extends Outside>> outside = () -> List.of();

    // What reads YummyAnime (a path of its API; YaniScreen.read, i.e. the mirror), set by ExtraScores at start.
    static volatile Yani.Fetch yaniFetch;
    private static final long WAIT_MS = 4000; // prepare: setTimeout(finish, 4000)

    // One X-DDD-Segments entry (JSON text) for the row about to play, "" when there is none. Blocking: off the UI thread.
    static String entry(Film f, Home.Card c, int season, int episode, Online.Provider p, Online.Row row) {
        return entry(f, c, season, episode, p, row, WAIT_MS);
    }

    // budgetMs: what the playlist's 4 s have left; the plugins and the app's own lookup share it, or a slow plugin would double the wait.
    static String entry(Film f, Home.Card c, int season, int episode, Online.Provider p, Online.Row row, long budgetMs) {
        long end = System.currentTimeMillis() + Math.min(WAIT_MS, budgetMs);
        String own = p.skips(row); // Alloha's own marks first, TheIntroDB only for the opening they lack
        if (own != null && !own.isEmpty()) return withFallback(own, f, c, season, episode, p, row, end);
        if (episode <= 0) return ""; // skipOf: no episode, no anime_skip (a film)
        try {
            Ids id = p.anime(row);
            boolean known = id != null && (!id.shikimori().isEmpty() || !id.mal().isEmpty());
            // isAnime (l.1743): an id, or animation (genre 16) from ja/zh/ko, read from the TMDB card (cached per title)
            long asked = System.currentTimeMillis();
            SearchTitles.Titles t = c == null ? null : SearchTitles.of(c.type(), c.id(), f == null ? "" : f.name(), f == null ? "" : f.original());
            end += System.currentTimeMillis() - asked; // a slow TMDB takes nothing from the lookups, as before the plugins
            boolean anime = known || t != null && t.anime();
            int kp = !anime || c == null ? 0 : KpId.cached(c.type(), c.id()); // card.kinopoisk_id: what the card has, no waiting
            String plugged = plugged(ask(f, c, season, episode, id, anime, kp, t), end);
            if (plugged != null) return plugged;
            if (anime) return anime(id == null ? new Ids("", "", "") : id, id != null && id.episode() > 0 ? id.episode() : episode, season, kp, t == null ? Map.of() : t.seasons(), end);
            return series(f, c, season, episode);
        } catch (JSONException e) {
            return "";
        }
    }

    // DDD keeps {segments} over what {url} answers, and asks a {url} list in order up to the first with an opening.
    private static String withFallback(String own, Film f, Home.Card c, int season, int episode, Online.Provider p, Online.Row row, long end) {
        try {
            JSONObject o = new JSONObject(own);
            JSONArray marks = o.optJSONArray("segments");
            for (int i = 0; marks != null && i < marks.length(); i++) if ("op".equals(marks.getJSONObject(i).optString("type"))) return own;
            Ids id = p.anime(row);
            if (episode <= 0 || id != null && (!id.shikimori().isEmpty() || !id.mal().isEmpty())) return own; // a film, anime
            SearchTitles.Titles t = c == null ? null : SearchTitles.of(c.type(), c.id(), f == null ? "" : f.name(), f == null ? "" : f.original());
            if (t != null && t.anime()) return own; // anime without an id: TheIntroDB marks another cut
            String more = plugged(ask(f, c, season, episode, id, false, 0, t), end);
            if (more == null) more = series(f, c, season, episode);
            if (more.isEmpty()) return own;
            JSONArray urls = new JSONArray();
            for (Object from : new Object[] {o.opt("url"), new JSONObject(more).opt("url")}) {
                if (from instanceof JSONArray a) for (int i = 0; i < a.length(); i++) urls.put(a.get(i));
                else if (from instanceof String) urls.put(from);
            }
            return urls.length() == 0 ? own : o.put("url", urls).toString(); // a plugin may answer with segments alone
        } catch (JSONException e) {
            return own;
        }
    }

    private static SkipPlugin.Ask ask(Film f, Home.Card c, int season, int episode, Ids id, boolean anime, int kp, SearchTitles.Titles t) {
        Ids ids = id == null ? new Ids("", "", "") : id;
        return new SkipPlugin.Ask(c == null ? "" : c.type(), c == null ? 0 : c.id(), f == null || f.imdb() == null ? "" : f.imdb(), season, episode, anime,
            ids.shikimori(), ids.mal(), ids.voice(), ids.episode(), kp, t == null ? Map.of() : Map.copyOf(t.seasons()));
    }

    // The plugins are asked in turn, first answer wins ("" is one: the plugin knows there are none); all of them together wait until `end`
    // at most, a slow one takes what is left from the next and from the app's own lookup. null: none answered, and the code below is what answers.
    private static String plugged(SkipPlugin.Ask ask, long end) {
        for (Outside o : outside.get()) {
            long left = end - System.currentTimeMillis();
            String got = left > 0 ? o.skips(ask, left) : null;
            if (got != null) return got;
        }
        return null;
    }

    // Playlists over 30 items send no {url} on an external player (prepare: withUrls): drop it, keep aniskip/segments.
    static String withoutUrls(String entry) {
        try {
            JSONObject o = new JSONObject(entry);
            o.remove("url");
            return o.length() == 0 ? "" : o.toString();
        } catch (Exception e) {
            return entry;
        }
    }

    // isAnime true: {aniskip} for a MAL id, plus {segments} of the Kodik upload; no id and no yani entry gets nothing (l.1855-1859).
    private static String anime(Ids id, int episode, int season, int kp, Map<Integer, Integer> seasons, long end) throws JSONException {
        String mal = id.mal();
        int ep = episode;
        List<String> segments = List.of();
        if (mal.isEmpty() || !id.voice().isEmpty()) {
            try { // prepare: only a missing MAL id or Kodik's own timings need a YummyAnime lookup
                FutureTask<Found> task = new FutureTask<>(() -> lookup(id, episode, season, kp, seasons));
                new Thread(task).start(); // not CompletableFuture: Android 6 has none
                Found got = task.get(Math.max(0, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
                if (mal.isEmpty()) {
                    mal = got.mal();
                    ep = got.episode(); // the season rule may renumber the episode; a named id keeps its own
                }
                segments = got.segments() == null ? List.of() : List.of(got.segments());
            } catch (Exception e) {
                // 4 s passed or yani failed: what is known goes
            }
        }
        return build(mal, ep, segments);
    }

    private record Found(String mal, String segments, int episode) {}

    // entry() (l.1760-1779) then its videos (l.1834-1895): the yani record by shikimori, mal, else Kinopoisk id; with only
    // the Kinopoisk id and season > 1, the season's own entry (episode counts of the earlier TMDB seasons, else the n-th TV part).
    private static Found lookup(Ids id, int episode, int season, int kp, Map<Integer, Integer> seasons) {
        Yani.Fetch f = yaniFetch;
        Found none = new Found("", null, episode);
        if (f == null) return none;
        try {
            String q = yaniQuery(id, kp);
            if (q.isEmpty()) return none;
            JSONArray list = new JSONObject(yani(f, "/anime?limit=1&" + q)).optJSONArray("response");
            JSONObject base = list == null ? null : list.optJSONObject(0);
            if (base == null) return none;
            int ep = episode;
            JSONObject remote = base.optJSONObject("remote_ids");
            int animeId = base.optInt("anime_id");
            if (id.shikimori().isEmpty() && id.mal().isEmpty() && season > 1) {
                int before = 0;
                for (Map.Entry<Integer, Integer> s : seasons.entrySet()) if (s.getKey() > 0 && s.getKey() < season) before += s.getValue();
                JSONObject full = new JSONObject(yani(f, "/anime/" + base.optString("anime_url") + "?need_videos=false")).optJSONObject("response");
                if (full == null) return none;
                JSONObject eps = full.optJSONObject("episodes");
                int count = eps == null ? 0 : eps.optInt("count");
                // shortcut (as the plugin): one long entry vs one entry per season is guessed from episode counts
                if (before > 0 && count >= before + episode) ep = before + episode;
                else {
                    JSONArray order = full.optJSONArray("viewing_order");
                    JSONObject part = null;
                    int n = 0;
                    for (int i = 0; order != null && i < order.length(); i++) {
                        JSONObject v = order.optJSONObject(i);
                        JSONObject type = v == null ? null : v.optJSONObject("type");
                        if (type != null && "tv".equals(type.optString("alias")) && ++n == season) part = v;
                    }
                    if (part == null) return none;
                    animeId = part.optInt("anime_id");
                    remote = null; // parts found via viewing_order have no MAL id, so no AniSkip url
                }
            }
            String mal = remote == null ? "" : remote.optString("myanimelist_id", "");
            if (id.voice().isEmpty()) return new Found(mal, null, ep);
            JSONArray videos = new JSONObject(yani(f, "/anime/" + animeId + "/videos")).optJSONArray("response");
            JSONArray seg = kodikTimings(videos, ep, id.voice());
            return new Found(mal, seg.length() == 0 ? null : seg.toString(), ep);
        } catch (Exception e) {
            return none;
        }
    }

    // animeSkip.get's cache (l.1719-1741): one request per path, a failure remembered too, for the life of the process (the plugin's cache has no expiry or bound).
    private static final Map<String, String> ANSWERS = new java.util.concurrent.ConcurrentHashMap<>();

    static void forget() { // tests swap the fetch
        ANSWERS.clear();
    }

    private static String yani(Yani.Fetch f, String path) throws Exception {
        String got = ANSWERS.get(path);
        if (got == null) {
            try {
                got = f.get(path);
            } catch (Exception e) {
                got = "";
            }
            ANSWERS.put(path, got == null ? "" : got);
        }
        if (got == null || got.isEmpty()) throw new java.io.IOException("yani " + path.replaceAll("\\?.*", ""));
        return got;
    }

    // entry's query (l.1763): shikimori_ids, else mal_ids, else kp_ids; "" none.
    static String yaniQuery(Ids id, int kp) {
        return !id.shikimori().isEmpty() ? "shikimori_ids=" + id.shikimori() : !id.mal().isEmpty() ? "mal_ids=" + id.mal() : kp > 0 ? "kp_ids=" + kp : "";
    }

    // Regular TV: TheIntroDB, then IntroDB by IMDb id ({url}); TMDB TV cards only, no specials (seriesUrls, l.1824-1831).
    private static String series(Film f, Home.Card c, int season, int episode) throws JSONException {
        if (c == null || !"tv".equals(c.type()) || c.id() <= 0 || season == 0) return "";
        String tail = "&season=" + season + "&episode=" + episode;
        List<String> urls = new ArrayList<>();
        urls.add(Hosts.THEINTRODB.url() + "?tmdb_id=" + c.id() + tail);
        if (f != null && f.imdb() != null && f.imdb().matches("tt\\d+")) urls.add(Hosts.INTRODB.url() + "?imdb_id=" + f.imdb() + tail);
        return new JSONObject().put("url", urls.size() > 1 ? new JSONArray(urls) : urls.get(0)).toString();
    }

    // aniskipUrls: the episode alone, episodeLength=0 for DDD to fill. Not its neighbours: episodes of one show are often equally
    // long, so the next one's opening passed DDD's length match and showed as a second opening (Devils' Crest S1E9).
    static List<String> aniskipUrls(String mal, int episode) {
        return List.of(Hosts.ANISKIP.url() + mal + "/" + episode + "?types[]=op&types[]=ed&types[]=mixed-op&types[]=mixed-ed&types[]=recap&episodeLength=0");
    }

    private static String build(String mal, int episode, List<String> segmentsJson) throws JSONException {
        JSONObject o = new JSONObject();
        if (!mal.isEmpty()) o.put("aniskip", new JSONArray(aniskipUrls(mal, episode)));
        if (!segmentsJson.isEmpty()) o.put("segments", new JSONArray(segmentsJson.get(0)));
        return o.length() == 0 ? "" : o.toString();
    }

    private static String norm(String name) {
        return String.valueOf(name == null ? "" : name).toLowerCase(Locale.ROOT).replaceAll("^(озвучка|субтитры|subtitles|voice)\\s+", "").replaceAll("[^a-zа-яё0-9]", "");
    }

    // kodikTimings (l.1786-1811): the Kodik upload of this episode with the voice picked: exact name first, then one name
    // inside the other; its opening/ending as {type,startTime,endTime}. videos: yani /anime/{id}/videos "response".
    static JSONArray kodikTimings(JSONArray videos, int episode, String voice) throws JSONException {
        JSONArray out = new JSONArray();
        String want = norm(voice);
        if (want.length() < 3 || videos == null) return out;
        List<JSONObject> kodik = new ArrayList<>();
        for (int i = 0; i < videos.length(); i++) {
            JSONObject v = videos.optJSONObject(i);
            JSONObject d = v == null ? null : v.optJSONObject("data");
            if (d != null && String.valueOf(v.opt("number")).equals(String.valueOf(episode))
                && d.optString("player").toLowerCase(Locale.ROOT).contains("kodik") && norm(d.optString("dubbing")).length() >= 3) kodik.add(v);
        }
        JSONObject upload = null;
        for (JSONObject v : kodik) if (upload == null && norm(v.getJSONObject("data").optString("dubbing")).equals(want)) upload = v;
        for (JSONObject v : kodik) {
            String have = norm(v.getJSONObject("data").optString("dubbing"));
            if (upload == null && (have.contains(want) || want.contains(have))) upload = v;
        }
        JSONObject skips = upload == null ? null : upload.optJSONObject("skips");
        for (String[] k : new String[][] {{"op", "opening"}, {"ed", "ending"}}) {
            JSONObject t = skips == null ? null : skips.optJSONObject(k[1]);
            double start = t == null ? -1 : t.optDouble("time", Double.NaN), length = t == null ? 0 : t.optDouble("length", Double.NaN);
            if (t != null && start >= 0 && length > 0) out.put(new JSONObject().put("type", k[0]).put("startTime", start).put("endTime", start + length));
        }
        return out;
    }
}
