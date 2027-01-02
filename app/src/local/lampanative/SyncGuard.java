package local.lampanative;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What a sync plugin's answer must be, whoever wrote the merge (the owner's ask, 2027-01-02: a fix of the merge must not need a release, and
 * no plugin may lose what was watched). The answer is checked against the inputs alone, not by making the merge again: nothing is lost that
 * the documented caps don't cut, nothing is made up, a count never goes down, a field the app doesn't know stays. DriveRows.merge passes it
 * for any inputs (SyncGuardTest); a refusal says what kind of thing was wrong, never which title. No android.* here.
 */
final class SyncGuard {
    private SyncGuard() {}

    // What DriveRows.merge writes; any other key of the answer must be one of the file's own.
    private static final Set<String> KNOWN = Set.of("points", "runs", "runsAt", "history", "book", "like", "wath", "marks", "viewed", "last", "seen");
    private static final String[] LISTS = {"history", "book", "like", "wath", "viewed"};

    private static int max(String list) {
        return switch (list) {
            case "history" -> LocalMine.HISTORY_MAX;
            case "viewed" -> LocalMine.MARKS_MAX;
            default -> LocalMine.BOOK_MAX;
        };
    }

    /** null when the answer may be taken; else what was wrong with it. base, local, remote as DriveRows.merge was given them. */
    static String check(String base, String local, String remote, String merged) {
        JSONObject out = merged == null || !merged.trim().startsWith("{") ? null : DriveRows.object(merged);
        if (out == null || out.length() == 0) return "not a file";
        if (!shape(out)) return "not the shape of the file";
        JSONObject b = DriveRows.object(base), l = DriveRows.object(local), r = DriveRows.object(remote);
        String why = points(b, l, r, out);
        if (why == null) why = lists(b, l, r, out);
        if (why == null) why = keyed("mark", DriveRows.marks(b), DriveRows.marks(l), DriveRows.marks(r), DriveRows.marks(out), -1);
        if (why == null) why = keyed("last choice", DriveRows.lastOf(b), DriveRows.lastOf(l), DriveRows.lastOf(r), DriveRows.lastOf(out), 5);
        if (why == null) why = counts(b, l, r, out);
        if (why == null) why = fields(r, out);
        return why;
    }

    // ---- points ----

