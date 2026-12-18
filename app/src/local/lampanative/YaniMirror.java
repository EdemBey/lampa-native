package local.lampanative;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The pure half of the static mirror of api.yani.tv (EdemBey/yani-mirror's Pages), ported from plugin/yummyani.js
 * MIRROR-PURE-BEGIN..END (fnv, pad, normTitle, recordFile, recsFile, indexFile, searchFile, listFile, mirrorPlan,
 * mirrorFresh) and mirrorGet's choice of an answer. It must shard exactly as tools/yani-mirror.mjs does. The network
 * half is YaniScreen.read.
 */
final class YaniMirror {
    private YaniMirror() {}

    static final String URL = "https://edembey.github.io/yani-mirror/";
    static final long TTL = 3_600_000; // ms a fetched mirror file stays in memory (MIRROR_TTL)
    static final long MAX_AGE = 14 * 86400L; // s: an older manifest is not trusted at all
    static final long RECORD_AGE = 40 * 86400L;
    static final long ONGOING_AGE = 36 * 3600L;
    static final int SHARDS = 512, ID_SHARDS = 256, IDX_SHARDS = 100;

    /** kind: record, recs, feed, random, list, search, index; key and limit/offset/ai as the plugin's plan. */
    record Plan(String kind, String file, String key, int limit, int offset, boolean ai) {}

    static long fnv(String s) {
        long h = 0x811c9dc5L;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h = (h * 0x01000193L) & 0xffffffffL;
        }
        return h;
    }

    static String pad(long n, int w) {
        StringBuilder s = new StringBuilder(Long.toString(n));
        while (s.length() < w) s.insert(0, '0');
        return s.toString();
    }

    static String normTitle(String t) {
        return t.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').replaceAll("[^a-zа-я0-9぀-ヿ一-鿿]+", "");
    }

    static String recordFile(String url) {
        return "a/" + pad(fnv(url) % SHARDS, 3) + ".json";
    }

    static String recsFile(long id) {
        return "r/" + pad(id % ID_SHARDS, 3) + ".json";
    }

    static String indexFile(String kind, long id) {
        return "i/" + kind + "/" + pad(id % IDX_SHARDS, 2) + ".json";
    }

    static String searchFile(String norm) {
        if (norm.length() < 3) return "";
        StringBuilder out = new StringBuilder("s/");
        for (int i = 0; i < 3; i++) out.append(String.format("%04x", (int) norm.charAt(i)));
        return out.append(".json").toString();
    }

    static String listFile(String query) {
        return "l/" + query.replaceAll("[^a-zA-Z0-9_]+", "-") + ".json";
    }

    private static int num(String s, int dflt) { // JS: +s || dflt
        try {
            int n = (int) Double.parseDouble(s);
            return n != 0 ? n : dflt;
        } catch (RuntimeException e) {
            return dflt;
        }
    }

    private static final Pattern PATH = Pattern.compile("^(/[a-z]+(?:/[^?]+)?)(?:\\?(.*))?$");

    /** mirrorPlan: which mirror file answers a request path of api.yani.tv ("/anime?limit=1&..."), or null (live only). */
    static Plan plan(String path) {
        Matcher m = PATH.matcher(path);
        if (!m.matches()) return null;
        String[] parts = m.group(1).substring(1).split("/");
        java.util.Map<String, String> args = new java.util.HashMap<>();
        java.util.List<String> rest = new java.util.ArrayList<>();
        if (m.group(2) != null && !m.group(2).isEmpty()) {
            for (String kv : m.group(2).split("&", -1)) {
                int i = kv.indexOf('=');
                String k = i < 0 ? kv : kv.substring(0, i);
                args.put(k, i < 0 ? "" : kv.substring(i + 1));
                if (!k.equals("limit") && !k.equals("offset")) rest.add(kv);
            }
        }
        if (parts[0].equals("feed") && parts.length == 1) return new Plan("feed", "feed.json", null, 0, 0, false);
        String q = args.get("q");
        if (parts[0].equals("search") && parts.length == 1 && q != null && !q.isEmpty()) {
            String n = normTitle(URLDecoder.decode(q, StandardCharsets.UTF_8)); // + is a space, as the plugin's
            return n.length() < 3 ? null : new Plan("search", searchFile(n), n, num(args.get("limit"), 10), 0, false);
        }
        if (!parts[0].equals("anime")) return null;
        if (parts.length == 2 && "false".equals(args.get("need_videos")) && !parts[1].matches("\\d+")) {
            return new Plan("record", recordFile(parts[1]), parts[1], 0, 0, false);
        }
        String ai = args.get("from_ai");
        if (parts.length == 3 && parts[2].equals("recommendations") && parts[1].matches("\\d+") && ai != null && !ai.isEmpty()) {
            return new Plan("recs", recsFile(Long.parseLong(parts[1])), parts[1], 0, 0, ai.equals("true"));
        }
        if (parts.length != 1) return null;
        String[][] ids = {{"kp_ids", "kp"}, {"shikimori_ids", "sh"}, {"mal_ids", "mal"}};
        for (String[] name : ids) {
            String v = args.get(name[0]);
            if (v == null) continue;
            if (rest.size() != 1 || !v.matches("\\d+") || v.length() > 15 || Long.parseLong(v) == 0) return null;
            return new Plan("index", indexFile(name[1], Long.parseLong(v)), String.valueOf(Long.parseLong(v)), 0, 0, false);
        }
        if ("random".equals(args.get("sort")) && rest.size() == 1) return new Plan("random", "random.json", null, num(args.get("limit"), 1), 0, false);
        if (rest.isEmpty() || q != null) return null;
        return new Plan("list", listFile(String.join("&", rest)), null, num(args.get("limit"), 20), num(args.get("offset"), 0), false);
    }

    /** mirrorFresh: an airing title's record must be young (its episode count changes daily). */
    static boolean fresh(JSONObject rec, long nowSec) {
        if (rec == null) return false;
        long age = nowSec - (long) rec.optDouble("_t", 0);
        JSONObject st = rec.optJSONObject("anime_status");
        boolean live = st != null && !"released".equals(st.optString("alias"));
        return age < (live ? ONGOING_AGE : RECORD_AGE);
    }

    static boolean manifestFresh(String manifest, long nowSec) {
        try {
            long at = new JSONObject(manifest).optLong("generatedAt", 0);
            return at != 0 && nowSec - at < MAX_AGE;
        } catch (Exception e) {
            return false;
        }
    }

    /** The anime_url an index file ("kp"/"sh"/"mal" id -> url) holds for the plan's id, or null. */
    static String indexUrl(Plan p, String file) throws org.json.JSONException {
        String u = new JSONObject(file).optString(p.key(), "");
        return u.isEmpty() ? null : u;
    }

    /**
     * mirrorGet's choice for a file's text: the "response" value to answer with as JSON text, or null (ask the live
     * API). An index plan is not answered here: indexUrl, then a record plan.
     */
    static String answer(Plan p, String file, long nowSec, Random rnd) {
        try {
            Object out;
            switch (p.kind()) {
                case "record" -> {
                    JSONObject r = new JSONObject(file).optJSONObject(p.key());
                    out = fresh(r, nowSec) ? r : null;
                }
                case "recs" -> {
                    JSONObject r = new JSONObject(file).optJSONObject(p.key());
                    out = r == null ? null : r.opt(p.ai() ? "ai" : "users");
                    if (out != null && out != JSONObject.NULL) return out.toString(); // none of its own is an answer too
                    return null;
                }
                case "feed" -> {
                    Object tc = new JSONObject(file).opt("top_carousel");
                    out = tc == null || tc == JSONObject.NULL ? null : new JSONObject().put("top_carousel", tc);
                }
                case "random" -> {
                    JSONArray a = new JSONArray(file), o = new JSONArray();
                    java.util.List<Object> pool = new java.util.ArrayList<>();
                    for (int i = 0; i < a.length(); i++) pool.add(a.get(i));
                    while (o.length() < p.limit() && !pool.isEmpty()) o.put(pool.remove(rnd.nextInt(pool.size())));
                    out = o.length() > 0 ? o : null;
                }
                case "list" -> {
                    JSONArray a = new JSONArray(file), o = new JSONArray();
                    for (int i = p.offset(); i < Math.min(a.length(), p.offset() + p.limit()); i++) o.put(a.get(i));
                    out = o.length() < p.limit() ? null : o; // the mirror keeps a list's head only
                }
                case "search" -> {
                    JSONArray a = new JSONArray(file), o = new JSONArray();
                    for (int i = 0; i < a.length() && o.length() < p.limit(); i++) {
                        JSONArray e = a.getJSONArray(i);
                        if (!e.getString(4).startsWith(p.key())) continue;
                        o.put(new JSONObject().put("anime_url", e.get(0)).put("year", e.get(1))
                            .put("type", new JSONObject().put("alias", e.get(2))).put("title", e.get(3)));
                    }
                    out = o.length() > 0 ? o : null;
                }
                default -> out = null;
            }
            return out == null ? null : out.toString();
        } catch (Exception e) {
            return null; // a broken file is a miss
        }
    }
}
