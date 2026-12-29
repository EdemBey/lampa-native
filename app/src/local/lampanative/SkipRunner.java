package local.lampanative;

import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * A skip-marks plugin's code, run as RatingRunner runs a ratings plugin's: on a thread of its own, one call at a time, for 4 seconds
 * at most (animeSkip.prepare's own wait), whatever it throws, returns or hangs on ending as "no answer", three of those in a row
 * and it isn't asked again until it is started anew. Unlike the ratings the caller waits here: the marks are needed before the
 * player starts, so a second caller waits inside its own time (a call that hangs makes it time out), and what comes back is cleaned
 * first: the player must never get from a plugin what it would not read from the app. No android.* here (SkipRunnerTest).
 */
final class SkipRunner implements OnlineSkips.Outside {
    static final long WAIT = 4000;
    static final int FAILS = 3, MAX_TEXT = 16_000, MAX_URLS = 8, MAX_URL = 2048, MAX_SEGMENTS = 16;
    final String id, name;
    final boolean ours; // one of the app's own: asked after the others'
    private final SkipPlugin plugin;
    private final long wait;
    private final AtomicInteger fails = new AtomicInteger();
    private final ThreadPoolExecutor one = new ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
        Thread t = new Thread(r, "skips");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    SkipRunner(String id, String name, boolean ours, SkipPlugin plugin, long waitMs) {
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

    /**
     * The plugin's entry for the item, cleaned: "" it knows there are none, null no answer (down, too slow for budgetMs or its own
     * time, it threw, or answered what the player doesn't read). A failure is counted, an answer, "" too, clears the count.
     */
    @Override
    public String skips(SkipPlugin.Ask ask, long budgetMs) {
        if (down() || budgetMs <= 0) return null;
        FutureTask<String> task = new FutureTask<>(() -> plugin.skips(ask));
        one.execute(task);
        String clean = null;
        boolean cut = false; // given too little of its time to blame it: another plugin or an earlier episode took the rest
        try {
            clean = clean(task.get(Math.min(wait, budgetMs), TimeUnit.MILLISECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            task.cancel(true);
            one.remove(task);
            return null;
        } catch (ExecutionException | TimeoutException e) {
            task.cancel(true);
            one.remove(task); // not yet started: it must not run later for nobody
            cut = e instanceof TimeoutException && budgetMs < wait * 9 / 10; // our plugin waits up to 3.5 s of the 4 itself
            SearchTitles.log("skips " + name + ": " + (e.getCause() == null ? "no answer in time" : e.getCause()));
        }
        if (clean != null) fails.set(0);
        else if (!cut) fails.incrementAndGet();
        return clean;
    }

    private static final Pattern HTTPS = Pattern.compile("https://[^\\s\\p{Cntrl}]{1,2040}");
    private static final Set<String> TYPES = Set.of("op", "ed", "recap", "mixed-op", "mixed-ed"); // what the player reads (SkipSegmentsLogic.segment)

    /**
     * The entry as the player may be given it: "" for nothing, else the same object written out again, or null when any part of it is
     * not allowed: more than MAX_TEXT, not a JSON object, a key other than aniskip, url and segments, an address that is not https, a mark
     * that is not a type, a start and an end (finite, 0 <= start < end), or more than the bounds say. One bad part throws the whole away.
     */
    static String clean(String raw) {
        if (raw == null) return null;
        String text = raw.trim();
        if (text.isEmpty()) return "";
        if (text.length() > MAX_TEXT) return null;
        try {
            if (!(new JSONTokener(text).nextValue() instanceof JSONObject o)) return null;
            Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                boolean ok = switch (k) {
                    case "aniskip" -> addresses(o.opt(k), false);
                    case "url" -> addresses(o.opt(k), true);
                    case "segments" -> segments(o.opt(k));
                    default -> false;
                };
                if (!ok) return null;
            }
            return o.length() == 0 ? "" : o.toString();
        } catch (JSONException | StackOverflowError e) { // a text of 16,000 brackets
            return null;
        }
    }

    // A list of https addresses; one is allowed alone where the player takes it (url).
    private static boolean addresses(Object v, boolean alone) throws JSONException {
        if (alone && v instanceof String s) return HTTPS.matcher(s).matches();
        if (!(v instanceof JSONArray a) || a.length() == 0 || a.length() > MAX_URLS) return false;
        for (int i = 0; i < a.length(); i++) if (!(a.get(i) instanceof String s) || !HTTPS.matcher(s).matches()) return false;
        return true;
    }

    private static boolean segments(Object v) throws JSONException {
        if (!(v instanceof JSONArray a) || a.length() == 0 || a.length() > MAX_SEGMENTS) return false;
        for (int i = 0; i < a.length(); i++) {
            if (!(a.get(i) instanceof JSONObject s) || s.length() != 3 || !(s.opt("type") instanceof String t) || !TYPES.contains(t)) return false;
            if (!(s.opt("startTime") instanceof Number start) || !(s.opt("endTime") instanceof Number end)) return false;
            double x = start.doubleValue(), y = end.doubleValue();
            if (Double.isNaN(x) || Double.isInfinite(x) || Double.isNaN(y) || Double.isInfinite(y) || x < 0 || y <= x) return false; // Double.isFinite is API 24
        }
        return true;
    }
}
