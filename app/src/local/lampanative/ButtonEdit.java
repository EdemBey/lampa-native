package local.lampanative;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.json.JSONArray;

/** The film page's button editor, its pure part: the order kept (Lampa's menu editor, interaction/menu/editor.js). */
final class ButtonEdit {
    private ButtonEdit() {}

    // order(): the remembered names first, in their order; names never seen after them, as the page has them.
    static List<Integer> order(List<String> names, List<String> sort) {
        List<Integer> at = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) at.add(i);
        at.sort(Comparator.comparingInt(i -> {
            int k = sort.indexOf(names.get(i));
            return k < 0 ? Integer.MAX_VALUE : k;
        }));
        return at;
    }

    // save(): the page's new order into the remembered one. A page shows only some of the buttons (no trailer, not
    // signed in), so its names take, in their new order, the places they held; the others stay where they were.
    static List<String> merge(List<String> sort, List<String> page) {
        List<String> out = new ArrayList<>(sort);
        for (String n : page) if (!out.contains(n)) out.add(n);
        int next = 0;
        for (int i = 0; i < out.size(); i++) if (page.contains(out.get(i))) out.set(i, page.get(next++));
        return out;
    }

    static final int SMALL = 0, FOCUS = 1, FULL = 2; // a button's name: never, under the focus, always

    // A button's size among those kept ({"Trailer":2}), its own when the viewer never set it.
    static int size(String json, String name, int own) {
        try {
            return new org.json.JSONObject(json).optInt(name, own);
        } catch (org.json.JSONException e) {
            return own;
        }
    }

    // The next size kept for it: always, under the focus, never, and round again.
    static String resized(String json, String name, int own) {
        org.json.JSONObject o;
        try {
            o = new org.json.JSONObject(json);
        } catch (org.json.JSONException e) {
            o = new org.json.JSONObject();
        }
        try {
            return o.put(name, (size(json, name, own) + 2) % 3).toString();
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static List<String> list(String json) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (org.json.JSONException e) {
            out.clear(); // nothing kept yet
        }
        return out;
    }

    static String json(List<String> names) {
        return new JSONArray(names).toString();
    }
}
