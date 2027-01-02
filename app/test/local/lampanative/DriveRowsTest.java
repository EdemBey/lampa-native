package local.lampanative;

import org.json.JSONArray;
import org.json.JSONObject;

class DriveRowsTest {
    private static String card(int id, String type) {
        return "[" + id + ",\"" + type + "\",\"T" + id + "\",\"\",\"\",0,\"\"]";
    }

    private static java.util.Set<Integer> titles(String file) throws Exception {
        java.util.Set<Integer> out = new java.util.TreeSet<>();
        JSONArray h = new JSONObject(file).getJSONArray("history");
        for (int i = 0; i < h.length(); i++) out.add(h.getJSONArray(i).getJSONArray(1).getInt(0));
        return out;
    }

    // Drive has no lock: two devices read one file, each writes its own; the one written over has its change back at its next sync
    void testTwoWritingAtOnceLoseNothing() throws Exception {
        String film = "[5," + card(1, "movie") + "]", other = "[6," + card(2, "movie") + "]", old = "[1," + card(3, "movie") + "]";
        String was = DriveRows.merge("", "", store("", old, ""), "", "a"); // both have it, b by a sync that wrote nothing
        assert DriveRows.merge("", "", store("", old, ""), was, "b").equals(was);
        String byA = DriveRows.merge(was, "", store("", film, ""), was, "a"); // a played 1 and took 3 out
        String byB = DriveRows.merge(was, "", store("", other + "," + old, ""), was, "b"); // read before a wrote, written after
        String again = DriveRows.merge(byA, was, store("", film, ""), byB, "a");
        assert titles(again).equals(java.util.Set.of(1, 2)) : "both changes, and 3 is still gone: " + again;
        assert titles(DriveRows.merge(byB, was, store("", other + "," + old, ""), again, "b")).equals(java.util.Set.of(1, 2));
        assert DriveRows.merge(again, byB, again, again, "a").equals(again) : "settled";
        // written over twice: the file read last isn't in it either
        String more = DriveRows.merge(byA, was, store("", film + "," + old, ""), byA, "a");
        assert titles(DriveRows.merge(more, byA, store("", film + "," + old, ""), byB, "a")).size() == 3;
    }

    // The file deleted and made again by another device: what that one took out doesn't come back
    void testAFileMadeAnewCountsOn() throws Exception {
        String one = "[5," + card(1, "movie") + "]", two = "[6," + card(2, "movie") + "]";
        String was = DriveRows.merge("", "", store("", one + "," + two, ""), "", "a");
        String anew = DriveRows.merge(was, "", store("", one, ""), "", "a");
        assert titles(DriveRows.merge(was, "", store("", one + "," + two, ""), anew, "b")).equals(java.util.Set.of(1));
    }

    // A device that starts anew (signed in again; in Lampa another profile too) counts on from what the file says of it, and a file
    // written over meanwhile says an older count. Counted on from there, two of its writes had one number, and a file made by a device
    // that had seen the first passed for one that holds the second: what this device had added since read as taken out of the file
    void testADeviceStartingAnewTakesNoNumberItHad() throws Exception {
        String one = "[5," + card(1, "movie") + "]", mine = store("", one, ""), marked = store("", one, "\"tv_1\":\"viewed\"");
        String start = "{\"history\":[],\"seen\":{\"a\":9,\"b\":5}}"; // a's last write before it started anew was its 10th
        String first = DriveRows.merge("", "", mine, start, "a", 1000);
        String second = DriveRows.merge(first, start, marked, first, "a", 2000);
        String theirs = "{\"history\":[],\"seen\":{\"a\":10,\"b\":6}}"; // b had seen that 10th, and wrote over a's new ones with what it had
        assert titles(DriveRows.merge(second, first, marked, theirs, "a", 3000)).equals(java.util.Set.of(1)) : "the title a sent is not taken out";
        assert new JSONObject(first).getJSONObject("seen").getLong("a") == 1000 && new JSONObject(second).getJSONObject("seen").getLong("a") == 2000;
        // one clock behind its own count still counts on
        assert new JSONObject(DriveRows.merge(second, first, mine, second, "a", 500)).getJSONObject("seen").getLong("a") == 2001;
    }

