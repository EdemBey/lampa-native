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
    // The owner's lampax-collections: Trakt's most popular lists, which the app has always had. Its base is empty here: where it is
    // is a plugin's data (Hosts), read at the moment of use by base().
    static final ListSource TRAKT = new ListSource("app:trakt", "Trakt", "");
    static final int MAX_BASE = 200;
    // What a source of others may give: a file of 64 KB, 20 lists to a page and 20 titles to a list (what build.py of lampax-collections
    // writes: each title is a request to TMDB). The pages are asked as the user goes on, so their number needs no cap here.
    static final int MAX_BYTES = 64 << 10, MAX_COLLECTIONS = 20, MAX_ITEMS = 20;

    public String base() {
        return base.isEmpty() ? Hosts.COLLECTIONS.url() : base;
    }

    String collections(int page) {
        return base() + "collections/" + page + ".json";
    }

    String listPage(int id, int page) {
        return base() + "list/" + id + "/" + page + ".json";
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

    // The source of a base the app's own route carries (Workerless); null: not one.
    static ListSource at(String base) {
        return validBase(base) ? new ListSource("", "", base) : null;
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
