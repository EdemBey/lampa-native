package local.lampanative;

import java.util.List;
import java.util.Map;

/**
 * What the plugin of a service that plays torrents from its own copy extends (TorBox; the owner's call, 2026-12-27: it is a
 * plugin like every source, and another such service may stand beside it): which torrents it has ready, a torrent taken into
 * the user's account, and the address a file of it plays at. The app picks the file, builds the playlist and asks a later
 * episode's link only when the player opens it. The user's key is one of the plugin's options. A Plugin in everything else,
 * with Plugin's rules. Came with Plugin.API 2.
 */
public abstract class Debrid extends Plugin {
    /** A file of a torrent. id: the service's own number of it. path: with its folders. name: its own name when the service says it apart, "" otherwise. size: bytes. */
    public record File(long id, String path, String name, long size) {}

    /** A torrent in the user's account. id: the service's own. ready: it plays now; else progress says how much of it the service has, 0–100. files: empty until ready. */
    public record Torrent(long id, boolean ready, int progress, List<File> files) {}

    /** The account for its row in Settings. plan: its name; torrents: how many it holds. */
    public record Account(String plan, int torrents) {}

    /**
     * Which of the torrents (by hash, lower case) the service has ready: each with its files when files asks for them and the
     * service lists them, else with none. null: it can't say now (no key, no answer). Not on the UI thread.
     */
    public abstract Map<String, List<File>> cached(List<String> hashes, boolean files) throws Exception;

    /**
     * The torrent taken into the user's account, or the one there already. cachedOnly: only if the service has it ready, so that
     * nothing starts downloading. A Problem thrown says why not, in words for the user.
     */
    public abstract Torrent add(String hash, boolean cachedOnly) throws Exception;

    /** The address a file of the torrent plays at; null: none. */
    public abstract String link(Torrent torrent, File file) throws Exception;

    /** The user's account; null: it has no such thing to show. */
    public Account account() throws Exception {
        return null;
    }

    // Made for the app's own plugins: the app hands them to a finder of its own alone (Releases.Query), never to another's.

    /** The service as Stremio's addons name it ("torbox"); "": they don't know it. */
    public String service() {
        return "";
    }

    /** The user's key; "": none entered, the player gets magnets. Asked when the plugin is loaded and after a change of its options. */
    public String key() {
        return "";
    }

    /** It gives links, no voices: "Where to watch" doesn't ask it. */
    @Override
    public final List<Item> find(Title title) {
        return List.of();
    }
}
