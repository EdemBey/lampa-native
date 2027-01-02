package local.lampanative;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Your data on all your devices through your own Google Drive (the owner's call, 2026-12-09, in place of Simkl,
 * whose 500 calls a day ran out; no server of ours): one file, lampax.json, in your Drive. The scope is drive.file
 * (LampaX opens only the files it made): Google's sign-in for TVs refuses drive.appdata, the hidden app folder. What goes in it is LocalMine's own: resume points, history, My list and marks. The pure half:
 * Google's sign-in for TVs (developers.google.com/identity/protocols/oauth2/limited-input-device) and the merge.
 */
final class DriveRows {
    private DriveRows() {}

    static final String SCOPE = "https://www.googleapis.com/auth/drive.file";
    static final String FILE = "lampax.json";
    static final String CODE_URL = "https://oauth2.googleapis.com/device/code";
    static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    static final String REVOKE_URL = "https://oauth2.googleapis.com/revoke";
    static final String FILES = "https://www.googleapis.com/drive/v3/files";
    static final String UPLOAD = "https://www.googleapis.com/upload/drive/v3/files";

    static String deviceForm(String client) {
        return "client_id=" + Url.enc(client) + "&scope=" + Url.enc(SCOPE);
    }

    static String tokenForm(String client, String secret, String device) {
        return "client_id=" + Url.enc(client) + "&client_secret=" + Url.enc(secret) + "&device_code=" + Url.enc(device)
            + "&grant_type=" + Url.enc("urn:ietf:params:oauth:grant-type:device_code");
    }

    static String refreshForm(String client, String secret, String refresh) {
        return "client_id=" + Url.enc(client) + "&client_secret=" + Url.enc(secret) + "&refresh_token=" + Url.enc(refresh)
            + "&grant_type=refresh_token";
    }

    // The file, found by its name among the ones LampaX made (drive.file sees no other), the newest when there are two
    static String listUrl() {
        return FILES + "?orderBy=modifiedTime%20desc&fields=" + Url.enc("files(id)") + "&q=" + Url.enc("name='" + FILE + "' and trashed=false");
    }

    /** url: the QR's link, with the code in it when Google allows (verification_url_complete, else ?user_code=, which google.com/device passes on). */
    record Code(String user, String device, String site, String url, int expires, int interval) {}

    // The code to show, where to enter it (Google's verification_url), how long it lives and how often to ask
    static Code code(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        return new Code(o.getString("user_code"), o.getString("device_code"),
            o.optString("verification_url", "https://www.google.com/device").replaceFirst("^https?://", ""),
            o.optString("verification_url_complete", o.optString("verification_url", "https://www.google.com/device") + "?user_code=" + Url.enc(o.getString("user_code"))),
            o.optInt("expires_in", 1800), Math.max(1, o.optInt("interval", 5)));
    }

    /** The sign-in as kept on the device: the access token (an hour) and the one that renews it. */
    record Auth(String access, String refresh) {
        static Auth of(String json) {
            try {
                JSONObject o = new JSONObject(json == null ? "" : json);
                String a = o.optString("access_token");
                return a.isEmpty() ? null : new Auth(a, o.optString("refresh_token"));
            } catch (JSONException e) {
                return null;
            }
        }

        String save() {
            try {
                return new JSONObject().put("access_token", access).put("refresh_token", refresh).toString();
            } catch (JSONException e) {
                throw new AssertionError(e); // strings only
            }
        }
    }

    enum Poll { WAIT, SLOW, EXPIRED, FAILED }

    // While the code waits: authorization_pending (428) asks again, slow_down (403) five seconds later, an expired
    // code or a refusal (access_denied, 403) ends it. Anything that is not Google's own answer is asked again.
    static Poll poll(int http, String body) {
        String error;
        try {
            error = new JSONObject(body).optString("error");
        } catch (JSONException e) {
            return Poll.WAIT;
        }
        return switch (error) {
            case "slow_down" -> Poll.SLOW;
            case "expired_token" -> Poll.EXPIRED;
            case "authorization_pending", "" -> Poll.WAIT;
            default -> http == 400 || http == 401 || http == 403 ? Poll.FAILED : Poll.WAIT;
        };
    }

