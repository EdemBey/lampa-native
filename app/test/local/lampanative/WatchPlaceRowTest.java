package local.lampanative;

import static local.lampanative.WatchPlaceTest.NO_ARM;
import static local.lampanative.WatchPlaceTest.RUNS;
import static local.lampanative.WatchPlaceTest.SIZES;
import static local.lampanative.WatchPlaceTest.alt;
import static local.lampanative.WatchPlaceTest.c;
import static local.lampanative.WatchPlaceTest.opCounts;
import static local.lampanative.WatchPlaceTest.q;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import local.lampanative.WatchPlace.Alt;
import local.lampanative.WatchPlace.Place;
import local.lampanative.WatchPlace.Q;
import local.lampanative.WatchPlaceRow.Elt;
import local.lampanative.WatchPlaceRow.Mark;
import local.lampanative.WatchPlaceRow.PinRow;
import local.lampanative.WatchPlaceRow.Rec;
import local.lampanative.WatchPlaceRow.VRow;
import local.lampanative.WatchPlaceStore.TmdbSeason;
import local.lampanative.WatchPlaceStore.WatchCard;
import org.json.JSONArray;
import org.json.JSONObject;

// watch-timeline, watch-resume, watch-menu and watch-stores of plugin/online_mod.js: the cases of tools/watch-map.test.mjs
// that are about placing a list element, the pinned row, "continue", the match menu and what is kept; the storage and UI parts
// of those tests are the host's.
class WatchPlaceRowTest {
    static final Function<String, String> HASH = s -> "h:" + s;

    // seasonKv: pairs season number, episode count (as TMDB lists them)
    static WatchCard card(int id, String title, int nos, Map<Integer, Integer> splits, int... seasonKv) {
        List<TmdbSeason> seasons = new ArrayList<>();
        for (int i = 0; i < seasonKv.length; i += 2) seasons.add(new TmdbSeason(seasonKv[i], seasonKv[i + 1]));
        return new WatchCard("tmdb_" + id, id, title, true, nos, seasons, splits);
    }

    static Elt el(int season, int episode) {
        return new Elt(season, episode);
    }

    static List<Elt> list(int season, int from, int to) {
        List<Elt> l = new ArrayList<>();
        for (int e = from; e <= to; e++) l.add(el(season, e));
        return l;
    }

    static WatchPlace.Place hash(WatchCard card, String balancer, Elt e, List<Elt> items, int seasons, String stored, Alt alt, boolean anime) {
        return WatchPlaceRow.hashOf(card, balancer, e, items, seasons, stored == null ? null : new JSONObject(stored), alt, anime, NO_ARM);
    }

    static void at(Place p, int s, int e) {
        assert p != null && p.season() == s && p.episode() == e : p;
    }

    // view + link + migration: the places and keys
    void testHashOf() {
        WatchCard card = card(5, "X", 0, c(1, 10), 1, 10);
        Elt e = el(1, 3);
        at(hash(card, "kodik", e, List.of(e), 0, null, null, false), 1, 3);
        assert !e.pending && WatchPlace.key("X", 1, 3).equals("13X");
        // the source's own mark moves to the placed key once; not when the placed key has a mark, nor when the own key is the placed episode's
        assert WatchPlaceRow.migrate("h:13X", "legacy", "h:13X", false, false);
        assert !WatchPlaceRow.migrate("h:13X", "legacy", "h:13X", true, false);
        assert !WatchPlaceRow.migrate("h:13X", "h:13X", "h:13X", false, false);
        // unproven: the source key stays, the row is pending
        WatchCard y = card(6, "Y", 0, null, 1, 12, 2, 12);
        Elt u = el(2, 3);
        assert hash(y, "kodik", u, List.of(u), 0, null, null, true) == null && u.pending && u.place == null;
        // migration: legacy equals the standard key of raw numbers but the place shifted -> no copy
        WatchCard m = card(11, "X", 0, null, 1, 12, 2, 13);
        Elt shifted = el(1, 25);
        at(hash(m, "kodik", shifted, List.of(shifted), 0, null, null, false), 2, 13);
        assert !WatchPlaceRow.migrate("h:213X", "h:125X", "h:125X", false, false);
        // TorBox-like (no items list): only its own numbers
        Elt t1 = el(2, 13);
        assert hash(card(7, "X", 0, null, 1, 12, 2, 10), "torbox", t1, null, 0, null, null, false) == null;
        Elt t2 = el(1, 25);
        assert hash(card(8, "X", 0, null, 1, 12, 2, 13), "torbox", t2, null, 0, null, null, false) == null;
        Elt t3 = el(2, 3);
        at(hash(card(9, "X", 0, null, 1, 12, 2, 10), "torbox", t3, null, 0, null, null, false), 2, 3);
        // a card without original_title
        assert hash(card(10, "", 0, null, 1, 12), "torbox", el(1, 2), null, 0, null, null, false) == null;
        // the counts do not leak between cards
        Elt a15 = el(2, 15), b15 = el(2, 15);
        assert hash(card(1, "X", 0, null, 1, 12, 2, 10), "torbox", a15, null, 0, null, null, false) == null;
        at(hash(card(2, "X", 0, null, 1, 20, 2, 20), "torbox", b15, null, 0, null, null, false), 2, 15);
        // a movie card has no episodes of Lampa's
        WatchCard movie = new WatchCard("tmdb_3", 3, "M", false, 0, List.of(), null);
        assert hash(movie, "kodik", el(1, 1), List.of(el(1, 1)), 0, null, null, false) == null;
        // Lampa's split of a single TMDB season is not known yet: the source's own key
        WatchCard unknown = card(999, "Z", 1, null, 1, 5);
        assert hash(unknown, "alloha", el(1, 2), null, 0, null, null, false) == null;
    }