    // Nobody takes a point out (a mark taken back is a point at 0, stamped): one missing on a side was lost there, by this device (its store
    // emptied; Lampa's «Очистить кэш» drops its whole timeline) or by the file (cut or emptied by another device). Taken for removed it went
    // from the file and from every device (the owner's ask, 2027-01-02: the sync must never lose what was watched)
    void testAPointIsNeverTakenForRemoved() throws Exception {
        String a = "\"a\":[10,100,10,1000,\"tv_1\",1,1]", b = "\"b\":[5,100,5,1000,\"tv_1\",1,2]", base = store(a + "," + b, "", ""), none = store("", "", "");
        assert new JSONObject(DriveRows.merge(base, none, base)).getJSONObject("points").length() == 2 : "lost here: the file's stay, and come back";
        assert new JSONObject(DriveRows.merge(base, base, store(a, "", ""))).getJSONObject("points").length() == 2 : "cut from the file: this device's stays";
        assert new JSONObject(DriveRows.merge(base, none, none)).getJSONObject("points").length() == 2 : "gone from both: the last sync's";
        // a change still goes through, and whatever the clocks say: the side that changed it since the last sync
        String back = "\"a\":[0,100,0,900,\"tv_1\",1,1]"; // taken back to the start on a device whose clock is behind
        JSONObject p = new JSONObject(DriveRows.merge(base, base, store(back + "," + b, "", ""))).getJSONObject("points");
        assert p.getJSONArray("a").getInt(2) == 0 && p.length() == 2 : p;
        // lost here, and the file written over meanwhile by one that knows nothing of this device's last write: the last sync's copy is no
        // base for that file, but its points are this device's still. This device's count said the file had them, and the others gave them up
        String over = DriveRows.merge("{\"points\":{" + a + "," + b + "},\"seen\":{\"x\":2}}", "", none, "{\"points\":{\"a\":[1,100,1,500,\"tv_1\",1,1]},\"seen\":{\"y\":1}}", "x");
        p = new JSONObject(over).getJSONObject("points");
        assert p.getJSONArray("a").getInt(0) == 10 && p.length() == 2 : over;
    }

    // A mark keeps no time. On a first sync (a new sign-in, another profile) this device's is as likely the old one, and the file's is what
    // the other devices have: the file's stays. After that, the one made here since the last sync, as before
    void testAFirstSyncTakesTheFilesMark() throws Exception {
        String here = store("", "", "\"tv_1\":\"viewed\",\"tv_2\":\"thrown\""), there = store("", "", "\"tv_1\":\"thrown\",\"tv_3\":\"scheduled\"");
        JSONObject first = new JSONObject(DriveRows.merge("", here, there)).getJSONObject("marks");
        assert first.getString("tv_1").equals("thrown") && first.getString("tv_2").equals("thrown") && first.getString("tv_3").equals("scheduled") : first;
        JSONObject later = new JSONObject(DriveRows.merge(store("", "", "\"tv_1\":\"scheduled\""), here, there)).getJSONObject("marks");
        assert later.getString("tv_1").equals("viewed") && later.length() == 3 : later;
        // written over by a file that knows nothing of this device's last one: both sides whole, and the mark made here stays
        String over = DriveRows.merge("{\"marks\":{\"tv_1\":\"scheduled\"},\"seen\":{\"a\":2}}", "", here, there.replace("{\"points\"", "{\"seen\":{\"b\":1},\"points\""), "a");
        assert new JSONObject(over).getJSONObject("marks").getString("tv_1").equals("viewed") : over;
    }

    // The plugin writes the same data with its keys in another order (org.json keeps none either): that is no change, and nothing is
    // written. Written back every time, each sync of a phone was followed by a write of the TV's: twice the chances to write over
    // another device, and Drive keeps only a file's last versions to go back to
    void testTheSameDataInAnotherOrderIsNotWritten() throws Exception {
        String file = DriveRows.merge("", "", store("\"a\":[10,100,10,1000,\"tv_1\",1,1],\"b\":[5,100,5,900,\"tv_1\",1,2]",
            "[5," + card(1, "movie") + "],[4," + card(2, "movie") + "]", "\"movie_2\":\"viewed\",\"tv_3\":\"thrown\""), "", "a");
        JSONObject o = new JSONObject(file);
        java.util.List<String> keys = new java.util.ArrayList<>();
        o.keys().forEachRemaining(keys::add);
        java.util.Collections.reverse(keys);
        StringBuilder other = new StringBuilder();
        for (String k : keys) other.append(other.length() == 0 ? "{ " : ", ").append(JSONObject.quote(k)).append(": ").append(o.get(k));
        String remote = other.append(" }").toString();
        assert DriveRows.merge(file, "", file, remote, "a").equals(remote) : "the file's own text: nothing to write";
        String changed = DriveRows.merge(file, "", file.replace("\"thrown\"", "\"viewed\""), remote, "a");
        assert new JSONObject(changed).getJSONObject("seen").getInt("a") == 2 && changed.contains("\"tv_3\":\"viewed\"") : changed;
    }

