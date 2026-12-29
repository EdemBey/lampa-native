package local.lampanative;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

/**
 * LocalMine's place on the device: one string in the app's private preferences, written 1 s after the last change
 * (a run of progress reports is one write), as SeasonBadges keeps its cache. Capped by LocalMine's own limits (~250 KB
 * at most: 2000 points, 100 history, 500 books).
 */
final class LocalStore {
    private LocalStore() {}

    private static LocalMine store;
    private static Runnable flush = () -> { };

    // Your data on the disk now (off the UI thread)
    static void flush() {
        flush.run();
    }

    // Once a process, from whichever of the activity, the receiver or the Ask screen starts first.
    static synchronized void attach(Context c) {
        if (store != null) return;
        SharedPreferences prefs = c.getApplicationContext().getSharedPreferences("local_mine", Context.MODE_PRIVATE);
        String saved = prefs.getString("json", "");
        LocalMine mine = LocalMine.parse(saved);
        if (!saved.isEmpty() && !prefs.contains("json_bad")) {
            try {
                new org.json.JSONObject(saved);
            } catch (org.json.JSONException e) {
                prefs.edit().putString("json_bad", saved).apply(); // the next write replaces "json": keep the damaged text
            }
        }
        // A debug build's short test play: `run-as local.lampanative sh -c 'echo 30 > files/started_s'` (seconds)
        if ((c.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            try {
                mine.shorten(Integer.parseInt(new String(java.nio.file.Files.readAllBytes(
                    new java.io.File(c.getFilesDir(), "started_s").toPath())).trim()));
            } catch (java.io.IOException | NumberFormatException e) {
                // none: the rules without it
            }
        }
        // The CUB account (files/cub, as Main keeps it), read each time: signing in or out changes it
        Context app = c.getApplicationContext();
        Workerless.attachAccount(() -> Cub.Account.of(Net.readFile(new java.io.File(app.getFilesDir(), "cub"))));
        Handler ui = new Handler(Looper.getMainLooper());
        Runnable write = () -> prefs.edit().putString("json", mine.json()).apply();
        flush = () -> prefs.edit().putString("json", mine.json()).commit();
        store = mine;
        Workerless.attach(mine, () -> {
            ui.removeCallbacks(write);
            ui.postDelayed(write, 1000);
        });
    }
}
