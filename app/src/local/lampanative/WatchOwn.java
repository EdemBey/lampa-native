package local.lampanative;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Placing a plugin's own list of episodes as the watch does (online_mod.js watch.hashOf and narutobased's watch_info): the
 * app's WatchPlace stays here, and Naruto Based's per-MAL-entry parts and arm lookup are done here on the list its plugin hands
 * over. No android.* here.
 */
final class WatchOwn {
    private WatchOwn() {}

    // narutobased watch.arms: kept for the run (the plugin stores them for 7 days); a failed lookup is asked again after its 10 minutes.
    private static final LinkedHashMap<String, WatchPlace.Arm> ARMS = new LinkedHashMap<>();

    // For the host tests: arm's answers given instead of asking arm.haglund.dev.
    static synchronized void rememberArm(String mal, WatchPlace.Arm a) {
        WatchPlaceStore.armPut(ARMS, mal, a);
    }

    static synchronized void forgetArms() {
        ARMS.clear();
        placing = null;
    }

    // What the last series placed was: a playlist asks every episode of it. One slot, as the built-in had.
    private record Placing(List<Plugin.Own> list, WatchPlaceStore.WatchCard card, int seasons, WatchPlaceRow.Placed all) {}

    private static Placing placing;

    // The built-in's NarutoBased.placed: {site season, site episode}; null: the site has no such episode. A card the app's
    // Workerless hasn't loaded yet is asked as the caller gave it.
    static synchronized int[] place(Home.Card card, Film film, int season, int episode, List<Plugin.Own> list) {
        WatchPlaceStore.WatchCard wc = WatchPlaceStore.cardOf(card, film);
        return wc == null ? new int[] {season, episode} : place(wc, "Naruto Based", season, episode, list);
    }

    // For the host tests (WatchOwnTest): the card as WatchPlaceStore gives it.
    static synchronized int[] place(WatchPlaceStore.WatchCard wc, String balancer, int season, int episode, List<Plugin.Own> list) {
        Placing p = placing;
        if (p == null || p.list() != list || !p.card().equals(wc)) p = null;
        Map<Integer, List<WatchPlaceRow.Elt>> by = p == null ? bySeason(list) : null;
        if (by != null) {
            List<WatchPlace.PartEntry> parts = new ArrayList<>();
            for (List<WatchPlaceRow.Elt> l : by.values()) for (WatchPlaceRow.Elt e : l) if (e.part != null) parts.addAll(e.part.get().all());
            boolean known = arm(wc, parts);
            p = new Placing(list, wc, by.size(), WatchPlaceRow.placeAll(wc, balancer, by, null, true,
                WatchPlaceStore.armLookup(new LinkedHashMap<>(ARMS), System.currentTimeMillis())));
            placing = known ? p : null; // a failed lookup is asked again after its 10 minutes
        }
        int[] at = siteOf(wc, p.all(), p.seasons(), season, episode);
        SearchTitles.log("naruto based: S" + season + "E" + episode + " is " + (at == null ? "not listed" : "its S" + at[0] + "E" + at[1]));
        return at;
    }

    // Built-in Kodik.placed: the list with each entry's own id (src), the card's other season lists (WatchAlt.alt) and, for a
    // merged franchise, the part each season is (WatchPlace.kodikPart over the plugin's seasons and rows).
    private record KodikPlacing(List<Plugin.Own> list, WatchPlaceStore.WatchCard card, WatchPlace.Alt alt, List<Plugin.PartSeason> seasons,
                                List<Plugin.PartRow> rows, WatchPlaceRow.Placed all) {}

    private static KodikPlacing kodikPlacing;

    // Not under the lock: WatchAlt.alt reads YummyAnime and TMDB the first time, and Naruto Based places at the same moment.
    static int[] placeKodik(Home.Card card, Film film, int season, int episode, List<Plugin.Own> list, String balancer,
                            List<Plugin.PartSeason> seasons, List<Plugin.PartRow> rows) {
        WatchPlaceStore.WatchCard wc = WatchPlaceStore.cardOf(card, film);
        WatchPlace.Alt alt = wc == null || season <= 0 ? null : WatchAlt.alt(card, film);
        if (alt == null) return new int[] {season, episode};
        Workerless.Show show = Workerless.SHOWS.get(card.id());
        return placeKodik(wc, alt, show != null && show.anime(), season, episode, list, balancer, seasons, rows);
    }

