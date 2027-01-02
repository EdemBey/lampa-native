package local.lampanative;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import dalvik.system.DexClassLoader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The user's sources: which of the app's own he removed, his repositories and the plugins installed from them (files/plugins),
 * loaded into the app's process at start. The app's own plugins come inside the APK (assets/plugins), so they are there with no
 * network, and are updated from the app's repository (the owner's calls, 2026-12-26). What is synchronized waits for the network or for a plugin: never on the UI thread.
 */
final class PluginStore {
    private PluginStore() {}

    private static final String REPOS = "repos", INSTALLED = "installed", REMOVED = "removed", LOADING = "loading", AGAIN = "again", OFF = "off";
    private static final long WAIT = 15_000; // a plugin's longest answer: what the playlist gives an episode
    private static final long OWN_WAIT = 45_000; // the app's own: a slow Kinopoisk lookup and a second host fit, as when they were built in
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
        rules(c);
        Plugin.get = (url, headers, form, seconds) -> {
            HttpURLConnection h = Net.open(url, seconds * 1000);
            headers.forEach(h::setRequestProperty);
            Net.Answer a = Net.send(h, form == null ? null : form.getBytes(StandardCharsets.UTF_8), "application/x-www-form-urlencoded; charset=UTF-8");
            return new Plugin.Reply(a.code(), a.body());
        };
        Plugin.app = new PluginHost(c);
        Plugin.yummyGet = YaniScreen::read;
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
                again(c, file, true); // no second try: it was its own code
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

    // ---- the parts of the interface turned off (plan-interface.md §5) ----

    // By id: a plugin's, or a part of the app's (InterfaceParts). Nothing here but turn() writes it: an update, an install and the
    // APK's plugins leave what was turned off as it is.
    static Set<String> off(Context c) {
        return new HashSet<>(prefs(c).getStringSet(OFF, Set.of()));
    }

    static boolean on(Context c, String id) {
        return InterfaceParts.on(prefs(c).getStringSet(OFF, Set.of()), id);
    }

    static void turn(Context c, String id, boolean on) {
        prefs(c).edit().putStringSet(OFF, InterfaceParts.turned(off(c), id, on)).apply();
        rules(c);
    }

    // The app's rules that are data: an installed plugin's that is on, someone else's before the app's own.
    // A lock of its own: a switch in Settings and an update may come together, and the older of the two must not be what stays.
    private static void rules(Context c) {
        synchronized (Rules.ALL) {
            List<PluginIndex.Entry> installed = installed(c);
            for (Rules.Part p : Rules.ALL) {
                List<PluginIndex.Entry> all = InterfaceParts.of(installed, p.part());
                all.removeIf(e -> !on(c, e.id()));
                all.sort((x, y) -> Boolean.compare(x.ours(), y.ours()));
                p.use().accept(all.stream().map(PluginIndex.Entry::data).collect(java.util.stream.Collectors.toList()));
            }
        }
    }

    // ---- plugins ----

    static List<PluginIndex.Entry> installed(Context c) {
        return PluginIndex.installed(prefs(c).getString(INSTALLED, "[]"));
    }

    static PluginIndex.Entry installed(Context c, PluginSource p) {
        return installed(c).stream().filter(e -> e.id().equals(p.id)).findFirst().orElse(null);
    }

    private static File file(Context c, PluginIndex.Entry e) {
        return new File(new File(c.getFilesDir(), "plugins"), e.file());
    }