    // files.list's answer: the file's id, "" when it is not there yet
    static String fileId(String json) {
        try {
            JSONArray f = new JSONObject(json).optJSONArray("files");
            JSONObject first = f == null ? null : f.optJSONObject(0);
            return first == null ? "" : first.optString("id");
        } catch (JSONException e) {
            return "";
        }
    }

    // ---- the merge ----

    // base: this device's and the file's content at the last sync ("" never synced), local: LocalMine.json() now,
    // remote: the file now ("" none). Each title, point and mark by itself: changed on one side since base, that
    // side's (a removal too, so it does not come back); on both, the newer (a point's update, a title's day; a mark
    // keeps no time: this device's). Drive has no lock on a file, so of two devices writing at once the last one's file stays:
    // "seen" counts each device's writes ({device: how many}), and a file made without seeing what base holds is not merged against base (what it
    // lacks would read as removed) but against safe, the file as read before this device's last write, or else as a first sync.
    // A file missing, empty or broken merges as a first sync (plugin/gdrive.js fileObject): the old base against it would
    // read every title as removed on the other device.
    // A point is never taken for removed (the owner's ask, 2027-01-02: the sync must never lose what was watched): nobody takes one out (a
    // mark taken back is a point at 0), so one missing on a side was lost there, by a store emptied or a file cut by another device.
    // On a first sync (no base: not one written over, which has its own marks since) a mark of both is the file's: this device's is as
    // likely the old one.
    static String merge(String base, String local, String remote) throws JSONException {
        return merge(base, "", local, remote, "");
    }

    static String merge(String base, String safe, String local, String remote, String device) throws JSONException {
        return merge(base, safe, local, remote, device, 0);
    }

    // now: the time of this write, its count when that is more. A device that starts anew (signed in again; in Lampa another profile
    // too) counts on from what the file says of it, and a file written over meanwhile says an older count: two of its writes had one
    // number then, and a file made by a device that had seen the first passed for one that holds the second. What this device had
    // added since read as taken out
    static String merge(String base, String safe, String local, String remote, String device, long now) throws JSONException {
        JSONObject r = parsed(remote), b = r == null ? new JSONObject() : object(base), l = object(local);
        TreeMap<String, Long> seen = seen(object(base)); // a file made anew counts on
        if (r == null) r = new JSONObject();
        boolean first = b.length() == 0;
        seen(r).forEach((k, n) -> seen.merge(k, n, Math::max));
        if (r.has("seen") && !knows(r, b)) { // one without was written by a version that doesn't count: base, as ever
            b = object(safe);
            if (!knows(r, b)) b = new JSONObject();
        }
        JSONObject out = new JSONObject();
        Map<String, Set<String>> titles = new HashMap<>();
        Map<String, Object> was = new HashMap<>(MarkRuns.read(b, titles)), theirs = new HashMap<>(MarkRuns.read(r, titles));
        // A version that knows no runs writes the file without them: what it lacks is not taken off there. runsAt says when they were put
        // back: another time than this device's last sync, and some may be only here still, or here newer
        boolean there = r.has("runs");
        long at = there ? r.optLong("runsAt") : Math.max(System.currentTimeMillis(), b.optLong("runsAt") + 1);
        out.put("runsAt", at);
        if (!there || at != b.optLong("runsAt")) MarkRuns.read(b.has("runs") ? new JSONObject().put("runs", b.get("runs")) : new JSONObject(), titles).forEach((k, p) -> theirs.merge(k, p, (x, y) -> at(x, 3) >= at(y, 3) ? x : y));
        // What this device had at its last sync and has no more it lost, also when that sync is no base for this file (written over): its
        // count goes into the file all the same, telling the others the file holds what it wrote
        Map<String, Object> mine = new HashMap<>(MarkRuns.read(l, titles));
        MarkRuns.read(object(base), titles).forEach((k, p) -> mine.putIfAbsent(k, p)); // not mine::putIfAbsent: Lint's pass for Android 6 takes no such reference
        Map<String, JSONArray> points = new HashMap<>();
        three(was, mine, theirs, 3, true).forEach((k, p) -> points.put(k, (JSONArray) p));
        MarkRuns.cut(points, titles);
        MarkRuns.write(out, points, titles);
        out.put("history", list(three(entries(b, "history"), entries(l, "history"), entries(r, "history"), 0, false), LocalMine.HISTORY_MAX));
        for (String kind : new String[] {"book", "like", "wath"}) { // Lampa's three bookmarks, each by itself
            out.put(kind, list(three(entries(b, kind), entries(l, kind), entries(r, kind), 0, false), LocalMine.BOOK_MAX));
        }
        out.put("marks", marks(three(marks(b), marks(l), marks(r), first ? -2 : -1, false)));
        out.put("viewed", list(three(entries(b, "viewed"), entries(l, "viewed"), entries(r, "viewed"), 0, false), LocalMine.MARKS_MAX)); // where the marks start
        out.put("last", map(three(lastOf(b), lastOf(l), lastOf(r), 5, false), Integer.MAX_VALUE, 5));
        put(out, seen);
        for (Iterator<String> i = r.keys(); i.hasNext(); ) { // a newer version's field: written back as it was (plugin/gdrive.js does)
            String k = i.next();
            if (!out.has(k)) out.put(k, r.get(k));
        }
        // The file's own data, whatever order its keys came in (the plugin's, org.json's): nothing to write. Its text compared, every
        // write of the plugin's was followed by one from here: twice the chances to write over another device, and Drive's versions
        // of the file, all there is to go back to, ran out twice as fast
        if (canon(out).equals(canon(r))) return remote;
        seen.merge(device, Math.max(1, now), (x, y) -> Math.max(x + 1, y));
        put(out, seen);
        return out.toString();
    }

