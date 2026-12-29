package local.lampanative;

import org.json.JSONArray;
import org.json.JSONObject;

class DriveRowsTest {
    private static String card(int id, String type) {
        return "[" + id + ",\"" + type + "\",\"T" + id + "\",\"\",\"\",0,\"\"]";
    }

    // Drive has no lock: two devices read one file, each writes its own; the one written over has its change back at its next sync
    void testTwoWritingAtOnceLoseNothing() throws Exception {
        String film = "\"1\":[600,3000,20,5,\"movie_1\",0,0]", other = "\"2\":[700,3000,23,6,\"movie_2\",0,0]", old = "\"3\":[9,90,10,1,\"movie_3\",0,0]";
        String was = DriveRows.merge("", "", store(old, "", ""), "", "a"); // both have it, b by a sync that wrote nothing
        assert DriveRows.merge("", "", store(old, "", ""), was, "b").equals(was);
        String byA = DriveRows.merge(was, "", store(film, "", ""), was, "a"); // a played 1 and lost 3
        String byB = DriveRows.merge(was, "", store(old + "," + other, "", ""), was, "b"); // read before a wrote, written after
        String again = DriveRows.merge(byA, was, store(film, "", ""), byB, "a");
        JSONObject p = new JSONObject(again).getJSONObject("points");
        assert p.length() == 2 && p.has("1") && p.has("2") : "both changes, and 3 is still gone: " + again;
        assert new JSONObject(DriveRows.merge(byB, was, store(old + "," + other, "", ""), again, "b")).getJSONObject("points").keySet().equals(java.util.Set.of("1", "2"));
        assert DriveRows.merge(again, byB, again, again, "a").equals(again) : "settled";
        // written over twice: the file read last isn't in it either
        String more = DriveRows.merge(byA, was, store(film + "," + old, "", ""), byA, "a");
        assert new JSONObject(DriveRows.merge(more, byA, store(film + "," + old, "", ""), byB, "a")).getJSONObject("points").length() == 3;
    }

    // The file deleted and made again by another device: what that one took out doesn't come back
    void testAFileMadeAnewCountsOn() throws Exception {
        String one = "\"1\":[600,3000,20,5,\"movie_1\",0,0]", two = "\"2\":[700,3000,23,6,\"movie_2\",0,0]";
        String was = DriveRows.merge("", "", store(one + "," + two, "", ""), "", "a");
        String anew = DriveRows.merge(was, "", store(one, "", ""), "", "a");
        assert new JSONObject(DriveRows.merge(was, "", store(one + "," + two, "", ""), anew, "b")).getJSONObject("points").length() == 1;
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
        assert !p.has("b") : p;                            // taken out on the other device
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
