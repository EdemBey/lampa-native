package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The card's Reactions, as Lampa's core does them (app.min.js reactionsGet / reactionsAdd): CUB counts five kinds a title
 * ("movie_603", "tv_1399"), read without an account; adding one is a GET with the device's uid, once a kind a title (kept
 * on the device; CUB answers an error to a second one). Tested on the Mac (ReactionsTest).
 */
final class Reactions {
    private Reactions() {}

    /** A kind: CUB's name, the core's label (reactions_<type> in English), the emoji CUB's SVG stands for. */
    record Kind(String type, String label, String emoji) {}

    // The core's order of the Select (fire, nice, think, bore, shit).
    static final List<Kind> KINDS = List.of(new Kind("fire", "Great", "🔥"), new Kind("nice", "Nice", "👍"),
        new Kind("think", "Interesting", "🤔"), new Kind("bore", "Boring", "😴"), new Kind("shit", "Bad", "💩"));

    static String key(Home.Card c) {
        return c.type() + "_" + c.id();
    }

    static String getUrl(Home.Card c) {
        return Hosts.CUB.url() + "reactions/get/" + key(c);
    }

    static String addUrl(Home.Card c, String type, String uid) {
        return Hosts.CUB.url() + "reactions/add/" + key(c) + "/" + type + "?uid=" + uid;
    }

    // {"result":[{"type":"fire","counter":1087}, …]} as one count a kind, KINDS' order (0: none yet).
    static int[] counts(String json) throws JSONException {
        int[] out = new int[KINDS.size()];
        JSONArray a = new JSONObject(json).optJSONArray("result");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject r = a.getJSONObject(i);
            for (int k = 0; k < out.length; k++) if (KINDS.get(k).type().equals(r.optString("type"))) out[k] = r.optInt("counter");
        }
        return out;
    }

    // The core's bigNumberToShort: 1087 → "1.1K", 2300000 → "2.3M".
    static String shortNumber(int n) {
        if (n >= 1_000_000) return trim(n / 1_000_000.0) + "M";
        if (n >= 1000) return trim(n / 1000.0) + "K";
        return String.valueOf(n);
    }

    private static String trim(double v) {
        String s = String.format(java.util.Locale.ROOT, "%.1f", v);
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }

    // What the device kept: "movie_603 fire,nice" lines → the kinds given to this title.
    static List<String> given(String kept, String key) {
        List<String> out = new ArrayList<>();
        for (String line : kept.split("\n")) {
            if (line.startsWith(key + " ")) for (String t : line.substring(key.length() + 1).split(",")) if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    static String with(String kept, String key, String type) {
        List<String> now = given(kept, key);
        if (!now.contains(type)) now.add(type);
        StringBuilder out = new StringBuilder();
        for (String line : kept.split("\n")) if (!line.isEmpty() && !line.startsWith(key + " ")) out.append(line).append('\n');
        return out + key + " " + String.join(",", now);
    }
}
