package local.lampanative;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Turbo (obrut.show): the balancer's iframe carries its whole PlayerJS playlist — a film's voices or a series'
 * seasons, episodes and voices, each voice a quality string like "[720]url,[auto]url" — hidden as base64 with
 * markers spliced in. obrut serves that page only to a client holding the wd_approval cookie of its "confirm you are
 * human" box, so a search without it comes back empty and says so: the box itself is the app's WebView path.
 */
final class Turbo implements Online.Provider {
    private static final String PARENT = "https://on.kinohub.vip/"; // the site kinobox's links are issued to
    private static final String UA = "Mozilla/5.0"; // until a check has been passed: then the passing browser's own
    private static final String HTML = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8";
    static final String DOMAIN_KEY = "own_domain", ID_KEY = "own_id"; // in the "turbo" preferences
    private static final String ASK = "Turbo asks to confirm you are human. Choose Pass the check.";

    // What the last passed check left (TurboApproval); kept in the app's private preferences, never logged.
    private static volatile TurboApproval.Approval approval;
    private static SharedPreferences prefs;
    private volatile String problem;
    private volatile Online.Check check;
    private static volatile Turbo instance;
    // The CDN link link() resolved, by stream link: the other qualities derive from it.
    private static final Map<String, String> EDGES = java.util.Collections.synchronizedMap(
        new java.util.LinkedHashMap<String, String>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, String> e) {
                return size() > 600;
            }
        });
    // What the plugin keeps while the page is open (turbo(): extract.embed, extract.seasons): the card's Turbo iframe and
    // each embed's whole playlist (every season, episode and voice), so a find for another episode or season asks nothing,
    // and /turbo/voiceovers re-reads the embed only when nothing is kept (the helper's lastPlaylist). TitleKept: 10 minutes,
    // 8 titles. A failed search, "nothing found" and a human check are never kept; no stream link or CDN edge is.
    private static final TitleKept<String> EMBEDS = new TitleKept<>();
    private static final TitleKept<JSONArray> LISTS = new TitleKept<>();

    private static <T> T kept(TitleKept<T> k, String key) {
        TitleKept.Held<T> h = key == null ? null : k.get(key);
        return h == null ? null : h.data();
    }

    private static <T> void keep(TitleKept<T> k, String key, T value) {
        k.put(key, new TitleKept.Held<>(value, null, null, false, null), TitleKept.LIFE);
    }

    // Reload, a picked or forgotten title: the next find asks again.
    @Override
    public void forget(Home.Card card) {
        String key = TitleKept.key(card);
        String embed = kept(EMBEDS, key);
        EMBEDS.forget(key);
        if (embed != null) LISTS.forget(embed);
    }

    static void install(Context context) {
        prefs = context.getSharedPreferences("turbo", Context.MODE_PRIVATE);
        approval = TurboApproval.decode(prefs.getString("approval", null));
        instance = new Turbo();
        Online.register(instance);
    }

    // The plugin's own fields (online_mod_turbo_domain / online_mod_turbo_id, sent to the helper's /search): kept where
    // Settings → Turbo keeps them, so the app's own search uses them too. Empty: nothing is written.
    static void setKeys(String domain, String id) {
        if (prefs == null) return;
        String d = domain == null ? "" : domain.trim();
        String i = id == null ? "" : id.trim();
        if (!d.isEmpty()) prefs.edit().putString(DOMAIN_KEY, d).apply();
        if (!i.isEmpty()) prefs.edit().putString(ID_KEY, i).apply();
    }

    static void approve(TurboApproval.Approval a) {
        approval = a;
        if (prefs != null) prefs.edit().putString("approval", TurboApproval.encode(a)).apply();
    }

    // The site asked for its check again: what we hold is dead.
    static void forget() {
        approval = null;
        if (prefs != null) prefs.edit().remove("approval").apply();
    }

    private static String ua() {
        TurboApproval.Approval a = approval;
        return a == null ? UA : a.ua();
    }

    @Override
    public String problem() {
        return problem == null ? null : Lang.t(problem); // set in English, shown in the interface language
    }

    @Override
    public Online.Check check() {
        return check;
    }

    @Override
    public String name() {
        return "Turbo";
    }

    // onomovie's search takes a kinopoisk or an imdb id, never a title: a caller with a name alone has nothing to ask.
    @Override
    public List<Online.Row> find(String title, int season, int episode) {
        return List.of();
    }

    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        List<Online.Row> rows = new ArrayList<>();
        problem = null;
        check = null;
        try {
            String key = TitleKept.key(card);
            String embed = kept(EMBEDS, key);
            if (embed == null) embed = search(film, card);
            if (embed.isEmpty()) { // kinobox named no Turbo player: a refusal or the check, never "this source has no such episode"
                problem = "No address or id";
                return rows;
            }
            JSONArray file = playlist(embed);
            if (file == null && problem == null) { // the playlist never opened (a refusal, a dead embed): not "no such episode"
                problem = "No address or id";
                return rows;
            }
            if (file != null) {
                keep(EMBEDS, key, embed);
                if (season > 0 && TurboRows.series(file)) {
                    // Lampa's episode as Turbo numbers it: the plugin places every row (watch.hashOf) with its seasons' span
                    int[] at = placed(file, card, film, season, episode);
                    if (at == null) return rows;
                    season = at[0];
                    episode = at[1];
                }
                rows.addAll(TurboRows.rows(file, embed, film.name(), season, episode));
            }
            Log.i(Main.TAG, "turbo: " + rows.size() + " rows for " + film.name());
        } catch (Exception e) {
            Log.w(Main.TAG, "turbo: find " + film.name(), e);
            rows.clear();
        }
        return rows;
    }

    // Lampa's season and episode as Turbo numbers them (turbo() of the plugin: element season choice.season + 1, episode
    // episodeNum, watch_info.span seasonSpan, placed by watch.hashOf with the card's alt); null: Turbo has no such episode.
    private static int[] placed(JSONArray file, Home.Card card, Film film, int season, int episode) {
        int[][] span = TurboRows.span(file);
        Map<Integer, List<WatchPlaceRow.Elt>> by = new java.util.LinkedHashMap<>();
        for (int i = 0; i < file.length(); i++) {
            List<WatchPlaceRow.Elt> elts = new ArrayList<>();
            JSONObject se = file.optJSONObject(i);
            JSONArray eps = se == null ? null : se.optJSONArray("folder");
            for (int j = 0; eps != null && j < eps.length(); j++) {
                WatchPlaceRow.Elt el = new WatchPlaceRow.Elt(i + 1, TurboRows.episodeNum(eps.optJSONObject(j), j));
                el.span = () -> span;
                elts.add(el);
            }
            by.put(i + 1, elts);
        }
        Workerless.Show show = Workerless.SHOWS.get(card.id());
        boolean anime = show != null && show.anime();
        WatchPlace.Alt alt = anime ? Kodik.alt(card, film) : null;
        int[] at = WatchPlaceRow.sourceOf(WatchPlaceStore.cardOf(card, film), "turbo", by, new WatchPlace.Place(season, episode), alt, anime);
        Log.i(Main.TAG, "turbo: S" + season + "E" + episode + " is " + (at == null ? "not listed" : "its S" + at[0] + "E" + at[1]));
        return at;
    }

    // turbo().search: the Kinopoisk id first (kinopoisk=), the IMDb id (imdb=) when that has no Turbo iframe or there is no kp.
    // "" when it names none.
    private static String search(Film film, Home.Card card) throws IOException {
        String imdb = film.imdb() == null ? "" : film.imdb().trim();
        int year = CdnVideoHubRows.year(card.year());
        int kp = KpId.resolve(card.type(), card.id(), film.name(), film.original(), year, imdb);
        if (kp == 0 && imdb.isEmpty()) {
            Log.w(Main.TAG, "turbo: no ids for " + film.name());
            return "";
        }
        // Settings → Turbo domain and id: the user's own obrut link by the same ids, kinobox not asked.
        SharedPreferences p = prefs;
        String own = p == null ? "" : TurboRows.ownEmbed(p.getString(DOMAIN_KEY, ""), p.getString(ID_KEY, ""), kp, imdb);
        if (TurboRows.trusted(own)) return own;
        String embed = kp > 0 ? embed("kinopoisk=" + kp) : "";
        if (embed.isEmpty() && !imdb.isEmpty()) embed = embed("imdb=" + encode(imdb));
        if (embed.isEmpty()) Log.w(Main.TAG, "turbo: no iframe for " + film.name());
        else rememberOwn(p, embed); // the fields were empty (own above was not trusted): keep this domain and id
        return embed;
    }

    // kinobox's Turbo iframe fills Settings → Turbo domain and id when they are empty, so the next find opens the user's
    // own link and does not ask kinobox again (until the domain goes stale and the fields are cleared by hand).
    private static void rememberOwn(SharedPreferences p, String embed) {
        if (p == null) return;
        String[] parts = TurboRows.ownParts(embed);
        if (parts != null) p.edit().putString(DOMAIN_KEY, parts[0]).putString(ID_KEY, parts[1]).apply();
    }

    // The obrut stream link answers with the CDN link in its Location, and takes the embed's site as its referrer:
    // the CDN's own url plays as it is.
    @Override
    public String link(Online.Row row) {
        // getStream (~17181): with voices an external player gets the helper's /turbo/stream.m3u8 and nothing is asked
        // now; the stream link is resolved when the player loads it (stream()).
        if (hasVoices(row)) return proxied(row, row.url());
        String edge = edge(row);
        if (edge != null) EDGES.put(row.url(), edge);
        return edge;
    }

    private static String proxied(Online.Row row, String u) {
        int[] at = TurboRows.place(row.size());
        return PlayProxy.turbo(u, row.page(), at == null ? -1 : at[0], at == null ? -1 : at[1]);
    }

    private String edge(Online.Row row) {
        try {
            URI target = URI.create(row.url());
            String host = TurboRows.host(target);
            if (!"https".equals(target.getScheme()) || !TurboRows.obrut(host)) {
                Log.w(Main.TAG, "turbo: not a stream url " + row.url());
                return null;
            }
            HttpURLConnection c = Net.open(row.url(), 20000);
            // The CDN's address is this answer's Location: followed here, it would lose the referrer obrut wants.
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", ua()); // no cookies here: the stream link is asked without the site's
            c.setRequestProperty("Referer", "https://" + refererHost(row) + "/");
            try {
                int code = c.getResponseCode();
                String location = c.getHeaderField("Location");
                if (code == 403) {
                    Log.w(Main.TAG, "turbo: human check needed");
                    needCheck(row.page());
                    return null;
                }
                if (code < 300 || code >= 400 || location == null) {
                    Log.w(Main.TAG, "turbo: stream HTTP " + code);
                    if (row.page() != null) LISTS.forget(row.page()); // its links may have gone stale: ask the embed again
                    return null;
                }
                String edge = TurboRows.edge(target, location);
                if (edge == null) Log.w(Main.TAG, "turbo: unexpected stream host");
                return edge;
            } finally {
                c.disconnect();
            }
        } catch (Exception e) {
            Log.w(Main.TAG, "turbo: link " + row.name(), e);
            return null;
        }
    }

    // Whether DDD gets a voice menu for the row: element.voices of the plugin (~17325, ~17181), a series episode's.
    private static boolean hasVoices(Online.Row row) {
        return TurboRows.place(row.size()) != null && PlayProxy.address() != null;
    }

    // The voice's other rows (every quality of every voice of the episode), from the playlist kept for the row's embed.
    private static List<Online.Row> episode(Online.Row row) {
        JSONArray file = kept(LISTS, row.page());
        int[] at = TurboRows.place(row.size());
        if (file == null) return null;
        return at == null ? TurboRows.rows(file, row.page(), row.title(), 0, 0)
            : TurboRows.voiceRows(TurboRows.episodeVoices(file, at[0], at[1]), row.page(), row.title(), row.size());
    }

    // The quality menu (the plugin's quality map): the voice's numbered qualities, best first, valid right after link(row).
    // With voices each is the helper-style stream link (~17189); without, derived from the resolved CDN link (~17236).
    @Override
    public List<Online.Track> qualities(Online.Row row) {
        List<Online.Row> ep = episode(row);
        String edge = EDGES.get(row.url());
        List<Online.Track> out = new ArrayList<>();
        if (ep == null) return out;
        boolean proxied = hasVoices(row);
        if (!proxied && edge == null) return out;
        List<Online.Row> mine = new ArrayList<>();
        for (Online.Row r : ep) {
            if (r.voice().equals(row.voice()) && r.quality().matches("\\d+p")) mine.add(r);
        }
        mine.sort((a, b) -> Integer.compare(Integer.parseInt(b.quality().replace("p", "")), Integer.parseInt(a.quality().replace("p", ""))));
        for (Online.Row r : mine) {
            String url = proxied ? proxied(r, r.url())
                : r.url().equals(row.url()) ? edge : TurboRows.derived(edge, Integer.parseInt(r.quality().replace("p", "")));
            if (url != null) out.add(new Online.Track(r.quality(), url));
        }
        return out;
    }

    // first.voiceoverPath of the plugin (~17325).
    @Override
    public String voiceoverPath(Online.Row row) {
        return hasVoices(row) ? "/turbo/voiceovers" : "";
    }

    /** What /turbo/voiceovers answers: the status and its JSON. */
    record Voices(int code, String body) {}

    // /turbo/voiceovers of turbo.mjs (TurboRoute asks it): the voices of the episode named by the request's own e (embed),
    // s and ep (from 0; else the episode holding the link u), the embed's playlist re-read when none is kept, so it
    // answers after the app's process was started again. 503 verify: the embed asks its human check.
    static Voices voiceovers(String u, String e, int s, int ep) throws IOException, JSONException {
        Turbo t = instance;
        JSONArray file = t == null ? null : t.playlist(e);
        if (file == null) return new Voices(503, "{\"error\":\"verify\"}");
        JSONArray voices = s >= 0 && ep >= 0 ? TurboRows.episodeVoices(file, s, ep) : TurboRows.episodeOf(file, u);
        if (voices == null || voices.length() == 0) return new Voices(404, "{\"error\":\"no episode\"}");
        List<Online.Row> rows = TurboRows.voiceRows(voices, e, "", "");
        return new Voices(200, TurboRows.voiceovers(rows, u == null ? "" : u, link -> PlayProxy.turbo(link, e, s, ep)));
    }

    // ---- the plugin's own-server routes (turbo.mjs), for Lampa in LampaX Mobile (TurboRoute asks them) --------------------

    // LampaX Mobile: opens the app's own check screen (TurboCheck) on the embed. turbo.mjs proxies obrut's checkbox page
    // into the browser instead; here the check runs in the app, which keeps the approval the same way (the owner's call).
    static volatile java.util.function.Consumer<Online.Check> checker;
    private static volatile String lastEmbed; // state.host of turbo.mjs: the site the stream links take as their referrer

    // /search: the user's own obrut link by the title's ids (Settings → Turbo domain and id, as search() opens it), "" without one.
    static String ownEmbed(int kp, String imdb) {
        SharedPreferences p = prefs;
        String own = p == null ? "" : TurboRows.ownEmbed(p.getString(DOMAIN_KEY, ""), p.getString(ID_KEY, ""), kp, imdb);
        return TurboRows.trusted(own) ? own : "";
    }

    // playlist() of turbo.mjs: the embed's playlist, null when obrut asks for its check (or names none).
    // got: [0] obrut's HTTP status of this call (0: none asked), [1] 1 when it was the check page.
    static JSONArray webPlaylist(String embed, int[] got) throws IOException {
        lastEmbed = embed;
        Turbo t = instance;
        return t == null ? null : t.playlist(embed, got);
    }

    // /turbo/verify: asked for a check, so the approval held is dead; /turbo/status waits for a new one.
    static void verify(String embed) {
        forget();
        LISTS.forget(embed);
        java.util.function.Consumer<Online.Check> c = checker;
        if (c != null) c.accept(new Online.Check(embed, PARENT));
    }

    static boolean approved() {
        return approval != null;
    }

    // resolveCdn() of turbo.mjs: obrut's stream link to the CDN link, null when it gives none.
    static String cdn(String u) {
        Turbo t = instance;
        return t == null ? null : t.edge(new Online.Row("Turbo", "", "", "", "", u, lastEmbed, Map.of()));
    }

    // /turbo/cdn/: the CDN asked as the passing browser, the page's Range passed on.
    static HttpURLConnection cdnOpen(String url, String range) throws IOException {
        HttpURLConnection c = Net.open(url, 20000);
        c.setRequestProperty("User-Agent", ua());
        if (range != null && !range.isEmpty()) c.setRequestProperty("Range", range);
        return c;
    }

    // /turbo/stream.m3u8 of turbo.mjs: obrut's stream link to the CDN link, its playlist with absolute URIs; null when it fails.
    static String stream(String u, String embed) throws IOException {
        Turbo t = instance;
        String edge = t == null ? null : t.edge(new Online.Row("Turbo", "", "", "", "", u, embed, Map.of()));
        if (edge == null) return null;
        Net.Answer a = get(edge, null);
        return a.code() < 300 && a.body().contains("#EXTM3U") ? TurboRows.absolute(a.body(), edge) : null;
    }

    // The CDN takes the user agent of the browser that passed the check on the playlist and its segments, nothing else.
    @Override
    public Map<String, String> headers(Online.Row row) {
        return Map.of("User-Agent", ua());
    }

    // The check is asked for again: the old approval goes, and the sources page offers the check on this page.
    private void needCheck(String embed) {
        forget();
        if (embed != null) LISTS.forget(embed); // after the check the playlist is asked again
        problem = ASK;
        check = embed != null && TurboRows.trusted(embed) ? new Online.Check(embed, PARENT) : null;
    }

    // The balancer list for the id query (kinopoisk=… or imdb=…): the first Turbo iframe, "" when it names none.
    // The players list the plugin asks (kinobox, as Alloha asks it), one Turbo iframe per film or series.
    private static String embed(String query) {
        String body = Alloha.players(query);
        if (body.isEmpty()) return "";
        JSONArray data;
        try {
            data = new JSONObject(body).optJSONArray("data");
        } catch (JSONException e) {
            Log.w(Main.TAG, "turbo: players json", e);
            return "";
        }
        for (int i = 0; data != null && i < data.length(); i++) {
            JSONObject p = data.optJSONObject(i);
            if (p == null || !"Turbo".equals(p.optString("type"))) continue;
            String url = p.optString("iframeUrl").trim();
            if (!url.isEmpty()) return url;
        }
        return "";
    }

    // The embed page's playlist, null when obrut asks for its human check instead (or names no playlist).
    private JSONArray playlist(String embed) throws IOException {
        return playlist(embed, new int[2]);
    }

    private JSONArray playlist(String embed, int[] got) throws IOException {
        if (!TurboRows.trusted(embed)) {
            Log.w(Main.TAG, "turbo: not an obrut url " + embed);
            return null;
        }
        JSONArray have = kept(LISTS, embed);
        if (have != null) return have;
        Net.Answer a = get(embed, PARENT);
        String html = a.body();
        got[0] = a.code();
        if (TurboApproval.isCheck(html)) {
            got[1] = 1;
            Log.w(Main.TAG, "turbo: human check needed");
            needCheck(embed);
            return null;
        }
        JSONObject cfg = TurboRows.decode(html);
        JSONArray file = cfg == null ? null : cfg.optJSONArray("file");
        if (file == null) {
            Log.w(Main.TAG, "turbo: no playlist HTTP " + a.code());
            return null;
        }
        keep(LISTS, embed, file);
        return file;
    }

    private static Net.Answer get(String url, String referer) throws IOException {
        HttpURLConnection c = Net.open(url, 20000);
        c.setRequestProperty("User-Agent", ua());
        c.setRequestProperty("Accept", HTML);
        // The approval's cookies go to the host they were earned on, nowhere else (not onomovie's list, not the CDN).
        String cookies = TurboApproval.cookiesFor(approval, TurboRows.host(URI.create(url)));
        if (cookies != null) {
            c.setRequestProperty("Cookie", cookies);
            c.setInstanceFollowRedirects(false); // a redirect would carry the cookie to another host
        }
        if (referer != null) c.setRequestProperty("Referer", referer);
        return Net.send(c, null, null);
    }

    // The embed's own host (the site obrut approved), else the stream's without its "cdn-" prefix.
    private static String refererHost(Online.Row row) {
        try {
            String h = TurboRows.host(URI.create(row.page() == null ? "" : row.page()));
            if (TurboRows.obrut(h)) return h;
        } catch (IllegalArgumentException e) {
            // no page: the stream's own host answers for it
        }
        try {
            return TurboRows.host(URI.create(row.url())).replaceFirst("^cdn-", "");
        } catch (IllegalArgumentException e) {
            return "";
        }
    }


    private static String encode(String s) {
        return Url.enc(s).replace("+", "%20");
    }
}
