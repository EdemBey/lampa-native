package local.lampanative;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * A plugin as a balancer. Someone else's code: whatever it throws (an Error too), returns or hangs on ends here as "doesn't
 * answer", on a thread of its own, so the other sources and the app's pool go on. No android.* here.
 */
final class PluginSource implements Online.Provider {
    static final String DOWN = "{name} doesn't answer", NO_LINK = "{name}: no link for this one";
    private final String name;
    private final Plugin plugin;
    final String id; // its plugin's
    final List<PluginSource> also = new ArrayList<>(); // the other sources of the same plugin
    private final boolean specials, bests; // asked once, when it is loaded: the screens read them on the UI thread
    final List<Plugin.Option> options = new ArrayList<>();
    private final long wait;
    private volatile String problem;
    private final Queue<Plugin.Title> forgotten = new ConcurrentLinkedQueue<>(); // titles to drop, told by the next find
    private volatile Plugin.Stream last; // what the last link() opened

    PluginSource(String name, Plugin plugin, long waitMs) {
        this("", name, plugin, waitMs, false);
    }

    // more: its also() is read (those have none of their own).
    PluginSource(String id, String name, Plugin plugin, long waitMs, boolean more) {
        this.id = id;
        this.name = name;
        this.plugin = plugin;
        wait = waitMs;
        specials = Boolean.TRUE.equals(ask(plugin::specials));
        bests = Boolean.TRUE.equals(ask(plugin::bests));
        List<Plugin.Option> o = ask(() -> List.copyOf(plugin.options()));
        if (o != null) for (Plugin.Option x : o) if (x.key() != null && x.title() != null && options.size() < TRACKS) options.add(new Plugin.Option(x.key(), text(x.title()), text(x.about())));
        Map<String, Plugin> others = more ? ask(() -> Map.copyOf(plugin.also())) : null;
        if (others != null) others.forEach((n, p) -> {
            if (PluginIndex.name(n) && !n.equals(name) && also.size() < 5) also.add(new PluginSource(id, n, p, waitMs, false));
        });
        problem = null;
    }

    // What the user entered, for a source of also(): its plugin's.
    void kept(Plugin.Options o) {
        plugin.kept = o;
    }

    interface Work<T> {
        T run() throws Exception;
    }

