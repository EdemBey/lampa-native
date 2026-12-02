package local.lampanative;

/**
 * The plugin's hash_file of an Online Mod row (the key 'online_view' keeps once a voice was played): Lutils.hash of the
 * episode's string (as Timeline.key) and the voice; a film's is its original title and the voice. No android.* here.
 */
final class OnlineViewed {
    private OnlineViewed() {}

    static String key(String original, int season, int episode, String voice) {
        String s = season == 0 ? original : season + (season > 10 ? ":" : "") + episode + original;
        return Long.toString(Math.abs((long) (s + (voice == null ? "" : voice)).hashCode()));
    }
}
