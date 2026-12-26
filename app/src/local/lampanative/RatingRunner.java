package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A ratings plugin's code, run the way PluginSource runs a source's (plan-interface.md §3.3, §5): on a thread of its own for a
 * time at most, one call at a time with 8 waiting, whatever it throws, returns or hangs on ending as "no answer", three of those in
 * a row and it isn't asked again until it is started anew. No android.* here (RatingRunnerTest).
 */
final class RatingRunner {
    static final long WAIT = 10_000;
    static final int MAX_SCORES = 4, LABEL = 6, TEXT = 5, QUEUE = 8, FAILS = 3, OPTIONS = 10;
    final String id, name;
    final List<Plugin.Option> options = new ArrayList<>();
    private final RatingPlugin plugin;
    private final long wait;
    private final AtomicInteger pending = new AtomicInteger(), fails = new AtomicInteger();
    // The waiting is here, not on the app's lookups: a plugin that hangs holds up its own calls only. The thread goes when it is idle.
    private final ThreadPoolExecutor one = new ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
        Thread t = new Thread(r, "ratings");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    RatingRunner(String id, String name, RatingPlugin plugin, long waitMs) {
        this.id = id;
        this.name = name;
        this.plugin = plugin;
        wait = waitMs;
        one.allowCoreThreadTimeOut(true);
        List<Plugin.Option> o = PluginSource.within(wait, name, () -> new ArrayList<>(plugin.options())); // a copy; a null in it is only skipped below
        if (o != null) for (Plugin.Option x : o) {
            if (x == null || x.key() == null || x.title() == null || Plugin.ACTION.equals(x.kind()) || options.size() >= OPTIONS) continue;
            options.add(new Plugin.Option(cut(x.key(), 40), cut(x.title(), 40), cut(x.about(), 200), x.kind() == null ? "" : x.kind(),
                x.list() == null ? List.of() : List.copyOf(x.list())));
        }
    }

    interface Done {
        void got(List<Film.Score> scores);
    }

    /** Three failures in a row: not asked any more. */
    boolean down() {
        return fails.get() >= FAILS;
    }

    /** Its options changed, or the user asked anew: it is asked again. */
    void reset() {
        fails.set(0);
    }

    /**
     * Asks the plugin, on its thread. false: not asked (it is down, or 8 calls wait already). done runs on that thread with what it
     * answered, nothing, an empty list, for a failure: a failure is no answer, so there is nothing to keep.
     */
    boolean rate(Plugin.Title title, Done done) {
        if (down()) return false;
        if (pending.incrementAndGet() > QUEUE) {
            pending.decrementAndGet();
            return false;
        }
        one.execute(() -> {
            try {
                List<Film.Score> got = PluginSource.within(wait, name, () -> clean(plugin.rate(title)));
                if (got == null) {
                    fails.incrementAndGet();
                    return;
                }
                fails.set(0);
                done.got(got);
            } catch (Throwable t) { // NOPMD: done is the app's, but this thread must go on
                SearchTitles.log("ratings " + name + ": " + t);
            } finally {
                pending.decrementAndGet();
            }
        });
        return true;
    }

    /** The plugin's scores as the app shows them; made on the plugin's thread, so what it hands over can't change afterwards. */
    static List<Film.Score> clean(List<RatingPlugin.Score> raw) {
        List<Film.Score> out = new ArrayList<>();
        if (raw == null) return out;
        for (RatingPlugin.Score s : raw) {
            if (s == null || out.size() >= MAX_SCORES) continue;
            String label = cut(tidy(s.label()), LABEL), text = tidy(s.text());
            if (label.isEmpty() || text.isEmpty() || text.length() > TEXT || Ratings.ours(label)) continue;
            out.add(new Film.Score(label, text, Math.max(0, Math.min(100, s.value()))));
        }
        return out;
    }

    // Control characters become spaces, the ends are trimmed, and a run of spaces is one.
    private static String tidy(String s) {
        return s == null ? "" : s.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
    }

    private static String cut(String s, int max) {
        String t = s == null ? "" : s;
        return t.length() > max ? t.substring(0, max) : t;
    }
}