    // prefetch's split, counts, tmdbOf and lampaOf (splits 24/13/13/13)
    void testSplit() {
        Map<Integer, Integer> split = c(1, 24, 2, 13, 3, 13, 4, 13);
        WatchCard card = card(105009, "T", 1, split, 0, 44, 1, 63);
        assert WatchPlaceStore.splitOf(card).equals(split) && WatchPlaceStore.counts(card).equals(split);
        // TMDB made real seasons: Lampa shows those, the cached split is not used
        WatchCard four = card(105009, "X", 4, split, 1, 24, 2, 13, 3, 13, 4, 13);
        assert WatchPlaceStore.splitOf(four) == null && WatchPlaceStore.counts(four).equals(split);
        // known-but-single split falls back to card.seasons
        WatchCard k = card(777, "K", 1, c(1, 63), 1, 10);
        assert WatchPlaceStore.counts(k).equals(c(1, 10));
        // «Начать просмотр» opens the first key: specials are skipped
        assert WatchPlaceStore.counts(card(778, "S", 1, null, 0, 5, 3, 8)).keySet().iterator().next() == 3;
        assert WatchPlaceStore.splitCounts(List.of(24, 13, 13, 13)).equals(split);
        assert WatchPlaceStore.tmdbOf(card, 2, 11).equals(new Place(1, 35)) && WatchPlaceStore.tmdbOf(card, 1, 5).equals(new Place(1, 5));
        assert WatchPlaceStore.lampaOf(card, 1, 35).equals(new Place(2, 11)) && WatchPlaceStore.lampaOf(card, 1, 24).equals(new Place(1, 24));
        assert WatchPlaceStore.lampaOf(card, 1, 25).equals(new Place(2, 1));
        // a running last season keeps the overflow
        assert WatchPlaceStore.lampaOf(card, 1, 64).equals(new Place(4, 14));
        WatchCard real = card(7, "R", 2, null, 1, 10, 2, 8);
        assert WatchPlaceStore.tmdbOf(real, 2, 3).equals(new Place(2, 3)) && WatchPlaceStore.lampaOf(real, 2, 3).equals(new Place(2, 3));
        // end-to-end: Lampa's season 2 of a split single season lists exactly its episodes
        Elt e = el(2, 9);
        List<Elt> items = list(2, 1, 13);
        items.add(e);
        at(hash(card, "alloha", e, items, 4, null, null, true), 2, 9);
    }

    // alt: placed with the other sources' lists, asked for when not proven
    void testAltPlacing() {
        WatchCard card = card(60, "T", 1, c(1, 63), 1, 63);
        List<Elt> items = list(2, 1, 13);
        Elt first = items.get(0), ninth = items.get(8);
        assert hash(card, "alloha", first, items, 4, null, null, true) == null && first.pending && first.wantAlt;
        Alt both = alt().y(24, 13, 13, 13).g(24, 13, 13, 13);
        at(hash(card, "alloha", ninth, items, 4, null, both, true), 1, 33);
        // alt() is not asked for a non-anime card with an unproven season
        WatchCard n = card(77, "N", 0, null, 1, 12, 2, 12);
        Elt x = el(1, 13);
        hash(n, "kodik", x, List.of(x), 2, null, null, false);
        assert x.pending && !x.wantAlt;
        // a Kodik entry of its own (shiki src, no part): pending, wants alt, and is not asked before playback
        WatchCard k = card(95, "K", 1, c(1, 63), 1, 63);
        Elt own = el(1, 3);
        own.src = "shiki:7";
        assert hash(k, "kodik", own, List.of(own), 1, null, null, true) == null && own.pending && own.wantAlt;
        assert !WatchPlaceRow.asks(own, NO_ARM);
        // a part waiting for arm's answer: wantArm, neither asked nor kept
        Elt part = el(1, 1);
        part.src = "shiki:2";
        Map<String, WatchPlace.Part> two = WatchPlace.nbParts(List.of(new WatchPlace.NbEpisode("1", "1"), new WatchPlace.NbEpisode("2", "1")));
        part.part = () -> two.get("2");
        WatchCard jo = card(45790, "J", 6, null, 1, 26, 2, 48, 3, 39, 4, 39, 5, 38, 6, 12);
        hash(jo, "narutobased", part, List.of(part), 1, null, null, true);
        assert part.pending && part.wantArm && WatchPlaceRow.waiting(part, NO_ARM) && !WatchPlaceRow.asks(part, NO_ARM);
        // a plain unproven row is asked
        Elt plain = el(2, 3);
        hash(card(6, "Y", 0, null, 1, 12, 2, 12), "alloha", plain, List.of(plain), 2, null, null, true);
        assert WatchPlaceRow.asks(plain, NO_ARM);
    }

    // rekey / answers: an answer saved after the list was drawn moves the elements; answers TMDB's renumbering voided are not applied
    void testAnswersPlacing() {
        WatchCard r = card(70, "R", 0, null, 1, 12, 2, 12);
        List<Elt> items = list(2, 1, 2);
        hash(r, "alloha", items.get(1), items, 2, null, null, true);
        assert items.get(1).pending;
        at(hash(r, "alloha", items.get(1), items, 2, "{\"std\":1}", null, true), 2, 2);
        assert !items.get(1).pending;
        // the sizes an answer stands on
        assert WatchPlaceStore.stands(new int[] {24, 13}, c(1, 24, 2, 13, 3, 13));
        assert WatchPlaceStore.stands(new int[] {24, 13}, c(1, 24, 2, 15));
        assert !WatchPlaceStore.stands(new int[] {24, 13}, c(1, 25, 2, 13));
        assert !WatchPlaceStore.stands(new int[] {63}, c(1, 24, 2, 39));
        WatchCard c81 = card(81, "N", 2, null, 1, 12, 2, 12);
        String stored = "{\"std\":1,\"t\":1,\"c\":[12,12]}";
        Elt el = el(2, 3);
        at(hash(c81, "x", el, List.of(el), 2, stored, null, true), 2, 3);
        WatchCard grown = card(81, "N", 2, null, 1, 13, 2, 12);
        Elt el2 = el(2, 3);
        assert hash(grown, "x", el2, List.of(el2), 2, stored, null, true) == null;
        // the menu offers the reset only for a title that has answers
        assert !WatchPlaceStore.answered(new JSONObject("{\"t\":1,\"c\":[12]}"), c(1, 12));
        assert WatchPlaceStore.answered(new JSONObject("{\"std\":1,\"t\":1}"), c(1, 12));
        assert !WatchPlaceStore.answered(null, c(1, 12));
    }

    // save: the answers stored per title with their sizes
    void testSave() {
        WatchCard card = card(80, "O", 1, c(1, 63), 1, 63);
        JSONObject all = new JSONObject("{\"tmdb_80\":{\"std\":1,\"alloha:2\":0,\"t\":1,\"c\":[63]}}");
        Map<String, Object> patch = new LinkedHashMap<>();
        patch.put("parts", new int[] {24, 13, 13, 13});
        patch.put("std", null);
        patch.put("alloha:2", null);
        WatchPlaceStore.save(all, card, patch, 5);
        JSONObject saved = all.getJSONObject("tmdb_80");
        assert saved.getJSONArray("parts").toString().equals("[24,13,13,13]") && saved.getJSONArray("c").toString().equals("[63]");
        assert saved.getLong("t") > 1 && !saved.has("std") && !saved.has("alloha:2");
        WatchPlaceStore.save(all, card, null, 6);
        assert new java.util.TreeSet<>(all.getJSONObject("tmdb_80").keySet()).toString().equals("[c, t]");
        // answers given for other sizes than TMDB has now are dropped before the new one is written
        JSONObject old = new JSONObject("{\"tmdb_80\":{\"std\":1,\"t\":1,\"c\":[12,12]}}");
        WatchPlaceStore.save(old, card, Map.of("x:1", 0), 7);
        assert !old.getJSONObject("tmdb_80").has("std") && old.getJSONObject("tmdb_80").getInt("x:1") == 0;
    }

