package local.lampanative;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * What a source plugin extends (the owner's call, 2026-12-26: sources a user adds himself, as Mihon's extensions). A plugin is a
 * jar with a classes.dex, compiled against this class alone; PluginStore loads it, PluginSource makes a balancer of it.
 * Everything here is what plugins are built on: a plugin built for an older API number must go on working, so things are
 * only added, with a new number, and a record keeps its older constructors. No java.util.function, Optional, streams or java.time
 * in what plugins see: the legacy APK (Android 6) has its own copies of those under other names, and a plugin wouldn't fit. A class, not an interface: default methods land in different places at minSdk 28 and 23, and a plugin built
 * for one would not find them in the other.
 */
public abstract class Plugin {
    public static final int API = 3; // 2 (LampaX 1.9): what LampaX 1.8 hasn't; 3 (the release after 2.2.5): SyncPlugin. Each listed in check-jar.py of the plugins' repository

    /**
     * One voice in one quality ("1080p"). url: the link, or anything open() finds it by. headers: what the link's requests need.
     * title: the site's own name of the episode or film, "" none. audio: when the voice is one of the link's audio tracks, null: it isn't.
     */
    public record Item(String voice, String quality, String url, Map<String, String> headers, String title, Audio audio) {
        public Item(String voice, String quality, String url, Map<String, String> headers) {
            this(voice, quality, url, headers, "", null);
        }
    }

    /** The audio tracks of a link, in its order, and the one to play (0: the first). */
    public record Audio(List<String> names, int pick) {}

    /** A named link: a quality ("720p"), or a subtitle file ("Русский"). */
    public record Track(String label, String url) {}

    /**
     * The anime entry of the item, for the public skip marks: its Shikimori and MyAnimeList ids ("" not known), the voice as
     * Kodik names it, and the episode by the entry's own count (0: the asked one).
     */
    public record Anime(String shikimori, String mal, String voice, int episode) {}

    /**
     * What the player gets. qualities: its quality menu, the best first, may be empty; subtitles may be empty. skips: the source's own
     * skip marks, one X-DDD-Segments entry as JSON text, "" none. voices: the path the player lists and switches the voices at, asked
     * at the link's own address (X-DDD-Voiceover-Path), "" none. key: the player's own key for the item, which it keeps its resume
     * point and its voice by (X-DDD-Item-Keys), "" none. source: where the player asks the qualities itself when it opens the item
     * (X-DDD-Quality-Sources), "" none. anime: the anime entry the public skip marks are asked by, null: none.
     */
    public record Stream(String url, Map<String, String> headers, List<Track> qualities, List<Track> subtitles, String skips, String voices, String key,
                         String source, Anime anime) {
        public Stream(String url, Map<String, String> headers, List<Track> qualities, List<Track> subtitles, String skips, String voices, String key) {
            this(url, headers, qualities, subtitles, skips, voices, key, "", null);
        }

        public Stream(String url, Map<String, String> headers, List<Track> qualities, List<Track> subtitles, String skips, String voices) {
            this(url, headers, qualities, subtitles, skips, voices, "", "", null);
        }

        public Stream(String url, Map<String, String> headers, List<Track> qualities, List<Track> subtitles) {
            this(url, headers, qualities, subtitles, "", "", "", "", null);
        }
    }

    /**
     * A row in the plugin's section of Settings; option(key) reads what was set. kind: "" a text the user enters, shown only as "Set"
     * (a token); SHOWN a text shown as it is (a mirror); SWITCH "1" or ""; CHOICE one of list, "" the first; ACTION OK calls act(), list
     * names what is asked before ("Login", "*Password": a star hides the typing).
     */
    public record Option(String key, String title, String about, String kind, List<String> list) {
        public Option(String key, String title, String about) {
            this(key, title, about, "", List.of());
        }
    }

    public static final String SHOWN = "shown", SWITCH = "switch", CHOICE = "choice", ACTION = "action";