    private static String point(JSONArray a) { // the seven values a point has; another writer's extras are not compared
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 7; i++) s.append(DriveRows.canon(a.opt(i))).append(',');
        return s.toString();
    }

    private static String points(JSONObject b, JSONObject l, JSONObject r, JSONObject out) {
        Map<String, Set<String>> titles = new HashMap<>();
        Map<String, JSONArray> inputs = new HashMap<>(); // the least valuable version of each point, by its time
        Map<String, Set<String>> had = new HashMap<>();
        for (JSONObject side : new JSONObject[] {b, l, r}) {
            for (Map.Entry<String, JSONArray> e : MarkRuns.read(side, titles).entrySet()) {
                had.computeIfAbsent(e.getKey(), k -> new HashSet<>()).add(point(e.getValue()));
                inputs.merge(e.getKey(), e.getValue(), (x, y) -> x.optLong(3) <= y.optLong(3) ? x : y);
            }
        }
        Map<String, JSONArray> kept = MarkRuns.read(out, titles);
        for (Map.Entry<String, JSONArray> e : kept.entrySet()) {
            if (!had.getOrDefault(e.getKey(), Set.of()).contains(point(e.getValue()))) return had.containsKey(e.getKey()) ? "a point no input has" : "a point of nothing";
        }
        // what is not there is cut by the caps, or it was lost: cut must take it out of all of them again, and nothing of what is there
        Map<String, JSONArray> all = new HashMap<>(kept);
        for (Map.Entry<String, JSONArray> e : inputs.entrySet()) if (!all.containsKey(e.getKey())) all.put(e.getKey(), e.getValue()); // not all::putIfAbsent: Lint's pass for Android 6 takes no such reference
        MarkRuns.cut(all, titles);
        return all.keySet().equals(kept.keySet()) ? null : "points lost or over the cap";
    }

    // ---- the lists of titles ----

    private static String lists(JSONObject b, JSONObject l, JSONObject r, JSONObject out) {
        for (String list : LISTS) {
            Map<String, Object> ob = DriveRows.entries(b, list), ol = DriveRows.entries(l, list), or = DriveRows.entries(r, list), oo = DriveRows.entries(out, list);
            if (out.optJSONArray(list).length() > max(list)) return "a list over its cap";
            long oldest = Long.MAX_VALUE;
            for (Object e : oo.values()) oldest = Math.min(oldest, ((JSONArray) e).optLong(0));
            for (Map.Entry<String, Object> e : oo.entrySet()) {
                String now = DriveRows.canon(e.getValue());
                if (!now.equals(DriveRows.canon(ob.get(e.getKey()))) && !now.equals(DriveRows.canon(ol.get(e.getKey()))) && !now.equals(DriveRows.canon(or.get(e.getKey())))) {
                    return ob.containsKey(e.getKey()) || ol.containsKey(e.getKey()) || or.containsKey(e.getKey()) ? "a title's entry or time no input has" : "a title no input has";
                }
            }
            Set<String> every = new HashSet<>(ob.keySet());
            every.addAll(ol.keySet());
            every.addAll(or.keySet());
            for (String k : every) {
                if (oo.containsKey(k)) continue;
                Object was = pick(ob.get(k), ol.get(k), or.get(k), 0);
                // removed by a side while the other left it as it was, or pushed out of a full list by newer ones
                if (was != null && !(oo.size() >= max(list) && ((JSONArray) was).optLong(0) <= oldest)) return "a title lost";
            }
        }
        return null;
    }

    // marks and last choices: none made up, none gone but by the three-way rule (time: where the time is in the value, -1 none)
    private static String keyed(String what, Map<String, Object> b, Map<String, Object> l, Map<String, Object> r, Map<String, Object> out, int time) {
        Set<String> every = new HashSet<>(b.keySet());
        every.addAll(l.keySet());
        every.addAll(r.keySet());
        every.addAll(out.keySet());
        for (String k : every) {
            String now = DriveRows.canon(out.get(k));
            if (out.containsKey(k)) {
                if (!now.equals(DriveRows.canon(b.get(k))) && !now.equals(DriveRows.canon(l.get(k))) && !now.equals(DriveRows.canon(r.get(k)))) return "a " + what + " no input has";
            } else if (pick(b.get(k), l.get(k), r.get(k), time) != null) {
                return "a " + what + " lost";
            }
        }
        return null;
    }

    // What DriveRows.three gives for the key, time as there (the newer of two that both changed; this device's on none): null, removed.
    // A mark on a first sync goes by the file's, which is one of the two: the checks here take either.
    private static Object pick(Object b, Object l, Object r, int time) {
        boolean localChanged = !same(l, b), remoteChanged = !same(r, b);
        if (!localChanged) return r;
        if (!remoteChanged) return l;
        if (l == null || r == null) return l == null ? r : l;
        return time < 0 || at(l, time) >= at(r, time) ? l : r;
    }

    private static boolean same(Object a, Object b) {
        return a == null ? b == null : b != null && a.toString().equals(b.toString());
    }

    private static long at(Object entry, int time) {
        return entry instanceof JSONArray a ? a.optLong(time) : 0;
    }

    // ---- the counts of writes, and what the app doesn't know ----

    private static String counts(JSONObject b, JSONObject l, JSONObject r, JSONObject out) {
        TreeMap<String, Long> now = DriveRows.seen(out);
        for (JSONObject side : new JSONObject[] {b, l, r}) {
            for (Map.Entry<String, Long> e : DriveRows.seen(side).entrySet()) {
                if (now.getOrDefault(e.getKey(), -1L) < e.getValue()) return "a count of writes went down";
            }
        }
        return null;
    }

    private static String fields(JSONObject r, JSONObject out) {
        for (Iterator<String> i = r.keys(); i.hasNext(); ) {
            String k = i.next();
            if (!KNOWN.contains(k) && !DriveRows.canon(r.opt(k)).equals(DriveRows.canon(out.opt(k)))) return "a field of a newer version changed";
        }
        for (Iterator<String> i = out.keys(); i.hasNext(); ) {
            String k = i.next();
            if (!KNOWN.contains(k) && !r.has(k)) return "a field made up";
        }
        return null;
    }

    // ---- the shape ----

    private static boolean numbers(JSONArray a, int from, int to) {
        for (int i = from; i < to; i++) if (!(a.opt(i) instanceof Number)) return false;
        return true;
    }

    private static boolean shape(JSONObject o) {
        try {
            Object p = o.opt("points");
            if (!(p instanceof JSONObject pts)) return false;
            for (Iterator<String> i = pts.keys(); i.hasNext(); ) {
                if (!(pts.get(i.next()) instanceof JSONArray a) || a.length() < 7 || !numbers(a, 0, 4) || !(a.opt(4) instanceof String) || !numbers(a, 5, 7)) return false;
            }
            if (!(o.opt("runs") instanceof JSONArray runs)) return false;
            for (int i = 0; i < runs.length(); i++) {
                if (!(runs.get(i) instanceof JSONArray t) || t.length() < 3 || !(t.get(0) instanceof String) || !(t.get(1) instanceof String) || !(t.get(2) instanceof JSONArray rs)) return false;
                for (int j = 0; j < rs.length(); j++) if (!(rs.get(j) instanceof JSONArray x) || x.length() < 5 || !numbers(x, 0, 5)) return false;
            }
            for (String list : LISTS) {
                if (!(o.opt(list) instanceof JSONArray a)) return false;
                for (int i = 0; i < a.length(); i++) {
                    if (!(a.get(i) instanceof JSONArray e) || e.length() < 2 || !(e.get(0) instanceof Number) || !(e.get(1) instanceof JSONArray c) || c.length() < 2
                        || !(c.get(0) instanceof Number) || !(c.get(1) instanceof String)) return false;
                }
            }
            if (!(o.opt("marks") instanceof JSONObject marks)) return false;
            for (Iterator<String> i = marks.keys(); i.hasNext(); ) if (!(marks.get(i.next()) instanceof String)) return false;
            if (!(o.opt("last") instanceof JSONObject last)) return false;
            for (Iterator<String> i = last.keys(); i.hasNext(); ) if (!(last.get(i.next()) instanceof JSONArray a) || a.length() != 6) return false;
            if (!(o.opt("seen") instanceof JSONObject seen)) return false;
            for (Iterator<String> i = seen.keys(); i.hasNext(); ) if (!(seen.get(i.next()) instanceof Number)) return false;
            return o.opt("runsAt") instanceof Number;
        } catch (JSONException e) {
            return false;
        }
    }
}