    // answers on the server: the newest answer of a title wins, the rest is united
    void testMerge() {
        JSONObject mine = new JSONObject("{\"a\":{\"std\":1,\"t\":5},\"b\":{\"t\":9},\"d\":{\"std\":1}}");
        JSONObject theirs = new JSONObject("{\"a\":{\"parts\":[12,12],\"t\":7},\"b\":{\"std\":1,\"t\":3},\"c\":{\"std\":1,\"t\":1},\"junk\":5}");
        JSONObject m = WatchPlaceStore.merge(mine, theirs);
        assert m.getJSONObject("a").similar(theirs.getJSONObject("a")) && m.getJSONObject("b").similar(mine.getJSONObject("b"))
            && m.getJSONObject("c").similar(theirs.getJSONObject("c")) && m.getJSONObject("d").similar(mine.getJSONObject("d")) && m.length() == 4;
        assert WatchPlaceStore.merge(mine, null).similar(mine);
    }

    // arm(): one request per id, cached, a failure never throws, the oldest answers go first
    void testArmStore() {
        long now = System.currentTimeMillis();
        WatchCard card = card(45790, "J", 0, null, 1, 1);
        List<WatchPlace.PartEntry> all = List.of(new WatchPlace.PartEntry("1", 1, 1), new WatchPlace.PartEntry("2", 1, 1), new WatchPlace.PartEntry("1", 1, 1));
        LinkedHashMap<String, WatchPlace.Arm> arms = new LinkedHashMap<>();
        assert WatchPlaceStore.armTodo(card, all, arms, java.util.Set.of(), now).equals(List.of("1", "2"));
        assert WatchPlaceStore.armUrl("1").equals("https://arm.haglund.dev/api/v2/ids?source=myanimelist&id=1");
        WatchPlaceStore.armPut(arms, "1", WatchPlaceStore.armFound(new JSONObject("{\"themoviedb\":45790,\"themoviedb-season\":5}"), now));
        WatchPlaceStore.armPut(arms, "2", WatchPlaceStore.armFailed(now));
        assert WatchPlaceStore.armOf(arms, "1", now).s() == 5 && WatchPlaceStore.armOf(arms, "1", now).d() == 45790 && WatchPlaceStore.armOf(arms, "2", now).e();
        assert WatchPlaceStore.armTodo(card, all, arms, java.util.Set.of(), now).isEmpty();
        // not a TMDB card, or being asked
        assert WatchPlaceStore.armTodo(card("kp_5", 5), all, new LinkedHashMap<>(), java.util.Set.of(), now).isEmpty();
        assert WatchPlaceStore.armTodo(card, all, new LinkedHashMap<>(), java.util.Set.of("1"), now).equals(List.of("2"));
        // a 200 without a TMDB mapping counts as failed (u), asked again soon
        WatchPlace.Arm none = WatchPlaceStore.armFound(new JSONObject("{\"themoviedb\":null,\"themoviedb-season\":null}"), now);
        assert none.e() && none.u() && none.d() == 0 && none.s() == 0 && !WatchPlaceStore.armFailed(now).u();
        // the oldest answers go first
        for (int i = 0; i < 510; i++) arms.put("m" + (1000 + i), new WatchPlace.Arm(now, 1, 1, false, false));
        WatchPlaceStore.armPut(arms, "6", WatchPlaceStore.armFound(new JSONObject("{\"themoviedb\":45790,\"themoviedb-season\":5}"), now));
        WatchPlaceStore.armTrim(arms);
        assert arms.size() == 500 && WatchPlaceStore.armOf(arms, "6", now).s() == 5 && WatchPlaceStore.armOf(arms, "1000", now) == null;
    }

    static WatchCard card(String id, int tmdbId) {
        return new WatchCard(id, tmdbId, "K", true, 0, List.of(), null);
    }