    /** What act() answers. text: for the user, "" nothing; the app puts what it has words for in the user's language, a line at a time when not the whole. again: in so many seconds act() is called once more, with nothing entered, while the text stays on the screen (a code he types on a site); 0: done. */
    public record Done(String text, int again) {}

    /**
     * One title of a list the user chooses from. id: the source's own handle of it, kept as his choice. seasons, episodes: 0 not known.
     * key: the saved choice's key, null: Similar.key(id, title, year); "" is a choice never kept (an episode card). data: what
     * picked() returns once chosen, null: id.
     */
    public record Choice(String id, String title, String original, String year, int seasons, int episodes, String key, String data) {
        public Choice(String id, String title, String original, String year, int seasons, int episodes) {
            this(id, title, original, year, seasons, episodes, null, null);
        }
    }

    /**
     * One episode of the source's own list as Title.place reads it: its season and number as the source gives them; src: the
     * watch's entry id ("shiki:<id>", "naruto-based:<slug>", "" none); entry: the MyAnimeList entry its part belongs to ("" none);
     * listed: whether the source has it playable.
     */
    public record Own(int season, String number, String src, String entry, boolean listed) {}

    /** A pick of the film page's watch order (yummyani.js openKodik): the part's Shikimori id, its place in the order (-1 none), the order's pages and the page's own Shikimori ids. */
    public record WatchOrder(long shikimori, int part, List<String> urls, List<String> own) {}

    /** A season of a source's merged franchise list, as Title.place's part rules read it: its id, whether it is a single video, Kodik's own season key ("0" specials; null none). */
    public record PartSeason(int id, boolean single, String kodikKey) {}

    /** A row of a source's merged franchise list: its shikimori id ("" none) and the episode keys it has per merged season id. */
    public record PartRow(String shiki, Map<Integer, List<String>> episodes) {}

    /** The film or episode asked for. The methods may ask the network the first time. */
    public static final class Title {
        public final String type; // "movie" or "tv"
        public final int tmdb;
        public final String imdb; // "" when not known
        public final String year; // "" when not known
        public final int season, episode; // 0, 0: a film
        public final String card; // the title as the card shows it, in the interface language
        public final String original; // the film's original title as the card holds it, "" when not known
        // The card's own show, even when a part (an OVA) is asked in its place: film name and original, IMDb id and card year.
        public final String showName, showOriginal, showImdb, showYear;
        // 0: the card's own title. Else one part of its franchise asked in its place (an OVA from an anime's list), of a plugin
        // with parts(): the ids, the year and the names are that part's, type and tmdb still the card's.
        public final long part;
        private final Supplier<SearchTitles.Titles> titles;
        private final Supplier<SearchTitles.Titles> filmTitles;
        private final IntSupplier kp;
        private final Placer placer;

        private final String picked;
        private final int page;
        List<Choice> choices = List.of(); // what find() left
        boolean more;
        WatchOrder watchOrder; // Online.part (the film page's watch-order pick), when it is this card's
        List<String> orderUrls = List.of(), ownIds = List.of(); // WatchAlt.order of the card

        Title(String type, int tmdb, String imdb, String year, int season, int episode, String card, String picked, int page, Supplier<SearchTitles.Titles> titles, IntSupplier kp,
              long part, Placer placer) {
            this(type, tmdb, imdb, year, season, episode, card, "", picked, page, titles, kp, part, placer);
        }

        Title(String type, int tmdb, String imdb, String year, int season, int episode, String card, String original, String picked, int page,
              Supplier<SearchTitles.Titles> titles, IntSupplier kp, long part, Placer placer) {
            this(type, tmdb, imdb, year, season, episode, card, original, picked, page, titles, kp, part, placer, card, original, imdb, year, titles);
        }

