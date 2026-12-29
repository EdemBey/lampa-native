package local.lampanative;

import java.io.IOException;
import java.util.Map;

/**
 * What a skip-marks plugin extends: the marks that come from outside (AniSkip, TheIntroDB, IntroDB, YummyAnime's timings of the
 * Kodik upload), so that a service that changes is mended by a plugin update (the owner's call, 2026-12-29: interface plugins with
 * code, part "skips"). A jar with a classes.dex, compiled against this class and Plugin, as RatingPlugin's is. The plugin gets no View,
 * Context or Canvas and no thread of the app's. Whatever it throws or returns is contained and cleaned by SkipRunner; the app's own
 * code (OnlineSkips) answers when the plugin can't. Came with API 2.
 */
public abstract class SkipPlugin {
    /**
     * What the app knows of the item about to play, as OnlineSkips.entry decided it. type: "tv" or "movie" ("" unknown); tmdb: its TMDB
     * id (0 none); imdb: "tt…" or ""; season and episode as asked (0: a film or a special); anime: the app's own answer (the balancer's
     * id, or animation from Japan, China or Korea); shikimori, mal, voice: the row's anime ids ("" unknown) and animeEpisode its number in
     * that anime entry (0: the asked one); kinopoisk: the card's Kinopoisk id (0 none); seasons: episodes of each TMDB season.
     */
    public record Ask(String type, int tmdb, String imdb, int season, int episode, boolean anime, String shikimori, String mal, String voice,
                      int animeEpisode, int kinopoisk, Map<Integer, Integer> seasons) {}

    /**
     * One X-DDD-Segments entry for the item as JSON text, {"aniskip":[…],"url":…,"segments":[…]} (any of the three keys): "" says there
     * are none. Not on the UI thread, and not for longer than 4 seconds. What it throws, or answers that is not what the player reads,
     * counts as no answer, and the app's own code answers instead.
     */
    public abstract String skips(Ask ask) throws Exception;

    /** A page or an API's answer, by GET, with the app's own connection; 10 seconds to connect and 10 to read. Never cached. */
    protected static Plugin.Reply fetch(String url, Map<String, String> headers) throws IOException {
        return Plugin.fetch(url, headers);
    }

    /** The interface language: "ru", "en", "uk", "be". */
    protected static String lang() {
        return Lang.code;
    }

    /** A path of YummyAnime's API ("/anime?limit=1&…"), read through the app's mirror. Only the app's own plugins may use it. */
    protected final String yummy(String path) throws IOException {
        Plugin.Yummy y = Plugin.yummyGet;
        if (!ours || y == null) throw new IOException("not ours");
        return y.get(path);
    }

    boolean ours; // one of the app's own: set by PluginStore before the plugin's first call
}
