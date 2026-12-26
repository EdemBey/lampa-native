package local.lampanative;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * What the app's own part of Alloha reads without a network: kinobox's players list, Alloha's API by the user's token (the ids
 * for the ratings) and the two routes for Lampa in LampaX Mobile. The source's own reading is in its plugin. No android.*.
 */
final class AllohaApi {
    private AllohaApi() {}

    // The players list everyone asks: api.kinobox.tv, the API onomovie.ru showed (onomovie no longer answers); the same answer.
    static final String PLAYERS = "https://api.kinobox.tv/api/players?";
    // Asked as kinobox's own page asks it (web.kino.bz/assets/index.js, class Je): ts is one random 0..9999 per session
    // (sessionId = Math.trunc(Math.random()*1e4)), and fetchWithCache keeps each answer two hours.
    static final int TS = (int) (Math.random() * 10_000);
    static final long PLAYERS_LIFE = 2 * 60 * 60_000L;
    static final TitleKept<String> KEPT = new TitleKept<>();

    static String playersUrl(String query, int ts) {
        return PLAYERS + query + "&ts=" + ts;
    }

    // The kept answer for the query, else ask (url → body, "" on a failure) and keep a good one: Alloha and Turbo share it.
    static String players(String query, TitleKept<String> kept, java.util.function.Function<String, String> ask) {
        TitleKept.Held<String> h = kept.get(query);
        if (h != null) return h.data();
        String body = ask.apply(playersUrl(query, TS));
        if (!body.isEmpty()) kept.put(query, new TitleKept.Held<>(body, null, null, false, null), PLAYERS_LIFE);
        return body;
    }    // Alloha's own API, with the user's own token (Settings → Alloha token) when kinobox has nothing.
    static final String SEARCH = "https://api.alloha.tv/";

    // The kinobox Alloha iframe carries the account token in its url (…?token_movie=…&token=…): it is the same token
    // Alloha's own API takes, so it is kept once and used for every later film. token_movie (a per-film value) is skipped.
    private static final Pattern TOKEN = Pattern.compile("[?&]token=([0-9a-f]+)");

    static String token(String playersBody) {
        Matcher m = TOKEN.matcher(playersBody);
        return m.find() ? m.group(1) : "";
    }
    // Not in the plugin (the owner's call, 2026-12-09): Alloha's mirror of its API, the same answers by the same token,
    // asked when api.alloha.tv is blocked on the user's network (a provider's or an ad filter's block by name).
    static final String MIRROR = "https://api.apbugall.org/";

    // Alloha's own API: kp= for the Kinopoisk id
    static String searchUrl(String token, String query) {
        return searchUrl(SEARCH, token, query);
    }

    static String searchUrl(String host, String token, String query) {
        String q = query.startsWith("kinopoisk=") ? "kp=" + query.substring("kinopoisk=".length()) : query;
        return host + "?token=" + Url.enc(token) + "&" + q;
    }

    // A query parameter that is wholly what it should be, else "".
    static String matched(String v, String pattern) {
        return v != null && v.matches(pattern) ? v : "";
    }

    // Alloha's own «found», «not movie» (by an id) or «not movies» (by a name); a refused token, a limit or a block page says nothing about the title (server/kp.mjs).
    static boolean answered(String body) {
        try {
            JSONObject o = new JSONObject(body);
            return "success".equals(o.optString("status")) || o.optString("error_info").matches("not movies?");
        } catch (org.json.JSONException e) {
            return false;
        }
    }