        Title(String type, int tmdb, String imdb, String year, int season, int episode, String card, String original, String picked, int page,
              Supplier<SearchTitles.Titles> titles, IntSupplier kp, long part, Placer placer,
              String showName, String showOriginal, String showImdb, String showYear, Supplier<SearchTitles.Titles> filmTitles) {
            this.card = card;
            this.original = original == null ? "" : original;
            this.showName = showName == null ? "" : showName;
            this.showOriginal = showOriginal == null ? "" : showOriginal;
            this.showImdb = showImdb == null ? "" : showImdb;
            this.showYear = showYear == null ? "" : showYear;
            this.picked = picked;
            this.page = page;
            this.part = part;
            this.placer = placer;
            this.type = type;
            this.tmdb = tmdb;
            this.imdb = imdb;
            this.year = year;
            this.season = season;
            this.episode = episode;
            this.titles = titles;
            this.filmTitles = filmTitles;
            this.kp = kp;
        }

        /** The Russian title, the English one when there is none. */
        public String name() {
            return titles.get().shown();
        }

        /** The original title first, then the other known ones. */
        public List<String> originals() {
            return titles.get().originals();
        }

        /** The card's film name as its TMDB titles give it (the show's, even when a part is asked). */
        public String filmName() {
            return filmTitles.get().shown();
        }

        /** The card's film alternative titles as its TMDB titles give them. */
        public List<String> filmOriginals() {
            return filmTitles.get().originals();
        }

        /** The film page's watch-order pick for this card; null: none. */
        public WatchOrder watchOrder() {
            return watchOrder;
        }

        /** The card's YummyAnime viewing order: its pages (empty: not known). */
        public List<String> order() {
            return orderUrls;
        }

        /** The page's own Shikimori ids of that order (empty: not known). */
        public List<String> own() {
            return ownIds;
        }

        /** The id of the title the user chose from choices(), now or before; "": none, search. */
        public String picked() {
            return picked;
        }

        /** find() isn't sure which title is meant: the ones to choose from, shown when it returns nothing. more: page() has a next one. */
        public void choices(List<Choice> items, boolean more) {
            choices = items;
            this.more = more;
        }

        /** Which page of the choices is asked for ("Show more"), 0 the first. */
        public int page() {
            return page;
        }

        /** The Kinopoisk id, 0 when it is not found. */
        public int kinopoisk() {
            return kp.getAsInt();
        }

        /**
         * Where an episode of the card is in the source's own list, as Lampa's online_mod places a balancer's list on TMDB's seasons
         * (watch.hashOf). seasons: the source's seasons in its order, each with its episodes' numbers. {season, episode} as the
         * source numbers them; null: it hasn't got that episode. May ask the network.
         */
        public int[] place(int season, int episode, Map<Integer, List<Integer>> seasons) {
            return placer == null ? new int[] {season, episode} : placer.place(season, episode, seasons);
        }

        /**
         * The same for a source whose list carries each episode's own entry (Naruto Based: its MyAnimeList part and the arm
         * lookups; the watch's hashOf and entry rules, as built in). list is in the source's order. May ask the network.
         */
        public int[] place(int season, int episode, List<Own> list) {
            return placer == null ? new int[] {season, episode} : placer.place(season, episode, list);
        }

        /**
         * The same for a source whose own list has entry ids and, when its franchise is merged, the seasons and rows the app's
         * WatchPlace.kodikPart reads; balancer: the name the watch keeps its answers under ("Kodik"); empty seasons/rows: no
         * merged parts. May ask the network.
         */
        public int[] place(int season, int episode, List<Own> list, String balancer, List<PartSeason> seasons, List<PartRow> rows) {
            return placer == null ? new int[] {season, episode} : placer.place(season, episode, list, balancer, seasons, rows);
        }
    }

    interface Placer {
        int[] place(int season, int episode, Map<Integer, List<Integer>> seasons);

        int[] place(int season, int episode, List<Own> list);

        int[] place(int season, int episode, List<Own> list, String balancer, List<PartSeason> seasons, List<PartRow> rows);
    }

