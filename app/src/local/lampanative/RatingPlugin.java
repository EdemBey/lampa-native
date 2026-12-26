package local.lampanative;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * What a ratings plugin extends: a film's or a series' scores from a service the app doesn't ask itself (the owner's call,
 * 2026-12-26: interface plugins, plan-interface.md §3.3). A jar with a classes.dex, compiled against this class and Plugin, as a
 * source is. A class, not an interface, for Plugin's reason. The plugin gets no View, Context or Canvas and no thread of the app's:
 * it gives values and the app draws them. Whatever it throws or returns is contained by RatingRunner. Came with API 2.
 */
public abstract class RatingPlugin {
    /**
     * One score. label: the service's short name on the line of scores ("RT"), 1 to 6 characters; the app's own labels (КП, IMDb, TMDB,
     * Shikimori's) are refused. text: the score as the service writes it ("93%", "7.3"), 1 to 5 characters. value: the same on 0 to
     * 100; the app picks the colour by it.
     */
    public record Score(String label, String text, int value) {}

    /** The title's scores, at most 4; empty: it has none. Not on the UI thread, and not for longer than 10 seconds. What it throws counts as no answer. */
    public abstract List<Score> rate(Plugin.Title title) throws Exception;

    /** The texts its page of Settings asks the user for (a key of the service). Actions are for sources: they are left out. */
    public List<Plugin.Option> options() {
        return List.of();
    }

    /** What the user entered for an option, "" when nothing. */
    protected final String option(String key) {
        Plugin.Options o = kept;
        return o == null ? "" : o.get(key);
    }

    /** A page or an API's answer, by GET, with the app's own connection; 10 seconds to connect and 10 to read. Never cached. */
    protected static Plugin.Reply fetch(String url, Map<String, String> headers) throws IOException {
        return Plugin.fetch(url, headers);
    }

    /** The interface language: "ru", "en", "uk", "be". */
    protected static String lang() {
        return Lang.code;
    }

    Plugin.Options kept; // set by PluginStore before the first call
}
