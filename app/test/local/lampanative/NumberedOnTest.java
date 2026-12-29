package local.lampanative;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import org.json.JSONArray;
import org.json.JSONObject;

// A series TMDB numbers on through its seasons (One Piece S23 = 78..102 here, ours 1..25): one point an episode in memory, in our number;
// the file has both numbers, so Lampa on the web finds its own.
class NumberedOnTest {
    private static final long NOW = 10_000_000_000_000L;
    private static final int[][] SEASONS = {{1, 61}, {2, 16}, {23, 25}};
    private static final int BEFORE = 77; // TMDB's number = ours + BEFORE in season 23
    private static final String TITLE = "One Piece";

    private static String key(int e) {
        return Timeline.key(TITLE, 23, e);
    }

    private static LocalMine device() {
        LocalMine m = new LocalMine();
        m.note(37854, SEASONS, 23, 102);
        m.titled(37854, TITLE);
        return m;
    }

    private static void play(LocalMine m, int e, int time, int duration, int percent, long updated) {
        String body = "{\"timelines\":[{\"hash\":\"" + key(e) + "\",\"time\":" + time + ",\"duration\":" + duration + ",\"percent\":" + percent
            + ",\"updated\":" + updated + ",\"card\":\"tv_37854\",\"season\":23,\"episode\":" + e + "}]}";
        assert m.handle(true, "/timeline", "", body.getBytes(StandardCharsets.UTF_8), null, NOW).code() == 204;
    }

    // What Lampa on the web does: only the point of TMDB's number, in the file
    private static String web(String file, int e, int percent, long updated) throws Exception {
        JSONObject o = new JSONObject(file.isEmpty() ? "{}" : file);
        Map<String, Set<String>> titles = new HashMap<>();
        Map<String, JSONArray> pts = MarkRuns.read(o, titles);
        titles.computeIfAbsent("tv_37854", k -> new TreeSet<>()).add(TITLE);
        pts.put(key(e + BEFORE), new JSONArray().put(0).put(0).put(percent).put(updated).put("tv_37854").put(23).put(e + BEFORE));
        o.remove("points");
        o.remove("runs");
        MarkRuns.write(o, pts, titles);
        return o.toString();
    }

    void testWebPointsFoldAndBothFormsAreWritten() throws Exception {
        LocalMine m = device();
        play(m, 9, 0, 0, 100, 100);
        JSONObject file = new JSONObject(m.json());
        Map<String, Set<String>> t = new HashMap<>();
        Map<String, JSONArray> pts = MarkRuns.read(file, t);
        assert pts.size() == 2 && pts.get(key(9 + BEFORE)).optInt(6) == 9 + BEFORE && pts.get(key(9 + BEFORE)).optInt(2) == 100 : pts;
        assert LocalMine.parse(m.json()).json().equals(m.json()) && LocalMine.parse(m.json()).points().size() == 1;
        // the web takes it back, newer: only TMDB's form changes, and it wins
        LocalMine other = device();
        other.take(DriveRows.merge("", other.json(), web(m.json(), 9, 0, 200)), other.json());
        assert other.points().size() == 1 && other.points().get(key(9)).percent() == 0 && other.points().get(key(9)).episode() == 9 : other.points();
        // a tie keeps the one with a time, else ours; an older web point loses
        LocalMine y = device();
        play(y, 9, 0, 0, 100, 150);
        play(y, 9 + BEFORE, 0, 0, 0, 100);
        assert y.points().size() == 1 && y.points().get(key(9)).percent() == 100 : "the older web point loses: " + y.points();
    }

    // This device's counts are a season behind: the web's S24 E1 (103) is no S24 E6, it waits for the new counts
    void testCountsASeasonBehindInventNothing() throws Exception {
        LocalMine m = device();
        String s24 = Timeline.key(TITLE, 24, 108);
        String body = "{\"timelines\":[{\"hash\":\"" + s24 + "\",\"time\":0,\"duration\":0,\"percent\":100,\"updated\":5,\"card\":\"tv_37854\",\"season\":24,\"episode\":108}]}";
        m.handle(true, "/timeline", "", body.getBytes(StandardCharsets.UTF_8), null, NOW);
        play(m, 26 + BEFORE, 0, 0, 100, 6); // S23 went on past the 25 known here
        assert m.points().keySet().equals(Set.of(s24, key(26 + BEFORE))) : m.points();
        assert MarkRuns.read(new JSONObject(m.json()), new HashMap<>()).size() == 2;
        m.note(37854, new int[][] {{1, 61}, {2, 16}, {23, 30}, {24, 3}}, 24, 108);
        assert m.points().keySet().equals(Set.of(Timeline.key(TITLE, 24, 1), key(26))) : m.points();
    }

    // A season that reaches its first number is counted as TMDB does again, the points with it
    void testASeasonNoMoreNumberedOnKeepsItsPoints() throws Exception {
        LocalMine m = new LocalMine();
        m.note(37854, new int[][] {{1, 12}, {2, 12}}, 2, 24);
        m.titled(37854, TITLE);
        String raw = Timeline.key(TITLE, 2, 17);
        String body = "{\"timelines\":[{\"hash\":\"" + raw + "\",\"time\":600,\"duration\":1440,\"percent\":41,\"updated\":5,\"card\":\"tv_37854\",\"season\":2,\"episode\":17}]}";
        m.handle(true, "/timeline", "", body.getBytes(StandardCharsets.UTF_8), null, NOW);
        assert m.points().containsKey(Timeline.key(TITLE, 2, 5)) && m.points().size() == 1;
        m.note(37854, new int[][] {{1, 12}, {2, 13}}, 2, 25);
        assert m.points().size() == 1 && m.points().get(raw).episode() == 17 && m.points().get(raw).time() == 600 : m.points();
    }

