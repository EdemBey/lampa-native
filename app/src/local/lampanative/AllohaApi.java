package local.lampanative;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** The answers of alloha.mjs's HTTP layer that are decided without a network: what it reads of bnsi, and the route bodies. No android.*. */
final class AllohaApi {
    private AllohaApi() {}

    private static final Pattern IFRAME_HOST = Pattern.compile("(.+\\.)?(stravers\\.live|standoffyc\\.com)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUBTITLE_HOST = Pattern.compile("(.+\\.)?userplay\\.live", Pattern.CASE_INSENSITIVE);

    // A public host name: no address of the device or its network (127.0.0.1, localhost).
    private static final Pattern PUBLIC_HOST = Pattern.compile("([a-z0-9-]+\\.)+[a-z]{2,}");
    // The hosts the search's own answers named: Alloha moves (standoffyc.com in December 2026), and an app that knew only
    // the domains above refused every link until its next release. Exact hosts, kept across starts by Alloha.trust.
    static final java.util.Set<String> NAMED_HOSTS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    // Adds the host of a player page that Alloha's API or kinobox named; true when it is new.
    static boolean trust(String page) {
        Web.Url x = page == null ? null : Web.parse(page);
        return x != null && x.scheme().equals("https") && x.port().isEmpty() && !isAllowedIframe(page)
            && PUBLIC_HOST.matcher(x.host()).matches() && NAMED_HOSTS.add(x.host());
    }

    // isAllowedIframe(): https on Alloha's own domains, or on a host its search named.
    static boolean isAllowedIframe(String u) {
        Web.Url x = u == null ? null : Web.parse(u);
        return x != null && x.scheme().equals("https") && (IFRAME_HOST.matcher(x.host()).matches() || NAMED_HOSTS.contains(x.host()));
    }

    // The /sub.vtt rule: only Alloha's CDN (https, no port, userplay.live), since the helper must not fetch arbitrary hosts.
    static boolean isSubtitleHost(String u) {
        Web.Url x = u == null ? null : Web.parse(u);
        return x != null && x.scheme().equals("https") && x.port().isEmpty() && SUBTITLE_HOST.matcher(x.host()).matches();
    }

    // The plugin's filter (alloha, l.16245): a serial's seasons, their episodes and each episode's voices (translation ids) as
    // the player page's fileList.all lists them (all[season][episode]["t<id>"]), ascending. A season comes as an object
    // keyed by episode, or as an array (PHP's 0..n keys) whose index is the episode. Empty for a film or a page without it.
    static Map<Integer, Map<Integer, java.util.Set<Integer>>> seasons(JSONObject fileList) {
        Map<Integer, Map<Integer, java.util.Set<Integer>>> out = new java.util.TreeMap<>();
        JSONObject all = fileList == null || !"serial".equals(fileList.optString("type")) ? null : fileList.optJSONObject("all");
        for (java.util.Iterator<String> s = all == null ? java.util.Collections.emptyIterator() : all.keys(); s.hasNext(); ) {
            String sk = s.next();
            if (!sk.matches("\\d+")) continue;
            Map<Integer, java.util.Set<Integer>> eps = new java.util.TreeMap<>();
            for (Map.Entry<String, JSONObject> e : children(all, sk).entrySet()) {
                if (e.getKey().matches("\\d+")) episode(eps, Integer.parseInt(e.getKey()), e.getValue());
            }
            if (!eps.isEmpty()) out.put(Integer.parseInt(sk), eps);
        }
        return out;
    }

    // o[key]'s own objects by key: PHP writes keys 0..n (a season with an episode 0) as an array, whose index is the key.
    private static Map<String, JSONObject> children(JSONObject o, String key) {
        Map<String, JSONObject> out = new LinkedHashMap<>();
        JSONObject byKey = o.optJSONObject(key);
        JSONArray byIndex = o.optJSONArray(key);
        for (java.util.Iterator<String> k = byKey == null ? java.util.Collections.emptyIterator() : byKey.keys(); k.hasNext(); ) {
            String name = k.next();
            out.put(name, byKey.optJSONObject(name));
        }
        for (int i = 0; byIndex != null && i < byIndex.length(); i++) out.put(String.valueOf(i), byIndex.optJSONObject(i));
        return out;
    }

    // The uhd marks of fileList.all by episodeKey: serial all[season][episode][voice id], film all[type][voice name][quality],
    // each a media with id_translation and the mark. src: the page the list was read from.
    static Map<String, Boolean> uhdMarks(JSONObject fileList, String src) {
        Map<String, Boolean> out = new LinkedHashMap<>();
        JSONObject all = fileList.optJSONObject("all");
        boolean serial = "serial".equals(fileList.optString("type"));
        String base = src.replaceAll("&(translation|season|episode|audio)=[^&]*", "");
        for (java.util.Iterator<String> a = all == null ? java.util.Collections.emptyIterator() : all.keys(); a.hasNext(); ) {
            String top = a.next();
            for (Map.Entry<String, JSONObject> b : children(all, top).entrySet()) {
                JSONObject leaf = b.getValue();
                if (leaf == null) continue;
                for (java.util.Iterator<String> c = leaf.keys(); c.hasNext(); ) {
                    JSONObject media = leaf.optJSONObject(c.next());
                    if (media == null) continue;
                    Object mark = media.opt("uhd");
                    boolean uhd = truthy(mark) && !"0".equals(mark) && !"false".equals(mark);
                    String key = AllohaSign.episodeKey(base + "&translation=" + media.optString("id_translation")
                        + (serial ? "&season=" + top + "&episode=" + b.getKey() : ""));
                    out.put(key, uhd || Boolean.TRUE.equals(out.get(key)));
                }
            }
        }
        return out;
    }

    private static void episode(Map<Integer, java.util.Set<Integer>> eps, int n, JSONObject voices) {
        java.util.Set<Integer> ids = new java.util.TreeSet<>();
        for (java.util.Iterator<String> v = voices == null ? java.util.Collections.emptyIterator() : voices.keys(); v.hasNext(); ) {
            String vk = v.next();
            if (vk.matches("t\\d+")) ids.add(Integer.parseInt(vk.substring(1)));
        }
        if (!ids.isEmpty()) eps.put(n, ids);
    }

    // online_mod.js alloha filtred(): (media.uhd ? '360p ~ 2160p' : …) + ' / ' + media.quality. A voice the player page's list
    // marks uhd says 2160p before it plays; one without the mark keeps the list's own quality text.
    static String listQuality(String quality, boolean uhd) {
        String q = quality == null ? "" : quality;
        return uhd ? "360p ~ 2160p" + (q.isEmpty() ? "" : " / " + q) : q;
    }

    // The translations whose page's translation id is among voices; one without an id stays (nothing to tell it by).
    static List<String[]> voicedIn(List<String[]> found, java.util.Set<Integer> voices) {
        List<String[]> out = new ArrayList<>();
        for (String[] t : found) {
            String id = AllohaSign.param(t[2], "translation");
            if (!id.matches("\\d+") || voices.contains(Integer.parseInt(id))) out.add(t);
        }
        return out;
    }

    private static boolean truthy(Object v) {
        if (v == null || v == JSONObject.NULL) return false;
        if (v instanceof String s) return !s.isEmpty();
        if (v instanceof Number n) return n.doubleValue() != 0;
        if (v instanceof Boolean b) return b;
        return true;
    }

    // bnsi.hlsSource as resolveInfo() of alloha.mjs reads it: the first link of each quality, and only tracks that have one.
    static List<AllohaSign.Source> sources(JSONArray hlsSource) {
        List<AllohaSign.Source> out = new ArrayList<>();
        Map<String, Integer> seen = new java.util.HashMap<>(); // Alloha's own labels, how many times each came
        for (int i = 0; hlsSource != null && i < hlsSource.length(); i++) {
            JSONObject x = hlsSource.optJSONObject(i);
            if (x == null) continue;
            Map<String, String> qualities = new LinkedHashMap<>();
            JSONObject q = x.optJSONObject("quality");
            List<String> labels = new ArrayList<>();
            for (java.util.Iterator<String> it = q == null ? java.util.Collections.emptyIterator() : q.keys(); it.hasNext(); ) {
                labels.add(it.next());
            }
            for (String label : labels) {
                String link = "";
                for (String part : String.valueOf(q.opt(label)).split(" or ", -1)) {
                    if (!part.isEmpty()) {
                        link = part;
                        break;
                    }
                }
                if (!link.isEmpty()) qualities.put(label, link);
            }
            if (qualities.isEmpty()) continue;
            String label = truthy(x.opt("label")) ? String.valueOf(x.opt("label")) : null;
            // Two tracks of one name (Goliath S3: "TVShows" English and Russian) would always pick the first: the later
            // ones get " 2", " 3" as Alloha numbers its own; bare() still matches them to the name in another episode.
            // shortcut: the first keeps the plain name because the socket reports the default's label; a default that
            // is not the first of its name would be reported numbered, fix if Alloha refuses that.
            int n = label == null ? 1 : seen.merge(label, 1, Integer::sum);
            if (n > 1) label = label + " " + n;
            Object id = x.opt("audioId");
            out.add(new AllohaSign.Source(label, id == null || id == JSONObject.NULL ? null : String.valueOf(id),
                truthy(x.opt("default")), qualities));
        }
        return out;
    }

    // bnsi.tracks: the subtitle tracks that have a link and a label.
    static List<AllohaSign.Subtitle> subtitles(JSONArray tracks) {
        List<AllohaSign.Subtitle> out = new ArrayList<>();
        for (int i = 0; tracks != null && i < tracks.length(); i++) {
            JSONObject x = tracks.optJSONObject(i);
            if (x == null || !truthy(x.opt("src")) || !truthy(x.opt("label"))) continue;
            out.add(new AllohaSign.Subtitle(String.valueOf(x.opt("label")), truthy(x.opt("default")), String.valueOf(x.opt("src"))));
        }
        return out;
    }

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
    }
    // Alloha's own API, with the user's own token (Settings → Alloha token) when kinobox has nothing.
    static final String SEARCH = "https://api.alloha.tv/";

