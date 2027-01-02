package local.lampanative;

import static local.lampanative.Net.*;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/**
 * Your data on all your devices through your own Google Drive (DriveRows says what and why): the sign-in kept, the
 * file read, merged with the device's and written back. Asked at a start, when the player comes back, and by
 * Settings' row; no timer. The app's Google client comes from the build (google_client_id and google_client_secret
 * in the manifest, from app/local.env or the release's secrets): a build without it has no Drive row.
 */
final class Drive {
    private Drive() {}

    private static SharedPreferences kept(Context c) {
        return c.getSharedPreferences("drive", Context.MODE_PRIVATE);
    }

    static String client(Context c) {
        return Main.meta(c, "google_client_id");
    }

    private static String secret(Context c) {
        return Main.meta(c, "google_client_secret");
    }

    static boolean offered(Context c) {
        return !client(c).isEmpty() && !secret(c).isEmpty();
    }

    static DriveRows.Auth auth(Context c) {
        return DriveRows.Auth.of(kept(c).getString("auth", ""));
    }

    static void save(Context c, DriveRows.Auth a) {
        // a new account starts from nothing: the last one's file and snapshot are not this one's
        kept(c).edit().putString("auth", a == null ? "" : a.save()).remove("file").remove("base").remove("safe").apply();
    }

    // The file as merged at the last sync ("" never): this device's data as of then, for LocalStore when its own is gone
    static String base(Context c) {
        return kept(c).getString("base", "");
    }

    static Answer form(String url, String form) throws IOException {
        return send(open(url, 15000), form.getBytes(StandardCharsets.UTF_8), "application/x-www-form-urlencoded");
    }

    static Answer code(Context c) throws IOException {
        return form(DriveRows.CODE_URL, DriveRows.deviceForm(client(c)));
    }

    static Answer token(Context c, String device) throws IOException {
        return form(DriveRows.TOKEN_URL, DriveRows.tokenForm(client(c), secret(c), device));
    }

    // A Drive call with the user's token; the token lasts an hour, so a 401 renews it once and asks again.
    // body null: a GET. method: "PATCH" goes as a POST with Google's X-HTTP-Method-Override (HttpURLConnection has no PATCH).
    private static Answer call(Context c, String url, byte[] body, String type, String method) throws IOException {
        DriveRows.Auth a = auth(c);
        if (a == null) throw new IOException("Drive: signed out");
        Answer got = once(url, body, type, method, a);
        if (got.code() != 401) return got;
        DriveRows.Auth renewed = refresh(c, a);
        return renewed == null ? got : once(url, body, type, method, renewed);
    }

    private static Answer once(String url, byte[] body, String type, String method, DriveRows.Auth a) throws IOException {
        HttpURLConnection h = open(url, 20000);
        h.setRequestProperty("Authorization", "Bearer " + a.access());
        if (method != null) h.setRequestProperty("X-HTTP-Method-Override", method);
        return send(h, body, type);
    }

    // Calls that met an expired token at once wait for one renewal; a refresh token Google no longer takes signs out
    private static synchronized DriveRows.Auth refresh(Context c, DriveRows.Auth stale) throws IOException {
        DriveRows.Auth now = auth(c);
        if (now == null) return null;
        if (!now.access().equals(stale.access())) return now;
        if (now.refresh().isEmpty()) return null;
        Answer a = form(DriveRows.TOKEN_URL, DriveRows.refreshForm(client(c), secret(c), now.refresh()));
        DriveRows.Auth got = a.code() == 200 ? DriveRows.Auth.of(a.body()) : null;
        if (got != null) {
            got = new DriveRows.Auth(got.access(), got.refresh().isEmpty() ? now.refresh() : got.refresh());
            kept(c).edit().putString("auth", got.save()).apply();
            return got;
        }
        if (a.code() == 400 || a.code() == 401) kept(c).edit().putString("auth", "").apply();
        return null;
    }

    static void logout(Main m) {
        DriveRows.Auth a = auth(m);
        save(m, null);
        if (a == null) return;
        m.async(() -> {
            try {
                form(DriveRows.REVOKE_URL, "token=" + Url.enc(a.refresh().isEmpty() ? a.access() : a.refresh()));
            } catch (IOException e) {
                Log.w(Main.TAG, "Drive revoke", e);
            }
        });
    }

