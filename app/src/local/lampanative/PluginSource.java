package local.lampanative;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
    final boolean parts; // the same: whether an OVA is asked of it
    final boolean main; // its plugin's own source, not one of its also()
    volatile boolean ours; // signed by the app's own key (PluginStore): Alloha's paths at the local server's root are its plugin's alone,
    // and an item's url may be a whole playlist (FanCDN's), as when it was built in
    final List<Plugin.Option> options = new ArrayList<>();
    // The torrents' two halves are plugins too, but no balancers: a finder of releases and a service that gives a release's link.
    // TorBoxDirect asks them; Online.all() leaves them out. null: it is not one.
    final Releases releases;
    final Debrid debrid;
    // A link service's name for Stremio's addons and the user's key of it, as last asked (shown()): the screens read whether
    // there is one on the UI thread. Never logged.
    private volatile String service = "", key = "";
    private final long wait;
    private volatile String problem;
    private volatile Plugin.Check check; // the last find/link's human check, when the plugin asked for one
    private final List<String> checkHosts; // the hosts its check screen may show, read once at load
    private final Queue<Plugin.Title> forgotten = new ConcurrentLinkedQueue<>(); // titles to drop, told by the next find
    private final AtomicReference<Online.Only> opened = new AtomicReference<>(); // the OVA it was last asked for
    private volatile Plugin.Stream last; // what the last link() opened

    PluginSource(String name, Plugin plugin, long waitMs) {
        this("", name, plugin, waitMs, false);
    }

    // more: its also() is read (those have none of their own).
    PluginSource(String id, String name, Plugin plugin, long waitMs, boolean more) {
        this.id = id;
        this.name = name;
        this.plugin = plugin;
        releases = plugin instanceof Releases r ? r : null;
        debrid = plugin instanceof Debrid d ? d : null;
        main = more;
        plugin.id = id;
        plugin.name = name;
        wait = waitMs;
        // all of it in one wait: a plugin that hangs costs the start that once, not once a question
        About a = within(wait, name, () -> new About(Boolean.TRUE.equals(said(plugin::specials)), Boolean.TRUE.equals(said(plugin::bests)),
            Boolean.TRUE.equals(said(plugin::parts)), said(plugin::checkHosts), said(() -> List.copyOf(plugin.options())), more ? said(() -> Map.copyOf(plugin.also())) : null));
        specials = a != null && a.specials;
        bests = a != null && a.bests;
        parts = a != null && a.parts;
        checkHosts = hosts(a == null ? null : a.hosts);
        List<Plugin.Option> o = a == null ? null : a.options;
        if (o != null) for (Plugin.Option x : o) if (x.key() != null && x.title() != null && options.size() < TRACKS) options.add(new Plugin.Option(x.key(), text(x.title()), text(x.about()),
            x.kind() == null ? "" : x.kind(), x.list() == null ? List.of() : List.copyOf(x.list())));
        if (a != null) shown();
        Map<String, Plugin> others = a == null ? null : a.also;
        if (others != null) others.forEach((n, p) -> {
            if (PluginIndex.name(n) && !n.equals(name) && also.size() < 5) {
                p.ours = plugin.ours; // the same signed plugin's code
                also.add(new PluginSource(id, n, p, waitMs, false));
            }
        });
        problem = null;
    }

    private record About(boolean specials, boolean bests, boolean parts, List<String> hosts, List<Plugin.Option> options, Map<String, Plugin> also) {}

    // One question about it; null: it threw, and the others are asked all the same.
    private <T> T said(Work<T> work) {
        try {
            return work.run();
        } catch (Throwable t) { // NOPMD: someone else's code, an Error too
            SearchTitles.log("plugin " + name + ": " + t);
            return null;
        }
    }

    final Map<String, String> shown = new ConcurrentHashMap<>(); // what the plugin says its options' rows show, by key

    // Asked anew: a value changed. Not on the UI thread, but for the constructor's (PluginStore's).
    void shown() {
        Map<String, String> got = within(wait, name, () -> {
            Map<String, String> m = new HashMap<>();
            for (Plugin.Option o : options) {
                String s = plugin.shown(o.key());
                if (s != null) m.put(o.key(), text(s));
            }
            return m;
        });
        shown.keySet().removeIf(k -> got == null || !got.containsKey(k));
        if (got != null) shown.putAll(got);
        if (debrid == null) return;
        String[] account = within(wait, name, () -> new String[] {debrid.service(), debrid.key()});
        service = account == null || account[0] == null ? "" : account[0];
        key = account == null || account[1] == null ? "" : account[1];
    }

    // Not a finder of releases nor a link service: one of the sources "Where to watch" asks.
    boolean balancer() {
        return releases == null && debrid == null;
    }

    // The user's key of the link service, "": none (or it is no service); service(): as Stremio's addons name it.
    String key() {
        return key;
    }

    String service() {
        return service;
    }

    // A call of Releases or Debrid, guarded as find() is: on a thread of its own, waitMs at most (0: as long as a find).
    // A Problem is thrown on with its own words; anything else, and no answer in time, as an IOException.
    <T> T call(long waitMs, Work<T> work) throws Plugin.Problem, IOException {
        Got<T> got = within(waitMs > 0 ? waitMs : wait, name, () -> {
            try {
                return new Got<>(work.run(), null, null);
            } catch (Plugin.Problem p) {
                return new Got<>(null, p.getMessage() == null ? "" : text(p.getMessage()), null);
            }
        });
        if (got == null) throw new IOException(Lang.f(DOWN, "name", name));
        if (got.problem != null) throw new Plugin.Problem(got.problem);
        return got.value;
    }

    // The plugin's answer to an ACTION row, its text in the user's language; what it throws is said as in find().
    Plugin.Done act(String key, Map<String, String> entered) {
        Plugin.Done d = ask(() -> {
            Plugin.Done got = plugin.act(key, entered);
            return got == null ? new Plugin.Done("", 0) : new Plugin.Done(text(words(got.text() == null ? "" : got.text())), got.again());
        });
        shown();
        return d != null ? d : new Plugin.Done(problem == null ? "" : problem, 0);
    }

    // The app's words for a text of the plugin's: the whole of it, else each line by itself (a code, then where to type it).
    static String words(String s) {
        String whole = Lang.t(s);
        if (!whole.equals(s) || s.indexOf('\n') < 0) return whole;
        StringBuilder b = new StringBuilder();
        for (String line : s.split("\n", -1)) b.append(b.length() == 0 ? "" : "\n").append(Lang.t(line));
        return b.toString();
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

    private record Got<T>(T value, String problem, Plugin.Check check) {}

    // null: it answered so, or failed: problem says which.
    private <T> T ask(Work<T> work) {
        problem = null;
        Got<T> got = within(wait, name, () -> {
            try {
                return new Got<>(work.run(), null, null);
            } catch (Plugin.Problem p) {
                return new Got<>(null, text(Lang.t(p.getMessage())), null); // what the app has words for is in its language
            } catch (Plugin.Check c) {
                // only the app's own plugins may ask for a human check
                if (!ours) throw new IllegalStateException("not ours");
                return new Got<>(null, text(Lang.t(c.getMessage() == null ? "" : c.getMessage())), c);
            }
        });
        problem = got == null ? Lang.f(DOWN, "name", name) : got.problem;
        check = got == null ? null : got.check;
        return got == null ? null : got.value;
    }

    private static List<String> hosts(List<String> raw) {
        if (raw == null) return List.of();
        List<String> out = new ArrayList<>();
        for (String h : raw) {
            if (h == null) continue;
            String v = h.trim().toLowerCase(Locale.ROOT);
            if (v.length() > 253 || !v.matches("[a-z0-9]([a-z0-9.-]*[a-z0-9])?") || out.contains(v)) continue;
            if (out.size() == HOSTS) break;
            out.add(v);
        }
        return out;
    }

    // The check screen may show this page over https and keep its main frame on it: a host the plugin named (subdomains too).
    boolean checkAllowed(String url) {
        if (!ours || url == null) return false;
        java.net.URI u;
        try {
            u = java.net.URI.create(url);
        } catch (IllegalArgumentException e) {
            return false;
        }
        String host = u.getHost();
        if (!"https".equals(u.getScheme()) || host == null) return false;
        host = host.toLowerCase(Locale.ROOT);
        for (String h : checkHosts) if (host.equals(h) || host.endsWith("." + h)) return true;
        return false;
    }

    // What the app's check screen asks with the WebView's cookies and user agent. Only the app's own plugins may.
    boolean checked(String url, String referer, String cookies, String userAgent) {
        if (!checkAllowed(url)) return false;
        Boolean ok = within(wait, name, () -> plugin.checked(url, referer == null ? "" : referer,
            cookies == null ? "" : cookies, userAgent == null ? "" : userAgent));
        return ok != null && ok;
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

    @Override
    public Online.Check check() {
        Plugin.Check c = check;
        if (c == null || !ours || c.url == null || c.referer == null || !c.referer.startsWith("https://")) return null;
        if (!checkAllowed(c.url)) return null;
        return new Online.Check(c.url, c.referer, id);
    }

    // A plugin searches by the card, not by a name alone.
    @Override
    public List<Online.Row> find(String title, int season, int episode) {
        return List.of();
    }

    private record Found(List<Online.Row> rows, boolean kpUsed, Online.Similars kp, Online.Similars left, String problem) {}

    // The title chosen before from its list is found among it again (Online.replay), as for the app's own sources.
    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        return Online.replay(this, film, card, season, episode);
    }

    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode, Online.Candidate pick) {
        check = null;
        Found f = ask(film, card, season, episode, pick == null ? "" : String.valueOf(pick.data()), 0);
        Online.leave(name, f == null ? null : f.left);
        if (f == null) return new ArrayList<>();
        if (f.problem != null) problem = f.problem;
        // the Kinopoisk lookup leaves its list on the thread that asked: the plugin's, while the screen reads this one
        if (f.kpUsed) Online.kpUsed(true);
        if (f.kp != null) Online.leave(Similar.KP, f.kp);
        return f.rows;
    }

    // The watch-order pick is the same object while the film page keeps it open: the plugin is told of a new pick only once.
    private Online.Part seenPick;
    private Plugin.WatchOrder seenOrder;

    private Plugin.WatchOrder watchOrder(Online.Part o) {
        if (o == null) {
            seenPick = null;
            seenOrder = null;
            return null;
        }
        if (o != seenPick) {
            seenPick = o;
            seenOrder = new Plugin.WatchOrder(o.shikimori(), o.part(), o.urls() == null ? List.of() : List.copyOf(o.urls()),
                o.own() == null ? List.of() : List.copyOf(o.own()));
        }
        return seenOrder;
    }

    // Online.part (a watch-order pick) and WatchAlt.order (the card's viewing order), for the plugin's Title.
    private void attach(Plugin.Title title, Home.Card card) {
        Online.Part o = Online.part();
        if (o != null && o.card().equals(TitleKept.key(card))) title.watchOrder = watchOrder(o);
        WatchAlt.Order wo = WatchAlt.order(TitleKept.key(card));
        if (wo != null) {
            title.orderUrls = wo.urls() == null ? List.of() : wo.urls();
            title.ownIds = wo.own() == null ? List.of() : wo.own();
        }
    }

    private Found ask(Film film, Home.Card card, int season, int episode, String picked, int page) {
        int year = year(card);
        Online.Only part = part(card);
        Plugin.Placer placer = new Plugin.Placer() {
            @Override
            public int[] place(int s, int e, Map<Integer, List<Integer>> seasons) {
                return PluginSource.place(card, film, name, s, e, seasons, ours && "turbo".equals(id));
            }

            @Override
            public int[] place(int s, int e, List<Plugin.Own> list) {
                return WatchOwn.place(card, film, s, e, list);
            }

            @Override
            public int[] place(int s, int e, List<Plugin.Own> list, String balancer, List<Plugin.PartSeason> seasons, List<Plugin.PartRow> rows) {
                return WatchOwn.placeKodik(card, film, s, e, list, balancer, seasons, rows);
            }
        };
        IntSupplier kp = () -> KpId.resolve(card.type(), card.id(), film.name(), film.original(), year, film.imdb());
        Plugin.Title title = part != null ? title(part, card, film, season, episode, picked, page, kp, placer)
            : new Plugin.Title(card.type(), card.id(), film.imdb() == null ? "" : film.imdb(), year == 0 ? "" : card.year(), season, episode, film.name(),
                film.original(), picked, page, () -> SearchTitles.of(card.type(), card.id(), film.name(), film.original()), kp, 0, placer,
                film.name(), film.original() == null ? "" : film.original(), film.imdb() == null ? "" : film.imdb(), card.year(),
                () -> SearchTitles.of(card.type(), card.id(), film.name(), film.original()));
        attach(title, card);
        String shown = part != null ? part.title() : film.name();
        return ask(() -> {
            for (Plugin.Title t; (t = forgotten.poll()) != null; ) plugin.forget(t);
            if (part != null && opened.getAndSet(part) != part) plugin.forget(title); // opened anew: searched anew
            List<Online.Row> rows = new ArrayList<>();
            List<Plugin.Item> items = null;
            String fail = null;
            try {
                items = plugin.find(title);
            } catch (Plugin.Problem p) {
                fail = text(Lang.t(p.getMessage())); // its choices are still the list to choose from
            }
            if (items != null) for (Plugin.Item i : items) {
                if (rows.size() == ROWS) break;
                if (i != null && i.url() != null && !i.url().isEmpty() && i.url().length() <= (ours ? 32 * URL : URL)) rows.add(new Online.Row(name, i.title() == null || i.title().isEmpty() ? shown : text(i.title()),
                    text(i.voice()), text(i.quality()), "", i.url(), "", headers(i.headers()), audio(i.audio())));
            }
            return new Found(rows, Online.kpUsed(), Online.kpLeft(), left(title, () -> {
                Found next = ask(film, card, season, episode, picked, page + 1);
                return next == null ? null : next.left;
            }), fail);
        });
    }

    // Title.choices as the screens' list; next: its "Show more".
    private static Online.Similars left(Plugin.Title t, java.util.function.Supplier<Online.Similars> next) {
        List<Online.Candidate> out = new ArrayList<>();
        if (t.choices != null) for (Plugin.Choice c : t.choices) {
            if (c == null || out.size() == ROWS) continue;
            String id = c.id() == null ? "" : c.id();
            if (id.isEmpty() && c.key() == null && c.data() == null) continue; // as before: an empty id with no key or data is no line
            String name = text(c.title()), original = text(c.original()), year = text(c.year());
            String key = c.key() != null ? c.key() : Similar.key(id, name, year);
            if (key.isEmpty() && name.isEmpty()) continue;
            String data = c.data() != null && !c.data().isEmpty() ? c.data() : id;
            out.add(new Online.Candidate(name, original, year, Similar.info(name, original, c.seasons(), c.episodes()), key, "src", data));
        }
        return out.isEmpty() ? null : new Online.Similars(out, t.more ? next : null);
    }

    private static int year(Home.Card card) {
        return card.year().matches("\\d{4}") ? Integer.parseInt(card.year()) : 0;
    }

    // The OVA picked for the card (Online.only), when the plugin takes parts; null: the card itself is asked.
    private Online.Only part(Home.Card card) {
        Online.Only o = Online.only();
        return parts && o != null && o.card().equals(TitleKept.key(card)) ? o : null;
    }

    // An OVA as a title of its own: its names and year, its Kinopoisk id (never its show's: partKp), no IMDb id. film null:
    // the click of forget, which only needs the card and the part.
    private static Plugin.Title title(Online.Only o, Home.Card card, Film film, int season, int episode, String picked, int page, IntSupplier show, Plugin.Placer placer) {
        IntSupplier kp = () -> {
            int of = show.getAsInt();
            Online.leave(Similar.KP, null); // the show's list of titles is not the OVA's
            return partKp(o.kp(), of, () -> KpId.resolve("yani", o.id(), o.title(), o.original(), o.year(), ""));
        };
        java.util.function.Supplier<SearchTitles.Titles> titles = () -> new SearchTitles.Titles(o.title(), o.original().isEmpty() ? List.of() : List.of(o.original()));
        if (film == null) return new Plugin.Title(card.type(), card.id(), "", o.year() > 0 ? String.valueOf(o.year()) : "", season, episode, o.title(), o.original(), picked, page,
            titles, kp, o.id(), placer);
        java.util.function.Supplier<SearchTitles.Titles> filmTitles = () -> SearchTitles.of(card.type(), card.id(), film.name(), film.original());
        return new Plugin.Title(card.type(), card.id(), "", o.year() > 0 ? String.valueOf(o.year()) : "", season, episode, o.title(), o.original(), picked, page,
            titles, kp, o.id(), placer, film.name(), film.original() == null ? "" : film.original(), film.imdb() == null ? "" : film.imdb(), card.year(), filmTitles);
    }

    // The Kinopoisk id an OVA is asked by: its own (YummyAnime's remote_ids), else the one found by its title; 0: none. YummyAnime
    // files some specials under their show's id (Mashle's "Mysterious Letter": 5332447), and a source answers that with the show,
    // whose first episode played instead.
    static int partKp(int own, int show, IntSupplier byTitle) {
        int kp = own > 0 && own != show ? own : byTitle.getAsInt();
        return kp == show ? 0 : kp;
    }

    // Title.place: the card's episode in a source's own list, as the sources built in place theirs (online_mod.js watch.hashOf):
    // the card's TMDB seasons, Lampa's split of a single one, and for an anime its other season lists (watch.alt).
    private static int[] place(Home.Card card, Film film, String name, int season, int episode, Map<Integer, List<Integer>> seasons, boolean turbo) {
        Map<Integer, List<WatchPlaceRow.Elt>> by = new LinkedHashMap<>();
        // Turbo places its seasons by their episode spans (watch.hashOf's q.span, WatchPlace.chain): computed from its list alone.
        int[][] span = turbo ? spans(seasons) : null;
        for (Map.Entry<Integer, List<Integer>> s : seasons.entrySet()) {
            List<WatchPlaceRow.Elt> list = new ArrayList<>();
            for (Integer e : s.getValue()) {
                WatchPlaceRow.Elt el = new WatchPlaceRow.Elt(s.getKey(), e);
                if (span != null) el.span = () -> span;
                list.add(el);
            }
            by.put(s.getKey(), list);
        }
        Workerless.Show show = Workerless.SHOWS.get(card.id());
        boolean anime = show != null && show.anime();
        return WatchPlaceRow.sourceOf(WatchPlaceStore.cardOf(card, film), turbo ? "turbo" : name, by, new WatchPlace.Place(season, episode), anime ? WatchAlt.alt(card, film) : null, anime);
    }

    // Each season's [min, max] episode number in the seasons map's order; null for a season with no episodes.
    static int[][] spans(Map<Integer, List<Integer>> seasons) {
        int[][] out = new int[seasons.size()][];
        int i = 0;
        for (List<Integer> s : seasons.values()) {
            int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
            for (Integer e : s) {
                if (e == null) continue;
                min = Math.min(min, e);
                max = Math.max(max, e);
            }
            out[i++] = min == Integer.MAX_VALUE ? null : new int[] {min, max};
        }
        return out;
    }

    // Reload, and a title picked or forgotten: the plugin's own, and the Kinopoisk id it was found by (as the app's sources do).
    // A click calls it, so the plugin is told by the next find, on its thread.
    @Override
    public void forget(Home.Card card) {
        KpId.forget(card.type(), card.id());
        Online.Only part = part(card);
        Plugin.Title title = part != null ? title(part, card, null, 0, 0, "", 0, () -> KpId.cached(card.type(), card.id()), null)
            : new Plugin.Title(card.type(), card.id(), "", year(card) == 0 ? "" : card.year(), 0, 0, card.name(), "", "", 0,
                () -> SearchTitles.of(card.type(), card.id(), card.name(), ""), () -> KpId.cached(card.type(), card.id()), 0, null);
        attach(title, card);
        forgotten.add(title);
    }

    @Override
    public String link(Online.Row row) {
        last = null;
        check = null;
        boolean later = "playlist".equals(Thread.currentThread().getName()); // OnlinePicker's thread for a playlist's other episodes
        Plugin.Stream s = ask(() -> {
            Plugin.Stream got = plugin.open(item(row), later);
            return got == null ? null : new Plugin.Stream(web(got.url()) ? got.url() : null, headers(got.headers()), tracks(got.qualities()), tracks(got.subtitles()),
                skips(got.skips()), VOICES.matcher(String.valueOf(got.voices())).matches() ? got.voices() : "",
                got.key() != null && KEY.matcher(got.key()).matches() ? got.key() : "",
                web(got.source()) ? got.source() : "", anime(got.anime()));
        });
        last = s;
        if (problem == null && (s == null || s.url() == null)) problem = Lang.f(NO_LINK, "name", name);
        return s == null ? null : s.url();
    }

    private static final Pattern VOICES = Pattern.compile("/[\\w./-]{0,100}"); // a path, as the player appends it to the link's address
    private static final Pattern KEY = Pattern.compile("[\\w:.@-]{0,200}"); // the player's key of the item: one token, as the plugin's ddd_key makes it
    private static final Pattern DIGITS = Pattern.compile("\\d{0,20}"); // an anime id: a number, up to 20 digits

    private static String digits(String s) {
        return s != null && DIGITS.matcher(s).matches() ? s : "";
    }

    // A plugin's anime entry, bounded as the others: numeric ids, one line of text, a sane episode number.
    private static Plugin.Anime anime(Plugin.Anime a) {
        if (a == null) return null;
        int ep = Math.max(0, Math.min(a.episode(), 100000));
        return new Plugin.Anime(digits(a.shikimori()), digits(a.mal()), text(a.voice()), ep);
    }

    // One X-DDD-Segments entry: an object of JSON, or nothing.
    private static String skips(String s) {
        try {
            return s == null || s.isEmpty() || s.length() > URL ? "" : new JSONObject(s).toString();
        } catch (JSONException e) {
            return "";
        }
    }

    @Override
    public String skips(Online.Row row) {
        Plugin.Stream s = last;
        return s == null ? "" : s.skips();
    }

    @Override
    public String itemKey(Online.Row row) {
        Plugin.Stream s = last;
        return s == null ? "" : s.key();
    }

    @Override
    public String voiceoverPath(Online.Row row) {
        Plugin.Stream s = last;
        return s == null ? "" : s.voices();
    }

    @Override
    public String qualitySource(Online.Row row) {
        Plugin.Stream s = last;
        return s == null || !web(s.source()) ? "" : s.source();
    }

    @Override
    public OnlineSkips.Ids anime(Online.Row row) {
        Plugin.Stream s = last;
        Plugin.Anime a = s == null ? null : s.anime();
        return a == null ? null : new OnlineSkips.Ids(a.shikimori(), a.mal(), a.voice(), a.episode());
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

    // A row kept from when its source was built in has its page apart from its url.
    private static Plugin.Item item(Online.Row row) {
        return new Plugin.Item(row.voice(), row.quality(), row.url().isEmpty() ? row.page() : row.url(), row.headers(), row.title(), null);
    }

    // It is being replaced or removed: its threads and sockets go.
    void close() {
        within(wait, name, () -> {
            plugin.close();
            return true;
        });
    }

    // ---- the plugin's own paths on the local server (Plugin.local, Plugin.serve) ----

    // alloha.mjs's paths: Lampa in LampaX Mobile asks them at the server's root, and so does a player that outlived an update.
    private static final List<String> ROOT = List.of("/play.m3u8", "/stream.m3u8", "/seg", "/voiceovers", "/sub.vtt", "/skips", "/page", "/tracks", "/qualities", "/audios", "/subs");
    private static final String ROOT_ID = "alloha", TURBO_ID = "turbo";
    private static final Pattern OWN = Pattern.compile("/p/([a-z0-9_]{1,40})(/.*)");

    /** Whose a request's path is. root: one of ROOT (or /turbo/…), answered only by the app's own plugin of that id. */
    record Route(String id, String path, boolean root) {}

    // null: not a plugin's path.
    static Route route(String path) {
        if (ROOT.contains(path)) return new Route(ROOT_ID, path, true);
        if (path != null && path.startsWith("/turbo/")) return new Route(TURBO_ID, path, true);
        Matcher m = OWN.matcher(path);
        return m.matches() ? new Route(m.group(1), m.group(2), false) : null;
    }

    // Where the local server has a plugin's own path.
    static String at(String id, String path, boolean ours) {
        if (ours && ROOT_ID.equals(id) && ROOT.contains(path)) return path;
        if (ours && TURBO_ID.equals(id) && path != null && path.startsWith("/turbo/")) return path;
        return "/p/" + id + path;
    }

    static final int SERVING = 24; // of the local server's 32 connections: a plugin that hangs leaves the other routes theirs
    private final Semaphore serving = new Semaphore(SERVING);
    private static final Pattern HEADER = Pattern.compile("[A-Za-z0-9-]{1,64}");

    /**
     * A request to one of the plugin's own paths, answered into out; the caller closes the connection after. The plugin's code runs
     * on a thread of `on`. When it gives nothing for `wait` ms (no answer, or its body stops coming), the request is answered or
     * cut without it and that thread is left to it: SERVING of them at most, then it is refused at once. A player that reads
     * slowly is not the plugin's fault and is waited for as before.
     */
    void serve(String method, String path, String search, Map<String, List<String>> query, Map<String, String> headers, OutputStream out, Executor on, long wait) throws IOException {
        HelperHttp.Reply w = new HelperHttp.Reply(out);
        if (!serving.tryAcquire()) {
            w.text(503, "busy");
            return;
        }
        Object lock = new Object();
        boolean[] cut = {false}, begun = {false}; // guarded by lock: the watcher gave up; the answer's head is going out
        long[] since = {System.nanoTime()}; // guarded by lock: when the plugin's code was entered, 0 while the answer is being written
        CountDownLatch done = new CountDownLatch(1);
        Thread[] worker = new Thread[1]; // guarded by lock
        try {
            on.execute(() -> {
                synchronized (lock) {
                    worker[0] = Thread.currentThread();
                }
                InputStream body = null;
                try {
                    Plugin.Answer a;
                    try {
                        a = plugin.serveAll(method, path, search, query, headers);
                    } catch (Plugin.Check c) {
                        // The plugin asks for its human check on a route (/turbo/verify of Lampa in LampaX Mobile): the
                        // app opens the screen where it has one, and the answer is the empty page its frame showed.
                        if (!ours || c.url == null || c.referer == null || !c.referer.startsWith("https://") || !checkAllowed(c.url)) {
                            SearchTitles.log("plugin " + name + ": " + path + " Check");
                            w.text(502, "failed");
                            return;
                        }
                        java.util.function.Consumer<Online.Check> opener = Online.opener;
                        if (opener != null) opener.accept(new Online.Check(c.url, c.referer, id));
                        w.send(200, "text/html; charset=utf-8", "<!doctype html>");
                        return;
                    }
                    body = a == null ? null : a.body();
                    Map<String, String> head = a == null ? Map.of() : sent(a.headers());
                    if (a != null && (a.code() < 200 || a.code() > 599)) throw new IOException("status " + a.code());
                    synchronized (lock) {
                        if (cut[0]) return;
                        begun[0] = true;
                        since[0] = 0;
                    }
                    if (a == null) {
                        w.text(404, "not found");
                        return;
                    }
                    HelperHttp.head(out, a.code(), head, List.of(), true);
                    byte[] b = new byte[16384];
                    while (body != null) {
                        synchronized (lock) {
                            if (cut[0]) return;
                            since[0] = System.nanoTime();
                        }
                        int r = body.read(b);
                        synchronized (lock) {
                            if (cut[0]) return;
                            since[0] = 0;
                        }
                        if (r < 0) break;
                        out.write(b, 0, r);
                    }
                    out.flush();
                } catch (Throwable t) { // NOPMD: someone else's code, an Error too
                    // The query carries the page's token, and so may the message: the path and the class alone are logged
                    SearchTitles.log("plugin " + name + ": " + path + " " + t.getClass().getSimpleName());
                    boolean first;
                    synchronized (lock) {
                        first = !cut[0] && !begun[0];
                        begun[0] = true;
                    }
                    try {
                        if (first) w.text(502, "failed"); // else the head is out: the connection ends
                    } catch (IOException e) {
                        // the player has gone
                    }
                } finally {
                    try {
                        if (body != null) body.close();
                    } catch (Throwable t) { // NOPMD: the plugin's stream
                        // nothing to do about it
                    }
                    serving.release();
                    done.countDown();
                }
            });
        } catch (RuntimeException e) { // no thread for it
            serving.release();
            w.text(503, "busy");
            return;
        }
        try {
            while (true) {
                long in;
                synchronized (lock) {
                    in = since[0];
                }
                long left = in == 0 ? wait : wait - (System.nanoTime() - in) / 1_000_000;
                if (left <= 0) break;
                if (done.await(left, TimeUnit.MILLISECONDS)) return;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        boolean first;
        Thread t;
        synchronized (lock) {
            cut[0] = true;
            first = !begun[0];
            t = worker[0];
        }
        if (t != null) t.interrupt();
        SearchTitles.log("plugin " + name + ": " + path + ": no answer in time");
        if (first) w.text(503, "no answer");
    }

    // What a plugin's answer may say of itself: plain names, values of one line; the connection and CORS headers are the server's.
    private static Map<String, String> sent(Map<String, String> h) {
        Map<String, String> out = new LinkedHashMap<>();
        if (h != null && h.size() <= TRACKS) for (Map.Entry<String, String> e : h.entrySet()) {
            String k = e.getKey(), v = e.getValue(), low = k == null ? "" : k.toLowerCase(Locale.ROOT);
            if (v == null || !HEADER.matcher(low).matches() || v.length() > URL || v.indexOf('\r') >= 0 || v.indexOf('\n') >= 0) continue;
            if (!low.equals("connection") && !low.equals("transfer-encoding") && !low.startsWith("access-control-")) out.put(k, v);
        }
        return out;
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

    private static final int ROWS = 300, TRACKS = 50, TEXT = 200, URL = 8192, LINKS = 50_000, HOSTS = 20; // more freezes the screen, or outgrows the player's intent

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