    // The search's query as the plugin's alloha search asks it: the Kinopoisk id, else the IMDb id; "" with neither.
    static String query(int kp, String imdb) {
        return kp > 0 ? "kinopoisk=" + kp : imdb == null || imdb.isEmpty() ? "" : "imdb=" + Url.enc(imdb);
    }

    // The second ask: only after a Kinopoisk answer with no player, and only when an IMDb id (not the same number) exists.
    // The kinobox Alloha iframe carries the account token in its url (…?token_movie=…&token=48ac…): it is the same token
    // Alloha's own API takes, so it is kept once and used for every later film. token_movie (a per-film value) is skipped.
    private static final Pattern TOKEN = Pattern.compile("[?&]token=([0-9a-f]+)");

    static String token(String playersBody) {
        Matcher m = TOKEN.matcher(playersBody);
        return m.find() ? m.group(1) : "";
    }

    static String again(int kp, String imdb) {
        return kp > 0 && imdb != null && !imdb.isEmpty() && !imdb.equals(String.valueOf(kp)) ? "imdb=" + Url.enc(imdb) : "";
    }

    // The players list's Alloha voices: {name, quality, player page} each; none when it has no Alloha player, or isn't the JSON.
    static List<String[]> listed(String body) {
        List<String[]> out = new ArrayList<>();
        try {
            JSONArray data = new JSONObject(body).optJSONArray("data");
            for (int i = 0; data != null && i < data.length(); i++) {
                JSONObject player = data.optJSONObject(i);
                if (player == null || !"Alloha".equals(player.optString("type"))) continue;
                JSONArray ts = player.optJSONArray("translations");
                for (int j = 0; ts != null && j < ts.length(); j++) {
                    JSONObject t = ts.optJSONObject(j);
                    String page = t == null ? "" : t.optString("iframeUrl");
                    if (page.startsWith("http")) out.add(new String[] {t.optString("name"), t.optString("quality"), page});
                }
            }
        } catch (org.json.JSONException e) {
            // an answer that isn't the JSON ("Offline") is nothing
        }
        return out;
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

    // The Kinopoisk id an OVA is asked by: its own, else the one found by its title; 0: none. YummyAnime files some specials under their
    // show's id (Mashle's "Mysterious Letter": 5332447), and Alloha answers that with the show, whose first episode played instead.
    static int ovaKp(int own, int show, java.util.function.IntSupplier byTitle) {
        int kp = own > 0 && own != show ? own : byTitle.getAsInt();
        return kp == show ? 0 : kp;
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

    // Alloha's own answer: data.translation_iframe, {name, quality, player page} each, in its order; none on an error or junk.
    static List<String[]> translations(String body) {
        List<String[]> out = new ArrayList<>();
        try {
            JSONObject j = new JSONObject(body);
            JSONObject data = "success".equals(j.optString("status")) ? j.optJSONObject("data") : null;
            JSONObject ts = data == null ? null : data.optJSONObject("translation_iframe");
            for (java.util.Iterator<String> it = ts == null ? java.util.Collections.emptyIterator() : ts.keys(); it.hasNext(); ) {
                JSONObject t = ts.optJSONObject(it.next());
                String page = t == null ? "" : t.optString("iframe");
                if (page.startsWith("http")) out.add(new String[] {t.optString("name"), t.optString("quality"), page});
            }
        } catch (org.json.JSONException e) {
            // an answer that isn't the JSON is nothing
        }
        return out;
    }

    // ---- the plugin's own-server routes (alloha.mjs), served to Lampa itself by LampaX Mobile -----------------------

    static final List<String> QUALITIES = List.of("360", "480", "720", "1080", "1440", "2160"); // alloha-sign.mjs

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

    // /qualities: each label as this server's /play.m3u8, in QUALITIES' order (written by hand: the order is the answer's).
    static String qualitiesAnswer(String base, String src, List<String> labels) {
        StringBuilder b = new StringBuilder("{");
        for (String label : labels) {
            if (b.length() > 1) b.append(',');
            b.append(JSONObject.quote(label + "p")).append(':')
                .append(JSONObject.quote(base + "/play.m3u8?q=" + label + "&url=" + Url.enc(src)));
        }
        return b.append('}').toString();
    }

    // /qualities?real=1: the labels the chosen track really has.
    static List<String> real(Map<String, String> qualities) {
        List<String> out = new ArrayList<>();
        for (String label : QUALITIES) if (qualities.containsKey(label)) out.add(label);
        return out;
    }

    // /audios: info.sources as {label, audioId, default}.
    static String audiosAnswer(List<AllohaSign.Source> sources) {
        StringBuilder b = new StringBuilder("[");
        for (AllohaSign.Source x : sources) {
            if (b.length() > 1) b.append(',');
            b.append("{\"label\":").append(JSONObject.quote(x.label())).append(",\"audioId\":")
                .append(JSONObject.quote(x.audioId())).append(",\"default\":").append(x.isDefault()).append('}');
        }
        return b.append(']').toString();
    }

    // /subs: info.subtitles as {label, default}.
    static String subsAnswer(List<AllohaSign.Subtitle> subtitles) {
        StringBuilder b = new StringBuilder("[");
        for (AllohaSign.Subtitle x : subtitles) {
            if (b.length() > 1) b.append(',');
            b.append("{\"label\":").append(JSONObject.quote(x.label())).append(",\"default\":").append(x.isDefault()).append('}');
        }
        return b.append(']').toString();
    }
}