    private static synchronized int[] placeKodik(WatchPlaceStore.WatchCard wc, WatchPlace.Alt alt, boolean anime, int season, int episode,
                                                 List<Plugin.Own> list, String balancer, List<Plugin.PartSeason> seasons, List<Plugin.PartRow> rows) {
        List<Plugin.PartSeason> psrc = seasons == null ? List.of() : seasons;
        List<Plugin.PartRow> rsrc = rows == null ? List.of() : rows;
        KodikPlacing p = kodikPlacing;
        boolean sameMeta = p != null && ((p.seasons() == psrc && p.rows() == rsrc) || psrc.isEmpty() && rsrc.isEmpty() && p.seasons().isEmpty() && p.rows().isEmpty());
        if (p == null || p.list() != list || !p.card().equals(wc) || p.alt() != alt || !sameMeta) {
            Map<Integer, List<WatchPlaceRow.Elt>> by = new LinkedHashMap<>();
            for (Plugin.Own o : list) {
                List<WatchPlaceRow.Elt> l = by.get(o.season());
                if (l == null) {
                    l = new ArrayList<>();
                    by.put(o.season(), l);
                }
                String num = o.number() == null ? "" : o.number();
                if (!o.listed() || !num.matches("\\d+")) continue;
                WatchPlaceRow.Elt el = new WatchPlaceRow.Elt(o.season(), lead(num));
                el.src = o.src() == null ? "" : o.src();
                l.add(el);
            }
            if (!psrc.isEmpty()) {
                List<WatchPlace.PartSeason> ps = new ArrayList<>();
                for (Plugin.PartSeason s : psrc) ps.add(new WatchPlace.PartSeason(s.id(), s.single(), s.kodikKey()));
                List<WatchPlace.PartRow> pr = new ArrayList<>();
                for (Plugin.PartRow r : rsrc) {
                    Map<Integer, java.util.Set<String>> eps = new LinkedHashMap<>();
                    if (r.episodes() != null) for (Map.Entry<Integer, List<String>> e : r.episodes().entrySet()) {
                        eps.put(e.getKey(), new java.util.LinkedHashSet<>(e.getValue() == null ? List.of() : e.getValue()));
                    }
                    pr.add(new WatchPlace.PartRow(r.shiki() == null ? "" : r.shiki(), eps));
                }
                Map<Integer, WatchPlace.Part> parts = new java.util.HashMap<>();
                for (List<WatchPlaceRow.Elt> l : by.values()) for (WatchPlaceRow.Elt el : l) {
                    WatchPlace.Part part = parts.get(el.season);
                    if (part == null) {
                        part = WatchPlace.kodikPart(ps, pr, alt.ys, el.season);
                        parts.put(el.season, part);
                    }
                    final WatchPlace.Part fp = part;
                    el.part = () -> fp;
                }
            }
            WatchPlaceRow.Placed all = WatchPlaceRow.placeAll(wc, balancer, by, alt, anime);
            p = new KodikPlacing(list, wc, alt, psrc, rsrc, all);
            kodikPlacing = p;
        }
        int[] at = WatchPlaceRow.sourceOf(wc, p.all(), new WatchPlace.Place(season, episode), alt);
        SearchTitles.log("kodik: S" + season + "E" + episode + " is " + (at == null ? "not listed" : "its S" + at[0] + "E" + at[1]) + (psrc.isEmpty() ? "" : " (parts merged)"));
        return at;
    }