    /** The voices it has for the title; empty: none. Not on the UI thread. What it throws is shown as "doesn't answer". */
    public abstract List<Item> find(Title title) throws Exception;

    /** The link of a chosen item; null: none. As given when url is the link already. */
    public Stream open(Item item) throws Exception {
        return new Stream(item.url(), item.headers(), List.of(), List.of());
    }

    /**
     * later: one of a playlist's other episodes, which the player opens only when it reaches it: answer without the slow requests
     * when the link can make them then.
     */
    public Stream open(Item item, boolean later) throws Exception {
        return open(item);
    }

    /** The best height the item's voice really has (1080, 2160), for "Where to watch"; 0: it can't say. Only asked with bests(). */
    public int best(Item item) throws Exception {
        return 0;
    }

    /** Whether best() can say more than the item's quality: it is then asked for every voice shown. */
    public boolean bests() {
        return false;
    }

    /** Thrown by find() or open(): why there is nothing, in words for the user (blocked in his country, a sign-in is needed). */
    public static final class Problem extends Exception {
        private static final long serialVersionUID = 1;

        public Problem(String text) {
            super(text);
        }
    }

    /**
     * Thrown by find(), open() or serve(): the site needs a person to pass its human check on url (referer is the page's Referer,
     * text why in words for the user). The app's own check screen opens it and hands what the pass gave back through checked().
     * The app's own plugins only.
     */
    public static final class Check extends Exception {
        private static final long serialVersionUID = 1;
        public final String url, referer;

        public Check(String url, String referer, String text) {
            super(text);
            this.url = url;
            this.referer = referer;
        }
    }

    /**
     * The hosts the app's check screen may show over https and keep its main frame on (a host covers its subdomains): the site's
     * own. The app's own plugins only.
     */
    public List<String> checkHosts() {
        return List.of();
    }

    /**
     * Whether the person passed the check on url: the app's check screen asks this with the WebView's cookies and user agent and
     * the page's referer as the page loads. true: the plugin keeps them and the screen closes. The app's own plugins only.
     */
    public boolean checked(String url, String referer, String cookies, String userAgent) throws Exception {
        return false;
    }

    /** An answer of fetch(): the status, an error's too, and the text. */
    public record Reply(int code, String body) {}

    // From here to close(): made for the app's own plugins (Alloha, Turbo). Not in the plugins' README and not promised to stay, so
    // another author's plugin does without them.

    /** An answer as it comes: of ask(), and what serve() gives. headers: of ask(), by lower-case name, several of one name joined by ", "
     * except set-cookie, one cookie a line ("\n"). body: never null, closed by whoever reads it. */
    public record Answer(int code, Map<String, String> headers, InputStream body) {}

    /**
     * A request with a method and a body (null: none), its answer not read yet; readMs: the longest wait for each part of it.
     * Redirects are not followed. browser: as Chrome sends it, by the app's Chromium network stack where it has one (some sites
     * refuse any other handshake): Chrome's User-Agent (in place of one given) and client hints, the headers in Chrome's order.
     */
    protected static Answer ask(String method, String url, Map<String, String> headers, byte[] body, int readMs, boolean browser) throws IOException {
        App a = app;
        if (a == null || !url.startsWith("https://") && !url.startsWith("http://")) throw new IOException("no address to ask");
        return a.ask(method, url, headers, body, readMs, browser);
    }

    /** A websocket: send() false when the text did not go out; close(): with the closing handshake; cancel(): at once. */
    public interface Socket {
        boolean send(String text);

        void close();

        void cancel();
    }

    /** What a websocket hears, on a thread of its own. failed(): it ended by an error, why names it. */
    public abstract static class Heard {
        public void opened(Socket socket) {
        }

        public void text(Socket socket, String message) {
        }

        public void closed(Socket socket, int code) {
        }

        public void failed(Socket socket, String why) {
        }
    }

