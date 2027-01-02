package local.lampanative;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import org.json.JSONArray;
import org.json.JSONObject;

/** The guard of a sync plugin's answer, and the proof that the merge built in passes it for inputs of every kind (fixed seeds). */
class SyncGuardTest {
    // ---- inputs made at random, as a device's store, a file and the last sync's copy are ----

    private static JSONArray card(int id) throws Exception {
        return new JSONArray().put(id).put(id % 3 == 0 ? "tv" : "movie").put("T" + id).put("2020").put("").put(0).put("");
    }

    private static JSONArray entry(long t, int id) throws Exception {
        return new JSONArray().put(t).put(card(id));
    }

    // points: a played one now and then, series' marks by hand as runs, and some a film was left at; cards: how many there are to pick from
    private static JSONObject store(Random rnd, int cards, int listed, int points) throws Exception {
        JSONObject o = new JSONObject();
        JSONObject pts = new JSONObject();
        for (int i = 0; i < points; i++) {
            boolean film = rnd.nextInt(3) == 0;
            int tv = 3 * (1 + rnd.nextInt(cards / 3));
            pts.put("p" + rnd.nextInt(points * 2), new JSONArray().put(rnd.nextInt(3000)).put(3000).put(rnd.nextInt(101)).put(1000 + rnd.nextInt(5000))
                .put(film ? "" : "tv_" + tv).put(film ? 0 : 1 + rnd.nextInt(3)).put(film ? 0 : 1 + rnd.nextInt(20)));
        }
        JSONArray runs = new JSONArray();
        for (int c = 0, n = rnd.nextInt(3); c < n; c++) {
            int first = 1 + rnd.nextInt(10);
            int tv = 3 * (1 + rnd.nextInt(cards / 3));
            runs.put(new JSONArray().put("tv_" + tv).put("Show " + tv).put(new JSONArray().put(new JSONArray().put(1).put(first).put(first + rnd.nextInt(15))
                .put(2000 + rnd.nextInt(3000)).put(rnd.nextBoolean() ? 100 : 0).put(rnd.nextInt(2)))));
        }
        o.put("points", pts).put("runs", runs);
        for (String list : new String[] {"history", "book", "like", "wath"}) {
            JSONArray a = new JSONArray();
            for (int i = 0; i < listed; i++) if (rnd.nextInt(3) != 0) a.put(entry(1000 + rnd.nextInt(400), 1 + rnd.nextInt(cards))); // times repeat: ties
            o.put(list, a);
        }
        JSONObject marks = new JSONObject();
        for (int i = 0, n = rnd.nextInt(8); i < n; i++) marks.put("tv_" + 3 * (1 + rnd.nextInt(cards / 3)), new String[] {"viewed", "thrown", "scheduled"}[rnd.nextInt(3)]);
        o.put("marks", marks);
        JSONArray viewed = new JSONArray();
        for (int i = 0, n = rnd.nextInt(5); i < n; i++) viewed.put(entry(1000 + rnd.nextInt(400), 1 + rnd.nextInt(cards)).put(1).put(1 + rnd.nextInt(5)));
        o.put("viewed", viewed);
        JSONObject last = new JSONObject();
        for (int i = 0, n = rnd.nextInt(4); i < n; i++) last.put("tv_" + 3 * (1 + rnd.nextInt(cards / 3)), new JSONArray().put(1).put(1 + rnd.nextInt(9)).put("online:x").put(0).put("v").put(1000 + rnd.nextInt(400)));
        return o.put("last", last);
    }

    // The store as it is after some time on a device: some of it taken out, some changed, some new, some lost
    private static JSONObject later(Random rnd, JSONObject from, int cards) throws Exception {
        JSONObject o = new JSONObject(from.toString());
        JSONObject fresh = store(rnd, cards, 6, 8);
        for (String list : new String[] {"history", "book", "like", "wath", "viewed"}) {
            JSONArray a = o.getJSONArray(list), out = new JSONArray();
            for (int i = 0; i < a.length(); i++) {
                int roll = rnd.nextInt(10);
                if (roll == 0) continue; // taken out
                JSONArray e = new JSONArray(a.getJSONArray(i).toString());
                if (roll == 1) e.put(0, e.getLong(0) + rnd.nextInt(300) - 100); // played again, or a clock that is behind
                out.put(e);
            }
            JSONArray more = fresh.getJSONArray(list);
            for (int i = 0; i < more.length(); i++) out.put(more.get(i));
            o.put(list, out);
        }
        for (String part : new String[] {"points", "marks", "last"}) {
            JSONObject mine = o.getJSONObject(part), theirs = fresh.getJSONObject(part);
            for (Iterator<String> i = new ArrayList<String>(keys(mine)).iterator(); i.hasNext(); ) {
                String k = i.next();
                int roll = rnd.nextInt(12);
                if (roll == 0) mine.remove(k); // gone from this side: lost, or removed
                else if (roll == 1 && part.equals("marks")) mine.put(k, "viewed");
                else if (roll == 1 && part.equals("points")) mine.put(k, new JSONArray(mine.getJSONArray(k).toString()).put(3, 1000 + rnd.nextInt(9000)));
            }
            for (String k : keys(theirs)) if (rnd.nextBoolean()) mine.put(k, theirs.get(k));
        }
        if (rnd.nextInt(4) == 0) o.put("runs", fresh.getJSONArray("runs"));
        return o;
    }

