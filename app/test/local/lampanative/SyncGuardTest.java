package local.lampanative;

import java.util.List;
import java.util.Random;
import org.json.JSONArray;
import org.json.JSONObject;

/** The guard of a sync plugin's answer, and the proof that the merge built in passes it for inputs of every kind (fixed seeds). */
class SyncGuardTest {
    private static JSONObject scenario(long seed, int cards, int listed, int points) throws Exception {
        String[] in = SyncFixtures.inputs(seed, cards, listed, points);
        String base = in[0], local = in[2], remote = in[3];
        Random rnd = new Random(seed * 31);
        String merged = DriveRows.merge(in[0], in[1], in[2], in[3], in[4], Long.parseLong(in[5]));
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
            less.getJSONObject("points").remove(SyncFixtures.keys(pts).get(rnd.nextInt(pts.length())));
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
        String[] in = SyncFixtures.inputs(seed, 60, 30, 20);
        return new String[] {in[0], in[2], in[3], DriveRows.merge(in[0], "", in[2], in[3], "a", 7000)};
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
        pts.remove(SyncFixtures.keys(pts).get(0));
        assert refuses(p, less) != null : "a point lost";
        // a point with a time nobody has, and one of nothing
        JSONObject odd = new JSONObject(p[3]);
        String k = SyncFixtures.keys(odd.getJSONObject("points")).get(0);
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
        add.getJSONArray("like").put(SyncFixtures.entry(5000, 99999));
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
        List<String> marks = SyncFixtures.keys(lost.getJSONObject("marks"));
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
        String a = "[5," + SyncFixtures.card(3) + "]", b = "[6," + SyncFixtures.card(6) + "]";
        String base = DriveRows.merge("", "", "{\"history\":[" + a + "," + b + "]}", "", "x");
        String local = "{\"history\":[" + a + "]}"; // b taken out here
        String merged = DriveRows.merge(base, "", local, base, "x", 50);
        assert !merged.contains("\"T6\"");
        assert SyncGuard.check(base, local, base, merged) == null;
        String kept = "[9," + SyncFixtures.card(6) + "]"; // changed on the other side meanwhile: the guard wants it to stay
        String remote = DriveRows.merge(base, "", "{\"history\":[" + a + "," + kept + "]}", base, "y", 60);
        assert SyncGuard.check(base, local, remote, DriveRows.merge(base, "", local, remote, "x", 70)) == null;
        assert SyncGuard.check(base, local, remote, merged) != null : "the title the other side changed is not to go";
    }
}