    // The Kinopoisk id in the answer to one IMDb or TMDB id (server/kp.mjs idCard); 0: none, or a film for a series (TMDB
    // numbers the two apart).
    static int idCard(String body, String type) {
        try {
            JSONObject d = new JSONObject(body).optJSONObject("data");
            return d != null && (d.optJSONObject("seasons") != null || d.optJSONArray("seasons") != null) == type.equals("tv") ? Math.max(0, d.optInt("id_kp")) : 0;
        } catch (org.json.JSONException e) {
            return 0;
        }
    }
    // The titles of a search by name (list=1) in the shape KpRatings.decide reads (alloha.mjs nameCards and the plugin's
    // filter): another IMDb id, or a film for a series, is another title of that name.
    static JSONArray names(String body, String imdb, int year, String type) {
        JSONArray out = new JSONArray();
        try {
            JSONArray data = new JSONObject(body).optJSONArray("data");
            for (int i = 0; data != null && i < data.length(); i++) {
                JSONObject c = data.optJSONObject(i);
                if (c == null || c.optInt("id_kp") <= 0) continue;
                String id = c.opt("id_imdb") instanceof String s ? s : "";
                if (!id.isEmpty() && !imdb.isEmpty() && !id.equals(imdb)) continue;
                if (id.isEmpty() && !imdb.isEmpty() && c.optInt("year") != year) continue; // does not say its own: the very year
                boolean serial = c.optString("category").matches("(?iu).*(сериал|шоу).*");
                if ((type.equals("tv") || type.equals("movie")) && serial != type.equals("tv")) continue; // an OVA is either
                out.put(new JSONObject().put("kp_id", c.optInt("id_kp")).put("imdb_id", id).put("title", c.opt("name") instanceof String s ? s : "")
                    .put("orig_title", c.opt("original_name") instanceof String s ? s : "").put("year", c.optString("year")));
            }
        } catch (org.json.JSONException e) {
            return new JSONArray();
        }
        return out;
    }
    // ---- the plugin's own-server routes (alloha.mjs), served to Lampa itself by LampaX Mobile -----------------------

    // searchQuery(): the query the plugin sent (kinopoisk=… or imdb=…) as Alloha's API takes it; "" for anything else.
    static String searchQuery(String kinopoisk, String imdb) {
        if (kinopoisk != null && kinopoisk.matches("\\d+")) return "kp=" + kinopoisk;
        return imdb != null && imdb.matches("tt\\d+") ? "imdb=" + imdb : "";
    }

    // searchAnswer(): Alloha's answer in onomovie's shape, {data: [{type: 'Alloha', iframeUrl}]}, or no players.
    static String searchAnswer(String body) {
        String iframe = "";
        try {
            JSONObject j = new JSONObject(body);
            JSONObject data = j.optJSONObject("data");
            if ("success".equals(j.optString("status")) && data != null && data.opt("iframe") instanceof String s) iframe = s;
        } catch (org.json.JSONException e) {
            // not JSON: no players
        }
        if (!iframe.startsWith("https://")) return "{\"data\":[]}";
        return "{\"data\":[{\"type\":\"Alloha\",\"iframeUrl\":" + JSONObject.quote(iframe) + "}]}";
    }

    // One player's iframe out of a players list (kinobox's shape, {data: [{type, iframeUrl}]}); "" when it names none.
    static String player(String body, String type) {
        try {
            JSONArray data = new JSONObject(body).optJSONArray("data");
            for (int i = 0; data != null && i < data.length(); i++) {
                JSONObject p = data.optJSONObject(i);
                if (p != null && type.equals(p.optString("type")) && !p.optString("iframeUrl").isEmpty()) return p.optString("iframeUrl");
            }
        } catch (org.json.JSONException e) {
            // not a list: no players
        }
        return "";
    }

    // What /search answers in LampaX Mobile: the players known, in the same shape (the plugin picks one by its type).
    static String playersAnswer(String alloha, String turbo) {
        StringBuilder b = new StringBuilder("{\"data\":[");
        if (!alloha.isEmpty()) b.append("{\"type\":\"Alloha\",\"iframeUrl\":").append(JSONObject.quote(alloha)).append('}');
        if (!turbo.isEmpty()) b.append(alloha.isEmpty() ? "" : ",").append("{\"type\":\"Turbo\",\"iframeUrl\":").append(JSONObject.quote(turbo)).append('}');
        return b.append("]}").toString();
    }
}
