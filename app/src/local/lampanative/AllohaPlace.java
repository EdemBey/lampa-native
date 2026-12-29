package local.lampanative;

/**
 * Where the viewer is, by the segments his player asks for: they follow one another. What asks for a segment here and there (the
 * player's pictures for seeking, DDD 1.15) is not him: reported as his place, it had him jump all over the episode, and the CDN
 * blocked the session (2026-12-27). No android.*.
 */
final class AllohaPlace {
    volatile double at = Double.NaN; // the second reported; NaN: no segment has named one yet
    private int last = -1;
    private final int[] apart = {-1, -1, -1}; // the last ones that did not follow: a seek, once the next one follows it
    private int next;

    /** A segment was served: its number in the playlist and the second it starts at. Whether it is the viewer's. */
    synchronized boolean served(int n, double second) {
        if (n == last) return false; // asked again
        boolean follows = last < 0 || n == last + 1;
        for (int x : apart) follows |= x >= 0 && n == x + 1;
        if (!follows) {
            apart[next++ % apart.length] = n;
            return false;
        }
        last = n;
        at = second;
        return true;
    }
}