    // alt: fetched once per card, kept 12 h; the lists parsed from TMDB's and YummyAnime's answers
    void testAltData() {
        long now = System.currentTimeMillis();
        Alt have = alt().y(24, 13, 13, 13);
        have.t = now;
        have.aKnown = true;
        assert WatchPlaceStore.altFresh(have, now, 0, false);
        have.t = now - 43200001L;
        assert !WatchPlaceStore.altFresh(have, now, 0, false);
        have.t = now;
        // the Kinopoisk id turned up
        assert !WatchPlaceStore.altFresh(have, now, 5, false);
        have.k = 5;
        assert WatchPlaceStore.altFresh(have, now, 5, false);
        // YummyAnime's parts not found yet but the card's order urls came: asked again after 10 min
        Alt none = alt();
        none.t = now - 700000L;
        none.aKnown = true;
        assert !WatchPlaceStore.altFresh(none, now, 0, true) && WatchPlaceStore.altFresh(none, now, 0, false);
        assert WatchPlaceStore.altChanged(null, have) && !WatchPlaceStore.altChanged(have, alt().y(24, 13, 13, 13)) && WatchPlaceStore.altChanged(have, alt());

        // TMDB "Seasons" group -> runs of regular episodes
        List<TmdbSeason> seasons = List.of(new TmdbSeason(0, 44), new TmdbSeason(1, 63));
        JSONObject detail = new JSONObject().put("groups", new JSONArray().put(grp(run(1, 1, 24))).put(grp(run(1, 38, 50))).put(grp(run(1, 25, 37)))
            .put(grp(run(0, 1, 24))).put(grp(run(1, 51, 63))));
        assert Arrays.equals(WatchPlaceStore.groupsOf(seasons, detail), new int[] {24, 13, 13, 13});
        JSONObject bad = new JSONObject().put("groups", new JSONArray().put(grp(concat(run(1, 1, 24), run(1, 30, 31)))).put(grp(run(1, 25, 29))));
        assert WatchPlaceStore.groupsOf(seasons, bad) == null;
        assert WatchPlaceStore.groupsPick(new JSONArray("[{\"id\":\"g1\",\"type\":6},{\"id\":\"g2\",\"type\":5}]")).equals("g1");
        assert WatchPlaceStore.groupsPick(new JSONArray("[{\"id\":\"g1\",\"type\":6},{\"id\":\"g3\",\"type\":6}]")) == null;

        // the Absolute group: the smallest type 2, season 0 left out, positions not raw orders (a repeated order keeps TMDB's sequence)
        JSONArray list = new JSONArray("[{\"id\":\"x6\",\"type\":6},{\"id\":\"big\",\"type\":2,\"episode_count\":9},{\"id\":\"abs\",\"type\":2,\"episode_count\":5}]");
        List<TmdbSeason> two = List.of(new TmdbSeason(1, 3), new TmdbSeason(2, 2));
        assert WatchPlaceStore.runsPick(two, list).equals("abs");
        JSONObject abs = new JSONObject("{\"groups\":[{\"episodes\":[{\"order\":0,\"season_number\":0,\"episode_number\":1}]},{\"episodes\":["
            + "{\"order\":2,\"season_number\":2,\"episode_number\":1},{\"order\":0,\"season_number\":1,\"episode_number\":1},"
            + "{\"order\":1,\"season_number\":1,\"episode_number\":2},{\"order\":1,\"season_number\":1,\"episode_number\":3},"
            + "{\"order\":5,\"season_number\":2,\"episode_number\":2}]}]}");
        assert Arrays.deepEquals(WatchPlaceStore.runsOf(abs), new int[][] {{1, 1, 1, 3}, {4, 2, 1, 2}});
        // one TMDB season, no type 2 group: none
        assert WatchPlaceStore.runsPick(List.of(new TmdbSeason(1, 3)), list) == null;
        assert WatchPlaceStore.runsPick(two, new JSONArray("[{\"id\":\"x6\",\"type\":6}]")) == null;
        assert WatchPlaceStore.runsOf(new JSONObject("{}")) == null;

        // YummyAnime's TV parts by the Kinopoisk id: an announced part (aired: 0) is not a season yet
        JSONObject full = new JSONObject("{\"viewing_order\":[{\"anime_id\":1,\"anime_url\":\"a1\",\"type\":{\"alias\":\"tv\"}},{\"anime_id\":9,\"anime_url\":\"m\",\"type\":{\"alias\":\"movie\"}},"
            + "{\"anime_id\":2,\"anime_url\":\"a2\",\"type\":{\"alias\":\"tv\"}},{\"anime_id\":3,\"type\":{\"alias\":\"tv\"}},{\"anime_id\":4,\"anime_url\":\"a4\",\"type\":{\"alias\":\"tv\"}}]}");
        List<JSONObject> tv = WatchPlaceStore.yummyTv(full, new JSONObject("{\"anime_url\":\"first\"}"));
        assert tv.size() == 4 && WatchPlaceStore.yummyPath(tv.get(0)).equals("/anime/a1?need_videos=false") && WatchPlaceStore.yummyPath(tv.get(2)).equals("/anime/3?need_videos=false");
        List<WatchPlaceStore.YummyPart> got = new ArrayList<>();
        int[][] eps = {{24, 24}, {13, 13}, {13, 13}, {12, 0}};
        for (int[] e : eps) got.add(WatchPlaceStore.yummyPart(new JSONObject().put("episodes", new JSONObject().put("count", e[0]).put("aired", e[1]))));
        assert Arrays.equals(WatchPlaceStore.yummyParts(got).parts(), new int[] {24, 13, 13});
        // a hole inside is no list; no viewing order: the page itself is the one part
        List<WatchPlaceStore.YummyPart> hole = List.of(new WatchPlaceStore.YummyPart(24, "1"), new WatchPlaceStore.YummyPart(0, "2"), new WatchPlaceStore.YummyPart(13, "3"));
        assert WatchPlaceStore.yummyParts(hole).parts() == null && WatchPlaceStore.yummyParts(hole).ids().size() == 3;
        assert WatchPlaceStore.yummyTv(new JSONObject("{}"), new JSONObject("{\"anime_url\":\"first\"}")).size() == 1;
        // a card whose own page is not TV (Squishy! Black Clover: an ONA in Black Clover's order): the franchise's TV parts are
        // another show's seasons, the page itself is the one part (else Black Clover TV lands on the ONA's S1E1)
        JSONObject ona = new JSONObject(full.toString()).put("type", new JSONObject().put("alias", "ona"));
        List<JSONObject> own = WatchPlaceStore.yummyTv(ona, new JSONObject("{\"anime_url\":\"first\"}"));
        assert own.size() == 1 && WatchPlaceStore.yummyPath(own.get(0)).equals("/anime/first?need_videos=false");
        assert WatchPlaceStore.yummyTv(new JSONObject(full.toString()).put("type", new JSONObject().put("alias", "tv")), new JSONObject("{}")).size() == 4;
        // the YummyAnime fetch keeps the parts' shikimori ids
        WatchPlaceStore.YummyPart withId = WatchPlaceStore.yummyPart(new JSONObject("{\"episodes\":{\"count\":24,\"aired\":24},\"remote_ids\":{\"shikimori_id\":100}}"));
        assert withId.episodes() == 24 && withId.shiki().equals("100");
        assert WatchPlaceStore.yummyPart(new JSONObject("{\"episodes\":{\"count\":9},\"remote_ids\":{\"myanimelist_id\":55}}")).shiki().equals("55");
        assert WatchPlaceStore.yummyPart(new JSONObject("{\"episodes\":{\"count\":9}}")).episodes() == 9;
    }

    static JSONObject grp(JSONArray episodes) {
        return new JSONObject().put("episodes", episodes);
    }

    static JSONArray run(int s, int a, int b) {
        JSONArray o = new JSONArray();
        for (int e = a; e <= b; e++) o.put(new JSONObject().put("season_number", s).put("episode_number", e));
        return o;
    }

    static JSONArray concat(JSONArray a, JSONArray b) {
        for (int i = 0; i < b.length(); i++) a.put(b.get(i));
        return a;
    }