    // Every installed plugin, on a thread of its own, after the first frame. One that took the app down with it while loading
    // (its file is still under LOADING) is left out until it is installed again: the app would never start otherwise.
    static synchronized void load(Context c) {
        movePages(c);
        Context app = c.getApplicationContext();
        SyncRunner.source = () -> syncer(app);
        Set<String> fell = loading(c), files = new HashSet<>(), stopped = new HashSet<>(fell);
        stopped.retainAll(prefs(c).getStringSet(AGAIN, Set.of())); // the others get their second try
        bundle(c, stopped);
        for (PluginIndex.Entry e : installed(c)) if (e.code()) files.add(e.file());
        File[] there = new File(c.getFilesDir(), "plugins").listFiles((dir, n) -> n.endsWith(".jar") && !files.contains(n));
        if (there != null) for (File f : there) delete(f); // left by an install that closed the app
        List<PluginIndex.Entry> all = installed(c);
        all.sort((x, y) -> Boolean.compare(y.ours(), x.ours())); // someone else's may take its time, the app's own don't wait for it
        for (PluginIndex.Entry e : all) {
            if (!e.code() || LOADED.contains(e.file())) continue; // data has nothing to start
            PluginIndex.Entry own = own(e);
            if (fell.contains(e.file()) && !again(c, e.file(), true)) {
                FAILED.put(e.id(), "Stopped: it closed the app");
                continue;
            }
            if (start(c, e)) continue;
            // cut off by a power loss, or a version that doesn't start: the APK's in its place
            if (own != null && !fell.contains(own.file()) && (!own.file().equals(e.file()) || !whole(c, e))) {
                try {
                    place(c, own);
                    if (start(c, own)) continue;
                } catch (IOException x) {
                    Log.w(Main.TAG, "plugin " + e.id(), x);
                }
            }
            FAILED.put(e.id(), "Couldn't start");
        }
        rules(c);
        loaded = true;
    }

    static volatile boolean loaded; // once in this process: the sources there are now are all there are

    // The pages of the last episodes the built-in Alloha kept (prefs "alloha_pages") go once to where its plugin keeps them
    // (Plugin.option): a player that outlived the update still has its episode signed by key, and no file with tokens is left.
    private static void movePages(Context c) {
        SharedPreferences old = c.getSharedPreferences("alloha_pages", Context.MODE_PRIVATE);
        if (old.getAll().isEmpty()) return;
        SharedPreferences.Editor to = prefs(c).edit();
        for (Map.Entry<String, ?> x : old.getAll().entrySet()) if (x.getValue() instanceof String s) to.putString(option("alloha", x.getKey()), s);
        to.apply();
        old.edit().clear().apply();
    }

    private static boolean start(Context c, PluginIndex.Entry e) {
        try {
            if (e.api() > Plugin.API) throw new IOException("api " + e.api());
            if (!whole(c, e)) throw new IOException("its file isn't whole");
            register(open(c, e));
            again(c, e.file(), false);
            LOADED.add(e.file());
            FAILED.remove(e.id());
            return true;
        } catch (Throwable t) { // NOPMD: someone else's code, a LinkageError too
            Log.w(Main.TAG, "plugin " + e.id(), t);
            return false;
        }
    }

    // A version that was starting when the app ended gets a second try: a power cut then looks like a crash of its own. on: it is
    // being given (false: it has had it); not on: it started, the next power cut is another one.
    @SuppressLint("ApplySharedPref") // on disk before it starts
    private static boolean again(Context c, String file, boolean on) {
        synchronized (BLAMED) {
            Set<String> had = new HashSet<>(prefs(c).getStringSet(AGAIN, Set.of()));
            if (!(on ? had.add(file) : !BLAMED.contains(file) && had.remove(file))) return false;
            prefs(c).edit().putStringSet(AGAIN, had).commit();
            return true;
        }
    }

    private static boolean whole(Context c, PluginIndex.Entry e) {
        try {
            return sha(Files.readAllBytes(file(c, e).toPath())).equals(e.sha256());
        } catch (IOException x) {
            return false;
        }
    }

    private static String sha(byte[] b) {
        try {
            return Update.hex(MessageDigest.getInstance("SHA-256").digest(b));
        } catch (NoSuchAlgorithmException x) {
            throw new IllegalStateException(x); // every Java has SHA-256
        }
    }

