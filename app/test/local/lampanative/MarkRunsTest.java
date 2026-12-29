package local.lampanative;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

class MarkRunsTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final Film ONE = new Film("One Piece", "", "", "", List.of(), List.of(), "",
        List.of(new Film.Season(1, 61), new Film.Season(2, 16), new Film.Season(23, 25)), "", List.of(), "", List.of());

    private static void mark(LocalMine m, int season, int from, int to, long now) {
        List<int[]> eps = new java.util.ArrayList<>();
        for (int e = from; e <= to; e++) eps.add(new int[] {season, e});
        byte[] body = Timeline.watchedBody(ONE, "tv_37854", eps, java.util.Collections.nCopies(eps.size(), Timeline.watched(null, now))).getBytes(StandardCharsets.UTF_8);
        assert m.handle(true, "/timeline", "", body, null, now).code() == 204;
    }

    private static void unmark(LocalMine m, int season, int episode, long now) {
        byte[] body = ("{\"hashes\":[\"" + Timeline.key(ONE, season, episode) + "\"]}").getBytes(StandardCharsets.UTF_8);
        assert m.handle(true, "/mine/unwatch", "", body, null, now).code() == 204;
    }

    private static String runs(String json) {
        return new JSONObject(json).getJSONArray("runs").toString();
    }

    private static LocalMine marked() {
        LocalMine m = new LocalMine();
        mark(m, 1, 1, 61, NOW);
        mark(m, 23, 1, 9, NOW);
        return m;
    }

    // A season marked by hand is one entry; the store and what was marked read back the same
    void testMarksAreKeptAsRuns() throws Exception {
        LocalMine m = marked();
        assert new JSONObject(m.json()).getJSONObject("points").length() == 70 : "the title is not known yet: points, as before";
        m.titled(37854, "Another title");
        assert new JSONObject(m.json()).getJSONObject("points").length() == 70 : "not the title the keys are made of";
        m.takeChanged();
        m.titled(37854, "One Piece");
        assert m.takeChanged() : "written anew";
        String one = "[[\"tv_37854\",\"One Piece\",[[1,1,61," + NOW + ",100],[23,1,9," + NOW + ",100]]]]";
        assert runs(m.json()).equals(one) && new JSONObject(m.json()).getJSONObject("points").length() == 0 : m.json();
        LocalMine back = LocalMine.parse(m.json());
        assert back.points().equals(m.points()) && back.json().equals(m.json());

        unmark(m, 1, 30, NOW + 1); // one in the middle taken off: the mark taken back is kept too, for the other devices
        assert runs(m.json()).contains("[1,1,29," + NOW + ",100],[1,30,30," + (NOW + 1) + ",0],[1,31,61," + NOW + ",100]") : runs(m.json());
        for (int e = 10; e <= 25; e++) mark(m, 23, e, e, NOW + 60_000 + e); // as Lampa stamps them: a millisecond each; no time is changed
        assert runs(m.json()).contains("[23,1,9," + NOW + ",100],[23,10,25," + (NOW + 60_010) + ",100,1]") : runs(m.json());
        assert LocalMine.parse(m.json()).points().equals(m.points()) && LocalMine.parse(m.json()).json().equals(m.json());
    }

    // Runs don't take the places of what was played
    void testRunsAreBesideTheLimitOfPoints() throws Exception {
        LocalMine m = new LocalMine();
        m.titled(37854, "One Piece");
        mark(m, 1, 1, 1500, NOW);
        mark(m, 2, 1, 1000, NOW);
        for (int i = 0; i < 100; i++) {
            String p = "{\"timelines\":[{\"hash\":\"" + (77_000 + i) + "\",\"time\":600,\"duration\":3000,\"percent\":20,\"card\":\"movie_" + (i + 1) + "\"}]}";
            m.handle(true, "/timeline", "", p.getBytes(StandardCharsets.UTF_8), null, 5);
        }
        assert m.points().size() == 2600 : m.points().size();
        LocalMine other = LocalMine.parse(DriveRows.merge("", m.json(), ""));
        assert other.points().equals(m.points());
        for (int i = 0; i < 5; i++) mark(m, 3 + i, 1, 1500, NOW + 200_000 * (i + 1));
        assert m.points().size() == MarkRuns.HAND_MAX + 100 && !m.points().containsKey(Timeline.key(ONE, 1, 1)) : "the oldest marks go: " + m.points().size();
    }

    // Played or marked while Drive answers: the merge taken in doesn't lose it
    void testWhatChangedMeanwhileStays() throws Exception {
        LocalMine m = marked();
        m.titled(37854, "One Piece");
        String was = m.json(), merged = DriveRows.merge("", was, "");
        unmark(m, 1, 5, NOW + 1);
        mark(m, 23, 10, 10, NOW + 2);
        m.take(merged, was);
        assert m.points().get(Timeline.key(ONE, 1, 5)).percent() == 0 && m.points().get(Timeline.key(ONE, 23, 10)).percent() == 100 && m.points().size() == 71;
    }

    // A series of 10000 episodes: what doesn't fit is its first ones, and another series keeps its last watched
    void testTheLastWatchedStays() throws Exception {
        LocalMine m = marked();
        m.titled(37854, "One Piece");
        m.titled(5, "Long");
        for (int from = 1; from <= 10_000; from += 1000) {
            JSONArray all = new JSONArray();
            for (int e = from; e < from + 1000; e++) all.put(new JSONObject().put("hash", Timeline.key("Long", 1, e)).put("time", 0).put("duration", 0).put("percent", 100)
                .put("card", "tv_5").put("season", 1).put("episode", e));
            assert m.handle(true, "/timeline", "", new JSONObject().put("timelines", all).toString().getBytes(StandardCharsets.UTF_8), null, NOW + from).code() == 204;
        }
        for (LocalMine k : new LocalMine[] {m, LocalMine.parse(DriveRows.merge("", m.json(), ""))}) {
            assert k.points().size() == MarkRuns.HAND_MAX && k.points().containsKey(Timeline.key("Long", 1, 10_000)) && !k.points().containsKey(Timeline.key("Long", 1, 4000));
            assert k.points().containsKey(Timeline.key(ONE, 23, 9)) && !k.points().containsKey(Timeline.key(ONE, 23, 8)) : "where One Piece goes on from";
        }
    }

    // Played episodes too: past the limit an old series still knows where it goes on from
    void testTheLastPlayedStays() throws Exception {
        LocalMine m = new LocalMine();
        for (int i = 1; i <= 2100; i++) {
            String p = i <= 5 ? "\"card\":\"tv_7\",\"season\":1,\"episode\":" + i : "\"card\":\"movie_" + i + "\"";
            m.handle(true, "/timeline", "", ("{\"timelines\":[{\"hash\":\"" + i + "\",\"time\":2900,\"duration\":3000,\"percent\":97," + p + "}]}").getBytes(StandardCharsets.UTF_8), null, NOW + i);
        }
        assert m.points().size() == LocalMine.POINTS_MAX && m.points().containsKey("5") && !m.points().containsKey("4") && m.points().containsKey("2100");
    }

    // A title known only later: the oldest marks go, not the last read
    void testTheOldestGoWhenATitleComes() throws Exception {
        LocalMine m = new LocalMine();
        m.titled(37854, "One Piece");
        for (int s = 1; s <= 4; s++) mark(m, s, 1, 1500, NOW + s);
        for (int i = 1; i <= 1500; i++) {
            String p = "{\"timelines\":[{\"hash\":\"" + Timeline.key("Naruto", 1, i) + "\",\"time\":0,\"duration\":0,\"percent\":100,\"card\":\"tv_99999\",\"season\":1,\"episode\":" + i + "}]}";
            m.handle(true, "/timeline", "", p.getBytes(StandardCharsets.UTF_8), null, NOW + 9);
        }
        m.titled(99999, "Naruto");
        LocalMine back = LocalMine.parse(m.json());
        assert back.points().equals(m.points()) && back.points().size() == MarkRuns.HAND_MAX;
        assert back.points().containsKey(Timeline.key("Naruto", 1, 1500)) && !back.points().containsKey(Timeline.key(ONE, 1, 1));
    }

    // The same data in another order is the same text: Drive's file is not written for nothing
    void testTheTextHasOneOrder() throws Exception {
        java.util.Map<String, JSONArray> there = new java.util.LinkedHashMap<>(), back = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 600; i++) there.put(String.valueOf(i * 7919), new JSONArray("[600,3000,20," + i / 2 + ",\"movie_1\",0,0]"));
        List<String> keys = new java.util.ArrayList<>(there.keySet());
        java.util.Collections.reverse(keys);
        for (String k : keys) back.put(k, there.get(k));
        JSONObject a = new JSONObject(), b = new JSONObject();
        MarkRuns.write(a, there, java.util.Map.of());
        MarkRuns.write(b, back, java.util.Map.of());
        assert a.toString().equals(b.toString());
    }

    // Two devices through Drive's file, and one whose version knows no runs
    void testRunsMergeEpisodeByEpisode() throws Exception {
        LocalMine a = marked();
        a.titled(37854, "One Piece");
        String base = DriveRows.merge("", a.json(), "");
        LocalMine b = LocalMine.parse(base);
        unmark(a, 1, 5, NOW + 1);
        mark(b, 23, 10, 12, NOW + 2);
        String file = DriveRows.merge(base, b.json(), base), all = DriveRows.merge(base, a.json(), file);
        LocalMine got = LocalMine.parse(all);
        assert got.points().get(Timeline.key(ONE, 1, 5)).percent() == 0 && got.points().get(Timeline.key(ONE, 23, 12)).percent() == 100 && got.points().size() == 73;
        assert DriveRows.merge(all, got.json(), all).equals(all) : "nothing to write again";

        JSONObject old = new JSONObject(all); // LampaX 2.1.1 writes the file without them, and a film it played
        old.remove("runs");
        old.getJSONObject("points").put("42", new JSONArray("[600,3000,20,7,\"movie_1\",0,0]"));
        LocalMine after = LocalMine.parse(DriveRows.merge(all, got.json(), old.toString()));
        assert after.points().size() == 74 && after.points().containsKey("42") : after.points().size();

        // that file taken by a device that never saw episode 12: this one, seeing the runs were put back, still has it
        JSONObject wiped = new JSONObject(base);
        wiped.remove("runs");
        String again = DriveRows.merge(base, LocalMine.parse(base).json(), wiped.toString());
        assert LocalMine.parse(DriveRows.merge(all, got.json(), again)).points().equals(got.points());

        JSONObject single = new JSONObject(base); // marks another version keeps as points: runs once the title is known
        LocalMine plain = marked();
        String mixed = DriveRows.merge("", a.json(), plain.json());
        assert new JSONObject(mixed).getJSONObject("points").length() == 0 && LocalMine.parse(mixed).points().size() == 70 : mixed;
        single.put("runs", new JSONArray("[[\"tv_1\",\"X\",[[1,1,2000000000,5,100],[0,1,3,5,100],\"bad\"]],7,[\"movie_1\",\"Y\",[[1,1,1,1,100]]]]"));
        assert LocalMine.parse(single.toString()).points().size() == MarkRuns.HAND_MAX : "a broken file fills no memory";
    }
}
