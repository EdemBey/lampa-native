package local.lampanative;

import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The pure half of the static mirror of YummyAnime (EdemBey/yani-mirror's Pages), the only place the app reads YummyAnime
 * from. Ported from plugin/yummyani.js MIRROR-PURE-BEGIN..END (fnv, pad, normTitle, recordFile, recsFile, videosFile,
 * indexFile, searchFile, listFile, mirrorPlan) and mirrorGet's choice of an answer. It must shard exactly as
 * tools/yani-mirror.mjs does. The network half is YaniScreen.read.
 */
final class YaniMirror {
    private YaniMirror() {}

    // A file of the mirror, asked now: the address is a plugin's data (Hosts), so it is read at the moment of use.
    static String url(String file) {
        return Hosts.YANI_MIRROR.url() + file;
    }

    static final long TTL = 3_600_000; // ms a fetched mirror file stays in memory (MIRROR_TTL)
    static final int SHARDS = 512, ID_SHARDS = 1024, IDX_SHARDS = 100, LIST_CHUNK = 100;

    /** kind: record, recs, videos, feed, random, list, search, index; key and limit/offset/ai/one as the plugin's plan. */
    record Plan(String kind, String file, String key, int limit, int offset, boolean ai, boolean one) {}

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
        return "r/" + pad(id % ID_SHARDS, 4) + ".json";
    }

    static String videosFile(long id) {
        return "v/" + pad(id % ID_SHARDS, 4) + ".json";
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

    static String listFile(String query, int offset) {
        return "l/" + query.replaceAll("[^a-zA-Z0-9_]+", "-") + "." + offset / LIST_CHUNK + ".json";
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

    /** mirrorPlan: which mirror file answers a request path of the YummyAnime API ("/anime?limit=1&..."), or null (the mirror has nothing for it). */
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
        if (parts[0].equals("feed") && parts.length == 1) return new Plan("feed", "feed.json", null, 0, 0, false, false);
        String q = args.get("q");
        if (parts[0].equals("search") && parts.length == 1 && q != null && !q.isEmpty()) {
            String n = normTitle(Url.dec(q)); // + is a space, as the plugin's
            return n.length() < 3 ? null : new Plan("search", searchFile(n), n, num(args.get("limit"), 10), 0, false, false);
        }
        if (!parts[0].equals("anime")) return null;
        if (parts.length == 2 && "false".equals(args.get("need_videos"))) {
            if (!parts[1].matches("\\d+")) return new Plan("record", recordFile(parts[1]), parts[1], 0, 0, false, false);
            return parts[1].length() > 15 ? null : new Plan("index", indexFile("id", Long.parseLong(parts[1])), parts[1], 0, 0, false, true); // a reload keeps only the id
        }
        if (parts.length == 3 && parts[2].equals("videos") && parts[1].matches("\\d+") && parts[1].length() <= 15) {
            return new Plan("videos", videosFile(Long.parseLong(parts[1])), parts[1], 0, 0, false, false);
        }
        String ai = args.get("from_ai");
        if (parts.length == 3 && parts[2].equals("recommendations") && parts[1].matches("\\d+") && ai != null && !ai.isEmpty() && parts[1].length() <= 15) {
            return new Plan("recs", recsFile(Long.parseLong(parts[1])), parts[1], 0, 0, ai.equals("true"), false);
        }
        if (parts.length != 1) return null;
        String[][] ids = {{"kp_ids", "kp"}, {"shikimori_ids", "sh"}, {"mal_ids", "mal"}};
        for (String[] name : ids) {
            String v = args.get(name[0]);
            if (v == null) continue;
            if (rest.size() != 1 || !v.matches("\\d+") || v.length() > 15 || Long.parseLong(v) == 0) return null;
            return new Plan("index", indexFile(name[1], Long.parseLong(v)), String.valueOf(Long.parseLong(v)), 0, 0, false, false);
        }
        if ("random".equals(args.get("sort")) && rest.size() == 1) return new Plan("random", "random.json", null, num(args.get("limit"), 1), 0, false, false);
        if (rest.isEmpty() || q != null) return null;
        int offset = num(args.get("offset"), 0);
        return new Plan("list", listFile(String.join("&", rest), offset), null, num(args.get("limit"), 20), offset, false, false);
    }

    /** The anime_url an index file ("kp"/"sh"/"mal" id -> url) holds for the plan's id, or null. */
    static String indexUrl(Plan p, String file) throws org.json.JSONException {
        String u = new JSONObject(file).optString(p.key(), "");
        return u.isEmpty() ? null : u;
    }

    /**
     * mirrorGet's choice for a file's text: the "response" value to answer with as JSON text, or null (the mirror lacks it:
     * empty(p)). An index plan is not answered here: indexUrl, then a record plan.
     */
    static String answer(Plan p, String file, Random rnd) {
        try {
            Object out;
            switch (p.kind()) {
                case "record" -> out = new JSONObject(file).optJSONObject(p.key());
                case "recs" -> {
                    JSONObject r = new JSONObject(file).optJSONObject(p.key());
                    out = r == null ? null : r.opt(p.ai() ? "ai" : "users"); // none of its own ([]) is an answer too
                }
                case "videos" -> {
                    JSONObject r = new JSONObject(file).optJSONObject(p.key());
                    out = r == null ? null : r.opt("v");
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
                    out = o;
                }
                case "list" -> { // the file holds LIST_CHUNK rows from offset / LIST_CHUNK * LIST_CHUNK
                    JSONArray a = new JSONArray(file), o = new JSONArray();
                    int from = p.offset() % LIST_CHUNK;
                    for (int i = from; i < Math.min(a.length(), from + p.limit()); i++) o.put(a.get(i));
                    out = o;
                }
                case "search" -> {
                    JSONArray a = new JSONArray(file), o = new JSONArray();
                    for (int i = 0; i < a.length() && o.length() < p.limit(); i++) {
                        JSONArray e = a.getJSONArray(i);
                        if (!e.getString(4).startsWith(p.key())) continue;
                        o.put(new JSONObject().put("anime_url", e.get(0)).put("year", e.get(1))
                            .put("type", new JSONObject().put("alias", e.get(2))).put("title", e.get(3)));
                    }
                    out = o;
                }
                default -> out = null;
            }
            return out == null || out == JSONObject.NULL ? null : out.toString();
        } catch (Exception e) {
            return null; // a broken file is a miss
        }
    }

    /** What the mirror lacks answers as: no data. A list of anything is [], a feed {}, a record null. */
    static String empty(Plan p) {
        return switch (p.kind()) {
            case "record" -> "null";
            case "index" -> p.one() ? "null" : "[]";
            case "feed" -> "{}";
            default -> "[]";
        };
    }
}