    // What a plugin started as: a source (Online), or the code of a ratings or skip-marks plugin (RATINGS, SKIPS, by id).
    private static void register(Object p) {
        if (p instanceof SkipRunner r) {
            SKIPS.put(r.id, r);
            return;
        }
        if (p instanceof SyncRunner r) {
            SYNCS.put(r.id, r);
            return;
        }
        if (p instanceof RatingRunner r) {
            RATINGS.put(r.id, r);
            return;
        }
        PluginSource s = (PluginSource) p;
        Online.register(s);
        s.also.forEach(Online::register);
    }

    // The ratings plugins that are running, for ExtraScores; one that is turned off is in here still and left alone there.
    static final Map<String, RatingRunner> RATINGS = new ConcurrentHashMap<>();

    // The skip-marks plugins that are running, by id.
    static final Map<String, SkipRunner> SKIPS = new ConcurrentHashMap<>();

    // The sync plugins that are running, by id.
    static final Map<String, SyncRunner> SYNCS = new ConcurrentHashMap<>();

    // The one that merges the user's data with Drive's file now: the app's own and on, by id. Someone else's is never asked: what was
    // watched is not for a plugin that others wrote (SyncPlugin). None: the merge the app carries answers.
    static SyncRunner syncer(Context c) {
        Set<String> off = off(c);
        for (SyncRunner r : new TreeMap<>(SYNCS).values()) if (r.ours && !r.down() && InterfaceParts.on(off, r.id)) return r;
        return null;
    }

    // The ones that are on, for OnlineSkips: someone else's before ours, by id inside each (as the rules do).
    static List<SkipRunner> skippers(Context c) {
        Set<String> off = off(c);
        List<SkipRunner> out = new ArrayList<>();
        for (SkipRunner r : new TreeMap<>(SKIPS).values()) if (InterfaceParts.on(off, r.id)) out.add(r);
        out.sort(Comparator.comparing(r -> r.ours)); // stable: false first
        return out;
    }

    // ---- the plugins inside the APK ----

    private static volatile PluginIndex inside; // the APK's index, once load() has run
    private static volatile List<PluginIndex.Entry> own = List.of(); // the plugins of it whose jars are there, and the rules

    // One of the app's own: turned off and on as a source built in, never deleted.
    static boolean bundled(String id) {
        return own.stream().anyMatch(e -> e.id().equals(id));
    }

    // The APK's version of an installed plugin; null: it has none.
    private static PluginIndex.Entry own(PluginIndex.Entry e) {
        return own.stream().filter(x -> x.id().equals(e.id()) && x.key().equals(e.key())).findFirst().orElse(null);
    }

    // The APK's plugins that go in place now (PluginIndex.bundled), and its index: the repository's, until that one is read.
    private static void bundle(Context c, Set<String> fell) {
        try {
            PluginIndex i = PluginIndex.read(new String(asset(c, "plugins.json"), StandardCharsets.UTF_8), PluginIndex.OUR_URL, PluginIndex.OUR_KEY);
            SEEN.putIfAbsent(PluginIndex.OUR_URL, i);
            String[] files = c.getAssets().list("plugins");
            Set<String> there = files == null ? Set.of() : Set.of(files);
            inside = i;
            List<PluginIndex.Entry> mine = new ArrayList<>(i.plugins());
            mine.removeIf(e -> e.code() ? !there.contains(e.file()) : Rules.of(e.part()) == null); // the rules are in the index itself
            own = mine;
            for (PluginIndex.Entry e : PluginIndex.bundled(mine, installed(c), x -> auto(c, x), fell)) {
                if (!STARTED.containsKey(e.id())) place(c, e); // else Main made anew: this process has it already
            }
        } catch (IOException e) {
            Log.w(Main.TAG, "the APK's plugins", e);
        }
    }

