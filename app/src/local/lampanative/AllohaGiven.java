package local.lampanative;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The playlists the player was given last, by the directory their segments sit in: a quality and a voice each. A segment names no
 * voice, and the CDN serves only the one the session is opened for. No android.*.
 */
final class AllohaGiven {
    record Playlist(String label, String audio) {}

    private static final int KEPT = 8; // a directory is a signed path of 2 KB
    private final Map<String, Playlist> byDir = new LinkedHashMap<>();

    synchronized void put(String dir, String label, String audio) {
        byDir.remove(dir);
        byDir.put(dir, new Playlist(label, audio == null ? "" : audio));
        if (byDir.size() > KEPT) byDir.remove(byDir.keySet().iterator().next());
    }

    /** null: not among the last ones. */
    synchronized Playlist of(String dir) {
        return byDir.get(dir);
    }
}
