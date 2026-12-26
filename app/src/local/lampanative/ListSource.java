package local.lampanative;

import java.net.URI;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * A source of Collections that is data: where its two files are (plan-interface.md §3.2). No code of its own runs. The files are
 * the ones the app reads from Trakt's lists, TraktRows: collections/&lt;page&gt;.json, the lists in CUB's shape, and
 * list/&lt;id&gt;/&lt;page&gt;.json, the titles of one list. No android.* here.
 */
record ListSource(String id, String name, String base) {
    // The owner's lampax-collections: Trakt's most popular lists, which the app has always had.
    static final ListSource TRAKT = new ListSource("app:trakt", "Trakt", TraktRows.BASE);
    static final int MAX_BASE = 200;

    String collections(int page) {
        return base + "collections/" + page + ".json";
    }

    String listPage(int id, int page) {
        return base + "list/" + id + "/" + page + ".json";
    }

    // The source a plugin's data says; null: it isn't one (the entry is then left out).
    static ListSource of(String id, String name, String data) {
        try {
            JSONObject o = new JSONObject(data);
            String base = o.opt("base") instanceof String s ? s : "";
            return validBase(base) ? new ListSource(id, name, base) : null;
        } catch (JSONException e) {
            return null;
        }
    }

    // https, a host, a path that ends with a slash, and no user, query or fragment: an address a file name can be put after.
    static boolean validBase(String base) {
        if (base.length() > MAX_BASE || !base.startsWith("https://") || !base.endsWith("/")) return false;
        for (int i = 0; i < base.length(); i++) if (base.charAt(i) <= ' ' || base.charAt(i) == 127) return false;
        try {
            URI u = new URI(base);
            return u.getHost() != null && u.getRawUserInfo() == null && u.getRawQuery() == null && u.getRawFragment() == null;
        } catch (java.net.URISyntaxException e) {
            return false;
        }
    }
}
