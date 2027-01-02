package local.lampanative;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.json.JSONException;

/**
 * A sync plugin's code, run as SkipRunner runs a skip-marks plugin's: on a thread of its own, one call at a time, for WAIT at most; what
 * it throws, hangs on or answers is no answer, and three of those in a row silence it until it is started anew. Unlike skip marks the
 * answer is the user's data, so it is taken only when SyncGuard lets it through: anything else, and the merge the app carries itself
 * (DriveRows.merge) answers, the same as before there were plugins. merge() is what Drive.sync and LocalMine.take call. No android.* here.
 */
final class SyncRunner {
    static final long WAIT = 10_000;
    static final int FAILS = 3, MAX_TEXT = 4_000_000;
    final String id, name;
    final boolean ours; // one of the app's own: the only kind PluginStore.syncer gives out
    private final SyncPlugin plugin;
    private final long wait;
    private final AtomicInteger fails = new AtomicInteger();
    private final ThreadPoolExecutor one = new ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
        Thread t = new Thread(r, "sync");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    /** The plugin to ask now, null: none (set by PluginStore, which knows which are on). */
    static volatile Supplier<SyncRunner> source = () -> null;

    SyncRunner(String id, String name, boolean ours, SyncPlugin plugin, long waitMs) {
        this.id = id;
        this.name = name;
        this.ours = ours;
        this.plugin = plugin;
        wait = waitMs;
        plugin.ours = ours; // before the first call
        one.allowCoreThreadTimeOut(true);
    }

    /** Three failures in a row: not asked any more. */
    boolean down() {
        return fails.get() >= FAILS;
    }

    /** The file to write, or null when there is no answer the app may take. A refusal is counted as a failure, and logged without a title or an id. */
    String ask(String base, String safe, String local, String remote, String device, long now) {
        if (down() || !ours) return null; // PluginStore.syncer gives out the app's own alone; here once more: a third party's code never reads the data
        FutureTask<String> task = new FutureTask<>(() -> plugin.merge(base, safe, local, remote, device, now));
        one.execute(task);
        String got;
        try {
            got = task.get(wait, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            task.cancel(true);
            one.remove(task);
            return null;
        } catch (ExecutionException | TimeoutException e) {
            task.cancel(true);
            one.remove(task);
            return failed(e instanceof TimeoutException ? "no answer in time" : "it threw " + e.getCause().getClass().getName()); // not its message: it may quote the data
        }
        String why = got == null || got.length() > MAX_TEXT ? "no text, or too much" : SyncGuard.check(base, local, remote, got);
        if (why != null) return failed("answer refused: " + why);
        fails.set(0);
        // the file as it is, when nothing changes: Drive.sync writes when the text differs, and another order of keys is no change
        return DriveRows.canon(DriveRows.object(got)).equals(DriveRows.canon(DriveRows.object(remote))) ? remote : got;
    }

    private String failed(String why) {
        fails.incrementAndGet();
        SearchTitles.log("sync " + name + ": " + why);
        return null;
    }

    /** The merge: the plugin's when it has an answer the guard takes, else the app's own. */
    static String merge(String base, String safe, String local, String remote, String device, long now) throws JSONException {
        SyncRunner r = source.get();
        String got = r == null ? null : r.ask(base, safe, local, remote, device, now);
        return got != null ? got : DriveRows.merge(base, safe, local, remote, device, now);
    }
}
