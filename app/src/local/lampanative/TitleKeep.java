package local.lampanative;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * What a balancer keeps of a title between finds, as the plugin keeps its search and page while the component is open:
 * a few cards (the least recently used one goes first), each for a limited time. A failure is kept for a few seconds only
 * so a retry asks again.
 */
final class TitleKeep<V> {
    static final long LIFE = 10 * 60_000L; // the plugin keeps it while the page is open; a playlist or the Where screen is minutes
    static final long SHORT = 5_000L; // an error or "nothing found"
    static final int CARDS = 4; // the card being opened and the few before it

    private record Slot<V>(long until, V value) {}

    private final LongSupplier clock;
    private final Map<String, Slot<V>> slots = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Slot<V>> eldest) {
            return size() > CARDS;
        }
    };

    TitleKeep() {
        this(System::currentTimeMillis);
    }

    TitleKeep(LongSupplier clock) {
        this.clock = clock;
    }

    // null: none kept, or it ran out.
    synchronized V get(String key) {
        Slot<V> s = slots.get(key);
        if (s == null) return null;
        if (clock.getAsLong() >= s.until()) {
            slots.remove(key);
            return null;
        }
        return s.value();
    }

    synchronized void put(String key, V value, long life) {
        slots.put(key, new Slot<>(clock.getAsLong() + life, value));
    }

    synchronized void drop(String key) {
        slots.remove(key);
    }

    synchronized void clear() {
        slots.clear();
    }
}
