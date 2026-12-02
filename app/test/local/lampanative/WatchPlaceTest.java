package local.lampanative;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import local.lampanative.WatchPlace.Alt;
import local.lampanative.WatchPlace.Answers;
import local.lampanative.WatchPlace.Arm;
import local.lampanative.WatchPlace.NbEpisode;
import local.lampanative.WatchPlace.Part;
import local.lampanative.WatchPlace.PartRow;
import local.lampanative.WatchPlace.PartSeason;
import local.lampanative.WatchPlace.Q;
import local.lampanative.WatchPlace.SpanEp;
import local.lampanative.WatchPlace.Verdict;
import org.json.JSONObject;

// The rules of plugin/online_mod.js `watch` (blocks watch-index, watch-proofs, watch-rules), the cases of tools/watch-map.test.mjs
// translated: every expectation is the plugin test's own.
class WatchPlaceTest {
    static final Function<String, Arm> NO_ARM = m -> null;

    static Map<Integer, Integer> c(int... kv) {
        Map<Integer, Integer> m = new TreeMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    static Q q(String src, String balancer, int season, int episode, int min, int max, int seasons) {
        Q q = new Q();
        q.src = src;
        q.balancer = balancer;
        q.season = season;
        q.episode = episode;
        q.min = min;
        q.max = max;
        q.seasons = seasons;
        return q;
    }

    // the plugin test's q(extra): src '', balancer rezka2
    static Q q(int season, int episode, int min, int max) {
        return q("", "rezka2", season, episode, min, max, 0);
    }

    static Q with(Q q, Consumer<Q> f) {
        f.accept(q);
        return q;
    }

    static Answers ans(String json) {
        return WatchPlaceStore.answersOf(new JSONObject(json));
    }

    static Verdict place(String map, Map<Integer, Integer> counts, boolean anime, Q q, Alt alt) {
        return WatchPlace.place(ans(map), counts, anime, q, alt, NO_ARM);
    }

    static void is(Verdict v, int s, int e) {
        assert v.placed() && v.season() == s && v.episode() == e : v;
    }

    static void never(Verdict v) {
        assert v.kind() == WatchPlace.Kind.NEVER : v;
    }

    static void pending(Verdict v) {
        assert v.kind() == WatchPlace.Kind.PENDING : v;
    }

    static Alt alt() {
        return new Alt();
    }

    void testCanon() {
        is(WatchPlace.canon(new int[] {1, 1, 1}, 13, c(1, 12, 2, 12)), 2, 1);
        is(WatchPlace.canon(new int[] {1, 1, 1}, 25, c(1, 12, 2, 12)), 2, 13);
        pending(WatchPlace.canon(new int[] {5, 1, 1}, 3, c(1, 12)));
    }

    void testPlaceNonAnimeAndMaps() {
        is(place("{}", c(1, 10, 2, 10), false, q(2, 3, 1, 10), null), 2, 3);
        // season 1 of 22 eps
        is(place("{}", c(1, 10, 2, 12), false, q(1, 11, 1, 22), null), 2, 1);
        // season 1 of 13 eps
        pending(place("{}", c(1, 12, 2, 12), false, q(1, 13, 1, 13), null));
        // anime season 2 without std / with std
        pending(place("{}", c(1, 12, 2, 12), true, q(2, 3, 1, 12), null));
        is(place("{\"std\":1}", c(1, 12, 2, 12), true, q(2, 3, 1, 12), null), 2, 3);
        // season 2 listing 13..25
        is(place("{}", c(1, 12, 2, 13), false, q(2, 13, 13, 25), null), 2, 1);
        // 1..25 in the last season: a series keeps its numbers (TMDB lags behind a running season), anime asks
        is(place("{}", c(1, 12, 2, 13), false, q(2, 13, 1, 25), null), 2, 13);
        pending(place("{}", c(1, 12, 2, 13), true, q(2, 13, 1, 25), null));
        // shiki src without saved map -> pending
        pending(place("{}", c(1, 12, 2, 12), true, q("shiki:1", "kodik", 1, 3, 1, 12, 0), null));
        // map saved
        never(place("{\"rezka2:2\":0}", c(1, 12, 2, 12), false, q(2, 1, 1, 12), null));
        is(place("{\"rezka2:2\":[1,2,5],\"std:2\":[1,2,1]}", c(1, 12, 2, 12), false, q(2, 1, 1, 12), null), 2, 5);
        // no TMDB list
        is(place("{}", c(), false, q(2, 3, 1, 3), null), 2, 3);
        // split
        Map<Integer, Integer> sp = c(1, 24, 2, 13, 3, 13, 4, 13);
        Q a = with(q("", "alloha", 2, 9, 1, 13, 4), x -> x.split = true);
        is(place("{}", sp, true, a, null), 2, 9);
        pending(place("{}", sp, true, with(q("", "alloha", 2, 9, 1, 12, 4), x -> x.split = true), null));
        pending(place("{}", sp, true, with(q("", "alloha", 2, 9, 1, 13, 5), x -> x.split = true), null));
        pending(place("{}", sp, true, q("", "alloha", 2, 9, 1, 13, 4), null));
        // std answered for TMDB's two seasons does not apply to a balancer with three
        pending(place("{\"std\":1}", c(1, 12, 2, 12), true, q("", "rezka2", 2, 3, 1, 12, 3), null));
    }

    void testStacked() {
        is(WatchPlace.stacked(new Part(1, new int[] {0, 12, 25}, 1), 1, c(1, 25)), 1, 13);
        pending(WatchPlace.stacked(new Part(1, new int[] {0, 12, 24}, 1), 1, c(1, 26)));
        pending(WatchPlace.stacked(new Part(0, new int[] {0, 13}, 1), 13, c(1, 12, 2, 12)));
        never(WatchPlace.stacked(new Part(-1, new int[] {0, 12, 25}, 1), 1, c(1, 25)));
        is(WatchPlace.stacked(new Part(1, new int[] {0, 12, 25}, 13), 13, c(1, 25)), 1, 13);
        // episode 0 -> never
        never(WatchPlace.stacked(new Part(1, new int[] {0, 12, 25}, 1), 0, c(1, 25)));
        // Kodik's merged franchise: TV-2 after TV-1 (the ONA between them is no TV part) lands on Lampa's season 2
        is(WatchPlace.stacked(new Part(1, new int[] {0, 24, 37, 50}, 1), 1, c(1, 24, 2, 13, 3, 13, 4, 13)), 2, 1);
        // a part that is not TV is never linked; YummyAnime's parts not known yet: pending
        never(WatchPlace.stacked(new Part(-1, new int[] {0}, 0), 1, c(1, 24, 2, 13)));
        pending(WatchPlace.stacked(new Part(-2, null, 0), 1, c(1, 24, 2, 13)));
    }

    static Map<Integer, java.util.Set<String>> eps(int season, int n) {
        java.util.Set<String> keys = new java.util.LinkedHashSet<>();
        for (int i = 1; i <= n; i++) keys.add(String.valueOf(i));
        Map<Integer, java.util.Set<String>> m = new LinkedHashMap<>();
        m.put(season, keys);
        return m;
    }

    void testKodikPart() {
        // Kodik's specials ("season 0") of a TV part never count as a TV season
        List<PartSeason> seasons = List.of(new PartSeason(1, false, null), new PartSeason(2, true, null), new PartSeason(3, false, "0"), new PartSeason(4, false, "2"));
        Map<Integer, java.util.Set<String>> both = eps(3, 2);
        both.putAll(eps(4, 8));
        List<PartRow> items = List.of(new PartRow("58811", eps(1, 24)), new PartRow("99999", eps(2, 1)), new PartRow("63181", both));
        List<String> tv = List.of("58811", "63181");
        Part real = WatchPlace.kodikPart(seasons, items, tv, 4);
        assert real.index() == 1 && java.util.Arrays.equals(real.bounds(), new int[] {0, 24, 32}) && real.first() == 1;
        assert real.all().size() == 2 && real.all().get(0).shiki.equals("58811") && real.all().get(0).n == 24 && real.all().get(0).first == 1;
        assert real.all().get(1).shiki.equals("63181") && real.all().get(1).n == 8 && real.all().get(1).first == 1;
        assert WatchPlace.kodikPart(seasons, items, tv, 3).index() == -1;
        assert WatchPlace.kodikPart(seasons, items, tv, 1).index() == 0;
        assert WatchPlace.kodikPart(seasons, items, null, 4).index() == -2;
        is(WatchPlace.stacked(real, 2, c(1, 24, 2, 24)), 2, 2);
        // a part whose only Kodik key was "0" has no kodik_key and still counts
        Part lone = WatchPlace.kodikPart(List.of(new PartSeason(1, false, null)), List.of(new PartRow("7", eps(1, 12))), List.of("7"), 1);
        assert lone.index() >= 0;
    }

    // JoJo (TMDB 45790): [shikimori id, episodes, arm TMDB season]
    static final int[][] JOJO = {{14719, 26, 1}, {20899, 24, 2}, {26055, 24, 2}, {31933, 39, 3}, {37991, 39, 4}, {665, 7, 0}, {48661, 12, 5}, {51367, 12, 5}, {53273, 14, 5}, {61469, 10, 6}};

    static int idOf(int shiki) {
        for (int i = 0; i < JOJO.length; i++) if (JOJO[i][0] == shiki) return i + 1;
        throw new IllegalArgumentException();
    }

    static Map<String, Arm> fill(int tmdb, Map<Integer, Arm> over) {
        Map<String, Arm> arms = new HashMap<>();
        long now = System.currentTimeMillis();
        for (int[] p : JOJO) arms.put("m" + p[0], over != null && over.containsKey(p[0]) ? over.get(p[0]) : new Arm(now, tmdb, p[2], false, false));
        return arms;
    }

    static Arm failed() {
        return new Arm(System.currentTimeMillis(), 0, 0, true, false);
    }

    static Arm unmapped() {
        return new Arm(System.currentTimeMillis(), 0, 0, true, true);
    }

    static Part jojoPart(int shiki, List<String> ys) {
        List<PartSeason> seasons = new ArrayList<>();
        List<PartRow> items = new ArrayList<>();
        for (int i = 0; i < JOJO.length; i++) {
            seasons.add(new PartSeason(i + 1, false, null));
            items.add(new PartRow(String.valueOf(JOJO[i][0]), eps(i + 1, JOJO[i][1])));
        }
        return WatchPlace.kodikPart(seasons, items, ys, idOf(shiki));
    }

    static Verdict jojo(Map<String, Arm> arms, int shiki, int episode, Map<Integer, Integer> counts, List<String> ys, Consumer<Q> f) {
        Q q = q("shiki:" + shiki, "kodik", idOf(shiki), episode, 1, 14, JOJO.length);
        q.part = jojoPart(shiki, ys);
        q.tmdb = 45790;
        if (f != null) f.accept(q);
        Alt alt = alt().y(26, 24, 24, 39, 39).ys("14719", "20899", "26055", "31933", "37991");
        return WatchPlace.place(new Answers(), counts, true, q, alt, WatchPlaceStore.armLookup(arms, System.currentTimeMillis()));
    }

    static final List<String> JOJO_YS = List.of("14719", "20899", "26055", "31933", "37991");
    static final Map<Integer, Integer> JOJO_COUNTS = c(1, 26, 2, 48, 3, 39, 4, 39, 5, 38, 6, 12);

    // Kodik parts YummyAnime does not list: arm.haglund.dev gives their TMDB season
    void testArmed() {
        Map<String, Arm> arms = fill(45790, null);
        is(jojo(arms, 48661, 1, JOJO_COUNTS, JOJO_YS, null), 5, 1);
        is(jojo(arms, 51367, 1, JOJO_COUNTS, JOJO_YS, null), 5, 13);
        is(jojo(arms, 53273, 1, JOJO_COUNTS, JOJO_YS, null), 5, 25);
        is(jojo(arms, 53273, 14, JOJO_COUNTS, JOJO_YS, null), 5, 38);
        is(jojo(arms, 61469, 2, JOJO_COUNTS, JOJO_YS, null), 6, 2);
        // an episode past the part's own list
        never(jojo(arms, 61469, 11, JOJO_COUNTS, JOJO_YS, null));
        // parts alt lists keep the existing rule: YummyAnime's place wins, arm is not asked
        is(jojo(arms, 20899, 1, JOJO_COUNTS, JOJO_YS, null), 2, 1);
        is(jojo(arms, 26055, 1, JOJO_COUNTS, JOJO_YS, null), 2, 25);
        // an OVA arm puts in the show's season 0
        never(jojo(arms, 665, 1, JOJO_COUNTS, JOJO_YS, null));
        // arm's show is another one
        never(jojo(fill(99, null), 48661, 1, JOJO_COUNTS, JOJO_YS, null));
        // the parts of the season outrun it
        never(jojo(arms, 48661, 1, c(1, 26, 2, 48, 3, 39, 4, 39, 5, 37, 6, 12), JOJO_YS, null));
        // a season the parts do not fill is not the last one
        never(jojo(arms, 48661, 1, c(1, 26, 2, 48, 3, 39, 4, 39, 5, 40, 6, 12), JOJO_YS, null));
        // the running last season may be shorter than TMDB's plan
        is(jojo(arms, 61469, 10, c(1, 26, 2, 48, 3, 39, 4, 39, 5, 38, 6, 24), JOJO_YS, null), 6, 10);
        // Lampa's split of a season, and a saved answer
        never(jojo(arms, 48661, 1, JOJO_COUNTS, JOJO_YS, x -> x.split = true));
        Q saved = q("shiki:48661", "kodik", idOf(48661), 1, 1, 12, 0);
        saved.tmdb = 45790;
        saved.part = jojoPart(48661, JOJO_YS);
        never(WatchPlace.place(ans("{\"shiki:48661:7\":0}"), JOJO_COUNTS, true, saved, null, NO_ARM));
        // not answered yet: pending
        Map<String, Arm> only = new HashMap<>();
        only.put("m48661", new Arm(System.currentTimeMillis(), 45790, 5, false, false));
        pending(jojo(only, 48661, 1, JOJO_COUNTS, JOJO_YS, null));
        // an earlier part of the season not answered yet: pending; arm failed for it: not placed; a later one failed: the earlier stand
        pending(jojo(fill(45790, Map.of(48661, new Arm(0, 45790, 5, false, false))), 51367, 1, JOJO_COUNTS, JOJO_YS, null));
        Map<String, Arm> f1 = fill(45790, Map.of(48661, failed()));
        never(jojo(f1, 51367, 1, JOJO_COUNTS, JOJO_YS, null));
        never(jojo(f1, 48661, 1, JOJO_COUNTS, JOJO_YS, null));
        Map<String, Arm> f2 = fill(45790, Map.of(51367, failed()));
        assert WatchPlaceStore.armOf(f2, "51367", System.currentTimeMillis()).e();
        never(jojo(f2, 48661, 1, JOJO_COUNTS, JOJO_YS, null));
        never(jojo(f2, 53273, 1, JOJO_COUNTS, JOJO_YS, null));
        // an earlier part arm has no mapping for (u) is skipped, a failed one still blocks
        Map<Integer, Integer> shortCounts = c(1, 26, 2, 48, 3, 39, 4, 39, 5, 26);
        is(jojo(fill(45790, Map.of(48661, unmapped())), 51367, 1, shortCounts, JOJO_YS, null), 5, 1);
        never(jojo(fill(45790, Map.of(48661, failed())), 51367, 1, shortCounts, JOJO_YS, null));
        // a season short of TMDB's count (running, last) is only known from its first part
        never(jojo(arms, 51367, 1, c(1, 26, 2, 48, 3, 39, 4, 39, 5, 40), JOJO_YS, null));
        is(jojo(arms, 48661, 1, c(1, 26, 2, 48, 3, 39, 4, 39, 5, 40), JOJO_YS, null), 5, 1);
        // alt not loaded yet (-2): never armed, stays pending; no TMDB card: not armed
        pending(jojo(arms, 48661, 1, JOJO_COUNTS, null, null));
        never(jojo(arms, 48661, 1, JOJO_COUNTS, JOJO_YS, x -> x.tmdb = 0));
        // answers expire: 7 days, a failure after 10 min
        long now = System.currentTimeMillis();
        Map<String, Arm> old = new HashMap<>();
        old.put("m48661", new Arm(now - 7 * 864_00000L - 1, 45790, 5, false, false));
        assert WatchPlaceStore.armOf(old, "48661", now) == null;
        old.put("m51367", new Arm(now - 601000, 0, 0, true, false));
        assert WatchPlaceStore.armOf(old, "51367", now) == null;
        // no part list (an older cached row): the old answer
        Q older = q("shiki:48661", "kodik", 7, 1, 1, 12, 0);
        older.part = new Part(-1, new int[] {0}, 0);
        never(WatchPlace.place(new Answers(), JOJO_COUNTS, true, older, null, NO_ARM));
    }

    // Naruto Based: one MAL entry numbered from 1 (JoJo Steel Ball Run, MAL 61469 = TMDB 45790 S6), shaped as in narutobased filtred()
    static List<NbEpisode> nbEps(String mal, int from, int to) {
        List<NbEpisode> o = new ArrayList<>();
        for (int i = from; i <= to; i++) o.add(new NbEpisode(mal, String.valueOf(i)));
        return o;
    }

    static Q nb(int episode, String mal) {
        Q q = q(!mal.isEmpty() ? "shiki:" + mal : "naruto-based:slug", "narutobased", 1, episode, 1, 10, 1);
        q.part = !mal.isEmpty() ? WatchPlace.nbParts(nbEps(mal, 1, 10)).get(mal) : null;
        q.tmdb = 45790;
        return q;
    }

    static Function<String, Arm> armsOf(Map<String, Arm> m) {
        return WatchPlaceStore.armLookup(m, System.currentTimeMillis());
    }

    void testNarutoBased() {
        Map<Integer, Integer> counts = JOJO_COUNTS;
        Map<String, Arm> arm = new HashMap<>();
        arm.put("m61469", new Arm(System.currentTimeMillis(), 45790, 6, false, false));
        is(WatchPlace.place(new Answers(), counts, true, nb(2, "61469"), null, armsOf(arm)), 6, 2);
        // arm not answered yet: pending
        pending(WatchPlace.place(new Answers(), counts, true, nb(2, "61469"), null, NO_ARM));
        // no MAL id: never linked, not guessed as season 1 (pending: asked for no dialog, see ask())
        pending(WatchPlace.place(new Answers(), counts, true, nb(2, ""), null, NO_ARM));
        // arm says another show
        arm.put("m61469", new Arm(System.currentTimeMillis(), 99, 6, false, false));
        never(WatchPlace.place(new Answers(), counts, true, nb(2, "61469"), null, armsOf(arm)));

        // one shared list across the series: two MAL entries in TMDB's last season lie end to end
        List<NbEpisode> both = nbEps("1", 1, 10);
        both.addAll(nbEps("2", 1, 2));
        Map<String, Part> two = WatchPlace.nbParts(both);
        assert two.get("1").all() == two.get("2").all();
        assert two.get("1").at() == 0 && two.get("2").at() == 1 && two.get("2").index() == -1 && two.get("2").first() == 1
            && java.util.Arrays.equals(two.get("2").bounds(), new int[] {0});
        Map<String, Arm> arms = new HashMap<>();
        arms.put("m1", new Arm(System.currentTimeMillis(), 45790, 6, false, false));
        arms.put("m2", new Arm(System.currentTimeMillis(), 45790, 6, false, false));
        Q r1 = nb(1, "1");
        r1.part = two.get("1");
        Q r2 = nb(1, "2");
        r2.part = two.get("2");
        is(WatchPlace.place(new Answers(), counts, true, r1, null, armsOf(arms)), 6, 1);
        is(WatchPlace.place(new Answers(), counts, true, r2, null, armsOf(arms)), 6, 11);
        // n is the highest number (a gap), a fractional number counts for nothing
        Map<String, Part> gap = WatchPlace.nbParts(List.of(new NbEpisode("7", "1"), new NbEpisode("7", "3"), new NbEpisode("7", "5.5"),
            new NbEpisode("7", "x"), new NbEpisode("", "9")));
        assert gap.get("7").all().size() == 1 && gap.get("7").all().get(0).n == 3 && gap.get("7").first() == 1;
    }

    // the plugin test's One Piece data: TMDB's Absolute group as runs [n, season, firstEp, len]
    static final int[][] RUNS = {{1, 1, 1, 4}, {5, 1, 6, 1}, {6, 1, 5, 1}, {7, 1, 7, 8}, {15, 1, 19, 1}, {16, 1, 15, 1}, {17, 1, 17, 1}, {18, 1, 16, 1}, {19, 1, 18, 1},
        {20, 1, 20, 42}, {62, 2, 62, 16}, {78, 3, 78, 14}, {92, 4, 92, 39}, {131, 5, 131, 13}, {144, 6, 144, 52}, {196, 7, 196, 33}, {229, 8, 229, 35},
        {264, 9, 264, 73}, {337, 10, 337, 45}, {382, 11, 382, 26}, {408, 12, 408, 14}, {422, 13, 422, 101}, {523, 14, 523, 58}, {581, 15, 581, 62},
        {643, 16, 643, 50}, {693, 17, 693, 56}, {749, 18, 749, 55}, {804, 19, 804, 74}, {878, 20, 878, 14}, {892, 21, 892, 197}, {1089, 22, 1089, 43},
        {1132, 22, 1133, 1}, {1133, 22, 1132, 1}, {1134, 22, 1134, 22}, {1156, 23, 1156, 25}};
    static final int[] SIZES = {61, 16, 14, 39, 13, 52, 33, 35, 73, 45, 26, 14, 101, 58, 62, 50, 56, 55, 74, 14, 197, 67, 25};

    static Map<Integer, Integer> opCounts() {
        Map<Integer, Integer> m = new TreeMap<>();
        for (int i = 0; i < SIZES.length; i++) m.put(i + 1, SIZES[i]);
        return m;
    }

    static int[][] runsUpTo(int season) {
        List<int[]> l = new ArrayList<>();
        for (int[] r : RUNS) if (r[1] <= season) l.add(r);
        return l.toArray(new int[0][]);
    }

    // TMDB's Absolute episode group places a one-season, absolutely numbered source (One Piece)
    void testAbsolute() {
        Map<Integer, Integer> counts = opCounts();
        // absolute(): position -> TMDB season and episode_number
        is(WatchPlace.absolute(RUNS, 1112, null), 22, 1112);
        is(WatchPlace.absolute(RUNS, 66, null), 2, 66);
        is(WatchPlace.absolute(RUNS, 1180, counts), 23, 1180);
        is(WatchPlace.absolute(RUNS, 1181, counts), 23, 1181);
        // a group that ends before TMDB's last season is stale: beyond it is unknown
        pending(WatchPlace.absolute(runsUpTo(20), 1181, counts));
        is(WatchPlace.absolute(runsUpTo(20), 877, counts), 19, 877);
        is(WatchPlace.absolute(RUNS, 5, null), 1, 6);
        never(WatchPlace.absolute(RUNS, 0, null));
        is(WatchPlace.absolute(new int[][] {{1, 1, 1, 26}, {27, 2, 1, 24}}, 30, null), 2, 4);

        Alt alt = alt().a(RUNS).ys("21", "60108").y(1180, 21);
        Function<Consumer<Q>, Q> one = f -> with(q("", "alloha", 1, 1112, 1, 1155, 1), f);
        is(place("{}", counts, true, one.apply(x -> {}), alt), 22, 1112);
        is(place("{}", counts, true, one.apply(x -> x.episode = 66), alt), 2, 66);
        // Kodik's entry of the main TV part, not another one
        is(place("{}", counts, true, one.apply(x -> { x.src = "shiki:21"; x.balancer = "kodik"; }), alt), 22, 1112);
        pending(place("{}", counts, true, one.apply(x -> { x.src = "shiki:60108"; x.balancer = "kodik"; }), alt));
        // a saved answer still wins
        never(place("{\"alloha:1\":0}", counts, true, one.apply(x -> {}), alt));
        // not through absolute: two seasons, a franchise part, a Lampa split, a short list
        pending(place("{}", counts, true, one.apply(x -> { x.seasons = 2; x.max = 1150; }), alt));
        pending(place("{}", counts, true, one.apply(x -> { x.part = new Part(-2, null, 0); x.max = 1150; }), alt));
        pending(place("{}", counts, true, one.apply(x -> { x.split = true; x.max = 1150; }), alt));
        is(place("{}", counts, true, one.apply(x -> { x.max = 40; x.episode = 3; }), alt), 1, 3);
        // a short count that is no whole run of seasons is not taken as absolute numbering
        pending(place("{}", c(1, 12, 2, 12), true, one.apply(x -> { x.episode = 13; x.max = 14; }), alt().a(new int[][] {{1, 1, 1, 12}, {13, 2, 1, 12}})));
        // without the group: the old behaviour
        pending(place("{}", counts, true, one.apply(x -> x.max = 1150), alt().ys("21").y(1180)));
        pending(place("{}", counts, true, one.apply(x -> x.max = 1150), null));
        is(place("{}", counts, true, one.apply(x -> {}), alt()), 22, 24);

        // every other rule counts a season from 1: place() turns that into TMDB's number (S22 = 1089..1155)
        Part part = new Part(0, new int[] {0, 1180}, 1, List.of(new WatchPlace.PartEntry("21", 1180, 1)), 0);
        Function<Consumer<Q>, Q> kodik = f -> with(q("shiki:21", "kodik", 3, 1112, 1, 1157, 34), x -> { x.part = part; f.accept(x); });
        is(place("{}", counts, true, kodik.apply(x -> {}), alt), 22, 1112);
        is(place("{}", counts, true, kodik.apply(x -> x.episode = 66), alt), 2, 66);
        is(place("{}", counts, true, kodik.apply(x -> { x.episode = 1180; x.max = 1180; }), alt), 23, 1180);
        // without the runs the number stays relative, as before
        is(place("{}", counts, true, kodik.apply(x -> {}), null), 22, 24);

        // Alloha voices that start late (min > 1) are placed by their absolute numbers
        is(place("{}", counts, true, one.apply(x -> { x.min = 1000; x.max = 1134; }), alt), 22, 1112);
        is(place("{}", counts, true, one.apply(x -> { x.min = 151; x.max = 1162; x.episode = 1162; }), alt), 23, 1162);
        // ... but a short late list is not taken as absolute numbering
        is(place("{}", counts, true, one.apply(x -> { x.min = 5; x.max = 12; x.episode = 6; }), alt), 1, 6);

        // Filmix lists the series as season -1
        is(place("{}", counts, true, one.apply(x -> { x.balancer = "filmix"; x.season = -1; x.episode = 66; x.max = 1051; }), alt), 2, 66);
        pending(place("{}", counts, true, one.apply(x -> { x.balancer = "filmix"; x.season = -1; x.episode = 3; x.max = 40; }), alt));
        pending(place("{}", counts, true, one.apply(x -> { x.balancer = "filmix"; x.season = -1; x.seasons = 2; x.max = 1051; }), alt));

        // Turbo's own 25 seasons are chunks of the absolute count
        int[] bounds = {1, 62, 77, 92, 130, 143, 195, 227, 263, 336, 381, 407, 421, 458, 516, 578, 628, 746, 782, 890, 915, 956, 1085, 1118, 1155, 1180};
        int[][] span = new int[25][];
        for (int i = 1; i <= 25; i++) span[i - 1] = new int[] {i == 1 ? 1 : bounds[i - 1] + 1 + (i == 8 ? 1 : 0), bounds[i]};
        Function<Consumer<Q>, Q> turbo = f -> with(q("", "turbo", 23, 1112, 1086, 1118, 25), x -> { x.span = span; f.accept(x); });
        assert span[22][0] == 1086;
        is(place("{}", counts, true, turbo.apply(x -> {}), alt), 22, 1112);
        is(place("{}", counts, true, turbo.apply(x -> { x.season = 2; x.episode = 66; x.min = 63; x.max = 77; }), alt), 2, 66);
        assert WatchPlace.chain(span, 25);
        // broken, incomplete or foreign chains are not guessed
        pending(place("{}", counts, true, turbo.apply(x -> x.span = cut(span, c -> c[10][0] = 500)), alt));
        pending(place("{}", counts, true, turbo.apply(x -> x.span = cut(span, c -> c[3] = null)), alt));
        pending(place("{}", counts, true, turbo.apply(x -> x.span = java.util.Arrays.copyOf(span, 24)), alt));
        pending(place("{}", counts, true, turbo.apply(x -> x.span = cut(span, c -> c[0][0] = 2)), alt));
        pending(place("{}", counts, true, turbo.apply(x -> x.span = null), alt));
        pending(place("{}", counts, true, turbo.apply(x -> {}), alt().ys()));
        // restarting seasons (each from 1) are no chain
        assert !WatchPlace.chain(new int[][] {{1, 12}, {1, 12}}, 2);
        assert WatchPlace.chain(new int[][] {{1, 12}, {13, 24}}, 2);

        // answers are stored per season from 1 (canon): they stay valid and are turned into TMDB's number on the way out
        is(place("{\"alloha:1\":[1,1,1]}", counts, true, one.apply(x -> x.max = 1155), alt), 22, 1112);
        is(place("{\"alloha:1\":[1,22,1]}", counts, true, one.apply(x -> x.episode = 5), alt), 22, 1093);
        is(place("{\"std:1\":[1,22,1]}", counts, true, one.apply(x -> { x.episode = 5; x.balancer = "x"; }), alt), 22, 1093);
        is(place("{\"alloha:1\":[1,22,1]}", counts, true, one.apply(x -> x.episode = 5), alt().ys()), 22, 5);
        // a per-season show is unchanged
        Alt per = alt().a(new int[][] {{1, 1, 1, 12}, {13, 2, 1, 12}});
        is(place("{\"std\":1}", c(1, 12, 2, 12), true, q("", "x", 2, 3, 1, 12, 2), per), 2, 3);
        is(place("{\"x:1\":[1,1,1]}", c(1, 12, 2, 12), false, q("", "x", 1, 14, 1, 24, 1), per), 2, 2);
        // a number that is already TMDB's is left alone (the absolute and the same-season results)
        is(WatchPlace.tmdb(alt, Verdict.at(22, 1112), counts), 22, 1112);
        is(WatchPlace.tmdb(alt, Verdict.at(22, 24), counts), 22, 1112);
        never(WatchPlace.tmdb(alt, Verdict.NEVER, counts));
        pending(WatchPlace.tmdb(alt, Verdict.PENDING, counts));
        // past the end of a season that is not the last one nothing says where the number belongs; the last season runs on
        is(WatchPlace.tmdb(alt, Verdict.at(22, 100), counts), 22, 100);
        is(WatchPlace.tmdb(alt, Verdict.at(23, 30), counts), 23, 1185);
        // a season counts as run-on only when its first number is above its own count: a per-season show whose season lacks its first episode keeps S2E1
        Alt lacking = alt().a(new int[][] {{1, 1, 1, 12}, {13, 2, 2, 11}});
        is(place("{\"x:2\":[1,2,1]}", c(1, 12, 2, 12), true, q("", "x", 2, 1, 1, 12, 2), lacking), 2, 1);
        is(place("{\"x:2\":[1,2,1]}", counts, true, q("", "x", 2, 1, 1, 12, 2), alt().a(RUNS)), 2, 62);
        assert !WatchPlace.chain(new int[][] {{1, 1}, {1, 12}}, 2);
    }

    static int[][] cut(int[][] span, Consumer<int[][]> f) {
        int[][] c = new int[span.length][];
        for (int i = 0; i < span.length; i++) c[i] = span[i] == null ? null : span[i].clone();
        f.accept(c);
        return c;
    }

    // HDrezka: its own 22 seasons are chunks of the absolute count; the span is the union of the voices' lists
    void testRezkaSpan() {
        Map<Integer, Integer> counts = opCounts();
        Alt alt = alt().a(RUNS).ys("21").y(1180);
        int[][] r = {{1, 61}, {62, 77}, {78, 91}, {92, 130}, {131, 144}, {145, 195}, {196, 228}, {229, 263}, {264, 336}, {337, 381}, {382, 407}, {408, 421},
            {422, 456}, {457, 516}, {517, 578}, {579, 628}, {629, 746}, {747, 782}, {783, 889}, {890, 1088}, {1089, 1155}, {1156, 1180}};
        List<SpanEp> full = new ArrayList<>();
        for (int i = 0; i < r.length; i++) full.addAll(eps(i == 19 ? 892 : r[i][0], r[i][1], i + 1));
        List<String> ids = new ArrayList<>();
        for (int i = 1; i <= r.length; i++) ids.add(String.valueOf(i));
        // voice A has everything but starts S20 at 892, B starts it at 890, C is a short dub of S21 only
        List<List<SpanEp>> lists = new ArrayList<>(List.of(full, eps(890, 1088, 20), eps(1089, 1101, 21)));
        lists.add(null);
        lists.add(new ArrayList<>());
        int[][] span = WatchPlace.spanOf(ids, lists);
        assert java.util.Arrays.deepEquals(span, r);
        assert WatchPlace.chain(span, 22);
        // the numbers are read as numbers, season ids as keys
        assert java.util.Arrays.deepEquals(WatchPlace.spanOf(List.of("2"), List.of(List.of(new SpanEp("2", "9"), new SpanEp("2", "10"), new SpanEp("2", "x")))), new int[][] {{9, 10}});
        assert java.util.Arrays.deepEquals(WatchPlace.spanOf(List.of("1", "2"), List.of(eps(1, 3, 1))), new int[][] {{1, 3}, null});
        assert WatchPlace.spanOf(null, null).length == 0;

        Function<Consumer<Q>, Q> rz = f -> with(q("", "rezka2", 21, 1112, 1089, 1155, 22), x -> { x.span = span; f.accept(x); });
        is(place("{}", counts, true, rz.apply(x -> {}), alt), 22, 1112);
        is(place("{}", counts, true, rz.apply(x -> { x.min = 1089; x.max = 1140; }), alt), 22, 1112);
        is(place("{}", counts, true, rz.apply(x -> { x.season = 2; x.episode = 66; x.min = 62; x.max = 77; }), alt), 2, 66);
        is(place("{}", counts, true, rz.apply(x -> { x.season = 5; x.episode = 144; x.min = 131; x.max = 144; }), alt), 6, 144);
        // a season nobody lists, or a gap: nothing is guessed
        List<SpanEp> noFourteen = new ArrayList<>();
        for (SpanEp e : full) if (!e.seasonId().equals("14")) noFourteen.add(e);
        int[][] hole = WatchPlace.spanOf(ids, List.of(noFourteen));
        assert hole[13] == null;
        pending(place("{}", counts, true, rz.apply(x -> x.span = hole), alt));
        List<SpanEp> gapList = new ArrayList<>();
        for (SpanEp e : full) if (!e.seasonId().equals("14") || Integer.parseInt(e.episodeId()) >= 500) gapList.add(e);
        int[][] gap = WatchPlace.spanOf(ids, List.of(gapList));
        assert java.util.Arrays.equals(gap[13], new int[] {500, 516});
        pending(place("{}", counts, true, rz.apply(x -> x.span = gap), alt));
        // seasons that restart from 1 are no chain
        List<SpanEp> flat = new ArrayList<>();
        for (int i = 0; i < r.length; i++) flat.addAll(eps(1, r[i][1] - r[i][0] + 1, i + 1));
        int[][] restart = WatchPlace.spanOf(ids, List.of(flat));
        assert !WatchPlace.chain(restart, 22);
        pending(place("{}", counts, true, rz.apply(x -> { x.span = restart; x.min = 1; x.max = 67; x.season = 21; x.episode = 12; }), alt));
        // without the group, or with another count of seasons, the old rules stand
        pending(place("{}", counts, true, rz.apply(x -> x.seasons = 23), alt));
        pending(place("{}", counts, true, rz.apply(x -> {}), alt().ys()));
    }

    static List<SpanEp> eps(int from, int to, int season) {
        List<SpanEp> l = new ArrayList<>();
        for (int n = from; n <= to; n++) l.add(new SpanEp(String.valueOf(season), String.valueOf(n)));
        return l;
    }

    // alt sources (2b): the other sources' season lists prove a season
    void testAlt() {
        Alt alt = alt().y(24, 13, 13, 13);
        Q qq = q("", "alloha", 2, 9, 1, 13, 4);
        Function<Consumer<Q>, Q> w = f -> with(q("", "alloha", 2, 9, 1, 13, 4), f);
        // a season counted from 1 inside one TMDB season: YummyAnime's watch order alone does not place it, TMDB's group confirms
        pending(place("{}", c(1, 63), true, qq, alt));
        is(place("{}", c(1, 63), true, qq, alt().y(24, 13, 13, 13).g(24, 13, 13, 13)), 1, 33);
        // Lampa's split has the part's ends: YummyAnime alone is enough
        is(place("{}", c(1, 24, 2, 13, 3, 13, 4, 13), true, w.apply(x -> x.seasons = 4), alt().y(24, 13, 13, 13)), 2, 9);
        // a prequel listed first that aired last
        pending(place("{}", c(1, 24, 2, 13, 3, 12), true, q("", "x", 2, 5, 1, 24, 3), alt().y(12, 24, 13)));
        pending(place("{}", c(1, 63), true, w.apply(x -> x.max = 12), alt));
        pending(place("{}", c(1, 63), true, w.apply(x -> x.seasons = 5), alt));
        pending(place("{}", c(1, 60), true, qq, alt));
        is(place("{}", c(1, 63), true, w.apply(x -> { x.episode = 33; x.min = 25; x.max = 37; }), alt), 1, 33);
        pending(place("{}", c(1, 63), true, qq, alt().y(24, 13, 13, 13).g(26, 13, 12, 12)));
        pending(place("{}", c(1, 12, 2, 12, 3, 24), true, q("", "x", 2, 5, 1, 12, 3), alt().y(24, 12, 12)));
        is(place("{}", c(1, 12, 2, 12), true, q("", "x", 2, 5, 1, 12, 2), alt().g(12, 12)), 2, 5);
        never(place("{\"alloha:2\":0}", c(1, 63), true, qq, alt));
        pending(place("{}", c(1, 24, 2, 13), true, q("", "x", 3, 5, 1, 13, 3), alt().y(24, 13, 13)));
        // a source with as many seasons as YummyAnime's parts proves a part placed between Lampa's season ends
        is(WatchPlace.agree(alt().y(24, 13, 13), c(1, 24, 2, 13, 3, 13), with(q("", "", 2, 1, 1, 13, 3), x -> {})), 2, 1);
        // one part more or less proves nothing
        pending(WatchPlace.agree(alt().y(24, 13, 13), c(1, 24, 2, 13, 3, 13), q("", "", 2, 1, 1, 13, 4)));
        // a running last season legitimately differs (aired vs planned): the lists agree
        is(WatchPlace.agree(alt().y(24, 13, 13, 8).g(24, 13, 13, 13), c(1, 24, 2, 13, 3, 13, 4, 13), q("", "", 2, 1, 1, 13, 4)), 2, 1);
        // a middle season differs: nothing is proven
        pending(WatchPlace.agree(alt().y(24, 13, 13, 8).g(24, 12, 14, 13), c(1, 24, 2, 13, 3, 13, 4, 13), q("", "", 2, 1, 1, 13, 4)));
    }

    // answers: map.parts, the std guard
    void testAnswers() {
        String p = "{\"parts\":[24,13,13,13]}";
        Function<Consumer<Q>, Q> w = f -> with(q("", "alloha", 2, 9, 1, 13, 4), f);
        is(place(p, c(1, 63), true, w.apply(x -> { x.min = 3; x.max = 9; }), null), 1, 33);
        is(place(p, c(1, 63), true, w.apply(x -> { x.episode = 33; x.min = 25; x.max = 37; }), null), 1, 33);
        pending(place(p, c(1, 63), true, w.apply(x -> x.seasons = 3), null));
        pending(place(p, c(1, 63), true, w.apply(x -> x.max = 14), null));
        // the last season is still airing: more episodes than the list had
        is(place(p, c(1, 70), true, w.apply(x -> { x.season = 4; x.episode = 15; x.max = 15; }), null), 1, 65);
        // 13..24 of a 24-episode season 2: counted from 1 or run on from 12?
        pending(place("{\"parts\":[12,24,12]}", c(1, 48), true, q("", "x", 2, 13, 13, 24, 3), null));
    }

    // Kodik entries placed by YummyAnime: the TV part with the entry's shikimori id
    void testKodikEntries() {
        Alt alt = alt().y(24, 13, 13, 13).ys("100", "200", "300", "400");
        Function<Consumer<Q>, Q> k = f -> with(q("shiki:200", "kodik", 1, 5, 1, 13, 1), f);
        // Lampa's split of a single TMDB season
        is(place("{}", c(1, 24, 2, 13, 3, 13, 4, 13), true, k.apply(x -> {}), alt), 2, 5);
        // a single TMDB season Lampa does not split: the part's place inside it needs TMDB's "Seasons" group to confirm the order
        pending(place("{}", c(1, 63), true, k.apply(x -> {}), alt));
        is(place("{}", c(1, 63), true, k.apply(x -> {}), alt().y(24, 13, 13, 13).ys("100", "200", "300", "400").g(24, 13, 13, 13)), 1, 29);
        // a Kodik entry with a season of its own other than 1
        pending(place("{}", c(1, 24, 2, 13, 3, 13, 4, 13), true, k.apply(x -> x.season = 2), alt));
        // YummyAnime's watch order puts a prequel first that aired last: its parts do not meet TMDB's season ends
        pending(place("{}", c(1, 24, 2, 13, 3, 12), true, k.apply(x -> { x.src = "shiki:2"; x.max = 24; }), alt().y(12, 24, 13).ys("1", "2", "3")));
        // the entry lists other episodes than its part
        pending(place("{}", c(1, 63), true, k.apply(x -> x.max = 12), alt));
        // an entry YummyAnime does not list as a TV part
        pending(place("{}", c(1, 63), true, k.apply(x -> x.src = "shiki:999"), alt));
        // TMDB's "Seasons" group counts other parts
        pending(place("{}", c(1, 63), true, k.apply(x -> {}), alt().y(24, 13, 13, 13).ys("100", "200", "300", "400").g(24, 26, 13)));
        // a saved answer still wins
        never(place("{\"shiki:200\":0}", c(1, 63), true, k.apply(x -> {}), alt));
    }

    void testIndexHelpers() {
        // tmdbOf/lampaOf are in WatchPlaceRowTest; here the pure index pieces
        assert WatchPlace.before(c(1, 12, 2, 12, 3, 10), 3) == 24;
        assert WatchPlace.ends(c(1, 12, 2, 13)).equals(java.util.Set.of(0, 12, 25));
        assert WatchPlace.whole(25, c(1, 12, 2, 13)) && !WatchPlace.whole(24, c(1, 12, 2, 13));
        assert WatchPlace.firstOf(RUNS, 22) == 1089 && WatchPlace.runOn(RUNS, 22, opCounts()) == 1089 && WatchPlace.runOn(RUNS, 2, opCounts()) == 62 && WatchPlace.runOn(RUNS, 1, opCounts()) == 0;
        assert WatchPlace.key("OP", 22, 1112).equals("22:1112OP") && WatchPlace.key("X", 1, 3).equals("13X");
        assert java.util.Arrays.equals(WatchPlace.bounds(new int[] {12, 13}), new int[] {0, 12, 25});
    }
}
