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
    // The player script and the links path last seen (the plugin's last_player/last_info).
    private static volatile String lastPlayer = "", lastInfo = "";
    // Each row's qualities (by the row's url), for the player's menu; one search's rows replace the last.
    private static final Map<String, List<Online.Track>> KEPT = new ConcurrentHashMap<>();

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
    // The skip marks' anime ids of the rows made lately (by the row's link), for anime(); bounded.
    private static final Map<String, OnlineSkips.Ids> IDS = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, OnlineSkips.Ids> e) {
            return size() > 600;
        }
    });

    // animeSkip.prepare / skipOf: {shikimori: el.shikimori, mal: el.malId, voice: el.kodik_voice} of the Kodik element
    @Override
    public OnlineSkips.Ids anime(Online.Row row) {
        return IDS.get(row.url());
    }

    private static final Map<String, KodikParts.Merged> MERGED = new ConcurrentHashMap<>();
    private static final java.util.concurrent.atomic.AtomicReference<Online.Part> OPENED = new java.util.concurrent.atomic.AtomicReference<>(); // the part last asked for

    private static boolean single(Online.Part o, Home.Card card) {
        return o != null && o.card().equals(TitleKept.key(card)) && KodikParts.mode(false, !o.urls().isEmpty(), o.part(), o.shikimori()) == KodikParts.Mode.SINGLE;
    }

    // The part's own find is kept apart from the card's usual one
    private static String heldKey(String card) {
        Online.Part o = Online.part();
        return o != null && o.card().equals(card) ? card + "#" + o.shikimori() + "@" + o.part() : card;
    }

    @Override
    public void forget(Home.Card card) {
        HELD.forget(heldKey(TitleKept.key(card)));
    }

    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        String key = heldKey(TitleKept.key(card));
        Online.Part o = Online.part();
        if (o != null && OPENED.getAndSet(o) != o) HELD.forget(heldKey(o.card())); // opened anew: searched anew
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
        int[] at = single(Online.part(), card) ? new int[] {season, first} : placed(items, film, card, season, first);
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
            Online.Part o = Online.part();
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
            WatchAlt.Order order = pick == null && !part ? WatchAlt.order(TitleKept.key(card)) : null;
            if (order != null && !order.urls().isEmpty()) { // l.15529: the franchise's parts as seasons (mergeParts)
                long[] ids = YaniOrder.shikimoriIds(order.urls(), order.own(), WatchAlt.yani, 3000);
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
                WatchAlt.Order own = part ? null : WatchAlt.order(TitleKept.key(card));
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
    private static List<JSONObject> onePart(String token, Online.Part o) throws JSONException {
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
        WatchPlace.Alt alt = wc == null || season <= 0 ? null : WatchAlt.alt(card, film);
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

    private static String token() {
        PluginKeys.Loader k = PluginKeys.kodik;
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
            PluginKeys.Loader keys = PluginKeys.kodik;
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
