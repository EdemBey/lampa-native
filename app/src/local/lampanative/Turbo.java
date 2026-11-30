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
    // onomovie's balancer list: the same API the plugin asks, one Turbo iframe per film or series.
    private static final String API = "https://onomovie.ru/api/players?";
    private static final String PARENT = "https://onomovie.ru/";
    private static final String UA = "Mozilla/5.0"; // until a check has been passed: then the passing browser's own
    private static final String HTML = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8";
    private static final String ASK = "Turbo asks to confirm you are human. Choose Pass the check.";

    // What the last passed check left (TurboApproval); kept in the app's private preferences, never logged.
    private static volatile TurboApproval.Approval approval;
    private static SharedPreferences prefs;
    private volatile String problem;
    private volatile Online.Check check;

    static void install(Context context) {
        prefs = context.getSharedPreferences("turbo", Context.MODE_PRIVATE);
        approval = TurboApproval.decode(prefs.getString("approval", null));
        Online.register(new Turbo());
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
        return problem;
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
            String imdb = film.imdb() == null ? "" : film.imdb().trim();
            int year = CdnVideoHubRows.year(card.year());
            // turbo().search: the Kinopoisk id first (kinopoisk=), the IMDb id (imdb=) when that has no Turbo iframe or there is no kp
            int kp = KpId.resolve(card.type(), card.id(), film.name(), film.original(), year, imdb);
            if (kp == 0 && imdb.isEmpty()) {
                Log.w(Main.TAG, "turbo: no ids for " + film.name());
                return rows;
            }
            String embed = kp > 0 ? embed("kinopoisk=" + kp) : "";
            if (embed.isEmpty() && !imdb.isEmpty()) embed = embed("imdb=" + encode(imdb));
            if (embed.isEmpty()) {
                Log.w(Main.TAG, "turbo: no iframe for " + film.name());
                return rows;
            }
            JSONArray file = playlist(embed);
            if (file != null) rows.addAll(TurboRows.rows(file, embed, film.name(), season, episode));
            Log.i(Main.TAG, "turbo: " + rows.size() + " rows for " + film.name());
        } catch (Exception e) {
            Log.w(Main.TAG, "turbo: find " + film.name(), e);
            rows.clear();
        }
        return rows;
    }

    // The obrut stream link answers with the CDN link in its Location, and takes the embed's site as its referrer:
    // the CDN's own url plays as it is.
    @Override
    public String link(Online.Row row) {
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

    // The CDN takes the user agent of the browser that passed the check on the playlist and its segments, nothing else.
    @Override
    public Map<String, String> headers(Online.Row row) {
        return Map.of("User-Agent", ua());
    }

    // The check is asked for again: the old approval goes, and the sources page offers the check on this page.
    private void needCheck(String embed) {
        forget();
        problem = ASK;
        check = embed != null && TurboRows.trusted(embed) ? new Online.Check(embed, PARENT) : null;
    }

    // The balancer list for the id query (kinopoisk=… or imdb=…): the first Turbo iframe, "" when it names none.
    private static String embed(String query) throws IOException {
        Net.Answer a = get(API + query, null);
        if (a.code() >= 400) {
            Log.w(Main.TAG, "turbo: players HTTP " + a.code());
            return "";
        }
        JSONArray data;
        try {
            data = new JSONObject(a.body()).optJSONArray("data");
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
        if (!TurboRows.trusted(embed)) {
            Log.w(Main.TAG, "turbo: not an obrut url " + embed);
            return null;
        }
        Net.Answer a = get(embed, PARENT);
        String html = a.body();
        if (TurboApproval.isCheck(html)) {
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
