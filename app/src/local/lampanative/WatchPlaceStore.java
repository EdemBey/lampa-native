package local.lampanative;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * What the plugin's watch-stores block keeps and fetches (lines 773-1195), as the pure parts: the card's season counts and
 * Lampa's split of a single season, arm's answers and their expiry, the other sources' lists parsed from the answers
 * (YummyAnime, TMDB's episode groups), the user's answers (merge, save). The requests themselves are the host's.
 */
final class WatchPlaceStore {
    private WatchPlaceStore() {}

    record TmdbSeason(int number, int episodes) {}

    /**
     * The card as the watch needs it: id = watch.id(card) ("tmdb_5"), series = it has original_name, number_of_seasons or seasons
     * (else a movie), splits = Lampa's air-date split of its single season ({season: episodes}) as kept, null when not known yet.
     */
    record WatchCard(String id, int tmdbId, String originalTitle, boolean series, int numberOfSeasons, List<TmdbSeason> seasons,
                     Map<Integer, Integer> splits) {
        // watch.id (line 400): the card's source, cub counting as tmdb
        static String idOf(String source, int id) {
            return (source != null && !source.isEmpty() && !source.equals("cub") ? source : "tmdb") + "_" + id;
        }

        boolean tmdb() {
            return id.startsWith("tmdb_");
        }

        // Lampa.Utils.countSeasons as the plugin's tests mock it: the seasons with episodes, capped by number_of_seasons
        int countSeasons() {
            int n = 0;
            for (TmdbSeason s : seasons) if (s.episodes() > 0) n++;
            return numberOfSeasons > 0 ? Math.min(n, numberOfSeasons) : n;
        }
    }

    // The film page's series as the watch reads it: TMDB's own seasons, its only season's split as Lampa shows it (the film's
    // seasons are then the split's parts); null until Workerless.card opened it in this run (or with a worker).
    static WatchCard cardOf(Home.Card c, Film f) {
        Workerless.Show s = c == null || !"tv".equals(c.type()) ? null : Workerless.SHOWS.get(c.id());
        if (s == null) return null;
        List<TmdbSeason> seasons = new ArrayList<>();
        Map<Integer, Integer> splits = null;
        if (s.split() != null) {
            seasons.add(new TmdbSeason(1, s.split().stream().mapToInt(Integer::intValue).sum()));
            splits = splitCounts(s.split());
        } else {
            for (Film.Season x : f.episodes()) seasons.add(new TmdbSeason(x.number(), x.episodes()));
        }
        return new WatchCard(WatchCard.idOf("tmdb", c.id()), c.id(), Timeline.original(f), true, seasons.size(), seasons, splits);
    }

    // splitOf (783): the split of a single TMDB season, only while TMDB still has the one season
    static Map<Integer, Integer> splitOf(WatchCard card) {
        return card != null && card.countSeasons() == 1 ? card.splits() : null;
    }

    // isSplit (791): Lampa shows the card's single TMDB season as several of its own
    static boolean isSplit(WatchCard card) {
        Map<Integer, Integer> split = splitOf(card);
        return split != null && split.size() >= 2;
    }

    // counts (818): TMDB season number -> episode count (Lampa's split when it has one)
    static Map<Integer, Integer> counts(WatchCard card) {
        Map<Integer, Integer> out = new TreeMap<>();
        if (isSplit(card)) {
            out.putAll(splitOf(card));
            return out;
        }
        for (TmdbSeason s : card.seasons()) if (s.number() > 0 && s.episodes() > 0) out.put(s.number(), s.episodes());
        return out;
    }

    // tmdbOf (834): Lampa's episode as TMDB numbers it: a single season Lampa splits by air date is counted back
    static WatchPlace.Place tmdbOf(WatchCard card, int season, int episode) {
        Map<Integer, Integer> split = splitOf(card);
        if (!isSplit(card)) return new WatchPlace.Place(season, episode);
        int n = episode;
        for (int s = 1; s < season; s++) n += split.getOrDefault(s, 0);
        return new WatchPlace.Place(1, n);
    }

    // lampaOf (842): and back: TMDB's numbers as Lampa's episode (the last part keeps the overflow of a running season)
    static WatchPlace.Place lampaOf(WatchCard card, int season, int number) {
        Map<Integer, Integer> split = splitOf(card);
        if (!isSplit(card) || season != 1) return new WatchPlace.Place(season, number);
        int last = split.size();
        int n = number;
        int s;
        for (s = 1; s < last && n > split.getOrDefault(s, 0); s++) n -= split.getOrDefault(s, 0);
        return new WatchPlace.Place(s, n);
    }

    // prefetch's last step (795-812): the episode counts of Lampa's parts, by part number, as the split is kept
    static Map<Integer, Integer> splitCounts(List<Integer> partSizes) {
        Map<Integer, Integer> out = new TreeMap<>();
        for (int i = 0; i < partSizes.size(); i++) out.put(i + 1, partSizes.get(i));
        return out;
    }

    // armOf (853): an answer lives 7 days, a failed or unmapped lookup is asked again after 10 min; null: ask
    static WatchPlace.Arm armOf(Map<String, WatchPlace.Arm> arms, String mal, long now) {
        WatchPlace.Arm a = arms.get("m" + mal); // 'm' keeps the insertion order that numeric keys would lose
        return a != null && now - a.t() < (a.e() ? 600000L : 604800000L) ? a : null;
    }

    static Function<String, WatchPlace.Arm> armLookup(Map<String, WatchPlace.Arm> arms, long now) {
        return mal -> armOf(arms, mal, now);
    }

    // arm (861): the MAL ids still to ask: not answered, not being asked, once each; only a TMDB card is asked
    static List<String> armTodo(WatchCard card, List<WatchPlace.PartEntry> all, Map<String, WatchPlace.Arm> arms, java.util.Set<String> waiting, long now) {
        List<String> out = new ArrayList<>();
        if (!card.tmdb()) return out;
        for (WatchPlace.PartEntry c : all) {
            if (armOf(arms, c.shiki, now) == null && !waiting.contains(c.shiki) && !out.contains(c.shiki)) out.add(c.shiki);
        }
        return out;
    }

    // arm's request (890) and what it makes of the answer (890-897): no TMDB mapping is asked again soon, but is not a failure (u)
    static String armUrl(String mal) {
        return "https://arm.haglund.dev/api/v2/ids?source=myanimelist&id=" + Url.enc(mal);
    }

    static WatchPlace.Arm armFound(JSONObject ids, long now) {
        int d = ids == null ? 0 : ids.optInt("themoviedb", 0);
        return d != 0 ? new WatchPlace.Arm(now, d, ids.optInt("themoviedb-season", 0), false, false) : new WatchPlace.Arm(now, 0, 0, true, true);
    }

    static WatchPlace.Arm armFailed(long now) {
        return new WatchPlace.Arm(now, 0, 0, true, false);
    }

    // done (873-889): the newest answer goes last; once all are in, the oldest past 500 go
    static void armPut(LinkedHashMap<String, WatchPlace.Arm> arms, String mal, WatchPlace.Arm entry) {
        arms.remove("m" + mal);
        arms.put("m" + mal, entry);
    }

    static void armTrim(LinkedHashMap<String, WatchPlace.Arm> arms) {
        Iterator<String> it = arms.keySet().iterator();
        for (int drop = arms.size() - 500; drop > 0 && it.hasNext(); drop--) {
            it.next();
            it.remove();
        }
    }

    // alt (907-915): refetched after 12 h (a running season grows), or once the Kinopoisk id turns up; kp: the card's Kinopoisk id (0 none),
    // urls: the card carries YummyAnime's order urls; a card whose YummyAnime parts were not found yet but now can be: asked again after 10 min
    static boolean altFresh(WatchPlace.Alt have, long now, int kp, boolean urls) {
        return have != null && now - have.t < 43200000L && (have.k != 0 || kp == 0) && have.aKnown
            && (have.y != null || kp != 0 || !urls || now - have.t < 600000L);
    }

    // settle (920-940): did the refetch bring other lists than were known (then the rows of the card are placed again)
    static boolean altChanged(WatchPlace.Alt have, WatchPlace.Alt out) {
        return have == null || !(Arrays.equals(have.y, out.y) && java.util.Objects.equals(have.ys, out.ys) && Arrays.equals(have.g, out.g)
            && Arrays.deepEquals(have.a, out.a));
    }

    // groups (966-976): the one TMDB episode group of type 6 ("Seasons") to fetch; a title with several gets none
    static String groupsPick(JSONArray all) {
        String id = null;
        int n = 0;
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject g = all.optJSONObject(i);
            if (g != null && g.optInt("type") == 6) {
                n++;
                id = g.optString("id");
            }
        }
        return n == 1 ? id : null;
    }

    // groups (977-1013): episode counts of the groups when they are whole runs of TMDB's regular episodes in order; anything else is null (0)
    static int[] groupsOf(List<TmdbSeason> cardSeasons, JSONObject full) {
        Map<Integer, Integer> before = new TreeMap<>();
        int sum = 0;
        List<TmdbSeason> sorted = new ArrayList<>(cardSeasons);
        sorted.sort(Comparator.comparingInt(TmdbSeason::number));
        for (TmdbSeason s : sorted) {
            if (!(s.number() > 0)) continue;
            before.put(s.number(), sum);
            sum += s.episodes();
        }
        List<int[]> runs = new ArrayList<>();
        JSONArray groups = full == null ? null : full.optJSONArray("groups");
        boolean whole = true;
        for (int gi = 0; groups != null && gi < groups.length() && whole; gi++) {
            JSONObject g = groups.optJSONObject(gi);
            JSONArray eps = g == null ? null : g.optJSONArray("episodes");
            int[] abs = new int[eps == null ? 0 : eps.length()];
            for (int i = 0; i < abs.length; i++) {
                JSONObject e = eps.optJSONObject(i);
                int sn = e == null ? 0 : e.optInt("season_number");
                abs[i] = sn > 0 && before.containsKey(sn) ? before.get(sn) + e.optInt("episode_number") : 0;
            }
            Arrays.sort(abs);
            int last = abs.length == 0 ? 0 : abs[abs.length - 1];
            // specials only: not a season
            if (last == 0) continue;
            runs.add(new int[] {abs[0], abs.length});
            boolean ok = abs[0] > 0 && last - abs[0] == abs.length - 1;
            for (int i = 1; ok && i < abs.length; i++) ok = abs[i] != abs[i - 1];
            whole = ok;
        }
        runs.sort(Comparator.comparingInt(r -> r[0]));
        int next = 1;
        whole = whole && !runs.isEmpty();
        for (int[] r : runs) {
            if (!whole) break;
            whole = r[0] == next;
            next += r[1];
        }
        if (!whole) return null;
        return runs.stream().mapToInt(r -> r[1]).toArray();
    }

    // runs (1016-1022): the TMDB Absolute group (type 2) to fetch: the smallest; a card with one TMDB season has nothing to renumber
    static String runsPick(List<TmdbSeason> cardSeasons, JSONArray all) {
        int real = 0;
        for (TmdbSeason s : cardSeasons) if (s.number() > 0 && s.episodes() > 0) real++;
        if (real < 2) return null;
        String id = null;
        double best = Double.MAX_VALUE;
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject g = all.optJSONObject(i);
            if (g == null || g.optInt("type") != 2) continue;
            double c = g.optInt("episode_count") > 0 ? g.optInt("episode_count") : Double.POSITIVE_INFINITY;
            if (id == null || c < best) {
                id = g.optString("id");
                best = c;
            }
        }
        return id;
    }

    // runs (1023-1050): the group as runs [n, season, firstEp, len]: n is the 1-based position in the group, not the raw order;
    // the specials (season 0) are left out; null: no runs
    static int[][] runsOf(JSONObject full) {
        List<JSONObject> eps = new ArrayList<>();
        JSONArray groups = full == null ? null : full.optJSONArray("groups");
        for (int gi = 0; groups != null && gi < groups.length(); gi++) {
            JSONObject g = groups.optJSONObject(gi);
            JSONArray list = g == null ? null : g.optJSONArray("episodes");
            for (int i = 0; list != null && i < list.length(); i++) {
                JSONObject e = list.optJSONObject(i);
                if (e != null && e.optInt("season_number") > 0 && e.optInt("episode_number") > 0) eps.add(e);
            }
        }
        // a stable sort keeps equal orders in the order TMDB gave them
        eps.sort(Comparator.comparingInt(e -> e.optInt("order")));
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < eps.size(); i++) {
            JSONObject e = eps.get(i);
            int[] last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && last[1] == e.optInt("season_number") && last[2] + last[3] == e.optInt("episode_number")) last[3]++;
            else out.add(new int[] {i + 1, e.optInt("season_number"), e.optInt("episode_number"), 1});
        }
        return out.isEmpty() ? null : out.toArray(new int[0][]);
    }

    /** A YummyAnime TV part as yummy reads it (line 1053): its episodes (0: an announced part) and its shikimori (else MAL) id. */
    record YummyPart(int episodes, String shiki) {}

    // yummy's walk (1061-1066): the TV parts of the viewing order, the first page itself when the order lists none.
    // The owner's call (2026-12-07), not in the plugin: a page that is not TV itself (an ONA, OVA or special with its own TMDB card,
    // Squishy! Black Clover) is its one part; the franchise's TV parts are another show's seasons and placed it on Black Clover TV.
    static List<JSONObject> yummyTv(JSONObject full, JSONObject first) {
        List<JSONObject> tv = new ArrayList<>();
        JSONObject own = full == null ? null : full.optJSONObject("type");
        if (own != null && !own.optString("alias").isEmpty() && !"tv".equals(own.optString("alias"))) return new ArrayList<>(List.of(first));
        JSONArray order = full == null ? null : full.optJSONArray("viewing_order");
        for (int i = 0; order != null && i < order.length(); i++) {
            JSONObject v = order.optJSONObject(i);
            JSONObject type = v == null ? null : v.optJSONObject("type");
            if (type != null && "tv".equals(type.optString("alias"))) tv.add(v);
        }
        if (tv.isEmpty()) tv.add(first);
        return tv;
    }

    // yummy's `one` url (1058): the page of a part by anime_url, else anime_id
    static String yummyPath(JSONObject v) {
        String u = v.optString("anime_url", "");
        return "/anime/" + (u.isEmpty() ? v.optString("anime_id") : u) + "?need_videos=false";
    }

    // yummy's part (1070-1075): an announced part (aired: 0) is not a season yet
    static YummyPart yummyPart(JSONObject part) {
        JSONObject eps = part.optJSONObject("episodes");
        int n = 0;
        if (eps != null && !(eps.has("aired") && eps.optInt("aired") == 0 && !eps.isNull("aired"))) {
            n = eps.optInt("aired") != 0 ? eps.optInt("aired") : eps.optInt("count");
        }
        JSONObject ids = part.optJSONObject("remote_ids");
        String id = ids == null ? "" : ids.optInt("shikimori_id") != 0 ? String.valueOf(ids.optInt("shikimori_id"))
            : ids.optInt("myanimelist_id") != 0 ? String.valueOf(ids.optInt("myanimelist_id")) : "";
        return new YummyPart(n, id);
    }

    /** What yummy hands back: the parts' episodes (null = the plugin's 0) and the ids of the parts kept. */
    record Yummy(int[] parts, List<String> ids) {}

    // yummy's end (1076-1078): announced parts at the end are cut; a hole inside means no list
    static Yummy yummyParts(List<YummyPart> all) {
        int len = all.size();
        while (len > 0 && all.get(len - 1).episodes() == 0) len--;
        int[] parts = new int[len];
        boolean full = len > 0;
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < len; i++) {
            parts[i] = all.get(i).episodes();
            full &= parts[i] != 0;
            ids.add(all.get(i).shiki());
        }
        return new Yummy(full ? parts : null, ids);
    }

    // stands (1102): answers hold canonical numbers: they stand while the seasons known then are the same (the last may grow)
    static boolean stands(int[] c, Map<Integer, Integer> counts) {
        for (int i = 0; i < c.length; i++) {
            Integer now = counts.get(i + 1);
            if (i < c.length - 1 ? now == null || now != c[i] : !(now != null && now >= c[i])) return false;
        }
        return true;
    }

    // The answers of one title as the store keeps them (map, line 1098), read for WatchPlace.place; t and c are bookkeeping
    static WatchPlace.Answers answersOf(JSONObject stored) {
        WatchPlace.Answers a = new WatchPlace.Answers();
        if (stored == null) return a;
        for (Iterator<String> it = stored.keys(); it.hasNext(); ) {
            String k = it.next();
            Object v = stored.opt(k);
            if (k.equals("t")) continue;
            if (k.equals("c") && v instanceof JSONArray c) {
                a.c = ints(c);
            } else if (k.equals("std")) {
                a.std = v instanceof Boolean b ? b : v instanceof Number x && x.doubleValue() != 0;
            } else if (k.equals("parts") && v instanceof JSONArray p) {
                a.parts = ints(p);
            } else if (v instanceof JSONArray anchor) {
                a.anchor.put(k, ints(anchor));
            } else if (v instanceof Number x && x.doubleValue() == 0) {
                a.none.add(k);
            }
        }
        return a;
    }

    private static int[] ints(JSONArray a) {
        int[] out = new int[a.length()];
        for (int i = 0; i < out.length; i++) out[i] = a.optInt(i);
        return out;
    }

    // hashOf's reading (1231): answers given for other season sizes than TMDB has now are voided
    static WatchPlace.Answers answersFor(JSONObject stored, Map<Integer, Integer> counts) {
        WatchPlace.Answers a = answersOf(stored);
        return a.c != null && !stands(a.c, counts) ? new WatchPlace.Answers() : a;
    }

    // answered (1130): the title has answers of the match menu (t and c are bookkeeping); voided answers are not offered for reset
    static boolean answered(JSONObject stored, Map<Integer, Integer> counts) {
        if (stored == null) return false;
        JSONArray c = stored.optJSONArray("c");
        if (c != null && !stands(ints(c), counts)) return false;
        for (Iterator<String> it = stored.keys(); it.hasNext(); ) {
            String k = it.next();
            if (!k.equals("t") && !k.equals("c")) return true;
        }
        return false;
    }

    // save (1110): an answer of the match menu: a null value deletes the key, a null patch forgets the title's answers;
    // t orders the devices' copies, c are the season sizes the answer was given for. patch values: Integer, int[], null.
    static JSONObject save(JSONObject all, WatchCard card, Map<String, Object> patch, long now) throws org.json.JSONException {
        Map<Integer, Integer> counts = counts(card);
        JSONObject cur = patch != null && all.optJSONObject(card.id()) != null ? all.optJSONObject(card.id()) : new JSONObject();
        JSONArray c0 = cur.optJSONArray("c");
        if (c0 != null && !stands(ints(c0), counts)) cur = new JSONObject();
        if (patch != null) {
            for (Map.Entry<String, Object> e : patch.entrySet()) {
                if (e.getValue() == null) cur.remove(e.getKey());
                else if (e.getValue() instanceof int[] arr) cur.put(e.getKey(), new JSONArray(arr));
                else cur.put(e.getKey(), e.getValue());
            }
        }
        cur.put("t", now);
        JSONArray c = new JSONArray();
        for (int s = 1; WatchPlace.n(counts, s) > 0; s++) c.put(WatchPlace.n(counts, s));
        cur.put("c", c);
        all.put(card.id(), cur);
        return all;
    }

    // merge (1145): the newest answer of a title wins (t); a title only one side has is kept
    static JSONObject merge(JSONObject mine, JSONObject theirs) throws org.json.JSONException {
        JSONObject out = new JSONObject();
        for (JSONObject side : new JSONObject[] {theirs == null ? new JSONObject() : theirs, mine == null ? new JSONObject() : mine}) {
            for (Iterator<String> it = side.keys(); it.hasNext(); ) {
                String id = it.next();
                JSONObject v = side.optJSONObject(id);
                if (v != null && (!out.has(id) || v.optLong("t") >= out.getJSONObject(id).optLong("t"))) out.put(id, v);
            }
        }
        return out;
    }
}