    // Played only, nothing marked by hand: where it was left travels too, and is known after a restart
    void testAPlayedEpisodeHasBothForms() throws Exception {
        LocalMine m = LocalMine.parse(device().json());
        play(m, 9, 600, 1440, 41, 100);
        m.titled(37854, TITLE); // its card is open while it plays
        LocalMine back = LocalMine.parse(m.json());
        JSONObject pts = new JSONObject(back.json()).getJSONObject("points");
        assert back.json().equals(m.json()) && pts.length() == 2 && pts.getJSONArray(key(9 + BEFORE)).getInt(0) == 600 : pts;
        String merged = DriveRows.merge("", back.json(), "");
        assert new JSONObject(merged).getJSONObject("points").length() == 2 && !merged.contains("titles") : merged;
        back.take(merged, back.json());
        assert back.points().size() == 1;
    }

    void testSeriesNotNumberedOnIsUntouched() throws Exception {
        LocalMine m = new LocalMine();
        m.note(1399, new int[][] {{1, 8}, {2, 8}}, 2, 8);
        m.titled(1399, "Game");
        String body = "{\"timelines\":[{\"hash\":\"" + Timeline.key("Game", 2, 3) + "\",\"time\":0,\"duration\":0,\"percent\":100,\"updated\":5,\"card\":\"tv_1399\",\"season\":2,\"episode\":3}]}";
        m.handle(true, "/timeline", "", body.getBytes(StandardCharsets.UTF_8), null, NOW);
        assert m.points().size() == 1 && new JSONObject(m.json()).getJSONArray("runs").length() == 1;
        assert MarkRuns.read(new JSONObject(m.json()), new HashMap<>()).size() == 1;
    }

    void testBeginningAnEpisodeCountsTheOnesFromIt() throws Exception {
        LocalMine m = new LocalMine();
        m.note(1399, new int[][] {{1, 8}}, 1, 8);
        m.handle(true, "/mine/history/tv/1399", "", new byte[0], new Home.Card(1399, "tv", "Game", "2011", "", 0, ""), NOW);
        String body = "{\"timelines\":[{\"hash\":\"7\",\"time\":600,\"duration\":3000,\"percent\":20,\"updated\":5,\"card\":\"tv_1399\",\"season\":1,\"episode\":1}]}";
        m.handle(true, "/timeline", "", body.getBytes(StandardCharsets.UTF_8), null, NOW);
        assert left(m).equals("8 ep") : left(m);
        m.handle(true, "/timeline", "", body.replace("\"7\"", "\"8\"").replace("\"episode\":1", "\"episode\":3").replace("\"updated\":5", "\"updated\":6").getBytes(StandardCharsets.UTF_8), null, NOW);
        assert left(m).equals("6 ep") : left(m); // the newest begun one: S1 E3
    }

    private static String left(LocalMine m) throws Exception {
        return new JSONObject(m.handle(false, "/mine", "", new byte[0], null, NOW).body()).getJSONObject("left").optString("tv_1399");
    }

    // Two devices and the web, in a random order, with Drive's merge between: all end with the same points, the newest of each episode
    // wins, and the file stops changing
    void testDevicesAndWebAgree() throws Exception {
        for (long seed = 1; seed <= 30; seed++) {
            Random r = new Random(seed);
            LocalMine[] d = {device(), device()};
            String[] base = {"", ""}, safe = {"", ""};
            String file = "";
            long clock = 1000;
            long[] when = new long[26];
            int[] percent = new int[26];
            for (int step = 0; step < 40; step++) {
                int e = 1 + r.nextInt(25), pct = r.nextBoolean() ? 100 : 0, who = r.nextInt(3);
                clock += 1 + r.nextInt(3);
                if (who == 2) file = web(file, e, pct, clock);
                else play(d[who], e, 0, 0, pct, clock);
                if (clock >= when[e]) {
                    when[e] = clock;
                    percent[e] = pct;
                }
                if (r.nextInt(3) == 0) {
                    int s = r.nextInt(2);
                    String was = d[s].json();
                    String merged = DriveRows.merge(base[s], safe[s], was, file, "d" + s);
                    d[s].take(merged, was);
                    safe[s] = file;
                    file = base[s] = merged;
                }
            }
            for (int round = 0; round < 6; round++) {
                for (int s = 0; s < 2; s++) {
                    String was = d[s].json();
                    String merged = DriveRows.merge(base[s], safe[s], was, file, "d" + s);
                    d[s].take(merged, was);
                    safe[s] = file;
                    file = base[s] = merged;
                }
            }
            String stable = file;
            for (int s = 0; s < 2; s++) {
                String was = d[s].json();
                String merged = DriveRows.merge(base[s], safe[s], was, file, "d" + s);
                assert merged.equals(stable) : "seed " + seed + ": the file keeps changing";
                d[s].take(merged, was);
            }
            assert d[0].points().equals(d[1].points()) && d[0].json().equals(d[1].json()) : "seed " + seed;
            Map<String, JSONArray> inFile = MarkRuns.read(new JSONObject(file), new HashMap<>());
            for (int e = 1; e <= 25; e++) {
                if (when[e] == 0) continue;
                LocalMine.Pt p = d[0].points().get(key(e));
                assert p != null && p.percent() == percent[e] : "seed " + seed + " episode " + e + ": " + p + " wanted " + percent[e];
                assert inFile.get(key(e)).optInt(2) == percent[e] && inFile.get(key(e + BEFORE)).optInt(2) == percent[e] : "seed " + seed + " both forms";
            }
        }
    }
}