    /** A websocket of the app's, opened as its browser would: the User-Agent given is replaced by the browser's. null: the app has none. */
    protected static Socket socket(String url, Map<String, String> headers, Heard to) {
        App a = app;
        return a == null ? null : a.socket(url, headers, to);
    }

    /**
     * kinobox's list of players for a title, asked by "kinopoisk=<id>" or "imdb=<id>": its JSON as it came, "" when it fails or
     * refuses. One request a title for every source that asks, kept two hours; after a refusal it is not asked for six.
     * The app's own plugins only: "" for the others, who would spend what it allows a device.
     */
    protected final String players(String query) {
        App a = app;
        return a == null || !ours ? "" : a.players(query);
    }

    /**
     * Which of a link's qualities the player starts with: Settings → Player → Default video quality, as Lampa walks down from it.
     * labels: as the link names them ("1080", "720p"); null: none of them is one it knows.
     */
    protected final String quality(Collection<String> labels) {
        App a = app;
        return a == null ? null : a.quality(name, labels);
    }

    /**
     * The address of a path of its own ("/play.m3u8") on the app's local server, for the player on this device; serve() answers it.
     * null: the server isn't running.
     */
    protected final String local(String path) {
        App a = app;
        return a == null ? null : a.local(id, path);
    }

    /**
     * A request to local(path). query: its parameters, decoded; headers: by lower-case name. On a thread of the request's own:
     * the answer may take its time, and its body is passed on as it comes. null: 404.
     */
    public Answer serve(String method, String path, Map<String, String> query, Map<String, String> headers) throws Exception {
        return null;
    }

    /**
     * As serve(), for a plugin that needs the request's raw query (search: "?a=b", "" none) and every value of a repeated
     * parameter (query: all of them in order). The base serve() is called with each name's first value. The app's own plugins only.
     */
    public Answer serveAll(String method, String path, String search, Map<String, List<String>> query, Map<String, String> headers) throws Exception {
        Map<String, String> first = new java.util.LinkedHashMap<>();
        if (query != null) for (Map.Entry<String, List<String>> e : query.entrySet()) {
            if (e.getValue() != null && !e.getValue().isEmpty()) first.put(e.getKey(), e.getValue().get(0));
        }
        return serve(method, path, first, headers);
    }

    /** It is being replaced or removed: stop its threads and close its sockets. */
    public void close() {
    }

    /** What the app does for its plugins: set by PluginStore. */
    interface App {
        Answer ask(String method, String url, Map<String, String> headers, byte[] body, int readMs, boolean browser) throws IOException;

        Socket socket(String url, Map<String, String> headers, Heard to);

        String players(String query);

        String quality(String source, Collection<String> labels);

        String local(String plugin, String path);
    }

    static volatile App app;
    String id = "", name = ""; // its plugin's id and its source's name: set by PluginSource

    /** A page or an API's answer, by GET, with the app's own connection; 10 seconds to connect and 10 to read. Never cached. */
    protected static Reply fetch(String url, Map<String, String> headers) throws IOException {
        return fetch(url, headers, null, 10);
    }

    /** The same with a form sent by POST (null: GET), and the seconds to wait for the answer. */
    protected static Reply fetch(String url, Map<String, String> headers, String form, int seconds) throws IOException {
        Get w = get;
        if (w == null || !url.startsWith("https://") && !url.startsWith("http://")) throw new IOException("no address to ask: " + url);
        return w.get(url, headers, form, seconds);
    }

    interface Get {
        Reply get(String url, Map<String, String> headers, String form, int seconds) throws IOException;
    }

    static volatile Get get; // set by PluginStore

    /** What is kept of the last few titles between finds (a playlist asks every episode): 10 minutes, a failure or nothing for 5 seconds. */
    public static final class Kept<T> {
        private final TitleKeep<T> kept = new TitleKeep<>();

        /** null: nothing kept, or it ran out. */
        public T get(Title t) {
            return kept.get(key(t));
        }

