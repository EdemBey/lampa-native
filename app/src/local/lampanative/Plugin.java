package local.lampanative;

import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * What a source plugin extends (the owner's call, 2026-12-26: sources a user adds himself, as Mihon's extensions). A plugin is a
 * jar with a classes.dex, compiled against this class alone; PluginStore loads it, PluginSource makes a balancer of it.
 * Everything here is what plugins are built on: changing or removing any of it needs a new API number, and every plugin
 * built anew. A class, not an interface: default methods land in different places at minSdk 28 and 23, and a plugin built
 * for one would not find them in the other.
 */
public abstract class Plugin {
    public static final int API = 1;

    /** One voice in one quality ("1080p"). url: the link, or anything open() finds it by. headers: what the link's requests need. */
    public record Item(String voice, String quality, String url, Map<String, String> headers) {}

    /** A named link: a quality ("720p"), or a subtitle file ("Русский"). */
    public record Track(String label, String url) {}

    /** What the player gets. qualities: its quality menu, the best first, may be empty; subtitles may be empty. */
    public record Stream(String url, Map<String, String> headers, List<Track> qualities, List<Track> subtitles) {}

    /** A text the user enters in the plugin's section of Settings (a token, a mirror): option(key) reads it. */
    public record Option(String key, String title, String about) {}

    /** The film or episode asked for. The methods may ask the network the first time. */
    public static final class Title {
        public final String type; // "movie" or "tv"
        public final int tmdb;
        public final String imdb; // "" when not known
        public final String year; // "" when not known
        public final int season, episode; // 0, 0: a film
        private final Supplier<SearchTitles.Titles> titles;
        private final IntSupplier kp;

        Title(String type, int tmdb, String imdb, String year, int season, int episode, Supplier<SearchTitles.Titles> titles, IntSupplier kp) {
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

    /** Whether it is asked for a season's episode 0 too. */
    public boolean specials() {
        return false;
    }

    /** The texts its section of Settings asks the user for. */
    public List<Option> options() {
        return List.of();
    }

    /** What the user entered for an option, "" when nothing. */
    protected final String option(String key) {
        Options o = kept;
        return o == null ? "" : o.get(key);
    }

    interface Options {
        String get(String key);
    }

    Options kept; // set by PluginStore before the first call
}
