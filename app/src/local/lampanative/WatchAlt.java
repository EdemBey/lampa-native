package local.lampanative;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What the app knows of a card beside TMDB's own seasons, for placing any source's list (online_mod.js watch.alt) and for a source
 * that opens a franchise by its parts: the film page's YummyAnime order, and the card's other season lists. No source's own: Alloha,
 * Turbo and the plugins' Title.place read them too. No android.* here.
 */
final class WatchAlt {
    private WatchAlt() {}

    /** The film page's YummyAnime order (yani_order_urls, yani_shikimori): with urls, Kodik opens the whole franchise (mode MERGED). */
    record Order(List<String> urls, List<String> own) {}

    private static final Map<String, Order> ORDERS = new ConcurrentHashMap<>();
    static volatile Yani.Fetch yani; // reads YummyAnime (YaniScreen.read): the one the last order came with

    // The film page, once its YummyAnime rows came (card: TitleKept.key of the film); f reads YummyAnime (YaniScreen.read)
    static void order(String card, List<String> urls, List<String> own, Yani.Fetch f) {
        yani = f;
        ORDERS.put(card, new Order(urls, own));
    }

    // null: the film page told none
    static Order order(String card) {
        return ORDERS.get(card);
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
}
