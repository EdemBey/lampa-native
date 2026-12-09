package local.lampanative;

import org.json.JSONArray;
import org.json.JSONObject;

class DriveRowsTest {
    private static String card(int id, String type) {
        return "[" + id + ",\"" + type + "\",\"T" + id + "\",\"\",\"\",0,\"\"]";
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
    }

    // Google's sign-in for TVs (oauth2/limited-input-device): the code, the token while it waits, the file's id
    void testGooglesAnswers() throws Exception {
        DriveRows.Code c = DriveRows.code("""
            {"device_code":"D","user_code":"ABC-DEF","verification_url":"https://www.google.com/device","expires_in":1800,"interval":5}""");
        assert c.user().equals("ABC-DEF") && c.device().equals("D") && c.site().equals("www.google.com/device")
            && c.expires() == 1800 && c.interval() == 5 : c;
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