    // The sync: the file (looked for by its name each time), merged with this device's and the last sync's, written back
    // when it changed, and taken in here. done: whether Google answered (null: none waits).
    @SuppressLint("ApplySharedPref") // on the disk before the base is
    static void sync(Main m, Consumer<Boolean> done) {
        if (auth(m) == null) return;
        // one at a time: two at once would merge with the same base and write over each other; one asked meanwhile
        // runs once after (the player's point must not wait for the next start)
        if (running) {
            again = true;
            if (done != null) waiting = done; // Settings' row: told when the one after ends
            return;
        }
        running = true;
        again = false;
        m.load(null, "Drive sync", () -> {
            SharedPreferences last = m.kept("last"); // the titles' last choices: balancer, voice, episode
            java.util.Map<String, ?> chosen = last.getAll();
            // before the file is read: CUB's answer takes seconds, and what another device writes between the read and the write is written over
            String mine = Workerless.mineJson(), local = new org.json.JSONObject(mine).put("last", DriveRows.lasts(chosen)).toString();
            // Looked for by its name at every sync (the one written last), as the plugin does; the id kept serves when the list shows
            // none. Found once and its id kept, two devices that signed in at one moment made a file each and never met again, and one
            // that kept the id of a file deleted in Drive made its own beside the one the others had made
            Answer list = call(m, DriveRows.listUrl(), null, null, null);
            if (list.code() != 200) throw new IOException("Drive list: HTTP " + list.code());
            String id = DriveRows.fileId(list.body());
            if (id.isEmpty()) id = kept(m).getString("file", "");
            String remote = id.isEmpty() ? null : read(m, id);
            if (remote == null) { // none in the Drive: made below
                id = "";
                remote = "";
            }
            String device = kept(m).getString("device", "");
            if (device.isEmpty()) device = Long.toHexString(new java.util.Random().nextLong() >>> 24);
            // the sync plugin's merge when it has one the guard takes, else the app's own (SyncRunner)
            String merged = SyncRunner.merge(kept(m).getString("base", ""), kept(m).getString("safe", ""), local, remote, device, System.currentTimeMillis());
            SharedPreferences.Editor k = kept(m).edit().putString("device", device);
            if (!merged.equals(remote)) {
                id = write(m, id, merged);
                k.putString("safe", remote);
            }
            k.putString("file", id).putString("base", merged);
            Workerless.take(merged, mine);
            SharedPreferences.Editor e = last.edit();
            for (java.util.Map.Entry<String, String> x : DriveRows.lasts(new org.json.JSONObject(merged)).entrySet()) {
                String now = last.getString(x.getKey(), null);
                // one chosen while Drive answered stays, for the next sync
                if (!x.getValue().equals(now) && java.util.Objects.equals(now, chosen.get(x.getKey()))) e.putString(x.getKey(), x.getValue());
            }
            // on the disk before the base: with a base that knows more than this device, what it lacks would be taken off everywhere
            e.commit();
            LocalStore.flush();
            k.apply();
            return true;
        }, ok -> {
            running = false;
            m.loadMine();
            m.airDates(true);
            if (done != null) done.accept(true);
            next(m);
        }, () -> {
            running = false;
            if (done != null) done.accept(false);
            next(m);
        });
    }

    // The file's text; null: gone
    private static String read(Context c, String id) throws IOException {
        Answer file = call(c, DriveRows.FILES + "/" + id + "?alt=media", null, null, null);
        if (file.code() == 404) return null;
        if (file.code() != 200) throw new IOException("Drive read: HTTP " + file.code());
        return file.body();
    }

    private static boolean running, again; // the UI thread's
    private static Consumer<Boolean> waiting;

    private static void next(Main m) {
        Consumer<Boolean> w = waiting;
        waiting = null;
        if (again) sync(m, w);
    }

    // A new file in the Drive's root (one multipart request: its name and content), or the content of the one there
    private static String write(Context c, String id, String json) throws IOException, org.json.JSONException {
        byte[] content = json.getBytes(StandardCharsets.UTF_8);
        if (!id.isEmpty()) {
            Answer a = call(c, DriveRows.UPLOAD + "/" + id + "?uploadType=media", content, "application/json", "PATCH");
            if (a.code() != 200) throw new IOException("Drive write: HTTP " + a.code());
            return id;
        }
        String boundary = "lampax" + System.nanoTime();
        String meta = new org.json.JSONObject().put("name", DriveRows.FILE).toString();
        byte[] body = ("--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" + meta + "\r\n--" + boundary
            + "\r\nContent-Type: application/json\r\n\r\n" + json + "\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        Answer a = call(c, DriveRows.UPLOAD + "?uploadType=multipart&fields=id", body, "multipart/related; boundary=" + boundary, null);
        if (a.code() != 200) throw new IOException("Drive create: HTTP " + a.code());
        return new org.json.JSONObject(a.body()).getString("id");
    }
}