        /** good: false for a failure or an empty answer. */
        public T put(Title t, T value, boolean good) {
            kept.put(key(t), value, good ? TitleKeep.LIFE : TitleKeep.SHORT);
            return value;
        }

        public void drop(Title t) {
            kept.drop(key(t));
        }

        /** Everything goes: another account, another mirror. */
        public void clear() {
            kept.clear();
        }

        private static String key(Title t) {
            return t.type + "_" + t.tmdb + (t.part == 0 ? "" : "#" + t.part) + "_" + t.picked; // a chosen title is another page
        }
    }

    /** The user asked for this title anew (Reload): drop what is kept of it. Title's lookups are for find(), not for here. */
    public void forget(Title title) {
    }

    /**
     * Other sources this plugin brings, by name (not the plugin's own): Collaps has a DASH twin that reads the same page. Asked
     * once, when it is loaded. The user removes and brings back each one apart.
     */
    public Map<String, Plugin> also() {
        return Map.of();
    }

    /** Whether it is asked for a season's episode 0 too. */
    public boolean specials() {
        return false;
    }

    /** Whether it is asked for one part of a franchise too (an OVA picked from an anime's list): the Title then has its part set. */
    public boolean parts() {
        return false;
    }

    /** The texts its section of Settings asks the user for. */
    public List<Option> options() {
        return List.of();
    }

    /** A row of kind ACTION was pressed. entered: what was asked, by its name without the star; it is kept nowhere. */
    public Done act(String key, Map<String, String> entered) throws Exception {
        return null;
    }

    /** What an option's row shows; null: as its kind does. Asked when the plugin is loaded and after a change, not while the page is drawn. */
    public String shown(String key) {
        return null;
    }

    /** What the user entered for an option, or option(key, value) kept, "" when nothing. */
    protected final String option(String key) {
        Options o = kept;
        return o == null ? "" : o.get(key);
    }

    /** Keeps a value of the plugin's own (a cookie after a sign-in, a token its site gave), across starts; "" forgets it. */
    protected final void option(String key, String value) {
        Options o = kept;
        if (o != null) o.put(key, value == null ? "" : value);
    }

    /** The interface language: "ru", "en", "uk", "be". What the app has words for (Problem, Done, Option) it translates itself. */
    protected static String lang() {
        return Lang.code;
    }

    /** Settings → Prefer stream over HTTP: links go to the player as http://. */
    protected static boolean http() {
        return Prefs.http();
    }

    /** Settings → Prefer MP4 stream. */
    protected static boolean mp4() {
        return Prefs.mp4();
    }

    /**
     * A key the reference plugin carries, fetched at run time by the app (PluginKeys): "kodik" only. null: none now, or this
     * plugin is not one of the app's own. Never to be logged or kept. Not named key(name): Alloha's Player has key(String src).
     */
    protected final String appKey(String name) {
        if (!ours || !"kodik".equals(name)) return null;
        PluginKeys.Loader k = PluginKeys.kodik;
        return k == null ? null : k.await();
    }

    /** The service refused the key: the next appKey(name) fetches it anew. */
    protected final void badKey(String name) {
        if (!ours || !"kodik".equals(name)) return;
        PluginKeys.Loader k = PluginKeys.kodik;
        if (k != null) k.invalidate();
    }

    /** A page of YummyAnime, read through the app's mirror. Only the app's own plugins may use it. */
    protected final String yummy(String url) throws IOException {
        Yummy y = yummyGet;
        if (!ours || y == null) throw new IOException("not ours");
        return y.get(url);
    }

    interface Yummy {
        String get(String url) throws IOException;
    }

    static volatile Yummy yummyGet; // set by PluginStore

    boolean ours; // one of the app's own: set by PluginStore before the plugin's first call

    interface Options {
        String get(String key);

        void put(String key, String value);
    }

    Options kept; // set by PluginStore before the first call
}