    // "По сериям": the pinned row and season
    void testPins() {
        Elt a = el(2, 8), b = new Elt(null, null), cc = el(2, 9);
        a.place = new Place(2, 8);
        cc.place = new Place(2, 9);
        List<PinRow<String>> rows = new ArrayList<>(List.of(new PinRow<>("a", a), new PinRow<>("b", b), new PinRow<>("c", cc)));
        assert "c".equals(WatchPlaceRow.pinRow(new Place(2, 9), rows));
        assert WatchPlaceRow.pinRow(new Place(3, 1), rows) == null;
        // an episode whose place is not proven is found by its own numbers; a proven one wins
        List<PinRow<String>> withD = new ArrayList<>(rows);
        withD.add(new PinRow<>("d", el(3, 1)));
        assert "d".equals(WatchPlaceRow.pinRow(new Place(3, 1), withD));
        // a source numbering by its own releases (Kodik's parts: an OVA as season 2) is not taken by its numbers
        Elt kodik = el(3, 1);
        kodik.src = "shiki:5";
        List<PinRow<String>> withK = new ArrayList<>(rows);
        withK.add(new PinRow<>("k", kodik));
        assert WatchPlaceRow.pinRow(new Place(3, 1), withK) == null;
        List<PinRow<String>> eFirst = new ArrayList<>(List.of(new PinRow<>("e", el(2, 9))));
        eFirst.addAll(rows);
        assert "c".equals(WatchPlaceRow.pinRow(new Place(2, 9), eFirst));
        // a film has no pin: the voice's first row
        assert "a".equals(WatchPlaceRow.pinRow(null, rows));
        assert WatchPlaceRow.<String>pinRow(null, List.of()) == null;
        assert WatchPlaceRow.pinSeason(new Place(2, 9), List.of("Сезон 1", "Сезон 2")) == 1;
        assert WatchPlaceRow.pinSeason(new Place(5, 1), List.of("Сезон 1", "Сезон 2")) == -1;
        assert WatchPlaceRow.pinSeason(new Place(2, 1), null) == -1;
        // per voice the proven row wins; a voice without the episode gives no row
        Elt a9 = el(1, 9);
        Elt p9 = el(2, 9);
        p9.place = new Place(2, 9);
        Elt b9 = el(2, 9);
        Elt c3 = el(2, 3);
        c3.place = new Place(2, 3);
        List<VRow> vrows = List.of(new VRow(0, "A", a9), new VRow(1, "A", p9), new VRow(1, "B", b9), new VRow(1, "C", c3));
        List<VRow> picked = WatchPlaceRow.pinVariants(new Place(2, 9), vrows);
        assert picked.size() == 2 && picked.get(0).voice().equals("A") && picked.get(0).season() == 1 && picked.get(1).voice().equals("B") && picked.get(1).season() == 1;
        assert WatchPlaceRow.pinVariants(new Place(2, 9), null).isEmpty();
    }

    static Rec rec(int s, int e, int idx) {
        return new Rec(new Place(s, e), idx);
    }

    static void target(WatchPlaceRow.Target t, int s, int e, int idx) {
        assert t.pin().equals(new Place(s, e)) && t.s() == idx : t;
    }

    // «Продолжить»: the next episode when finished, on absolutely numbered seasons too
    void testResumeTarget() {
        Map<Integer, Integer> counts = c(1, 12, 2, 12, 3, 10);
        target(WatchPlaceRow.resumeTarget(rec(2, 11, 1), counts, 40, null), 2, 11, 1);
        target(WatchPlaceRow.resumeTarget(rec(2, 11, 1), counts, 90, null), 2, 12, 1);
        target(WatchPlaceRow.resumeTarget(rec(2, 12, 1), counts, 95, null), 3, 1, 2);
        target(WatchPlaceRow.resumeTarget(rec(3, 10, 2), counts, 100, null), 3, 10, 2);

        Map<Integer, Integer> op = opCounts();
        Function<int[], Rec> r = se -> new Rec(new Place(se[0], se[1]), se[0] - 1);
        target(WatchPlaceRow.resumeTarget(r.apply(new int[] {22, 1112}), op, 95, RUNS), 22, 1113, 21);
        target(WatchPlaceRow.resumeTarget(r.apply(new int[] {1, 61}), op, 95, RUNS), 2, 62, 0);
        target(WatchPlaceRow.resumeTarget(r.apply(new int[] {22, 1155}), op, 95, RUNS), 23, 1156, 21);
        target(WatchPlaceRow.resumeTarget(r.apply(new int[] {22, 1112}), op, 40, RUNS), 22, 1112, 21);
        target(WatchPlaceRow.resumeTarget(r.apply(new int[] {22, 1112}), op, 95, null), 22, 1113, 21);
        // the last season runs on past what TMDB knows
        target(WatchPlaceRow.resumeTarget(r.apply(new int[] {23, 1180}), op, 95, RUNS), 23, 1181, 22);
        // a per-season show is unchanged, with or without runs
        target(WatchPlaceRow.resumeTarget(rec(2, 12, 1), counts, 95, new int[][] {{1, 1, 1, 12}, {13, 2, 1, 12}, {25, 3, 1, 10}}), 3, 1, 2);
        // an old record (counted from 1) is read as TMDB's number
        Alt alt = alt().a(RUNS).ys("21");
        Rec old = new Rec("kodik", "", 21, 500, new Place(22, 24));
        Rec fresh = WatchPlaceRow.recOf(alt, old, op);
        assert fresh.p().equals(new Place(22, 1112)) && old.p().equals(new Place(22, 24)) && fresh.b().equals("kodik");
        target(WatchPlaceRow.resumeTarget(fresh, op, 95, RUNS), 22, 1113, 21);
        target(WatchPlaceRow.resumeTarget(fresh, op, 40, RUNS), 22, 1112, 21);
        assert WatchPlaceRow.recOf(alt, new Rec("", "", 0, 0, new Place(22, 1112)), op).p().equals(new Place(22, 1112));
    }

    // lastSeen: Lampa's timeline by card link and by title key; the newest wins, a tie goes to the later episode
    void testLastSeen() {
        Map<Integer, Integer> counts = c(1, 5, 2, 5);
        Map<String, Mark> marks = new LinkedHashMap<>();
        List<String> names = Arrays.asList(null, "X");
        assert WatchPlaceRow.lastSeen(marks, "tv_7", names, HASH, counts, null) == null;
        marks.put("a", new Mark("tv_7", 1, 5, 40, 100));
        marks.put("h:23X", new Mark("", 0, 0, 26, 200));
        assert WatchPlaceRow.lastSeen(marks, "tv_7", names, HASH, counts, null).equals(new WatchPlaceRow.Seen(2, 3, 26, 200));
        marks.put("a", new Mark("tv_7", 1, 5, 40, 0));
        marks.put("h:23X", new Mark("", 0, 0, 26, 0));
        marks.put("h:14X", new Mark("", 0, 0, 10, 0));
        assert WatchPlaceRow.lastSeen(marks, "tv_7", names, HASH, counts, null).equals(new WatchPlaceRow.Seen(2, 3, 26, 0));
        marks.put("b", new Mark("tv_8", 2, 5, 50, 999));
        assert WatchPlaceRow.lastSeen(marks, "tv_7", names, HASH, counts, null).equals(new WatchPlaceRow.Seen(2, 3, 26, 0));
        // a position Lampa keeps by the title key only, under TMDB's number (One Piece S22 = 1089..1155)
        Map<String, Mark> op = new LinkedHashMap<>();
        op.put("h:22:1112OP", new Mark("", 0, 0, 50, 7));
        WatchPlaceRow.Seen seen = WatchPlaceRow.lastSeen(op, "tv_37854", List.of("OP", "OP"), HASH, opCounts(), alt().a(RUNS));
        assert seen.season() == 22 && seen.episode() == 1112;
    }

