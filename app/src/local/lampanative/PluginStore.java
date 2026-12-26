package local.lampanative;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import dalvik.system.DexClassLoader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The user's sources: which of the app's own he removed, his repositories and the plugins installed from them (files/plugins),
 * loaded into the app's process at start. What is synchronized waits for the network or for a plugin: never on the UI thread.
 */
final class PluginStore {
    private PluginStore() {}

    private static final String REPOS = "repos", INSTALLED = "installed", REMOVED = "removed", LOADING = "loading";
    private static final long WAIT = 15_000; // a plugin's longest answer: what the playlist gives an episode
    private static final Set<String> LOADED = new HashSet<>(); // files, once a process: Main may be made anew
    // Why an installed plugin isn't there, by id
    static final Map<String, String> FAILED = new ConcurrentHashMap<>();
    private static final Map<String, PluginIndex> SEEN = new ConcurrentHashMap<>(); // a repository's index as last read, by address

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("plugins", Context.MODE_PRIVATE);
    }

    // At start, before any screen asks for the sources. The plugins themselves come with load().
    static void install(Context c) {
        Online.removed(removed(c));
        if (watching) return;
        watching = true;
        Context app = c.getApplicationContext();
        Thread.UncaughtExceptionHandler next = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, x) -> {
            try {
                blame(app, x);
            } finally { // the app's own crash goes on whatever happens here
                if (next != null) next.uncaughtException(t, x);
            }
        });
    }

    private static boolean watching; // UI thread only

    private record Started(String file, ClassLoader loader) {}

    // What was started last of each plugin (by id) in this process, and the files a crash was blamed on.
    private static final Map<String, Started> STARTED = new ConcurrentHashMap<>();
    private static final Set<String> BLAMED = ConcurrentHashMap.newKeySet();

    // A crash of the app with a plugin's own code on its stack: its file stays under LOADING, or it would close the app at
    // every start. Its own code: a class its loader has and the app hasn't. A plugin being installed counts too; its older
    // version has the same names, so only the one started last is asked.
    private static void blame(Context c, Throwable x) {
        STARTED.forEach((id, last) -> {
            String file = last.file;
            int deep = 0; // causes may go round
            for (Throwable y = x; y != null && deep++ < 20; y = y.getCause()) for (StackTraceElement s : y.getStackTrace()) {
                if (BLAMED.contains(file) || !of(last.loader, s.getClassName())) continue;
                BLAMED.add(file);
                mark(c, file, true);
            }
        });
    }

    private static boolean of(ClassLoader loader, String cls) {
        try {
            return Class.forName(cls, false, loader).getClassLoader() == loader;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    // A file goes under LOADING, or leaves it unless a crash was blamed on it meanwhile. A lock of its own: the crashing
    // thread can't wait for a download.
    @SuppressLint("ApplySharedPref") // on disk before the plugin's code runs: the process may end in it
    private static void mark(Context c, String file, boolean on) {
        synchronized (BLAMED) {
            Set<String> ids = loading(c);
            if (on ? ids.add(file) : !BLAMED.contains(file) && ids.remove(file)) prefs(c).edit().putStringSet(LOADING, ids).commit();
        }
    }

    // ---- the app's own sources ----

    static Set<String> removed(Context c) {
        return new HashSet<>(prefs(c).getStringSet(REMOVED, Set.of()));
    }

    static void keep(Context c, String name, boolean on) {
        Set<String> r = removed(c);
        if (on) r.remove(name);
        else r.add(name);
        prefs(c).edit().putStringSet(REMOVED, r).apply();
        Online.removed(r);
    }

    // ---- plugins ----

    static List<PluginIndex.Entry> installed(Context c) {
        return PluginIndex.installed(prefs(c).getString(INSTALLED, "[]"));
    }

    static PluginIndex.Entry installed(Context c, String name) {
        return installed(c).stream().filter(e -> e.name().equals(name)).findFirst().orElse(null);
    }

    private static File file(Context c, PluginIndex.Entry e) {
        return new File(new File(c.getFilesDir(), "plugins"), e.file());
    }

    // Every installed plugin, on a thread of its own, after the first frame. One that took the app down with it while loading
    // (its file is still under LOADING) is left out until it is installed again: the app would never start otherwise.
    static synchronized void load(Context c) {
        Set<String> fell = loading(c), files = new HashSet<>();
        for (PluginIndex.Entry e : installed(c)) files.add(e.file());
        File[] there = new File(c.getFilesDir(), "plugins").listFiles((dir, n) -> n.endsWith(".jar") && !files.contains(n));
        if (there != null) for (File f : there) delete(f); // left by an install that closed the app
        for (PluginIndex.Entry e : installed(c)) {
            if (LOADED.contains(e.file())) continue;
            if (fell.contains(e.file())) {
                FAILED.put(e.id(), "Stopped: it closed the app");
                continue;
            }
            try {
                if (e.api() != Plugin.API) throw new IOException("api " + e.api());
                Online.register(open(c, e));
                LOADED.add(e.file());
                FAILED.remove(e.id());
            } catch (Throwable t) { // NOPMD: someone else's code, a LinkageError too
                Log.w(Main.TAG, "plugin " + e.id(), t);
                FAILED.put(e.id(), "Couldn't start");
            }
        }
    }

    private static Set<String> loading(Context c) {
        return new HashSet<>(prefs(c).getStringSet(LOADING, Set.of()));
    }

    // The file is read-only and in the app's own folder; its digest was checked as it came.
    private static PluginSource open(Context c, PluginIndex.Entry e) {
        mark(c, e.file(), true);
        try {
            ClassLoader loader = new DexClassLoader(file(c, e).getPath(), c.getCodeCacheDir().getPath(), null, Plugin.class.getClassLoader());
            STARTED.put(e.id(), new Started(e.file(), loader));
            Plugin p = PluginSource.within(WAIT, e.name(), () -> (Plugin) loader.loadClass(e.cls()).getDeclaredConstructor().newInstance());
            if (p == null) throw new IllegalStateException("not started"); // the log says why
            SharedPreferences kept = prefs(c);
            p.kept = key -> kept.getString(option(e.id(), key), "");
            return new PluginSource(e.name(), p, WAIT);
        } finally {
            mark(c, e.file(), false);
        }
    }

    // Downloaded, checked, started, and only then put in the older one's place. null: done, else why not.
    @SuppressLint("ApplySharedPref")
    static synchronized String add(Context c, PluginIndex.Entry e) {
        List<PluginIndex.Entry> all = installed(c);
        PluginIndex.Entry old = all.stream().filter(x -> x.id().equals(e.id())).findFirst().orElse(null);
        List<String> names = new ArrayList<>(List.of(OnlinePicker.TORBOX, "Online")); // the Balancer sheet's own words
        for (Online.Provider p : Online.known()) names.add(p.name());
        for (PluginIndex.Entry x : all) names.add(x.name());
        if (old != null) names.removeIf(old.name()::equals);
        String why = PluginIndex.refusal(e, all, names);
        if (why != null) return why;
        File part = new File(c.getCacheDir(), "plugin.jar"), to = file(c, e);
        Started before = STARTED.get(e.id());
        try {
            if (!Net.download(e.url(), part, e.size(), u -> u.startsWith("https://")).equals(e.sha256())) return "The download doesn't match the repository's checksum";
            Files.createDirectories(to.getParentFile().toPath());
            Files.move(part.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
            if (!to.setReadOnly()) Log.w(Main.TAG, "plugin " + e.id() + ": still writable");
            PluginSource p = open(c, e); // the user's new try for one that fell: it leaves LOADING when it starts
            if (old != null) {
                Online.unregister(old.name());
                all.remove(old);
            }
            Online.register(p);
            all.add(e);
            prefs(c).edit().putString(INSTALLED, PluginIndex.save(all)).commit(); // on disk before the older file goes
            LOADED.add(e.file());
            FAILED.remove(e.id());
            if (old != null && !old.file().equals(e.file())) delete(file(c, old));
            return null;
        } catch (IOException x) {
            Log.w(Main.TAG, "plugin " + e.id(), x);
            return "Couldn't download the plugin. Try again later.";
        } catch (Throwable t) { // NOPMD: someone else's code, a LinkageError too
            Log.w(Main.TAG, "plugin " + e.id(), t);
            if (before != null) STARTED.put(e.id(), before); // the older version goes on
            if (old == null || !old.file().equals(e.file())) delete(to);
            return "Couldn't start";
        } finally {
            delete(part);
        }
    }

    // The plugin, its file and what was entered in its section.
    static synchronized void remove(Context c, PluginIndex.Entry e) {
        List<PluginIndex.Entry> all = installed(c);
        all.removeIf(x -> x.id().equals(e.id()));
        SharedPreferences.Editor edit = prefs(c).edit().putString(INSTALLED, PluginIndex.save(all));
        for (String key : prefs(c).getAll().keySet()) if (key.startsWith(option(e.id(), ""))) edit.remove(key);
        edit.apply();
        mark(c, e.file(), false);
        Online.unregister(e.name());
        LOADED.remove(e.file());
        FAILED.remove(e.id());
        delete(file(c, e));
    }

    private static void delete(File f) {
        if (f.exists() && !f.delete()) Log.w(Main.TAG, "not deleted: " + f);
    }

    // ---- a plugin's own texts ----

    private static String option(String id, String key) {
        return "opt:" + id + ":" + key;
    }

    static String option(Context c, PluginIndex.Entry e, String key) {
        return prefs(c).getString(option(e.id(), key), "");
    }

    static void option(Context c, PluginIndex.Entry e, String key, String value) {
        prefs(c).edit().putString(option(e.id(), key), value).apply();
    }

    // ---- repositories ----

    static List<PluginIndex.Repo> repos(Context c) {
        return PluginIndex.repos(prefs(c).getString(REPOS, "[]"));
    }

    static PluginIndex seen(PluginIndex.Repo r) {
        return SEEN.get(r.url());
    }

    // The repository's index anew, by the key kept with it (null: it is being added). What is thrown says why, for the user.
    static PluginIndex read(String url, String key) throws IOException {
        PluginIndex i = PluginIndex.read(new String(Net.read(url), StandardCharsets.UTF_8), url, key);
        SEEN.put(url, i);
        return i;
    }

    static synchronized void addRepo(Context c, String url) throws IOException {
        List<PluginIndex.Repo> all = repos(c);
        if (all.stream().anyMatch(r -> r.url().equals(url))) return; // its key stays the one first met
        PluginIndex i = read(url, null);
        all.add(new PluginIndex.Repo(url, i.key(), i.name()));
        prefs(c).edit().putString(REPOS, PluginIndex.saveRepos(all)).apply();
    }

    // Its plugins stay: they only get no updates.
    static synchronized void removeRepo(Context c, PluginIndex.Repo r) {
        List<PluginIndex.Repo> all = repos(c);
        all.removeIf(x -> x.url().equals(r.url()));
        prefs(c).edit().putString(REPOS, PluginIndex.saveRepos(all)).apply();
        SEEN.remove(r.url());
    }
}