    // The APK's version in place of what there is; an older file goes as one no plugin has (load()).
    private static void place(Context c, PluginIndex.Entry e) throws IOException {
        if (e.code()) {
            File to = file(c, e);
            Files.createDirectories(to.getParentFile().toPath());
            Files.deleteIfExists(to.toPath()); // read-only, when it is there
            Files.write(to.toPath(), asset(c, e.file()));
            if (!to.setReadOnly()) Log.w(Main.TAG, "plugin " + e.id() + ": still writable");
        }
        List<PluginIndex.Entry> all = installed(c);
        all.removeIf(x -> x.id().equals(e.id()));
        all.add(e);
        prefs(c).edit().putString(INSTALLED, PluginIndex.save(all)).apply();
    }

    private static byte[] asset(Context c, String name) throws IOException {
        try (InputStream in = c.getAssets().open("plugins/" + name)) {
            return Body.read(in, -1);
        }
    }

    // ---- updates ----

    private static String auto(String id) {
        return "auto:" + id;
    }

    // Whether it updates by itself: the app's own unless the user said no, others when he said yes.
    static boolean auto(Context c, PluginIndex.Entry e) {
        return prefs(c).getBoolean(auto(e.id()), e.ours());
    }

    static void auto(Context c, PluginIndex.Entry e, boolean on) {
        prefs(c).edit().putBoolean(auto(e.id()), on).apply();
    }

    // What updates by itself, after load(), each time the app is opened (the owner's call, 2026-12-28: no four hours between). A version
    // that closed the app isn't put back. Failures are only logged: the older version goes on.
    static void update(Context c) {
        List<PluginIndex.Entry> mine = installed(c);
        mine.removeIf(e -> !auto(c, e));
        for (PluginIndex.Repo r : repos(c)) {
            if (mine.stream().noneMatch(e -> e.key().equals(r.key()))) continue;
            try {
                for (PluginIndex.Entry e : read(r.url(), r.key()).plugins()) {
                    if (loading(c).contains(e.file()) || mine.stream().noneMatch(have -> PluginIndex.updates(e, have))) continue;
                    String why = put(c, e, How.ITSELF);
                    Log.i(Main.TAG, "plugin " + e.id() + " " + e.version() + ": " + (why == null ? "updated" : why));
                }
            } catch (IOException e) {
                Log.w(Main.TAG, "plugins " + r.url() + ": " + e);
            }
        }
    }

    static List<PluginIndex.Entry> versions(PluginIndex.Entry have, PluginIndex seen) {
        PluginIndex own = inside;
        return PluginIndex.choice(have, own == null ? List.of(seen) : List.of(seen, own));
    }

    // The user's pick of a version. One that isn't the newest stays: its updates are turned off, or the newer would come back.
    static String choose(Context c, PluginIndex.Entry e, boolean newest) {
        return put(c, e, newest ? How.ASKED : How.KEPT);
    }

    private static Set<String> loading(Context c) {
        return new HashSet<>(prefs(c).getStringSet(LOADING, Set.of()));
    }