    // remember: the source, voice and place of the last played episode
    void testRemember() {
        LinkedHashMap<String, Rec> all = new LinkedHashMap<>();
        Elt el = el(1, 4);
        el.place = new Place(1, 4);
        WatchPlaceRow.remember(all, "tmdb_1", "kodik", "Voice", 2, el(1, 1), 1);
        // no proven place: the source and voice are still kept, without p
        assert all.keySet().equals(java.util.Set.of("tmdb_1")) && all.get("tmdb_1").b().equals("kodik") && all.get("tmdb_1").v().equals("Voice") && all.get("tmdb_1").p() == null;
        WatchPlaceRow.remember(all, "tmdb_1", "kodik", "Voice", 2, el, 2);
        assert all.get("tmdb_1").p().equals(new Place(1, 4)) && all.get("tmdb_1").s() == 2;
        WatchPlaceRow.remember(all, "tmdb_2", "kodik", "", 0, el, 3);
        WatchPlaceRow.remember(all, "tmdb_1", "alloha", "V2", 0, el, 4);
        assert new ArrayList<>(all.keySet()).equals(List.of("tmdb_2", "tmdb_1")) && all.get("tmdb_1").b().equals("alloha");
        // unproven place, same source: the old place stays, the voice moves; another source: the old place goes
        long t0 = all.get("tmdb_1").t();
        WatchPlaceRow.remember(all, "tmdb_1", "alloha", "V3", 0, el(1, 1), 5);
        assert all.get("tmdb_1").t() == t0 && all.get("tmdb_1").p().equals(new Place(1, 4)) && all.get("tmdb_1").v().equals("V3");
        WatchPlaceRow.remember(all, "tmdb_1", "turbo", "V4", 1, el(1, 1), 6);
        assert all.get("tmdb_1").b().equals("turbo") && all.get("tmdb_1").p() == null;
        WatchPlaceRow.remember(all, "tmdb_1", "alloha", "V2", 0, el, 7);
        for (int i = 3; i <= 101; i++) WatchPlaceRow.remember(all, "tmdb_" + i, "kodik", "", 0, el, 8);
        List<String> keys = new ArrayList<>(all.keySet());
        assert keys.size() == 100 && !keys.contains("tmdb_2") && keys.get(0).equals("tmdb_1") && keys.get(99).equals("tmdb_101");
        // a row without a season is not remembered
        int before = all.size();
        WatchPlaceRow.remember(all, "tmdb_500", "kodik", "", 0, new Elt(null, null), 9);
        assert all.size() == before;
    }

    // startSeason: the season the episodes screen opens on
    void testStartSeason() {
        Map<Integer, Integer> counts = c(1, 10, 2, 8);
        Map<String, Mark> marks = new LinkedHashMap<>();
        Function<Rec, WatchPlaceRow.Resume> resume = stored -> WatchPlaceRow.resumeOf(stored, marks, "tv_9", Arrays.asList("Z", null), "Z", HASH, counts, null);
        Function<int[], Rec> rec = se -> new Rec("turbo", "", 0, se[2], new Place(se[0], se[1]));
        assert WatchPlaceRow.startSeason(counts, resume.apply(null)) == 1;
        assert WatchPlaceRow.startSeason(counts, resume.apply(rec.apply(new int[] {2, 3, 500}))) == 2;
        marks.put("h:110Z", new Mark("", 0, 0, 95, 0));
        assert WatchPlaceRow.startSeason(counts, resume.apply(rec.apply(new int[] {1, 10, 500}))) == 2;
        marks.clear();
        marks.put("a", new Mark("tv_9", 2, 2, 30, 900));
        assert WatchPlaceRow.startSeason(counts, resume.apply(rec.apply(new int[] {1, 4, 500}))) == 2;
        marks.put("a", new Mark("tv_9", 2, 2, 30, 100));
        assert WatchPlaceRow.startSeason(counts, resume.apply(rec.apply(new int[] {1, 4, 500}))) == 1;
        assert WatchPlaceRow.startSeason(counts, resume.apply(null)) == 2;
        marks.clear();
        assert WatchPlaceRow.startSeason(counts, resume.apply(rec.apply(new int[] {5, 1, 500}))) == 1;
        // One Piece: the same season for a finished S22E1112, the next for a finished S22E1155
        Map<Integer, Integer> op = opCounts();
        Alt alt = alt().a(RUNS);
        Function<Rec, WatchPlaceRow.Resume> opResume = stored -> WatchPlaceRow.resumeOf(stored, marks, "tv_37854", Arrays.asList("OP", null), "OP", HASH, op, alt);
        marks.put("h:22:1112OP", new Mark("", 0, 0, 95, 0));
        assert WatchPlaceRow.startSeason(op, opResume.apply(new Rec("kodik", "", 0, 500, new Place(22, 1112)))) == 22;
        marks.put("h:22:1155OP", new Mark("", 0, 0, 95, 0));
        assert WatchPlaceRow.startSeason(op, opResume.apply(new Rec("kodik", "", 0, 500, new Place(22, 1155)))) == 23;
        // an old record (counted from 1) is read as TMDB's number
        marks.clear();
        marks.put("h:22:1112OP", new Mark("", 0, 0, 95, 0));
        assert WatchPlaceRow.startSeason(op, opResume.apply(new Rec("kodik", "", 21, 500, new Place(22, 24)))) == 22;
        marks.put("h:22:1112OP", new Mark("", 0, 0, 0, 0));
        assert WatchPlaceRow.startSeason(op, opResume.apply(new Rec("kodik", "", 0, 500, new Place(22, 67)))) == 22;
        // without the runs the same record stays in its season
        assert WatchPlaceRow.startSeason(op, WatchPlaceRow.resumeOf(new Rec("kodik", "", 0, 500, new Place(22, 1112)), marks, "tv_37854", Arrays.asList("OP", null), "OP", HASH, op, alt())) == 22;
    }

