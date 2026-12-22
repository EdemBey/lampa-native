package local.lampanative;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Kodik, the plugin's balancer on kodik-api.com: the search names the title and its voices (the token comes from the
 * owner's published plugin at run time, KpKeyLoader: never stored in the source), each voice's row is a player page,
 * and link() walks that page down to the HLS links, which are short-lived and so asked only when OK is pressed.
 */
final class Kodik implements Online.Provider {
    private static final String UA = "Mozilla/5.0";
    private static volatile String problem;
    private static volatile Keys keys;
    // The player script and the links path last seen (the plugin's last_player/last_info).
    private static volatile String lastPlayer = "", lastInfo = "";
    // Each row's qualities (by the row's url), for the player's menu; one search's rows replace the last.
    private static final Map<String, List<Online.Track>> KEPT = new ConcurrentHashMap<>();

    // The token's source (KpKeyLoader): this class stays free of android.* for the host tests.
    interface Keys {
        String await(); // the token, off the UI thread; null: none

        void invalidate(); // the service refused it
    }

    // Once at start (KpKeyLoader): without it the balancer says its token is missing.
    static void install(Keys loader) {
        keys = loader;
    }

    @Override
    public String name() {
        return KodikRows.NAME;
    }

    // The plugin searches by the card's ids and titles, not by a name alone.
    @Override
    public List<Online.Row> find(String title, int season, int episode) {
        return List.of();
    }