    private static List<String> keys(JSONObject o) {
        List<String> out = new ArrayList<>();
        for (Iterator<String> i = o.keys(); i.hasNext(); ) out.add(i.next());
        return out;
    }

    private static String file(Random rnd, JSONObject o) throws Exception { // a file of the app's own, as written: counts, runs' time, and a field of a newer version
        o.put("seen", new JSONObject().put("a", rnd.nextInt(5)).put("b", rnd.nextInt(5)));
        o.put("runsAt", 500 + rnd.nextInt(3));
        if (rnd.nextInt(5) == 0) o.put("newer", new JSONArray().put(rnd.nextInt(9)).put("x"));
        return o.toString();
    }

    private static JSONObject scenario(long seed, int cards, int listed, int points) throws Exception {
        Random rnd = new Random(seed);
        JSONObject ancestor = store(rnd, cards, listed, points);
        String base = rnd.nextInt(8) == 0 ? "" : file(rnd, new JSONObject(ancestor.toString()));
        String local = later(rnd, ancestor, cards).toString();
        String remote = rnd.nextInt(10) == 0 ? "" : file(rnd, later(rnd, ancestor, cards));
        String safe = rnd.nextInt(3) == 0 ? base : "";
        String merged = DriveRows.merge(base, safe, local, remote, rnd.nextBoolean() ? "a" : "c", 1000 + rnd.nextInt(5000));
        String why = SyncGuard.check(base, local, remote, merged);
        assert why == null : "seed " + seed + ": " + why;
        // and it is not blind: under the caps, any one thing taken out or moved is refused
        JSONObject o = new JSONObject(merged);
        for (String list : new String[] {"history", "book", "like", "wath"}) {
            JSONArray a = o.getJSONArray(list);
            if (a.length() == 0 || a.length() >= (list.equals("history") ? LocalMine.HISTORY_MAX : LocalMine.BOOK_MAX)) continue;
            int at = rnd.nextInt(a.length());
            JSONObject moved = new JSONObject(merged);
            moved.getJSONArray(list).getJSONArray(at).put(0, a.getJSONArray(at).getLong(0) + 1_000_000 + rnd.nextInt(5));
            assert SyncGuard.check(base, local, remote, moved.toString()) != null : "seed " + seed + ": " + list + " moved";
            // taken out: refused, unless the last sync's copy says one side removed it (the merge, with a base it can't use, kept it)
            String k = a.getJSONArray(at).getJSONArray(1).getString(1) + "_" + a.getJSONArray(at).getJSONArray(1).getInt(0);
            boolean removed = DriveRows.entries(DriveRows.object(base), list).containsKey(k)
                && (!DriveRows.entries(DriveRows.object(local), list).containsKey(k) || !DriveRows.entries(DriveRows.object(remote), list).containsKey(k));
            JSONObject less = new JSONObject(merged);
            less.getJSONArray(list).remove(at);
            assert removed || SyncGuard.check(base, local, remote, less.toString()) != null : "seed " + seed + ": " + list + " taken out";
        }
        JSONObject pts = o.getJSONObject("points");
        if (pts.length() > 0) {
            JSONObject less = new JSONObject(merged);
            less.getJSONObject("points").remove(keys(pts).get(rnd.nextInt(pts.length())));
            assert SyncGuard.check(base, local, remote, less.toString()) != null : "seed " + seed + ": a point taken out";
        }
        return o;
    }

    // The proof that asks the most of the guard: whatever the merge built in answers, the guard takes.
    void testTheMergeBuiltInPassesTheGuard() throws Exception {
        for (long seed = 1; seed <= 400; seed++) scenario(seed, 60 + (int) seed % 90, 40 + (int) seed % 120, 5 + (int) seed % 30);
    }

    // Lists over their caps, and more points than the store keeps: what the caps cut is not a loss, and nothing else goes
    void testTheCapsCutOnlyWhatTheyShould() throws Exception {
        for (long seed = 1000; seed < 1006; seed++) { // history 100, the bookmarks 500
            JSONObject o = scenario(seed, 1500, 1500, 40);
            assert o.getJSONArray("history").length() == LocalMine.HISTORY_MAX && o.getJSONArray("book").length() == LocalMine.BOOK_MAX : "the caps cut in this test: " + o.getJSONArray("history").length() + " " + o.getJSONArray("book").length();
        }
        for (long seed = 2000; seed < 2002; seed++) { // points: 2000 beside the runs
            JSONObject o = scenario(seed, 900, 10, 2600 + (int) (seed - 2000) * 700);
            assert o.getJSONObject("points").length() == LocalMine.POINTS_MAX : o.getJSONObject("points").length();
        }
    }

