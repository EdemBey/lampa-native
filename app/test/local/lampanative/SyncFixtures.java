package local.lampanative;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Inputs of the merge made at random, as a device's store, the file and the last sync's copy are. Shared by SyncGuardTest and by the
 * plugins' repository's test of its own copy of the merge (which compiles this file), so the two are run over the same inputs.
 */
final class SyncFixtures {
    private SyncFixtures() {}

    static JSONArray card(int id) throws Exception {
        return new JSONArray().put(id).put(id % 3 == 0 ? "tv" : "movie").put("T" + id).put("2020").put("").put(0).put("");
    }

    static JSONArray entry(long t, int id) throws Exception {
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

    static List<String> keys(JSONObject o) {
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

    /** {base, safe, local, remote, device, now} of one case, as DriveRows.merge takes them. */
    static String[] inputs(long seed, int cards, int listed, int points) throws Exception {
        Random rnd = new Random(seed);
        JSONObject ancestor = store(rnd, cards, listed, points);
        String base = rnd.nextInt(8) == 0 ? "" : file(rnd, new JSONObject(ancestor.toString()));
        String local = later(rnd, ancestor, cards).toString();
        String remote = rnd.nextInt(10) == 0 ? "" : file(rnd, later(rnd, ancestor, cards));
        String safe = rnd.nextInt(3) == 0 ? base : "";
        return new String[] {base, safe, local, remote, rnd.nextBoolean() ? "a" : "c", String.valueOf(1000 + rnd.nextInt(5000))};
    }
}