    // Titles of one time (CUB's bookmarks taken together, a list once stamped whole) keep one order on every device, and past the limit
    // the same ones stay: each device putting them its own way wrote the file anew at every sync
    void testTitlesOfOneTimeKeepOneOrder() throws Exception {
        StringBuilder h = new StringBuilder();
        for (int i = 120; i > 0; i--) h.append(h.length() == 0 ? "" : ",").append("[7,").append(card(i, i % 2 == 0 ? "tv" : "movie")).append("]");
        JSONArray got = new JSONObject(DriveRows.merge("", "", store("", h.toString(), ""), "", "a")).getJSONArray("history");
        assert got.length() == LocalMine.HISTORY_MAX;
        String before = "";
        for (int i = 0; i < got.length(); i++) {
            JSONArray c = got.getJSONArray(i).getJSONArray(1);
            String key = c.getString(1) + "_" + c.getInt(0);
            assert before.compareTo(key) < 0 : before + " before " + key;
            before = key;
        }
    }

    // A field this version does not know (a newer one's) is written back as the file had it, as the plugin does
    void testAFieldOfANewerVersionStays() throws Exception {
        String remote = "{\"points\":{},\"history\":[],\"later\":{\"x\":[1,2]}}";
        JSONObject got = new JSONObject(DriveRows.merge("", "", store("", "[5," + card(1, "movie") + "]", ""), remote, "a"));
        assert got.getJSONObject("later").getJSONArray("x").length() == 2 && got.getJSONArray("history").length() == 1 : got;
    }

    private static String store(String points, String history, String marks) {
        return "{\"points\":{" + points + "},\"history\":[" + history + "],\"book\":[],\"marks\":{" + marks + "}}";
    }

    // Three sides: what this device and the file had at the last sync (base), this device now, the file now. A change
    // on one side wins; on both, the newer one (a point's time, a title's day; a mark: this device's); a removal is a
    // change too, so what one device took out does not come back from the other.
    void testTheSidesMergeByWhatChangedSinceTheLastSync() throws Exception {
        String base = store("\"a\":[10,100,10,1000,\"tv_1\",1,1],\"b\":[5,100,5,1000,\"tv_1\",1,2]",
            "[1000," + card(1, "tv") + "],[900," + card(2, "movie") + "]", "\"movie_2\":\"viewed\"");
        String local = store("\"a\":[50,100,50,3000,\"tv_1\",1,1],\"b\":[5,100,5,1000,\"tv_1\",1,2]",
            "[1000," + card(1, "tv") + "]", "\"movie_2\":\"viewed\"");                       // a played on, movie 2 taken out
        String remote = store("\"a\":[30,100,30,2000,\"tv_1\",1,1],\"c\":[7,100,7,2500,\"tv_3\",1,1]",
            "[2500," + card(3, "tv") + "],[1000," + card(1, "tv") + "],[900," + card(2, "movie") + "]",
            "\"movie_2\":\"viewed\",\"tv_3\":\"thrown\"");                                    // b gone there, tv 3 new
        JSONObject got = new JSONObject(DriveRows.merge(base, local, remote));
        JSONObject p = got.getJSONObject("points");
        assert p.getJSONArray("a").getInt(0) == 50 : p;  // both changed: the newer
        assert p.has("b") : p;                             // missing there: a point is never taken for removed
        assert p.getJSONArray("c").getInt(0) == 7 : p;   // new there
        JSONArray h = got.getJSONArray("history");
        assert h.length() == 2 && h.getJSONArray(0).getJSONArray(1).getInt(0) == 3 && h.getJSONArray(1).getJSONArray(1).getInt(0) == 1 : h;
        JSONObject k = got.getJSONObject("marks");
        assert k.getString("movie_2").equals("viewed") && k.getString("tv_3").equals("thrown") : k;

        // The first sync of a device: no base, both sides are kept, the newer of the same one
        JSONObject first = new JSONObject(DriveRows.merge("", local, remote));
        assert first.getJSONObject("points").length() == 3 && first.getJSONObject("points").getJSONArray("a").getInt(0) == 50;
        assert first.getJSONArray("history").length() == 3;
        // A file not there yet, or not ours: this device's
        assert new JSONObject(DriveRows.merge("", local, "")).getJSONObject("points").getJSONArray("a").getInt(0) == 50;
        assert new JSONObject(DriveRows.merge("", local, "<html>")).getJSONArray("history").length() == 1;
        // Lampa's three bookmarks each by itself
        String likes = "{\"like\":[[5," + card(7, "tv") + "]],\"wath\":[[6," + card(8, "movie") + "]]}";
        JSONObject both = new JSONObject(DriveRows.merge("", likes, "{\"like\":[[9," + card(9, "tv") + "]]}"));
        assert both.getJSONArray("like").length() == 2 && both.getJSONArray("wath").length() == 1 && both.getJSONArray("book").isEmpty() : both;
    }