    // Equal for equal data (the plugin's canon): an object's keys in order
    private static String canon(Object v) {
        StringBuilder s = new StringBuilder();
        if (v instanceof JSONObject o) {
            java.util.TreeSet<String> keys = new java.util.TreeSet<>();
            o.keys().forEachRemaining(keys::add);
            for (String k : keys) s.append(s.length() == 0 ? '{' : ',').append(JSONObject.quote(k)).append(':').append(canon(o.opt(k)));
            return s.length() == 0 ? "{}" : s.append('}').toString();
        }
        if (v instanceof JSONArray a) {
            for (int i = 0; i < a.length(); i++) s.append(i == 0 ? '[' : ',').append(canon(a.opt(i)));
            return s.length() == 0 ? "[]" : s.append(']').toString();
        }
        return v instanceof String t ? JSONObject.quote(t) : String.valueOf(v);
    }

    private static void put(JSONObject out, TreeMap<String, Long> seen) throws JSONException {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, Long> e : seen.entrySet()) o.put(e.getKey(), e.getValue().longValue());
        out.put("seen", o);
    }

    private static TreeMap<String, Long> seen(JSONObject o) {
        TreeMap<String, Long> out = new TreeMap<>();
        JSONObject s = o.optJSONObject("seen");
        for (Iterator<String> i = s == null ? List.<String>of().iterator() : s.keys(); i.hasNext(); ) {
            String k = i.next();
            out.put(k, s.optLong(k));
        }
        return out;
    }

    // Whether the file was made with all that x holds
    private static boolean knows(JSONObject file, JSONObject x) {
        TreeMap<String, Long> f = seen(file);
        return seen(x).entrySet().stream().allMatch(e -> f.getOrDefault(e.getKey(), 0L) >= e.getValue());
    }

    // The title's last choice (Timeline.Last as kept in the "last" preferences: season, episode, the balancer's
    // "online:<name>" or a torrent's hash, the file, when, the voice) as the file keeps it: [season, episode, hash,
    // file, voice, when]; one not read is left out
    static JSONObject lasts(Map<String, ?> kept) throws JSONException {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, ?> e : kept.entrySet()) {
            Timeline.Last l = e.getValue() instanceof String s ? Timeline.Last.of(s) : null;
            if (l != null) out.put(e.getKey(), new JSONArray().put(l.season()).put(l.episode()).put(l.hash()).put(l.fileIdx()).put(l.name()).put(l.at()));
        }
        return out;
    }

    // ... and back, as the preferences keep it
    static Map<String, String> lasts(JSONObject file) {
        Map<String, String> out = new HashMap<>();
        JSONObject o = file.optJSONObject("last");
        for (Iterator<String> i = o == null ? List.<String>of().iterator() : o.keys(); i.hasNext(); ) {
            String k = i.next();
            JSONArray a = o.optJSONArray(k);
            if (a != null && a.length() == 6) {
                out.put(k, new Timeline.Last(a.optInt(0), a.optInt(1), a.optString(2), a.optInt(3), a.optString(4), a.optLong(5)).save());
            }
        }
        return out;
    }

    private static Map<String, Object> lastOf(JSONObject o) {
        Map<String, Object> out = new HashMap<>();
        JSONObject m = o.optJSONObject("last");
        for (Iterator<String> i = m == null ? List.<String>of().iterator() : m.keys(); i.hasNext(); ) {
            String k = i.next();
            JSONArray a = m.optJSONArray(k);
            if (a != null) out.put(k, a);
        }
        return out;
    }

    private static JSONObject object(String json) {
        JSONObject o = parsed(json);
        return o == null ? new JSONObject() : o;
    }

    // the text as a JSON object, null when it is not one
    private static JSONObject parsed(String json) {
        try {
            return json == null || !json.trim().startsWith("{") ? null : new JSONObject(json);
        } catch (JSONException e) {
            return null;
        }
    }

    // key -> its JSON (an array, or a mark's name); compared as text
    private static Map<String, Object> entries(JSONObject o, String name) {
        Map<String, Object> out = new HashMap<>();
        JSONArray a = o.optJSONArray(name);
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONArray e = a.optJSONArray(i), card = e == null ? null : e.optJSONArray(1);
            if (card != null) out.putIfAbsent(card.optString(1) + "_" + card.optInt(0), e);
        }
        return out;
    }

    private static Map<String, Object> marks(JSONObject o) {
        Map<String, Object> out = new HashMap<>();
        JSONObject m = o.optJSONObject("marks");
        for (Iterator<String> i = m == null ? List.<String>of().iterator() : m.keys(); i.hasNext(); ) {
            String k = i.next();
            out.put(k, m.optString(k));
        }
        return out;
    }

    // time: the place of the time in an entry's array, -1 none (this device's wins), -2 none on a first sync (the file's wins).
    // kept: one missing on a side is as it was at the last sync, not removed
    private static Map<String, Object> three(Map<String, Object> base, Map<String, Object> local, Map<String, Object> remote, int time, boolean kept) {
        Set<String> keys = new HashSet<>(local.keySet());
        keys.addAll(remote.keySet());
        keys.addAll(base.keySet());
        Map<String, Object> out = new HashMap<>();
        for (String k : keys) {
            Object b = base.get(k), l = local.get(k), r = remote.get(k);
            if (kept && l == null) l = b;
            if (kept && r == null) r = b;
            boolean localChanged = !same(l, b), remoteChanged = !same(r, b);
            Object got;
            if (!localChanged) got = r;
            else if (!remoteChanged) got = l;
            else if (l == null || r == null) got = l == null ? r : l; // removed on one side, changed on the other: kept
            else got = time == -2 ? r : time < 0 || at(l, time) >= at(r, time) ? l : r;
            if (got != null) out.put(k, got);
        }
        return out;
    }

    private static boolean same(Object a, Object b) {
        return a == null ? b == null : b != null && a.toString().equals(b.toString());
    }

    private static long at(Object entry, int time) {
        return entry instanceof JSONArray a ? a.optLong(time) : 0;
    }

    // The newest max of them. Of one time by their keys: the same ones in the same order on every device, which each putting them
    // its own way wrote the file anew at every sync
    private static List<Map.Entry<String, Object>> newest(Map<String, Object> all, int max, int time) {
        List<Map.Entry<String, Object>> list = new ArrayList<>(all.entrySet());
        list.sort((x, y) -> at(x.getValue(), time) == at(y.getValue(), time) ? x.getKey().compareTo(y.getKey()) : Long.compare(at(y.getValue(), time), at(x.getValue(), time)));
        return list.subList(0, Math.min(max, list.size()));
    }

    private static JSONObject map(Map<String, Object> all, int max, int time) throws JSONException {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, Object> e : newest(all, max, time)) out.put(e.getKey(), e.getValue());
        return out;
    }

    private static JSONArray list(Map<String, Object> all, int max) {
        JSONArray out = new JSONArray();
        for (Map.Entry<String, Object> e : newest(all, max, 0)) out.put(e.getValue());
        return out;
    }

    private static JSONObject marks(Map<String, Object> all) throws JSONException {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, Object> e : all.entrySet()) out.put(e.getKey(), e.getValue());
        return out;
    }
}