    // On a thread of its own, for that long at most; null: it failed, the log says how.
    static <T> T within(long wait, String name, Work<T> work) {
        FutureTask<T> task = new FutureTask<>(work::run);
        Thread t = new Thread(task, "plugin " + name);
        t.setDaemon(true);
        t.start();
        try {
            return task.get(wait, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            task.cancel(true);
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            task.cancel(true);
            SearchTitles.log("plugin " + name + ": " + (e.getCause() == null ? "no answer in time" : e.getCause()));
        }
        return null;
    }

    private record Got<T>(T value, String problem) {}

    // null: it answered so, or failed: problem says which.
    private <T> T ask(Work<T> work) {
        problem = null;
        Got<T> got = within(wait, name, () -> {
            try {
                return new Got<>(work.run(), null);
            } catch (Plugin.Problem p) {
                return new Got<>(null, text(Lang.t(p.getMessage()))); // what the app has words for is in its language
            }
        });
        problem = got == null ? Lang.f(DOWN, "name", name) : got.problem;
        return got == null ? null : got.value;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public String problem() {
        return problem;
    }

    @Override
    public boolean specials() {
        return specials;
    }

    // A plugin searches by the card, not by a name alone.
    @Override
    public List<Online.Row> find(String title, int season, int episode) {
        return List.of();
    }

    private record Found(List<Online.Row> rows, boolean kpUsed, Online.Similars kp) {}

    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        int year = year(card);
        Plugin.Title title = new Plugin.Title(card.type(), card.id(), film.imdb() == null ? "" : film.imdb(), year == 0 ? "" : card.year(), season, episode,
            () -> SearchTitles.of(card.type(), card.id(), film.name(), film.original()),
            () -> KpId.resolve(card.type(), card.id(), film.name(), film.original(), year, film.imdb()));
        Found f = ask(() -> {
            for (Plugin.Title t; (t = forgotten.poll()) != null; ) plugin.forget(t);
            List<Online.Row> rows = new ArrayList<>();
            List<Plugin.Item> items = plugin.find(title);
            if (items != null) for (Plugin.Item i : items) {
                if (rows.size() == ROWS) break;
                if (i != null && i.url() != null && !i.url().isEmpty() && i.url().length() <= URL) rows.add(new Online.Row(name, i.title() == null || i.title().isEmpty() ? film.name() : text(i.title()),
                    text(i.voice()), text(i.quality()), "", i.url(), "", headers(i.headers()), audio(i.audio())));
            }
            return new Found(rows, Online.kpUsed(), Online.kpLeft());
        });
        if (f == null) return new ArrayList<>();
        // the Kinopoisk lookup leaves its list on the thread that asked: the plugin's, while the screen reads this one
        if (f.kpUsed) Online.kpUsed(true);
        if (f.kp != null) Online.leave(Similar.KP, f.kp);
        return f.rows;
    }

    private static int year(Home.Card card) {
        return card.year().matches("\\d{4}") ? Integer.parseInt(card.year()) : 0;
    }

    // Reload, and a title picked or forgotten: the plugin's own, and the Kinopoisk id it was found by (as the app's sources do).
    // A click calls it, so the plugin is told by the next find, on its thread.
    @Override
    public void forget(Home.Card card) {
        KpId.forget(card.type(), card.id());
        Plugin.Title title = new Plugin.Title(card.type(), card.id(), "", year(card) == 0 ? "" : card.year(), 0, 0,
            () -> SearchTitles.of(card.type(), card.id(), card.name(), ""), () -> KpId.cached(card.type(), card.id()));
        forgotten.add(title);
    }

    @Override
    public String link(Online.Row row) {
        last = null;
        Plugin.Stream s = ask(() -> {
            Plugin.Stream got = plugin.open(item(row));
            return got == null ? null : new Plugin.Stream(web(got.url()) ? got.url() : null, headers(got.headers()), tracks(got.qualities()), tracks(got.subtitles()));
        });
        last = s;
        if (problem == null && (s == null || s.url() == null)) problem = Lang.f(NO_LINK, "name", name);
        return s == null ? null : s.url();
    }

    @Override
    public boolean bests() {
        return bests;
    }

    // Asked for several voices at once, beside a find or a link: their problem is left alone.
    @Override
    public int best(Online.Row row) {
        Integer h = within(wait, name, () -> plugin.best(item(row)));
        return h == null ? 0 : h;
    }

    private static Plugin.Item item(Online.Row row) {
        return new Plugin.Item(row.voice(), row.quality(), row.url(), row.headers(), row.title(), null);
    }

    @Override
    public Map<String, String> headers(Online.Row row) {
        Plugin.Stream s = last;
        return s == null ? row.headers() : s.headers();
    }

    @Override
    public List<Online.Track> qualities(Online.Row row) {
        Plugin.Stream s = last;
        return s == null ? List.of() : online(s.qualities());
    }

    @Override
    public List<Online.Track> subtitles(Online.Row row) {
        Plugin.Stream s = last;
        return s == null ? List.of() : online(s.subtitles());
    }

    private static final int ROWS = 300, TRACKS = 50, TEXT = 200, URL = 8192, LINKS = 50_000; // more freezes the screen, or outgrows the player's intent

    private static String text(String s) {
        return s == null ? "" : s.length() > TEXT ? s.substring(0, TEXT) : s;
    }

    // The player is another app: it gets addresses of the web only, never a file or a content: of this one.
    private static boolean web(String url) {
        return url != null && url.length() <= URL && (url.startsWith("https://") || url.startsWith("http://"));
    }

    // One X-DDD-Audio entry ({names, pick}); "": no tracks to choose from. The names as they are: the player finds the track by them.
    private static String audio(Plugin.Audio a) {
        if (a == null || a.names() == null || a.names().size() > TRACKS || a.pick() < 0 || a.pick() >= a.names().size()) return "";
        try {
            String s = new JSONObject().put("names", new JSONArray(a.names())).put("pick", a.pick()).toString();
            return s.length() > URL ? "" : s;
        } catch (JSONException e) {
            return "";
        }
    }

    // A copy, on the plugin's thread: its own map may throw or change later.
    private static Map<String, String> headers(Map<String, String> h) {
        if (h == null || h.size() > TRACKS || h.toString().length() > URL) return Map.of();
        Map<String, String> out = new HashMap<>();
        h.forEach((k, v) -> {
            if (k != null && v != null) out.put(k, v);
        });
        return out;
    }

    private static List<Plugin.Track> tracks(List<Plugin.Track> list) {
        List<Plugin.Track> out = new ArrayList<>();
        int room = LINKS;
        if (list != null) for (Plugin.Track t : list) {
            if (t == null || !web(t.url())) continue;
            room -= t.url().length();
            if (room < 0 || out.size() == TRACKS) break;
            out.add(new Plugin.Track(text(t.label()), t.url()));
        }
        return out;
    }

    private static List<Online.Track> online(List<Plugin.Track> list) {
        List<Online.Track> out = new ArrayList<>();
        for (Plugin.Track t : list) out.add(new Online.Track(t.label(), t.url()));
        return out;
    }
}