    // The file deleted in Drive, emptied or broken after a sync: this device keeps everything, as on a first sync (an old
    // base against a missing file would read every title as removed on the other device and empty both)
    void testAMissingOrBrokenFileKeepsThisDevicesData() throws Exception {
        String mine = store("\"a\":[10,100,10,1000,\"tv_1\",1,1]", "[1000," + card(1, "tv") + "]", "\"movie_2\":\"viewed\"");
        for (String remote : new String[] {"", "<html>", "{\"points\":{\"a\""}) {
            JSONObject got = new JSONObject(DriveRows.merge(mine, mine, remote));
            assert got.getJSONObject("points").has("a") : remote + " " + got;
            assert got.getJSONArray("history").length() == 1 : remote + " " + got;
            assert got.getJSONObject("marks").has("movie_2") : remote + " " + got;
        }
    }

    // The title's last choice (balancer, voice, episode: Timeline.Last) goes in the file too, the newer one wins
    void testTheLastChoiceGoesInTheFile() throws Exception {
        String k = "0\n0\nonline:Kodik\n-1\n1000\nAniLibria", t = "1\n3\nonline:Alloha\n-1\n2000\nHDrezka";
        JSONObject lasts = DriveRows.lasts(java.util.Map.of("movie_1", k, "tv_2", t, "tv_3", "junk"));
        assert lasts.length() == 2 && lasts.getJSONArray("tv_2").getString(2).equals("online:Alloha") : lasts;
        String newer = "1\n4\nonline:Kodik\n-1\n3000\nAniLibria";
        String local = "{\"last\":" + lasts + "}", remote = "{\"last\":" + DriveRows.lasts(java.util.Map.of("tv_2", newer)) + "}";
        java.util.Map<String, String> got = DriveRows.lasts(new JSONObject(DriveRows.merge("", local, remote)));
        assert got.get("tv_2").equals(newer) && got.get("movie_1").equals(k) && got.size() == 2 : got;
    }

    // Google's sign-in for TVs (oauth2/limited-input-device): the code, the token while it waits, the file's id
    void testGooglesAnswers() throws Exception {
        DriveRows.Code c = DriveRows.code("""
            {"device_code":"D","user_code":"ABC-DEF","verification_url":"https://www.google.com/device","expires_in":1800,"interval":5}""");
        assert c.user().equals("ABC-DEF") && c.device().equals("D") && c.site().equals("www.google.com/device")
            && c.expires() == 1800 && c.interval() == 5 : c;
        assert c.url().equals("https://www.google.com/device?user_code=ABC-DEF") : "the QR carries the code: " + c.url();
        assert DriveRows.deviceForm("id").equals("client_id=id&scope=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fdrive.file");
        assert DriveRows.tokenForm("id", "s", "D").contains("client_secret=s") && DriveRows.tokenForm("id", "s", "D").contains("device_code=D");
        assert DriveRows.poll(428, "{\"error\":\"authorization_pending\"}") == DriveRows.Poll.WAIT;
        assert DriveRows.poll(403, "{\"error\":\"slow_down\"}") == DriveRows.Poll.SLOW;
        assert DriveRows.poll(403, "{\"error\":\"access_denied\"}") == DriveRows.Poll.FAILED;
        assert DriveRows.poll(400, "{\"error\":\"expired_token\"}") == DriveRows.Poll.EXPIRED;
        DriveRows.Auth a = DriveRows.Auth.of("{\"access_token\":\"x\",\"refresh_token\":\"r\",\"expires_in\":3599}");
        assert a != null && a.access().equals("x") && a.refresh().equals("r");
        assert DriveRows.Auth.of(a.save()).equals(a) && DriveRows.Auth.of("{}") == null;
        assert DriveRows.fileId("{\"files\":[{\"id\":\"F1\",\"name\":\"lampax.json\"}]}").equals("F1");
        assert DriveRows.fileId("{\"files\":[]}").isEmpty() && DriveRows.fileId("oops").isEmpty();
    }
}
