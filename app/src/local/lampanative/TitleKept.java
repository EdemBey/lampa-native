package local.lampanative;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * What a balancer keeps of a title between finds: the plugin searches once per opened page and then only filters the
 * title's data by season, voice and episode (online_mod.js, each balancer's search -> extractData -> filtred). Per card
 * (type_id), in memory: LIFE while the page could still be open, MAX cards, and a failure or an empty answer BAD only
 * (so a playlist's burst of finds asks once, but a retry soon after asks again). Nothing here holds a token or a link.
 */
final class TitleKept<T> {
    static final long LIFE = 10 * 60_000, BAD = 5_000; // shortcut: fixed lifetimes, no per-source tuning
    static final int MAX = 8;

    /** The settled find of a card: data null = nothing found; left = the candidates it ended with; kp/kpUsed = the Kinopoisk lookup's part. */
    record Held<T>(T data, Online.Similars left, Online.Similars kp, boolean kpUsed, String problem) {}

    private record Entry<T>(long until, Held<T> held) {}

    private final Map<String, Entry<T>> map = new LinkedHashMap<>();
    private final LongSupplier clock;

    TitleKept() {
        this(System::currentTimeMillis);
    }

    TitleKept(LongSupplier clock) {
        this.clock = clock;
    }

    static String key(Home.Card card) {
        return card.type() + "_" + card.id();
    }

    synchronized Held<T> get(String key) {
        Entry<T> e = map.get(key);
        if (e != null && e.until() <= clock.getAsLong()) {
            map.remove(key);
            e = null;
        }
        return e == null ? null : e.held();
    }

    synchronized void put(String key, Held<T> h, long life) {
        map.remove(key);
        map.put(key, new Entry<>(clock.getAsLong() + life, h));
        while (map.size() > MAX) map.remove(map.keySet().iterator().next());
    }

    synchronized void forget(String key) {
        map.remove(key);
    }

    // After a find that settled on this thread (replay done): what the screen reads from the thread is kept with the data.
    void keep(String key, Online.Provider p, T data, String problem) {
        Online.Similars left = p.similars();
        boolean kp = Online.kpUsed();
        put(key, new Held<>(data, left, kp ? Online.kpLeft() : null, kp, problem), data == null && left == null ? BAD : LIFE);
    }

    // A title the user picked replaces what was kept (its candidates are gone with the choice).
    void keepPicked(String key, T data, String problem) {
        put(key, new Held<>(data, null, null, false, problem), data == null ? BAD : LIFE);
    }

    // The kept find, with its thread-side state (candidates, Kinopoisk lookup) put back on this thread; null: none kept.
    Held<T> take(String key, Online.Provider p) {
        Held<T> h = get(key);
        if (h != null) {
            Online.leave(p.name(), h.left());
            Online.leave(Similar.KP, h.kp());
            Online.kpUsed(h.kpUsed());
        }
        return h;
    }
}