    // The file is read-only and in the app's own folder; its digest was checked as it came.
    private static Object open(Context c, PluginIndex.Entry e) {
        mark(c, e.file(), true);
        try {
            ClassLoader loader = new DexClassLoader(file(c, e).getPath(), c.getCodeCacheDir().getPath(), null, Plugin.class.getClassLoader());
            STARTED.put(e.id(), new Started(e.file(), loader));
            Plugin.Options kept = kept(c, e);
            if (e.part().equals("ratings")) {
                RatingPlugin r = PluginSource.within(WAIT, e.name(), () -> (RatingPlugin) loader.loadClass(e.cls()).getDeclaredConstructor().newInstance());
                if (r == null) throw new IllegalStateException("not started"); // the log says why
                r.kept = kept;
                return new RatingRunner(e.id(), e.name(), r, RatingRunner.WAIT);
            }
            if (e.part().equals("sync")) {
                SyncPlugin y = PluginSource.within(WAIT, e.name(), () -> (SyncPlugin) loader.loadClass(e.cls()).getDeclaredConstructor().newInstance());
                if (y == null) throw new IllegalStateException("not started"); // the log says why
                return new SyncRunner(e.id(), e.name(), e.ours(), y, SyncRunner.WAIT);
            }
            if (e.part().equals("skips")) {
                SkipPlugin k = PluginSource.within(WAIT, e.name(), () -> (SkipPlugin) loader.loadClass(e.cls()).getDeclaredConstructor().newInstance());
                if (k == null) throw new IllegalStateException("not started"); // the log says why
                return new SkipRunner(e.id(), e.name(), e.ours(), k, SkipRunner.WAIT);
            }
            Plugin p = PluginSource.within(WAIT, e.name(), () -> (Plugin) loader.loadClass(e.cls()).getDeclaredConstructor().newInstance());
            if (p == null) throw new IllegalStateException("not started"); // the log says why
            p.kept = kept;
            p.ours = e.ours(); // before the first call: its constructor options()/shown() run inside new PluginSource
            PluginSource s = new PluginSource(e.id(), e.name(), p, e.ours() ? OWN_WAIT : WAIT, true);
            s.ours = e.ours();
            s.also.removeIf(x -> !PluginIndex.allowed(x.name(), e.key()));
            for (PluginSource x : s.also) x.kept(p.kept);
            return s;
        } finally {
            mark(c, e.file(), false);
        }
    }

    private static final int KEYS = 64, VALUE = 8192; // what a plugin may keep for itself: a token, the last pages, not a cache

    // What the user entered for the plugin and what it keeps itself (Plugin.option).
    private static Plugin.Options kept(Context c, PluginIndex.Entry e) {
        Context app = c.getApplicationContext();
        return new Plugin.Options() {
            @Override
            public String get(String key) {
                return option(app, e, key);
            }

            @Override
            public void put(String key, String value) {
                if (key == null || key.length() > VALUE || value.length() > VALUE) return;
                if (!value.isEmpty() && old(app, e, key) == null && !prefs(app).contains(option(e.id(), key))) {
                    int has = 0;
                    for (String x : prefs(app).getAll().keySet()) if (x.startsWith(option(e.id(), ""))) has++;
                    if (has >= KEYS) return;
                }
                option(app, e, key, value);
            }
        };
    }

    // Its sources leave the list, and it is told to stop: the threads and sockets of the version that goes.
    private static void retire(String id) {
        List<PluginSource> was = new ArrayList<>();
        for (Online.Provider p : Online.known()) if (p instanceof PluginSource s && s.id.equals(id)) was.add(s);
        Online.unregister(id);
        RATINGS.remove(id);
        SKIPS.remove(id);
        SYNCS.remove(id);
        for (PluginSource s : was) s.close();
    }

    // The user installs it, or its update.
    static String add(Context c, PluginIndex.Entry e) {
        return put(c, e, How.ASKED);
    }

    // By the user; a version of his choice, to stay; by itself.
    private enum How { ASKED, KEPT, ITSELF }

    // Downloaded and checked, with nothing else waiting for it, then put in place. null: done, else why not.
    private static String put(Context c, PluginIndex.Entry e, How how) {
        File part = null;
        try {
            if (!e.code()) return put(c, e, how, null); // data: nothing to download
            part = File.createTempFile("plugin", ".jar", c.getCacheDir());
            return got(c, e, part) ? put(c, e, how, part) : "The download doesn't match the repository's checksum";
        } catch (IOException x) {
            Log.w(Main.TAG, "plugin " + e.id(), x);
            return "Couldn't download the plugin. Try again later.";
        } finally {
            if (part != null) delete(part);
        }
    }

