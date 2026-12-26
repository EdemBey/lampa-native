package local.lampanative;

/**
 * The Kinopoisk film id of a title, for the balancers that search by it (Kodik, CDNVideoHub, FanSerials): it is found
 * on the way to the КП/IMDb ratings (ExtraScores) and kept in their cache. Both calls are safe from any thread; 0 is
 * "none": no key, no answer, no sure match. resolve() may ask the network, so call it off the UI thread only (a
 * provider's find() is). type is the card's own: "movie" or "tv". No android.* here.
 */
final class KpId {
    private KpId() {}

    interface Source {
        int cached(String type, int id);

        int resolve(String type, int id, String title, String original, int year, String imdb);

        void forget(String type, int id);
    }

    static volatile Source source; // set by ExtraScores at start

    // Ids handed over with the card (LampaX Mobile: the plugin's balancers found it), taken before any asking
    private static final java.util.Map<String, Integer> GIVEN = new java.util.concurrent.ConcurrentHashMap<>();

    static void given(String type, int id, int kp) {
        if (kp > 0) GIVEN.put(type + id, kp);
    }

    // Titles of Russian/Ukrainian/CIS origin handed over with the card (ParserQuery.cis): Auto asks the parsers by kp<id> first
    private static final java.util.Set<String> CIS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    static void cis(String type, int id, boolean cis) {
        if (cis) CIS.add(type + id);
        else CIS.remove(type + id);
    }

    static boolean cis(String type, int id) {
        return CIS.contains(type + id);
    }

    // The card's year, 0 when it has none.
    static int year(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (RuntimeException e) {
            return 0;
        }
    }

    // What is known now, without asking.
    static int cached(String type, int id) {
        Integer g = GIVEN.get(type + id);
        if (g != null) return g;
        Source s = source;
        return s == null ? 0 : s.cached(type, id);
    }

    // The id learned for the card is dropped (the title chosen for it was forgotten): the next resolve() asks again.
    static void forget(String type, int id) {
        Source s = source;
        if (s != null) s.forget(type, id);
    }

    // The id, asked when not known; blocking. Not sure among several titles: 0, and Online.kpLeft() on this thread is the
    // list to choose from; the title chosen before (Similar, "Kinopoisk") is taken.
    static int resolve(String type, int id, String title, String original, int year, String imdb) {
        Online.kpUsed(true);
        Source s = source;
        return s == null ? 0 : s.resolve(type, id, title == null ? "" : title, original == null ? "" : original, year, imdb == null ? "" : imdb);
    }
}
