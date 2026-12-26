package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * English Collections (the owner's ask, 2026-12-09: CUB's are Russian only): Trakt's 100 most popular public lists,
 * rebuilt daily by the owner's EdemBey/lampax-collections (its Action holds the Trakt Client ID; the app holds none)
 * and read here as static files from its GitHub Pages. No android.* here.
 */
final class TraktRows {
    private TraktRows() {}

    static final String BASE = "https://edembey.github.io/lampax-collections/";

    // The lists, in CUB's collections/list shape (MenuLists.collections reads it); past the last page an empty one.
    static String collections(int page) {
        return BASE + "collections/" + page + ".json";
    }

    static String listPage(int id, int page) {
        return BASE + "list/" + id + "/" + page + ".json";
    }

    // A list page's films and series as TMDB paths ("movie/278", "tv/1396").
    static List<String> items(String json) throws JSONException {
        JSONArray a = new JSONObject(json).optJSONArray("items");
        List<String> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            String p = a.optString(i);
            if (out.size() < ListSource.MAX_ITEMS && p.matches("(movie|tv)/[0-9]+")) out.add(p);
        }
        return out;
    }

    static int pages(String json) throws JSONException {
        return Math.min(500, Math.max(1, new JSONObject(json).optInt("total_pages", 1)));
    }

    // Workerless's /trakt/collection/<id>?page=N -> [id, page]; 0s when it is not one.
    static int[] route(String path, String page) {
        String id = path.startsWith("/trakt/collection/") ? path.substring("/trakt/collection/".length()) : "";
        return new int[] {id.matches("[0-9]{1,9}") ? Integer.parseInt(id) : 0, page.matches("[0-9]{1,4}") ? Integer.parseInt(page) : 0};
    }
}