    // Started, and only then put in the older one's place.
    @SuppressLint("ApplySharedPref")
    private static synchronized String put(Context c, PluginIndex.Entry e, How how, File part) throws IOException {
        List<PluginIndex.Entry> all = installed(c);
        PluginIndex.Entry old = all.stream().filter(x -> x.id().equals(e.id())).findFirst().orElse(null);
        // the user deleted it, picked a version or turned its updates off while it came
        if (how == How.ITSELF && (old == null || !auto(c, old) || !PluginIndex.updates(e, old))) return "not wanted any more";
        List<String> names = new ArrayList<>();
        if (e.kind().equals(PluginIndex.SOURCE)) {
            names.addAll(List.of(OnlinePicker.TORBOX, "Online")); // the Balancer sheet's own words
            for (Online.Provider p : Online.known()) names.add(p.name());
            for (PluginIndex.Entry x : all) if (x.kind().equals(PluginIndex.SOURCE)) names.add(x.name());
            for (Online.Provider p : Online.known()) if (p instanceof PluginSource s && s.id.equals(e.id())) names.removeIf(p.name()::equals);
        } else {
            names.addAll(InterfaceParts.names());
            for (PluginIndex.Entry x : all) if (x.kind().equals(PluginIndex.INTERFACE) && !x.id().equals(e.id())) names.add(x.name());
        }
        if (old != null) names.removeIf(old.name()::equals);
        String why = PluginIndex.refusal(e, all, names);
        if (why != null) return why;
        File to = file(c, e);
        Started before = STARTED.get(e.id());
        try {
            Object p = null;
            if (e.code()) {
                Files.createDirectories(to.getParentFile().toPath());
                Files.move(part.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
                if (!to.setReadOnly()) Log.w(Main.TAG, "plugin " + e.id() + ": still writable");
                p = open(c, e); // the user's new try for one that fell: it leaves LOADING when it starts
            }
            if (old != null) {
                retire(old.id());
                all.remove(old);
            }
            if (p != null) register(p);
            all.add(e);
            SharedPreferences.Editor edit = prefs(c).edit().putString(INSTALLED, PluginIndex.save(all));
            if (how == How.KEPT) edit.putBoolean(auto(e.id()), false);
            edit.commit(); // on disk before the older file goes
            rules(c);
            if (old == null && how != How.ITSELF && e.kind().equals(PluginIndex.SOURCE)) keep(c, e.name(), true); // one of ours he had deleted is on again; one only turned off stays so
            if (e.code()) LOADED.add(e.file());
            again(c, e.file(), false);
            FAILED.remove(e.id());
            if (old != null && old.code() && (!e.code() || !old.file().equals(e.file()))) delete(file(c, old));
            return null;
        } catch (Throwable t) { // NOPMD: someone else's code, a LinkageError too
            Log.w(Main.TAG, "plugin " + e.id(), t);
            if (before != null) STARTED.put(e.id(), before); // the older version goes on
            if (e.code() && (old == null || !old.file().equals(e.file()))) delete(to);
            return "Couldn't start";
        }
    }

    // The plugin, its file and what was entered in its section. One of the app's repository stays off should an APK bring it.
    static synchronized void remove(Context c, PluginIndex.Entry e) {
        List<PluginIndex.Entry> all = installed(c);
        all.removeIf(x -> x.id().equals(e.id()));
        SharedPreferences.Editor edit = prefs(c).edit().putString(INSTALLED, PluginIndex.save(all)).putStringSet(OFF, InterfaceParts.turned(off(c), e.id(), true));
        for (String key : prefs(c).getAll().keySet()) if (key.startsWith(option(e.id(), "")) || key.equals(auto(e.id()))) edit.remove(key);
        edit.apply();
        rules(c);
        mark(c, e.file(), false);
        retire(e.id());
        if (e.ours() && e.kind().equals(PluginIndex.SOURCE)) keep(c, e.name(), false);
        LOADED.remove(e.file());
        FAILED.remove(e.id());
        delete(file(c, e));
    }

    // Its file, from the APK when that very one is inside: a version taken back without a network.
    private static boolean got(Context c, PluginIndex.Entry e, File to) throws IOException {
        if (e.ours() && bundled(e.id())) {
            try {
                byte[] b = asset(c, e.file());
                if (sha(b).equals(e.sha256())) {
                    Files.write(to.toPath(), b);
                    return true;
                }
            } catch (FileNotFoundException x) {
                // another version is inside
            }
        }
        return Net.download(e.url(), to, e.size(), u -> u.startsWith("https://")).equals(e.sha256());
    }

    private static void delete(File f) {
        if (f.exists() && !f.delete()) Log.w(Main.TAG, "not deleted: " + f);
    }

    // ---- a plugin's own texts ----

    private static String option(String id, String key) {
        return "opt:" + id + ":" + key;
    }

    // Where the app's own sources kept theirs before they were plugins: a sign-in and a token stay as they are, in any version.
    private static final Map<String, String> FILES = Map.of("own_domain", "turbo", "own_id", "turbo", "approval", "turbo", "alloha_token", "settings",
        "torbox_key", "settings", "torbox_parsers", "settings", "torbox_comet", "settings");
    private static final Set<String> SWITCHES = Set.of("rezka_show_premium", "rezka_fix_stream", "rezka_stream_proxy",
        "torbox_parsers", "torbox_comet");
    // A switch never set before it was a plugin: on by default (Comet), as the app had it.
    private static final Map<String, String> ON_BY_DEFAULT = Map.of("torbox_comet", "1");
    private static final Set<String> NUMBERS = Set.of("rezka_best"); // an int there: "" is 0, and Where to watch reads it as one

    // null: with the plugins' things.
    private static SharedPreferences old(Context c, PluginIndex.Entry e, String key) {
        String file = !e.ours() ? null : key.matches("(rezka|filmix|fancdn|narutobased)_.*") ? "settings" : FILES.get(key);
        return file == null ? null : c.getSharedPreferences(file, Context.MODE_PRIVATE);
    }

    static String option(Context c, PluginIndex.Entry e, String key) {
        SharedPreferences old = old(c, e, key);
        if (old == null) return prefs(c).getString(option(e.id(), key), "");
        if (NUMBERS.contains(key)) return old.getInt(key, 0) > 0 ? String.valueOf(old.getInt(key, 0)) : "";
        if (SWITCHES.contains(key)) return old.contains(key) ? old.getBoolean(key, false) ? "1" : "" : ON_BY_DEFAULT.getOrDefault(key, "");
        return old.getString(key, "");
    }

    static void option(Context c, PluginIndex.Entry e, String key, String value) {
        SharedPreferences old = old(c, e, key);
        SharedPreferences.Editor to = (old == null ? prefs(c) : old).edit();
        String at = old == null ? option(e.id(), key) : key;
        if (old != null && SWITCHES.contains(key)) to.putBoolean(at, !value.isEmpty());
        else if (old != null && NUMBERS.contains(key) && !value.isEmpty()) to.putInt(at, value.matches("\\d{1,9}") ? Integer.parseInt(value) : 0);
        else if (value.isEmpty()) to.remove(at);
        else to.putString(at, value);
        to.apply();
    }

    // ---- repositories ----

    // The app's own first, then the user's; one he had added himself before it was built in is the same.
    static List<PluginIndex.Repo> repos(Context c) {
        List<PluginIndex.Repo> all = PluginIndex.repos(prefs(c).getString(REPOS, "[]"));
        all.removeIf(r -> r.url().equalsIgnoreCase(PluginIndex.OUR_URL));
        all.add(0, new PluginIndex.Repo(PluginIndex.OUR_URL, PluginIndex.OUR_KEY, "LampaX"));
        return all;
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
        if (all.stream().anyMatch(r -> r.url().equalsIgnoreCase(url))) return; // its key stays the one first met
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