    // What the plugin keeps after its search: the picked title's whole answer (every season, episode and voice) or the
    // candidates left; a find for another episode or season only filters it (filtred) and asks nothing.
    private static final TitleKept<List<JSONObject>> HELD = new TitleKept<>();
    private static final ThreadLocal<List<JSONObject>> LAST = new ThreadLocal<>(); // the title the last 5-argument find on this thread ended with
    // The skip marks' anime ids of the rows made lately (by the row's link), for OnlineSkips.ids; bounded.
    private static final Map<String, OnlineSkips.Ids> IDS = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, OnlineSkips.Ids> e) {
            return size() > 600;
        }
    });

    static {
        // animeSkip.prepare / skipOf: {shikimori: el.shikimori, mal: el.malId, voice: el.kodik_voice} of the Kodik element
        OnlineSkips.ids = row -> KodikRows.NAME.equals(row.provider()) ? IDS.get(row.url()) : null;
    }

    /**
     * A pick of the film page's "Порядок просмотра" (yummyani.js openKodik, l.469): Kodik opens on that one part of the franchise.
     * card: TitleKept.key of the film; shikimori: the part's id; part: its place in the order (yani_part_index); urls / own: the
     * order's urls and the page's own Shikimori ids (yani_order_urls / yani_shikimori), which the neighbouring part is found by;
     * yani: reads YummyAnime (from the mirror).
     */
    record Only(String card, long shikimori, int part, List<String> urls, List<String> own, Yani.Fetch yani) {}

    private static volatile Only only;

    /** The film page's YummyAnime order (yani_order_urls, yani_shikimori): with urls, Kodik opens the whole franchise (mode MERGED). */
    record Order(List<String> urls, List<String> own) {}

    private static final Map<String, Order> ORDERS = new ConcurrentHashMap<>();
    private static final Map<String, KodikParts.Merged> MERGED = new ConcurrentHashMap<>();
    private static volatile Yani.Fetch yani;

    // The film page, once its YummyAnime rows came (card: TitleKept.key of the film); f reads YummyAnime (YaniScreen.read)
    static void order(String card, List<String> urls, List<String> own, Yani.Fetch f) {
        yani = f;
        ORDERS.put(card, new Order(urls, own));
    }

    // The film page sets it right before the picker opens on the part and clears it for every other way in.
    static void openOn(Only o) {
        only = o;
        if (o != null) HELD.forget(heldKey(o.card()));
    }

    private static boolean single(Only o, Home.Card card) {
        return o != null && o.card().equals(TitleKept.key(card)) && KodikParts.mode(false, !o.urls().isEmpty(), o.part(), o.shikimori()) == KodikParts.Mode.SINGLE;
    }

    // The part's own find is kept apart from the card's usual one
    private static String heldKey(String card) {
        Only o = only;
        return o != null && o.card().equals(card) ? card + "#" + o.shikimori() + "@" + o.part() : card;
    }

    @Override
    public void forget(Home.Card card) {
        HELD.forget(heldKey(TitleKept.key(card)));
    }

    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        String key = heldKey(TitleKept.key(card));
        TitleKept.Held<List<JSONObject>> h = HELD.take(key, this);
        if (h != null) {
            problem = h.problem();
            return h.data() == null ? new ArrayList<>() : rowsOf(h.data(), film, card, season, episode);
        }
        LAST.remove();
        List<Online.Row> rows = Online.replay(this, film, card, season, episode);
        HELD.keep(key, this, LAST.get(), problem);
        return rows;
    }

    private static List<Online.Row> rowsOf(List<JSONObject> items, Film film, Home.Card card, int season, int episode) {
        // episode 0 (an OVA kept there): Kodik's season is the one the season's episode 1 is placed in
        int first = episode == 0 && season > 0 ? 1 : episode;
        int[] at = single(only, card) ? new int[] {season, first} : placed(items, film, card, season, first);
        if (at == null) return new ArrayList<>();
        List<Online.Row> rows = first != episode ? KodikRows.zero(items, at[0], film.name()) : KodikRows.rows(items, at[0], at[1], film.name());
        IDS.putAll(KodikRows.idsOf(items, rows));
        return rows;
    }

    // pick: a title chosen from the list the search left (success(data[0])); null: search for it.
    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode, Online.Candidate pick) {
        problem = null;
        Online.leave(name(), null);
        LAST.remove();
        List<Online.Row> rows = new ArrayList<>();
        try {
            String token = token();
            if (token == null) {
                problem = KodikRows.NO_KEY;
                return rows;
            }
            Only o = only;
            if (pick == null && o != null && o.card().equals(TitleKept.key(card)) && o.shikimori() == 0) {
                return rows; // OVA with no Shikimori id: do not fall back to the parent show
            }
            boolean part = pick == null && single(o, card);
            if (part) { // l.15497: the one part's rows, else the neighbouring part, else the title search alone
                List<JSONObject> one = onePart(token, o);
                if (one != null) {
                    LAST.set(one);
                    return rowsOf(one, film, card, season, episode);
                }
            }
            Order order = pick == null && !part ? ORDERS.get(TitleKept.key(card)) : null;
            if (order != null && !order.urls().isEmpty()) { // l.15529: the franchise's parts as seasons (mergeParts)
                long[] ids = YaniOrder.shikimoriIds(order.urls(), order.own(), yani, 3000);
                long own = order.own().isEmpty() || !order.own().get(0).matches("\\d+") ? 0 : Long.parseLong(order.own().get(0));
                List<KodikParts.Fetched> parts = fetchParts(token, ids);
                SearchTitles.log("kodik: franchise " + java.util.Arrays.toString(ids) + ", own " + own);
                KodikParts.Merged mg = KodikParts.merge(parts, -1, KodikParts.preselectId(0, own), film.name());
                if (mg != null) {
                    MERGED.put(TitleKept.key(card), mg);
                    LAST.set(mg.items());
                    return rowsOf(mg.items(), film, card, season, episode);
                }
            }
            MERGED.remove(TitleKept.key(card));
            JSONObject media;
            if (pick != null) {
                media = (JSONObject) pick.data();
            } else {
                int year = 0;
                try {
                    year = Integer.parseInt(card.year().trim());
                } catch (RuntimeException e) {
                    // no year
                }
                // online_mod.js kodik: select_title is the Russian title, orig_titles every alternative title + the originals
                SearchTitles.Titles t = SearchTitles.of(card.type(), card.id(), film.name(), film.original());
                List<String> originals = t.originals();
                String imdb = film.imdb();
                // The Kinopoisk id first, as the plugin asks; the IMDb id when it names nothing (or no id was found).
                int kp = part ? 0 : KpId.resolve(card.type(), card.id(), film.name(), film.original(), year, imdb);
                String byId = part ? "" : KodikRows.byIdUrl(token, kp, imdb);
                JSONArray found = byId.isEmpty() ? new JSONArray() : results(byId);
                if (found.length() == 0 && kp > 0 && !imdb.isEmpty()) found = results(KodikRows.byImdbUrl(token, imdb));
                KodikRows.Pick got = KodikRows.pick(found, imdb, kp, originals, t.shown(), year);
                // the card's own Shikimori id names one title: its first result, before the title search (KodikRows.byShikimoriUrl)
                Order own = part ? null : ORDERS.get(TitleKept.key(card));
                String shiki = own == null || own.own().isEmpty() ? "" : KodikRows.byShikimoriUrl(token, own.own().get(0));
                if (got.media() == null && !got.similars() && !shiki.isEmpty()) {
                    JSONArray byShiki = results(shiki);
                    if (byShiki.length() > 0 && byShiki.optJSONObject(0) != null) got = new KodikRows.Pick(byShiki.optJSONObject(0), List.of());
                }
                if (!part && got.media() == null && !got.similars()) {
                    String word = KodikRows.longestWord(t.shown());
                    if (!word.isEmpty()) got = search(token, KodikRows.byTitlePartUrl(token, word), kp, imdb, originals, t.shown(), year);
                }
                if (got.media() == null && !got.similars()) {
                    JSONArray byTitle = results(KodikRows.byTitleUrl(token, t.shown()));
                    got = KodikRows.orAll(KodikRows.pick(byTitle, imdb, kp, originals, t.shown(), year), byTitle);
                }
                SearchTitles.log("kodik: searched \"" + t.shown() + "\" (kp " + kp + ", imdb " + imdb + "), " + (got.media() == null ? "none: " + (got.similars() ? "several candidates" : "no candidates")
                    : "picked \"" + got.media().optString("title") + "\" " + got.media().optInt("year") + " id " + got.media().optString("id")));
                if (got.media() == null) {
                    if (got.similars()) {
                        problem = KodikRows.NO_MATCH;
                        Online.leave(name(), new Online.Similars(KodikRows.candidates(got.left()), null));
                    }
                    return rows;
                }
                media = got.media();
            }
            String url = KodikRows.detailUrl(token, media);
            if (url.isEmpty()) return rows;
            List<JSONObject> its = KodikRows.ofTitle(results(url), media);
            LAST.set(its);
            rows = rowsOf(its, film, card, season, episode);
        } catch (IOException | JSONException e) {
            problem = problem != null ? problem : KodikRows.DOWN; // no log here: the url holds the token
            rows.clear();
        }
        if (pick != null) HELD.keepPicked(heldKey(TitleKept.key(card)), LAST.get(), problem);
        return rows;
    }

    // l.15497-15527: the part by its Shikimori id; Kodik has no such entry (a special inside a season): the next part of the order, where
    // it usually sits as episode 0, else the nearest before. null: neither has rows (the title search follows).
    private static List<JSONObject> onePart(String token, Only o) throws JSONException {
        JSONArray one = new JSONArray();
        try {
            one = results(KodikRows.detailUrl(token, new JSONObject().put("shikimori_id", o.shikimori())));
        } catch (IOException e) {
            // a failed read is no rows
        }
        if (one.length() > 0 && one.optJSONObject(0) != null) return KodikRows.ofTitle(one, one.optJSONObject(0));
        long[] ids = YaniOrder.shikimoriIds(o.urls(), o.own(), o.yani(), 3000);
        List<KodikParts.Fetched> all = fetchParts(token, ids);
        int at = KodikParts.neighbour(all, o.part(), ids.length);
        if (at < 0) return null;
        List<JSONObject> rows = all.get(at).results();
        return KodikRows.ofTitle(new JSONArray(rows), rows.get(0));
    }

    // kodik_api_search_parts (l.15114): every part's results by its Shikimori id, 4 at a time, 15 s in all (empty: none or failed)
    private static List<KodikParts.Fetched> fetchParts(String token, long[] ids) {
        List<KodikParts.Fetched> all = new ArrayList<>();
        List<java.util.concurrent.Future<KodikParts.Fetched>> asked = new ArrayList<>();
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
        for (long id : ids) {
            asked.add(pool.submit(() -> {
                if (id == 0) return new KodikParts.Fetched(0, List.of());
                try {
                    return new KodikParts.Fetched(id, KodikParts.list(results(KodikRows.detailUrl(token, new JSONObject().put("shikimori_id", id)))));
                } catch (IOException | JSONException e) {
                    return new KodikParts.Fetched(id, List.of());
                }
            }));
        }
        pool.shutdown();
        long end = System.currentTimeMillis() + 15000;
        for (java.util.concurrent.Future<KodikParts.Fetched> f : asked) {
            try {
                all.add(f.get(Math.max(0, end - System.currentTimeMillis()), java.util.concurrent.TimeUnit.MILLISECONDS));
            } catch (InterruptedException | java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
                all.add(new KodikParts.Fetched(0, List.of()));
            }
        }
        return all;
    }

    // Lampa's episode as this list numbers it (the plugin places every row: watch.hashOf, watch_info shiki and, merged, the part);
    // without the card's seasons or YummyAnime's parts, as asked (the plugin would ask the user). null: the list has no such episode.
    private record Placing(List<JSONObject> items, WatchPlace.Alt alt, KodikParts.Merged merged, WatchPlaceRow.Placed all) {}

    private static volatile Placing PLACING; // the last list placed

    private static int[] placed(List<JSONObject> items, Film film, Home.Card card, int season, int episode) {
        WatchPlaceStore.WatchCard wc = WatchPlaceStore.cardOf(card, film);
        WatchPlace.Alt alt = wc == null || season <= 0 ? null : alt(card, film);
        if (alt == null) return new int[] {season, episode};
        KodikParts.Merged mg = MERGED.get(TitleKept.key(card));
        KodikParts.Merged m = mg != null && mg.items() == items ? mg : null;
        Workerless.Show show = Workerless.SHOWS.get(card.id());
        // a playlist asks every episode of its list: the list is placed once, while the same list and alt are asked
        Placing last = PLACING;
        WatchPlaceRow.Placed all;
        if (last != null && last.items() == items && last.alt() == alt && last.merged() == m) {
            all = last.all();
        } else {
            Map<Integer, List<WatchPlaceRow.Elt>> by = new java.util.LinkedHashMap<>();
            for (String sid : KodikRows.seasonIds(items)) {
                if (!sid.matches("\\d+")) continue;
                int s = Integer.parseInt(sid);
                java.util.TreeSet<Integer> eps = new java.util.TreeSet<>();
                String shiki = "";
                for (JSONObject c : items) {
                    JSONObject cs = c.optJSONObject("seasons"), es = cs == null || cs.optJSONObject(sid) == null ? null : cs.optJSONObject(sid).optJSONObject("episodes");
                    if (es == null) continue;
                    if (shiki.isEmpty() && c.has("shikimori_id") && !c.isNull("shikimori_id")) shiki = c.optString("shikimori_id");
                    for (java.util.Iterator<String> it = es.keys(); it.hasNext(); ) {
                        String k = it.next();
                        if (k.matches("\\d+")) eps.add(Integer.parseInt(k));
                    }
                }
                WatchPlace.Part[] memo = {null};
                List<WatchPlaceRow.Elt> elts = new ArrayList<>();
                for (int e : eps) {
                    WatchPlaceRow.Elt el = new WatchPlaceRow.Elt(s, e);
                    el.src = shiki.isEmpty() ? "" : "shiki:" + shiki; // l.15753
                    if (m != null) el.part = () -> memo[0] != null ? memo[0] : (memo[0] = KodikParts.partOf(m, s, alt.ys));
                    elts.add(el);
                }
                by.put(s, elts);
            }
            all = WatchPlaceRow.placeAll(wc, KodikRows.NAME, by, alt, show != null && show.anime());
            PLACING = new Placing(items, alt, m, all);
        }
        int[] at = WatchPlaceRow.sourceOf(wc, all, new WatchPlace.Place(season, episode), alt);
        SearchTitles.log("kodik: S" + season + "E" + episode + " is " + (at == null ? "not listed" : "its S" + at[0] + "E" + at[1]) + (m != null ? " (parts merged)" : ""));
        return at;
    }

    // watch.alt (l.908): the card's other season lists, kept for the run: YummyAnime's TV parts (yummy) and TMDB's episode
    // groups, "Seasons" (g) and Absolute (a). null: none known. Alloha and Turbo place their lists by it too.
    private static final Map<String, WatchPlace.Alt> ALTS = new ConcurrentHashMap<>();

    // the card's alt if it was loaded already (no fetch): what a screen can show without asking
    static WatchPlace.Alt altKept(Home.Card card) {
        return ALTS.get(TitleKept.key(card));
    }

    static WatchPlace.Alt alt(Home.Card card, Film film) {
        String key = TitleKept.key(card);
        WatchPlace.Alt have = ALTS.get(key);
        if (have != null) return have;
        WatchPlace.Alt alt = yummy(card, film);
        if (alt == null) alt = new WatchPlace.Alt();
        WatchPlaceStore.WatchCard wc = WatchPlaceStore.cardOf(card, film);
        if (wc != null) {
            // the card's episode group list is asked once for both (groups, runs)
            try {
                JSONArray all = Workerless.tmdb("tv/" + card.id() + "/episode_groups", "").optJSONArray("results");
                String g = WatchPlaceStore.groupsPick(all), r = WatchPlaceStore.runsPick(wc.seasons(), all);
                alt.g = g == null ? null : WatchPlaceStore.groupsOf(wc.seasons(), Workerless.tmdb("tv/episode_group/" + g, ""));
                alt.a = r == null ? null : WatchPlaceStore.runsOf(Workerless.tmdb("tv/episode_group/" + r, ""));
                alt.aKnown = true;
            } catch (IOException | JSONException e) {
                // no groups: YummyAnime's parts alone
            }
        }
        if (alt.y == null && alt.g == null && alt.a == null) return null;
        SearchTitles.log("alt: YummyAnime " + java.util.Arrays.toString(alt.y) + " groups " + java.util.Arrays.toString(alt.g)
            + " absolute runs " + (alt.a == null ? 0 : alt.a.length));
        ALTS.put(key, alt);
        return alt;
    }

    // yummy (l.1053): YummyAnime's TV parts of the franchise in viewing order (episodes each, their Shikimori ids), by the Kinopoisk id,
    // else by the order's first page. null: not known (no reader yet, or YummyAnime has none).
    private static WatchPlace.Alt yummy(Home.Card card, Film film) {
        Yani.Fetch f = yani;
        if (f == null) return null;
        String key = TitleKept.key(card);
        try {
            int year = 0;
            try {
                year = Integer.parseInt(card.year().trim());
            } catch (RuntimeException e) {
                // no year
            }
            int kp = KpId.resolve(card.type(), card.id(), film.name(), film.original(), year, film.imdb());
            Order order = ORDERS.get(key);
            JSONObject first;
            if (kp > 0) {
                JSONArray list = new JSONObject(f.get(YaniOrder.kpUrl(kp))).optJSONArray("response");
                first = list == null ? null : list.optJSONObject(0);
            } else {
                first = order == null || order.urls().isEmpty() ? null : new JSONObject().put("anime_url", order.urls().get(0));
            }
            if (first == null) return null;
            JSONObject full = new JSONObject(f.get(WatchPlaceStore.yummyPath(first))).optJSONObject("response");
            List<WatchPlaceStore.YummyPart> parts = new ArrayList<>();
            for (JSONObject v : WatchPlaceStore.yummyTv(full, first)) {
                JSONObject part = new JSONObject(f.get(WatchPlaceStore.yummyPath(v))).optJSONObject("response");
                parts.add(part == null ? new WatchPlaceStore.YummyPart(0, "") : WatchPlaceStore.yummyPart(part));
            }
            WatchPlaceStore.Yummy y = WatchPlaceStore.yummyParts(parts);
            if (y.parts() == null) return null;
            WatchPlace.Alt alt = new WatchPlace.Alt();
            alt.y = y.parts();
            alt.ys = y.ids();
            return alt;
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    private static String token() {
        Keys k = keys;
        return k == null ? null : k.await();
    }

    private static KodikRows.Pick search(String token, String url, int kp, String imdb, List<String> originals, String title, int year)
        throws IOException, JSONException {
        if (url.isEmpty()) return new KodikRows.Pick(null, List.of());
        return KodikRows.pick(results(url), imdb, kp, originals, title, year);
    }

    // A search's "results"; 401/403 drops the cached token (once per run) and says so.
    private static JSONArray results(String url) throws IOException, JSONException {
        Net.Answer a = ask(url, null, null, null);
        if (a.code() == 401 || a.code() == 403) {
            if (keys != null) keys.invalidate();
            problem = Lang.f("Kodik refused its token (HTTP {code})", "code", String.valueOf(a.code()));
            throw new IOException("HTTP " + a.code());
        }
        if (a.code() >= 400) throw new IOException("HTTP " + a.code());
        JSONArray r = new JSONObject(a.body()).optJSONArray("results");
        return r == null ? new JSONArray() : r;
    }

    private static Net.Answer ask(String url, String origin, String referer, String post) throws IOException {
        HttpURLConnection c = Net.open(url, 15000);
        c.setRequestProperty("User-Agent", UA);
        if (origin != null) { // what the plugin's requests to the player carry
            c.setRequestProperty("Origin", origin);
            c.setRequestProperty("Referer", referer);
        }
        return Net.send(c, post == null ? null : post.getBytes(StandardCharsets.UTF_8), "application/x-www-form-urlencoded; charset=UTF-8");
    }

    @Override
    public String problem() {
        return problem == null ? null : Lang.t(problem); // set in English, shown in the interface language
    }

    @Override
    public List<Online.Track> qualities(Online.Row row) {
        List<Online.Track> k = KEPT.get(row.url());
        return k == null ? List.of() : k;
    }

    // getStream(): the player page, its script's links path, then the links; the best one.
    @Override
    public String link(Online.Row row) {
        problem = null;
        try {
            String url = KodikRows.https(row.url()), origin = KodikRows.origin(row.url());
            if (!KodikRows.trusted(url)) return fail();
            String html = ask(url, null, null, null).body();
            KodikRows.Page page = KodikRows.page(html);
            if (page == null) return fail();
            String player = origin + page.playerPath();
            if (!KodikRows.trusted(player)) return fail();
            if (!player.equals(lastPlayer)) {
                String path = KodikRows.linksPath(ask(player, null, null, null).body());
                if (path == null) return fail();
                if (!KodikRows.trusted(origin + path)) return fail();
                lastInfo = origin + path;
                lastPlayer = player;
            }
            Net.Answer a = ask(lastInfo, origin, url, page.post());
            if (a.code() >= 400) return fail();
            List<Online.Track> qs = new ArrayList<>();
            for (Online.Track t : KodikRows.qualities(new JSONObject(a.body()).optJSONObject("links"))) {
                qs.add(new Online.Track(t.label(), KodikRows.hls(t.url())));
            }
            if (qs.isEmpty()) return fail();
            KEPT.clear();
            KEPT.put(row.url(), qs);
            return qs.get(0).url();
        } catch (IOException | JSONException e) {
            return fail();
        }
    }

    private static String fail() {
        problem = KodikRows.NO_LINK;
        return null;
    }
}
