package local.lampanative;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The "Where to watch" answers kept between sessions for 6 hours: the plugin's episodeVariants cache (store
 * online_mod_variants_v2: load, save, forget, forgetCard, clear). A source's answer for one episode is kept as what the
 * screen draws (a voice and its quality a row); links are never kept, a voice plays by asking the source again. No
 * android.*: the stored text goes through two functions, tested on the Mac (WhereTest).
 */
final class WhereCache {
    /** What the screen draws of a row. */
    record Row(String voice, String quality) {}

    /** A source's answer: none = it has no such episode; kp = it followed the Kinopoisk lookup's title. */
    record Entry(long time, boolean none, boolean kp, List<Row> rows) {}

    static final int RULES = 1; // episodeVariants.rules: bump when what a row holds changes; older answers are not reused
    static final long TTL = 6 * 3600 * 1000L;
    static final int ONE_MAX = 100000, ALL_MAX = 1000000; // an answer over 100 kB is not stored; about 1 MB in all, the oldest go first

    private final Supplier<String> read;
    private final Consumer<String> write;
    private Map<String, Entry> stored; // read once per session (episodeVariants.mem)
    private final Map<String, Entry> session = new HashMap<>(); // episodeVariants.cache: answers of this session, not aged

    WhereCache(Supplier<String> read, Consumer<String> write) {
        this.read = read;
        this.write = write;
    }

    // The source's answer for one episode of one title (a film: season 0, episode 0).
    static String key(String source, String card, int season, int episode) {
        return source + ":" + card + ":" + season + ":" + episode;
    }

    private Map<String, Entry> all() {
        if (stored == null) stored = parse(read.get(), RULES);
        return stored;
    }

    // The answer of this session, else a stored one that is under 6 hours old; null: ask the source.
    Entry load(String key, long now) {
        Entry e = session.get(key);
        if (e != null) return e;
        e = all().get(key);
        if (e == null || now - e.time() > TTL) return null;
        session.put(key, e);
        return e;
    }

    // The answer stays for the session; it is stored too unless it is over 100 kB (the memory copy still serves).
    void save(String key, Entry e) {
        session.put(key, e);
        Map<String, Entry> all = all();
        all.remove(key);
        if (json(Map.of(key, e)).length() > ONE_MAX) {
            write.accept(json(all));
            return;
        }
        all.put(key, e);
        String text = json(all);
        while (all.size() > 1 && text.length() > ALL_MAX) {
            String oldest = null;
            for (Map.Entry<String, Entry> x : all.entrySet()) if (oldest == null || x.getValue().time() < all.get(oldest).time()) oldest = x.getKey();
            all.remove(oldest);
            text = json(all);
        }
        write.accept(text);
    }

    void forget(String key) {
        session.remove(key);
        if (all().remove(key) != null) write.accept(json(all()));
    }

    // Every episode of one title ("type_id").
    void forgetCard(String card) {
        String in = ":" + card + ":";
        session.keySet().removeIf(k -> k.contains(in));
        if (all().keySet().removeIf(k -> k.contains(in))) write.accept(json(all()));
    }

    void clear() {
        session.clear();
        stored = new LinkedHashMap<>();
        write.accept("{}");
    }

    // One entry per key: {t, w: rules, s: "ok"|"none", k: 0|1, v: [voices], q: [qualities], r: [[voice, quality]...]}, the
    // rows' strings indexed as the plugin does.
    static String json(Map<String, Entry> all) {
        try {
            JSONObject out = new JSONObject();
            for (Map.Entry<String, Entry> x : all.entrySet()) {
                Entry e = x.getValue();
                List<String> voices = new ArrayList<>(), quals = new ArrayList<>();
                JSONArray rows = new JSONArray();
                for (Row r : e.rows()) {
                    rows.put(new JSONArray().put(index(voices, r.voice())).put(index(quals, r.quality())));
                }
                out.put(x.getKey(), new JSONObject().put("t", e.time()).put("w", RULES).put("s", e.none() ? "none" : "ok")
                    .put("k", e.kp() ? 1 : 0).put("v", new JSONArray(voices)).put("q", new JSONArray(quals)).put("r", rows));
            }
            return out.toString();
        } catch (JSONException e) {
            throw new AssertionError(e); // numbers and strings only
        }
    }

    private static int index(List<String> list, String s) {
        String x = s == null ? "" : s;
        int i = list.indexOf(x);
        if (i < 0) {
            list.add(x);
            i = list.size() - 1;
        }
        return i;
    }

    // The stored text again, dropping what is damaged or kept under other rules; the keys keep their order.
    static Map<String, Entry> parse(String text, int rules) {
        Map<String, Entry> out = new LinkedHashMap<>();
        try {
            JSONObject all = new JSONObject(text == null || text.isEmpty() ? "{}" : text);
            for (java.util.Iterator<String> it = all.keys(); it.hasNext(); ) {
                String key = it.next();
                JSONObject s = all.optJSONObject(key);
                if (s == null || s.optInt("w") != rules || s.optJSONArray("r") == null || s.optJSONArray("v") == null || s.optJSONArray("q") == null) continue;
                JSONArray v = s.getJSONArray("v"), q = s.getJSONArray("q"), r = s.getJSONArray("r");
                List<Row> rows = new ArrayList<>();
                for (int i = 0; i < r.length(); i++) {
                    JSONArray row = r.getJSONArray(i);
                    rows.add(new Row(v.getString(row.getInt(0)), q.getString(row.getInt(1))));
                }
                out.put(key, new Entry(s.getLong("t"), "none".equals(s.optString("s")), s.optInt("k") == 1, rows));
            }
        } catch (Exception e) { // JSONException, or a bad index in the text
            return new LinkedHashMap<>(); // a damaged store starts again
        }
        return out;
    }
}
