package local.lampanative;

import java.io.IOException;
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
    public static final int API = 2; // 2 (LampaX 1.9): what LampaX 1.8 hasn't, listed in check-jar.py of the plugins' repository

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

    /** What the player gets. qualities: its quality menu, the best first, may be empty; subtitles may be empty. */
    public record Stream(String url, Map<String, String> headers, List<Track> qualities, List<Track> subtitles) {}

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

    /** One title of a list the user chooses from. id: the source's own handle of it, kept as his choice. seasons, episodes: 0 not known. */
    public record Choice(String id, String title, String original, String year, int seasons, int episodes) {}

    /** The film or episode asked for. The methods may ask the network the first time. */
    public static final class Title {
        public final String type; // "movie" or "tv"
        public final int tmdb;
        public final String imdb; // "" when not known
        public final String year; // "" when not known
        public final int season, episode; // 0, 0: a film
        public final String card; // the title as the card shows it, in the interface language
        private final Supplier<SearchTitles.Titles> titles;
        private final IntSupplier kp;

        private final String picked;
        private final int page;
        List<Choice> choices = List.of(); // what find() left
        boolean more;

        Title(String type, int tmdb, String imdb, String year, int season, int episode, String card, String picked, int page, Supplier<SearchTitles.Titles> titles, IntSupplier kp) {
            this.card = card;
            this.picked = picked;
            this.page = page;
            this.type = type;
            this.tmdb = tmdb;
            this.imdb = imdb;
            this.year = year;
            this.season = season;
            this.episode = episode;
            this.titles = titles;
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
    }

    /** The voices it has for the title; empty: none. Not on the UI thread. What it throws is shown as "doesn't answer". */
    public abstract List<Item> find(Title title) throws Exception;

    /** The link of a chosen item; null: none. As given when url is the link already. */
    public Stream open(Item item) throws Exception {
        return new Stream(item.url(), item.headers(), List.of(), List.of());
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

    /** An answer of fetch(): the status, an error's too, and the text. */
    public record Reply(int code, String body) {}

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
            return t.type + "_" + t.tmdb + "_" + t.picked; // a chosen title is another page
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

    /** Keeps a value of the plugin's own (a cookie after a sign-in), across starts; "" forgets it. */
    protected final void option(String key, String value) {
        Options o = kept;
        if (o != null) o.put(key, value);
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

    interface Options {
        String get(String key);

        void put(String key, String value);
    }

    Options kept; // set by PluginStore before the first call
}