    // The plugin's Own list as NarutoBasedRows.elements made its watch elements: a season key for every listed season,
    // each playable episode an Elt with its shikimori / naruto-based src and its MAL entry's part (nbParts over the whole list).
    private static Map<Integer, List<WatchPlaceRow.Elt>> bySeason(List<Plugin.Own> list) {
        List<WatchPlace.NbEpisode> ordered = new ArrayList<>();
        for (Plugin.Own o : list) ordered.add(new WatchPlace.NbEpisode(o.entry() == null ? "" : o.entry(), o.number() == null ? "" : o.number()));
        Map<String, WatchPlace.Part> parts = WatchPlace.nbParts(ordered);
        Map<Integer, List<WatchPlaceRow.Elt>> by = new LinkedHashMap<>();
        for (Plugin.Own o : list) {
            List<WatchPlaceRow.Elt> l = by.get(o.season());
            if (l == null) {
                l = new ArrayList<>();
                by.put(o.season(), l);
            }
            String num = o.number() == null ? "" : o.number();
            if (!o.listed() || !num.matches("\\d+")) continue;
            WatchPlaceRow.Elt el = new WatchPlaceRow.Elt(o.season(), lead(num));
            el.src = o.src() == null ? "" : o.src();
            WatchPlace.Part part = parts.get(o.entry() == null ? "" : o.entry());
            if (part != null) el.part = () -> part;
            l.add(el);
        }
        return by;
    }

    // Lampa's episode as NarutoBasedRows.siteOf reads it: the placed row, else the site's own numbers while they can be
    // TMDB's; null: the site has no such episode. Copied from NarutoBasedRows when it moved into its plugin.
    private static int[] siteOf(WatchPlaceStore.WatchCard card, WatchPlaceRow.Placed all, int siteSeasons, int season, int episode) {
        int[] own = {season, episode};
        if (card == null) return own;
        int[] at = WatchPlaceRow.sourceOf(card, all, new WatchPlace.Place(season, episode), null);
        if (at != null) return at;
        if (all.placed.values().stream().anyMatch(x -> Arrays.equals(x, own))) return null;
        Map<Integer, Integer> counts = WatchPlaceStore.counts(card);
        boolean alike = siteSeasons == counts.size();
        if (all.foreign(season)) return null;
        if (alike && all.last(season) == counts.getOrDefault(season, 0)) return own;
        if (siteSeasons > 1 && all.elsewhere(season)) return null;
        return season == 1 || alike ? own : null;
    }

    private static int lead(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*[+-]?\\d+").matcher(s);
        return m.find() ? (int) Math.min(Long.parseLong(m.group().trim()), Integer.MAX_VALUE) : 0;
    }

    // watch.arm(): the TMDB season of every MAL entry not answered yet, all at once, 5 s in all; false: a lookup failed.
    private static boolean arm(WatchPlaceStore.WatchCard card, List<WatchPlace.PartEntry> parts) {
        List<String> ids = WatchPlaceStore.armTodo(card, parts, ARMS, java.util.Set.of(), System.currentTimeMillis());
        if (!ids.isEmpty()) {
            ExecutorService pool = Executors.newFixedThreadPool(ids.size());
            List<Future<WatchPlace.Arm>> asked = new ArrayList<>();
            for (String id : ids) {
                asked.add(pool.submit(() -> {
                    try {
                        String text = get(WatchPlaceStore.armUrl(id), 5000).trim(); // null: an id arm has not, not a failure
                        return WatchPlaceStore.armFound("null".equals(text) ? null : new JSONObject(text), System.currentTimeMillis());
                    } catch (IOException | JSONException e) {
                        return WatchPlaceStore.armFailed(System.currentTimeMillis());
                    }
                }));
            }
            pool.shutdown();
            long end = System.currentTimeMillis() + 5000;
            for (int i = 0; i < ids.size(); i++) {
                WatchPlace.Arm a;
                try {
                    a = asked.get(i).get(Math.max(0, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) { // the playlist dropped this item: nothing is known of the lookup
                    Thread.currentThread().interrupt();
                    pool.shutdownNow();
                    return false;
                } catch (ExecutionException | TimeoutException e) {
                    asked.get(i).cancel(true);
                    a = WatchPlaceStore.armFailed(System.currentTimeMillis());
                }
                WatchPlaceStore.armPut(ARMS, ids.get(i), a);
            }
            WatchPlaceStore.armTrim(ARMS);
        }
        for (WatchPlace.PartEntry c : parts) {
            WatchPlace.Arm a = ARMS.get("m" + c.shiki);
            if (a == null || a.e() && !a.u()) return false;
        }
        return true;
    }

    private static String get(String url, int timeout) throws IOException {
        HttpURLConnection c = Net.open(url, timeout);
        Net.Answer a = Net.send(c, null, null);
        if (a.code() >= 400) throw new IOException("HTTP " + a.code());
        return a.body();
    }
}