    // the OP rows through hashOf: the key is TMDB's number, the span comes from the row
    void testRunOnRows() {
        Map<Integer, Integer> counts = opCounts();
        int[] seasonKv = new int[SIZES.length * 2];
        for (int i = 0; i < SIZES.length; i++) {
            seasonKv[2 * i] = i + 1;
            seasonKv[2 * i + 1] = SIZES[i];
        }
        WatchCard op = new WatchCard("tmdb_37854", 37854, "OP", true, 23, tmdbSeasons(seasonKv), null);
        Alt alt = alt().a(RUNS).ys("21");
        int[][] r2 = {{1, 61}, {62, 77}, {78, 91}, {92, 130}, {131, 144}, {145, 195}, {196, 228}, {229, 263}, {264, 336}, {337, 381}, {382, 407}, {408, 421},
            {422, 456}, {457, 516}, {517, 578}, {579, 628}, {629, 746}, {747, 782}, {783, 889}, {890, 1088}, {1089, 1155}, {1156, 1180}};
        // HDrezka's run-on row (S21 E1112 = TMDB S22E1112): its own key is no other episode's, the legacy mark moves once
        Elt row = el(21, 1112);
        row.span = () -> r2;
        at(hash(op, "rezka2", row, List.of(row), 22, null, alt, true), 22, 1112);
        assert WatchPlaceRow.chained(row, counts);
        assert WatchPlaceRow.migrate("h:22:1112OP", "h:21:1112OP", "h:21:1112OP", false, true);
        // without the span the row is not placed at all: nothing moves
        Elt plain = el(21, 1112);
        assert hash(op, "rezka2", plain, List.of(plain), 22, null, alt, true) == null && !WatchPlaceRow.chained(plain, counts);
        // a chain whose own numbers can be a real episode (a per-season show's S2 E15 placed at S2 E3) keeps the guard
        WatchCard ps = card(9001, "PS", 2, null, 1, 12, 2, 24);
        Elt p = el(2, 15);
        p.span = () -> new int[][] {{1, 12}, {13, 36}};
        at(hash(ps, "rezka2", p, List.of(p), 2, null, alt().a(new int[][] {{1, 1, 1, 12}, {13, 2, 1, 24}}).ys(), true), 2, 3);
        assert !WatchPlaceRow.chained(p, WatchPlaceStore.counts(ps)) && !WatchPlaceRow.migrate("h:23PS", "h:215PS", "h:215PS", false, false);
        // Turbo: hashOf takes the source's season spans from the row and keys the episode by TMDB's number
        int[] bounds = {1, 62, 77, 92, 130, 143, 195, 227, 263, 336, 381, 407, 421, 458, 516, 578, 628, 746, 782, 890, 915, 956, 1085, 1118, 1155, 1180};
        int[][] span = new int[25][];
        for (int i = 1; i <= 25; i++) span[i - 1] = new int[] {i == 1 ? 1 : bounds[i - 1] + 1 + (i == 8 ? 1 : 0), bounds[i]};
        Elt t = el(23, 1112);
        t.span = () -> span;
        at(hash(op, "turbo", t, List.of(t), 25, null, alt, true), 22, 1112);
        assert WatchPlace.key("OP", t.place.season(), t.place.episode()).equals("22:1112OP");
    }

    static List<TmdbSeason> tmdbSeasons(int... kv) {
        List<TmdbSeason> l = new ArrayList<>();
        for (int i = 0; i < kv.length; i += 2) l.add(new TmdbSeason(kv[i], kv[i + 1]));
        return l;
    }

    // the match menu: what the sources' lists make of this episode first, then Lampa's own numbers, a manual pick, no link
    void testOptions() {
        Alt alt = alt().y(24, 13, 13, 13).g(24, 13, 13, 13);
        Q q = q("", "alloha", 2, 9, 1, 12, 4);
        List<WatchPlaceRow.Option> opts = WatchPlaceRow.options(c(1, 63), alt, q);
        // both sources say the same: one row; TMDB has no season 2: no "as in Lampa" row
        assert opts.size() == 3;
        assert opts.get(0).kind().equals("parts") && opts.get(0).place().equals(new Place(1, 33)) && opts.get(0).by().equals("YummyAnime + TMDB");
        assert Arrays.equals(opts.get(0).parts(), new int[] {24, 13, 13, 13});
        Map<String, Object> patch = opts.get(0).patch();
        assert patch.size() == 3 && Arrays.equals((int[]) patch.get("parts"), new int[] {24, 13, 13, 13}) && patch.containsKey("std") && patch.get("std") == null
            && patch.containsKey("alloha:2") && patch.get("alloha:2") == null;
        assert opts.get(1).manual().equals("alloha:2") && opts.get(2).patch().equals(Map.of("alloha:2", 0));
        // what the first row saves places the episode
        JSONObject all = new JSONObject();
        WatchPlaceStore.save(all, card(80, "O", 1, c(1, 63), 1, 63), patch, 9);
        at(WatchPlace.place(WatchPlaceStore.answersOf(all.getJSONObject("tmdb_80")), c(1, 63), true, q, null, NO_ARM).place(), 1, 33);
        // TMDB has the season and as many seasons as the balancer: std for the title plus this season's anchor
        Q x = q("", "x", 2, 3, 1, 12, 2);
        WatchPlaceRow.Option same = WatchPlaceRow.options(c(1, 12, 2, 12), null, x).get(0);
        assert same.kind().equals("same") && same.patch().size() == 3 && Integer.valueOf(1).equals(same.patch().get("std")) && same.patch().get("parts") == null
            && same.patch().containsKey("parts") && Arrays.equals((int[]) same.patch().get("x:2"), new int[] {1, 2, 1});
        // Kodik: its season is its own part number, so no "as in Lampa" row; its own key for the manual pick
        List<WatchPlaceRow.Option> kodik = WatchPlaceRow.options(c(1, 12, 2, 12), null, q("shiki:7", "kodik", 2, 3, 1, 12, 0));
        assert kodik.get(0).manual().equals("shiki:7") && kodik.get(1).patch().equals(Map.of("shiki:7", 0));
        // merged Kodik parts keep answers per part and get no "as in Lampa" row
        Q part = q("shiki:7", "kodik", 3, 2, 1, 13, 0);
        part.part = new WatchPlace.Part(2, new int[] {0, 24, 37, 50}, 1);
        List<WatchPlaceRow.Option> merged = WatchPlaceRow.options(c(1, 63), null, part);
        for (WatchPlaceRow.Option o : merged) assert o.patch().get("std") == null && !o.patch().containsKey("std");
        assert merged.get(0).manual().equals("shiki:7:3") && merged.stream().noneMatch(o -> o.patch().get("shiki:7:3") instanceof int[]);
        at(WatchPlace.place(WatchPlaceStore.answersOf(new JSONObject("{\"shiki:7:3\":[1,1,25]}")), c(1, 63), true, part, null, NO_ARM).place(), 1, 26);
        // a manual pick writes an anchor for this balancer season (the dialog's season 1, episode 15)
        Q d = q("", "alloha", 2, 3, 1, 12, 3);
        JSONObject stored = new JSONObject();
        WatchCard c91 = card(91, "D", 0, null, 1, 24, 2, 12);
        WatchPlaceStore.save(stored, c91, WatchPlaceRow.manualPatch("alloha:2", d.episode, 1, 15), 10);
        at(WatchPlace.place(WatchPlaceStore.answersOf(stored.getJSONObject("tmdb_91")), c(1, 24, 2, 12), true, d, null, NO_ARM).place(), 1, 15);
        // ask before playback: the answer ("as in Lampa") places the first and the playlist
        WatchCard c90 = card(90, "Q", 0, null, 1, 12, 2, 12);
        List<Elt> items = list(2, 1, 2);
        hash(c90, "alloha", items.get(0), items, 2, null, null, true);
        assert WatchPlaceRow.asks(items.get(0), NO_ARM);
        WatchPlaceRow.Option sameOpt = WatchPlaceRow.options(c(1, 12, 2, 12), null, items.get(0).q).get(0);
        JSONObject answered = new JSONObject();
        WatchPlaceStore.save(answered, c90, sameOpt.patch(), 11);
        String json = answered.getJSONObject("tmdb_90").toString();
        at(hash(c90, "alloha", items.get(0), items, 2, json, null, true), 2, 1);
        at(hash(c90, "alloha", items.get(1), items, 2, json, null, true), 2, 2);
        assert !WatchPlaceRow.asks(items.get(1), NO_ARM) && WatchPlaceStore.answered(answered.getJSONObject("tmdb_90"), c(1, 12, 2, 12));
        assert new HashMap<>(WatchPlaceRow.manualPatch("k", 1, 2, 3)).size() == 1;
    }