    // ---- what the guard refuses ----

    private static String[] pair(long seed) throws Exception {
        Random rnd = new Random(seed);
        JSONObject ancestor = store(rnd, 60, 30, 20);
        String base = file(rnd, new JSONObject(ancestor.toString())), local = later(rnd, ancestor, 60).toString(), remote = file(rnd, later(rnd, ancestor, 60));
        return new String[] {base, local, remote, DriveRows.merge(base, "", local, remote, "a", 7000)};
    }

    private static String refuses(String[] p, JSONObject changed) {
        return SyncGuard.check(p[0], p[1], p[2], changed.toString());
    }

    void testAnAnswerThatLosesOrInventsIsRefused() throws Exception {
        String[] p = pair(7);
        assert SyncGuard.check(p[0], p[1], p[2], p[3]) == null;
        JSONObject o = new JSONObject(p[3]);
        // a point gone
        JSONObject less = new JSONObject(p[3]);
        JSONObject pts = less.getJSONObject("points");
        assert pts.length() > 0;
        pts.remove(keys(pts).get(0));
        assert refuses(p, less) != null : "a point lost";
        // a point with a time nobody has, and one of nothing
        JSONObject odd = new JSONObject(p[3]);
        String k = keys(odd.getJSONObject("points")).get(0);
        odd.getJSONObject("points").put(k, odd.getJSONObject("points").getJSONArray(k).put(3, 123456789));
        assert refuses(p, odd) != null : "a time no input has";
        odd = new JSONObject(p[3]);
        odd.getJSONObject("points").put("made-up", new JSONArray().put(1).put(2).put(3).put(4).put("tv_1").put(1).put(1));
        assert refuses(p, odd) != null : "a point no input has";
        // a title gone where nobody removed it, a title made up, a time made up
        JSONObject gone = new JSONObject(p[3]);
        JSONArray h = gone.getJSONArray("book");
        assert h.length() > 3;
        gone.put("book", new JSONArray(h.toString().replaceFirst("^\\[\\[[^\\]]*\\[[^\\]]*\\]\\],?", "[")));
        assert refuses(p, gone) != null : "a title lost";
        JSONObject add = new JSONObject(p[3]);
        add.getJSONArray("like").put(entry(5000, 99999));
        assert refuses(p, add) != null : "a title no input has";
        JSONObject time = new JSONObject(p[3]);
        JSONArray first = time.getJSONArray("history").getJSONArray(0);
        first.put(0, first.getLong(0) + 7);
        assert refuses(p, time) != null : "a time no input has";
        // a mark made up, a mark lost, a count down, a newer version's field dropped, a field made up
        JSONObject mark = new JSONObject(p[3]);
        mark.getJSONObject("marks").put("tv_77777", "viewed");
        assert refuses(p, mark) != null : "a mark no input has";
        JSONObject lost = new JSONObject(p[3]);
        List<String> marks = keys(lost.getJSONObject("marks"));
        if (!marks.isEmpty()) {
            lost.getJSONObject("marks").remove(marks.get(0));
            assert refuses(p, lost) != null || new JSONObject(p[1]).getJSONObject("marks").length() + new JSONObject(p[2]).getJSONObject("marks").length() == 0 : "a mark lost";
        }
        JSONObject seen = new JSONObject(p[3]);
        seen.getJSONObject("seen").put("a", -1);
        assert refuses(p, seen) != null : "a count went down";
        JSONObject fields = new JSONObject(p[3]);
        fields.put("secret", "x");
        assert refuses(p, fields) != null : "a field made up";
        // not a file
        for (String bad : new String[] {"", "[]", "{}", "null", "{\"history\":[]}", "{\"points\":[]}", p[3].substring(0, p[3].length() / 2)}) {
            assert SyncGuard.check(p[0], p[1], p[2], bad) != null : bad;
        }
        assert o.length() > 0;
    }

    // Removed by one side while the other left it: that is the merge's rule, and the guard lets it through. Changed on the other: kept.
    void testARemovalByTheThreeWayRuleIsNotALoss() throws Exception {
        String a = "[5," + card(3) + "]", b = "[6," + card(6) + "]";
        String base = DriveRows.merge("", "", "{\"history\":[" + a + "," + b + "]}", "", "x");
        String local = "{\"history\":[" + a + "]}"; // b taken out here
        String merged = DriveRows.merge(base, "", local, base, "x", 50);
        assert !merged.contains("\"T6\"");
        assert SyncGuard.check(base, local, base, merged) == null;
        String kept = "[9," + card(6) + "]"; // changed on the other side meanwhile: the guard wants it to stay
        String remote = DriveRows.merge(base, "", "{\"history\":[" + a + "," + kept + "]}", base, "y", 60);
        assert SyncGuard.check(base, local, remote, DriveRows.merge(base, "", local, remote, "x", 70)) == null;
        assert SyncGuard.check(base, local, remote, merged) != null : "the title the other side changed is not to go";
    }
}
