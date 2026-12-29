package local.lampanative;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Episodes marked by hand, kept as runs in the store and in Drive's lampax.json (the owner's ask, 2026-12-29: One Piece up to episode 1164
 * was 1164 points of the 2000): {"runs": [["tv_37854", "One Piece", [[season, first, last, updated, percent[, step]], ...]], ...]} beside
 * "points". Only a point nothing was played for goes in: percent 100, or 0 for a mark taken back. In memory there is a point an episode as
 * before: its key comes from the original title in the run (Timeline.key), so reading needs no request. plugin/gdrive.js
 * does the same.
 */
final class MarkRuns {
    private MarkRuns() {}

    static final int HAND_MAX = 6000; // with POINTS_MAX below the 10000 points Lampa keeps: what it dropped would read as taken off

    // A point as LocalMine.json has it: [time, duration, percent, updated, card, season, episode]
    static Map<String, JSONArray> read(JSONObject o, Map<String, Set<String>> titles) {
        Map<String, JSONArray> out = new HashMap<>();
        JSONObject p = o.optJSONObject("points");
        for (Iterator<String> i = p == null ? Collections.emptyIterator() : p.keys(); i.hasNext(); ) {
            String k = i.next();
            JSONArray a = p.optJSONArray(k);
            if (a != null) out.put(k, a);
        }
        JSONArray all = o.optJSONArray("runs");
        int left = HAND_MAX;
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONArray of = all.optJSONArray(i), runs = of == null ? null : of.optJSONArray(2);
            String card = of == null ? "" : of.optString(0), title = of == null ? "" : of.optString(1);
            if (runs == null || title.isEmpty() || !card.startsWith("tv_")) continue;
            titles.computeIfAbsent(card, k -> new TreeSet<>()).add(title);
            for (int j = 0; j < runs.length(); j++) {
                JSONArray r = runs.optJSONArray(j);
                if (r == null || r.optInt(0) <= 0 || r.optInt(1) <= 0) continue;
                for (int e = r.optInt(1); e <= r.optInt(2) && left > 0; e++, left--) {
                    JSONArray point = new JSONArray().put(0).put(0).put(r.optInt(4)).put(r.optLong(3) + r.optInt(5) * (long) (e - r.optInt(1))).put(card).put(r.optInt(0)).put(e);
                    out.merge(Timeline.key(title, r.optInt(0), e), point, (a, b) -> a.optLong(3) >= b.optLong(3) ? a : b);
                }
            }
        }
        return out;
    }

    // The title a point's key is made of, among those known for its card; null: not marked by hand, or none known
    private static String title(String hash, JSONArray p, Map<String, Set<String>> titles) {
        int percent = p.optInt(2), season = p.optInt(5);
        if (p.optInt(0) != 0 || p.optInt(1) != 0 || percent != 0 && percent != 100 || season <= 0 || p.optInt(6) <= 0) return null;
        for (String t : titles.getOrDefault(p.optString(4), Set.of())) if (Timeline.key(t, season, p.optInt(6)).equals(hash)) return t;
        return null;
    }

    private static int max(boolean run) {
        return run ? HAND_MAX : LocalMine.POINTS_MAX;
    }

    // What is kept: HAND_MAX in runs, POINTS_MAX beside them; the marks by hand go first there, then the oldest: where a film was left is worth more.
    // A series' last episode watched stays whatever its age: where to go on from (the owner's ask, 2026-12-29).
    static void cut(Map<String, JSONArray> points, Map<String, Set<String>> titles) {
        if (points.size() <= LocalMine.POINTS_MAX) return;
        for (boolean run : new boolean[] {true, false}) {
            List<Map.Entry<String, JSONArray>> all = new ArrayList<>();
            for (Map.Entry<String, JSONArray> e : points.entrySet()) if (title(e.getKey(), e.getValue(), titles) != null == run) all.add(e);
            if (all.size() <= max(run)) continue;
            Map<String, long[]> last = new HashMap<>(); // card -> {season, episode}
            for (Map.Entry<String, JSONArray> e : all) {
                JSONArray p = e.getValue();
                if (p.optInt(5) > 0 && p.optInt(2) >= 90) last.merge(p.optString(4), new long[] {p.optInt(5), p.optInt(6)}, (a, b) -> a[0] > b[0] || a[0] == b[0] && a[1] >= b[1] ? a : b);
            }
            all.sort(Comparator.<Map.Entry<String, JSONArray>>comparingInt(e -> last(e.getValue(), last) ? 1 : 0).thenComparingInt(e -> LocalMine.byHand(e.getValue().optInt(1), e.getValue().optInt(2)) ? 0 : 1)
                .thenComparingLong(e -> e.getValue().optLong(3))
                .thenComparingInt(e -> e.getValue().optInt(5)).thenComparingInt(e -> e.getValue().optInt(6)).thenComparing(Map.Entry::getKey)); // the same ones on every device
            List<String> gone = new ArrayList<>();
            for (int i = 0; i < all.size() - max(run); i++) gone.add(all.get(i).getKey());
            points.keySet().removeAll(new java.util.HashSet<>(gone));
        }
    }

    private static boolean last(JSONArray p, Map<String, long[]> last) {
        long[] l = last.get(p.optString(4));
        return l != null && p.optInt(2) >= 90 && p.optInt(5) == l[0] && p.optInt(6) == l[1];
    }

    // "points" and "runs" (there also when empty: a file without it was written by a version that knows none)
    static void write(JSONObject out, Map<String, JSONArray> points, Map<String, Set<String>> titles) throws JSONException {
        List<Map.Entry<String, JSONArray>> single = new ArrayList<>();
        Map<String, Map<String, Map<Integer, TreeMap<Integer, long[]>>>> hand = new TreeMap<>(); // card, title, season, episode -> {updated, percent}
        for (Map.Entry<String, JSONArray> e : points.entrySet()) {
            JSONArray p = e.getValue();
            String t = title(e.getKey(), p, titles);
            if (t == null) single.add(e);
            else hand.computeIfAbsent(p.optString(4), k -> new TreeMap<>()).computeIfAbsent(t, k -> new TreeMap<>())
                .computeIfAbsent(p.optInt(5), k -> new TreeMap<>()).put(p.optInt(6), new long[] {p.optLong(3), p.optInt(2)});
        }
        JSONArray all = new JSONArray();
        hand.forEach((card, byTitle) -> byTitle.forEach((title, seasons) -> {
            JSONArray runs = new JSONArray();
            seasons.forEach((season, episodes) -> {
                for (long[] r : joined(episodes)) {
                    JSONArray run = new JSONArray().put(season.intValue()).put((int) r[0]).put((int) r[1]).put(r[2]).put((int) r[3]);
                    runs.put(r[4] == 0 ? run : run.put((int) r[4]));
                }
            });
            all.put(new JSONArray().put(card).put(title).put(runs));
        }));
        // newest first, in one order everywhere: Drive's file is written again when its text differs
        single.sort(Comparator.<Map.Entry<String, JSONArray>>comparingLong(e -> -e.getValue().optLong(3)).thenComparing(Map.Entry::getKey));
        JSONObject kept = new JSONObject();
        for (Map.Entry<String, JSONArray> e : single) kept.put(e.getKey(), e.getValue());
        out.put("points", kept).put("runs", all);
    }

    // {first, last, updated, percent, step}: episodes in a row of one time, or each a millisecond after the one before (step 1: Lampa
    // stamps its marks so). No time is changed: a later play or a mark taken back elsewhere must stay the newer one.
    private static List<long[]> joined(TreeMap<Integer, long[]> episodes) {
        List<long[]> runs = new ArrayList<>();
        episodes.forEach((e, p) -> {
            long[] l = runs.isEmpty() ? null : runs.get(runs.size() - 1);
            long step = l == null ? -1 : l[0] == l[1] ? p[0] - l[2] : l[4];
            if (l != null && e == l[1] + 1 && p[1] == l[3] && (step == 0 || step == 1) && p[0] == l[2] + step * (e - l[0])) {
                l[1] = e;
                l[4] = step;
            } else {
                runs.add(new long[] {e, e, p[0], p[1], 0});
            }
        });
        return runs;
    }
}