    // sourceOf: Lampa's episode found in a source's own numbering (TMDB 105009: one season of 63, Lampa's 24/13/13/13)
    static Map<Integer, List<Elt>> list(String src, int... seasonCount) {
        Map<Integer, List<Elt>> by = new java.util.LinkedHashMap<>();
        for (int i = 0; i < seasonCount.length; i += 2) {
            List<Elt> elts = new ArrayList<>();
            for (int e = 1; e <= seasonCount[i + 1]; e++) {
                Elt el = el(seasonCount[i], e);
                el.src = src;
                elts.add(el);
            }
            by.put(seasonCount[i], elts);
        }
        return by;
    }

    void testSourceOf() {
        WatchCard tr = card(105009, "Tokyo Revengers", 1, c(1, 24, 2, 13, 3, 13, 4, 13), 1, 63);
        Place s4e1 = new Place(4, 1);
        // Alloha numbering as Lampa does: its own numbers
        assert Arrays.equals(WatchPlaceRow.sourceOf(tr, "alloha", list("", 1, 24, 2, 13, 3, 13, 4, 13), s4e1, null, true), new int[] {4, 1});
        // one run of 63: the split's place in it
        assert Arrays.equals(WatchPlaceRow.sourceOf(tr, "alloha", list("", 1, 63), s4e1, null, true), new int[] {1, 51});
        // a source without the season: none
        assert WatchPlaceRow.sourceOf(tr, "alloha", list("", 1, 24, 2, 13), s4e1, null, true) == null;
        // Kodik's titles are parts (one Shikimori id each): YummyAnime's TV parts place them
        WatchPlace.Alt alt = new WatchPlace.Alt().y(24, 13, 13, 13).ys("1", "2", "3", "4");
        assert WatchPlaceRow.sourceOf(tr, "kodik", list("shiki:1", 1, 24), s4e1, alt, true) == null;
        assert Arrays.equals(WatchPlaceRow.sourceOf(tr, "kodik", list("shiki:1", 1, 24), new Place(1, 5), alt, true), new int[] {1, 5});
        assert Arrays.equals(WatchPlaceRow.sourceOf(tr, "kodik", list("shiki:4", 1, 13), s4e1, alt, true), new int[] {1, 1});
        // an unproven Kodik entry is still played: an airing show (TMDB 313346: TMDB lists 12, Kodik and YummyAnime 9 aired)
        WatchCard ongoing = card(313346, "Tsuihou", 1, c(1, 12), 1, 12);
        WatchPlace.Alt nine = new WatchPlace.Alt().y(9).ys("63431");
        assert Arrays.equals(WatchPlaceRow.sourceOf(ongoing, "kodik", list("shiki:63431", 1, 9), new Place(1, 1), nine, true), new int[] {1, 1});
        assert Arrays.equals(WatchPlaceRow.sourceOf(ongoing, "kodik", list("shiki:63431", 1, 9), new Place(1, 9), nine, true), new int[] {1, 9});
        assert WatchPlaceRow.sourceOf(ongoing, "kodik", list("shiki:63431", 1, 9), new Place(1, 10), nine, true) == null; // not out yet
        // its second part airing (TMDB 12 + 13, Kodik's own entry 10 so far): the parts before it in YummyAnime's order
        WatchCard two = card(7, "Two", 2, null, 1, 12, 2, 13);
        WatchPlace.Alt parts = new WatchPlace.Alt().y(12, 10).ys("1", "2");
        assert Arrays.equals(WatchPlaceRow.sourceOf(two, "kodik", list("shiki:2", 1, 10), new Place(2, 3), parts, true), new int[] {1, 3});
        assert WatchPlaceRow.sourceOf(two, "kodik", list("shiki:2", 1, 10), new Place(1, 3), parts, true) == null; // part 1 is another entry
        // no card (a worker's page): its own numbers only
        assert Arrays.equals(WatchPlaceRow.sourceOf(null, "alloha", list("", 1, 24, 2, 13, 3, 13, 4, 13), s4e1, null, true), new int[] {4, 1});
        assert WatchPlaceRow.sourceOf(null, "alloha", list("", 1, 63), s4e1, null, true) == null;
    }
}
