package local.lampanative;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;

/**
 * FanCDN, the plugin's balancer on the FanSerials site: its search form names the title's page, the page's player
 * iframe gives film.php, whose JSON lists the voices, seasons and episodes with their files. A row is a voice of an
 * episode (or a film item); link() reads the file for its qualities. The site's cookie is the user's own (no cookie:
 * the plugin says the site wants a sign-in when the search finds nothing). The plugin sends Origin, Referer and a
 * Chrome user agent on Android, which the app counts as.
 */
final class FanCdn implements Online.Provider {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static volatile String problem;
    private static volatile Filmix.Store prefs; // fancdn_cookie (online_mod_fancdn_cookie), fancdn_token; set by Main
    private record Kept(List<Online.Track> qualities, List<Online.Track> subtitles) {}
    // Each asked file's qualities and subtitles (by the row's file), for the player's menu.
    private static final Map<String, Kept> KEPT = new ConcurrentHashMap<>();
    // What the plugin keeps after its search: the player's list, or the candidates left; a find for another season or
    // episode only filters it and asks nothing.
    private static final TitleKept<JSONArray> HELD = new TitleKept<>();
    private static final ThreadLocal<JSONArray> LAST = new ThreadLocal<>(); // the list the last 5-argument find on this thread ended with

    // Once at start, with the app's settings (FilmixPrefs wraps them); without it there is no cookie.
    static void install(Filmix.Store settings) {
        prefs = settings;
    }

    private static String hex() {
        byte[] b = new byte[16];
        RANDOM.nextBytes(b);
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x));
        return s.toString();
    }

    @Override
    public String name() {
        return FanCdnRows.NAME;
    }

    // The plugin searches by the card's titles and year, not by a name alone.
    @Override
    public List<Online.Row> find(String title, int season, int episode) {
        return List.of();
    }

    @Override
    public void forget(Home.Card card) {
        HELD.forget(TitleKept.key(card));
    }

    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        String key = TitleKept.key(card);
        TitleKept.Held<JSONArray> h = HELD.take(key, this);
        if (h != null) {
            problem = h.problem();
            return FanCdnRows.rows(h.data(), season, episode, film.name(), film.name());
        }
        LAST.remove();
        List<Online.Row> rows = Online.replay(this, film, card, season, episode);
        HELD.keep(key, this, LAST.get(), problem);
        return rows;
    }

    // pick: a card chosen from the list the search left (its page); null: search for it.
    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode, Online.Candidate pick) {
        problem = null;
        Online.leave(name(), null);
        LAST.remove();
        Filmix.Store p = prefs;
        String saved = p == null ? null : p.get("fancdn_cookie");
        boolean auth = saved == null || saved.isEmpty(); // authorization_required
        String cookie = FanCdnRows.cookie(saved, hex());
        try {
            String link;
            if (pick != null) {
                link = (String) pick.data();
            } else {
                SearchTitles.Titles t = SearchTitles.of(card.type(), card.id(), film.name(), film.original());
                Net.Answer a = ask(FanCdnRows.searchUrl(), FanCdnRows.searchBody(t.shown()), headers(FanCdnRows.ref(), cookie));
                if (a.code() >= 400) throw new IOException("HTTP " + a.code());
                List<FanCdnRows.Card> cards = FanCdnRows.cards(a.body());
                if (cards.isEmpty()) {
                    if (auth) problem = FanCdnRows.AUTH;
                    return new ArrayList<>();
                }
                FanCdnRows.Card hit = FanCdnRows.pick(cards, t.originals(), t.shown(), CdnVideoHubRows.year(card.year()));
                if (hit == null) {
                    Online.leave(name(), new Online.Similars(FanCdnRows.candidates(cards), null)); // component.similars(items)
                    return new ArrayList<>();
                }
                link = hit.link();
            }
            // getPage()
            Net.Answer page = ask(FanSerialsRows.fix(link, FanCdnRows.ref()), null, headers(FanCdnRows.ref(), cookie));
            if (page.code() >= 400) throw new IOException("HTTP " + page.code());
            FanCdnRows.Player player = FanCdnRows.player(page.body());
            if (player == null) {
                if (auth) problem = FanCdnRows.AUTH;
                return new ArrayList<>();
            }
            String token = FanCdnRows.token(player);
            if (!token.isEmpty() && p != null) p.put("fancdn_token", token);
            // line 9535: the player's request carries no cookie (the plugin puts it on the page's headers by mistake)
            Net.Answer json = ask(FanCdnRows.playerUrl(player), null, headers(FanSerialsRows.fix(player.src(), FanCdnRows.ref()), null));
            if (json.code() >= 400) throw new IOException("HTTP " + json.code());
            JSONArray list = FanCdnRows.list(json.body());
            LAST.set(list);
            return FanCdnRows.rows(list, season, episode, film.name(), film.name());
        } catch (IOException e) {
            problem = FanCdnRows.DOWN;
            return new ArrayList<>();
        } finally {
            if (pick != null) HELD.keepPicked(TitleKept.key(card), LAST.get(), problem);
        }
    }

    private record Page(String body, List<String> cookies) {}

    // One request of the fill-cookie login: no redirect followed (the cookies of a 302 are the answer), the site's own headers.
    private static Page page(String post, String cookie) throws IOException {
        HttpURLConnection c = Net.open(FanCdnRows.host() + "/", 8000);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent", FanCdnRows.UA);
        if (cookie != null) c.setRequestProperty("Cookie", cookie);
        try {
            if (post != null) {
                byte[] b = post.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setRequestMethod("POST");
                c.setFixedLengthStreamingMode(b.length);
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                try (java.io.OutputStream out = c.getOutputStream()) {
                    out.write(b);
                }
            }
            int code = c.getResponseCode();
            List<String> cookies = new ArrayList<>();
            c.getHeaderFields().forEach((k, v) -> {
                if ("Set-Cookie".equalsIgnoreCase(k)) cookies.addAll(v);
            });
            try (java.io.InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream()) {
                return new Page(in == null ? "" : new String(Body.read(in, -1), StandardCharsets.UTF_8), cookies);
            }
        } finally {
            c.disconnect();
        }
    }

    // Settings → Fill cookie for FanSerials (fancdnFillCookie): the login, then the front page with the cookie it gave; the
    // cookie goes to fancdn_cookie. Off the UI thread. null: done, else why not. The password is not kept.
    static String fillCookie(String login, String password) {
        Filmix.Store p = prefs;
        Map<String, String> values = new java.util.LinkedHashMap<>();
        String sid;
        try {
            Page a = page(FanCdnRows.loginForm(login, password), null);
            String error = FanCdnRows.formError(a.body());
            if (error != null) return error;
            FanCdnRows.keepCookies(values, a.cookies());
            sid = values.get("PHPSESSID");
            String cookie = FanCdnRows.cookieText(values, false);
            if (cookie.isEmpty()) return Lang.t("The site gave no cookie");
            if (p != null) p.put("fancdn_cookie", cookie);
            values.remove("PHPSESSID");
            Page b = page(null, "PHPSESSID=" + (sid == null || sid.isEmpty() ? hex() : sid) + "; " + cookie);
            error = FanCdnRows.formError(b.body());
            if (error != null) return error;
            FanCdnRows.keepCookies(values, b.cookies());
            String plain = FanCdnRows.cookieText(values, true);
            if (!plain.isEmpty() && p != null) p.put("fancdn_cookie", plain);
        } catch (IOException e) { // the second request failing is still a success, as in the plugin
            return values.isEmpty() ? Lang.t("FanCDN doesn't answer") : null;
        }
        return null;
    }

    private static Map<String, String> headers(String referer, String cookie) {
        Map<String, String> h = new java.util.LinkedHashMap<>();
        h.put("Origin", FanCdnRows.host());
        h.put("Referer", referer);
        h.put("User-Agent", FanCdnRows.UA);
        if (cookie != null) h.put("Cookie", cookie);
        return h;
    }

    private static Net.Answer ask(String url, String post, Map<String, String> headers) throws IOException {
        HttpURLConnection c = Net.open(url, 10000);
        headers.forEach(c::setRequestProperty);
        return Net.send(c, post == null ? null : post.getBytes(StandardCharsets.UTF_8), "application/x-www-form-urlencoded; charset=UTF-8");
    }

    @Override
    public String problem() {
        return problem == null ? null : Lang.t(problem); // set in English, shown in the interface language
    }

    @Override
    public List<Online.Track> qualities(Online.Row row) {
        Kept k = KEPT.get(row.url());
        return k == null ? List.of() : k.qualities();
    }

    @Override
    public List<Online.Track> subtitles(Online.Row row) {
        Kept k = KEPT.get(row.url());
        return k == null ? List.of() : k.subtitles();
    }

    // getStream(): a playlist text lists the qualities, an HLS file is read for its variants, any other file plays as it is.
    @Override
    public String link(Online.Row row) {
        problem = null;
        String url = row.url();
        List<FanCdnRows.Quality> items = null;
        String base = "";
        if (url.startsWith("[")) {
            items = FanCdnRows.playlistItems(url);
        } else {
            url = FanCdnRows.protocol(url);
            if (url.endsWith(".m3u8")) {
                String file = FanCdnRows.cut(url), hls = FanCdnRows.hls(file);
                base = hls;
                try {
                    items = FanCdnRows.m3uItems(get(hls), hls);
                } catch (IOException e) {
                    if (file.equals(hls)) return fail();
                    base = file;
                    try {
                        items = FanCdnRows.m3uItems(get(file), file);
                    } catch (IOException e2) {
                        return fail();
                    }
                }
            } else if (!url.isEmpty()) {
                KEPT.put(row.url(), new Kept(List.of(), FanCdnRows.subtitles(row.page(), url)));
                return url;
            } else {
                return fail();
            }
        }
        if (items.isEmpty()) return fail(); // parseStream: no file
        KEPT.put(row.url(), new Kept(FanCdnRows.tracks(items), FanCdnRows.subtitles(row.page(), base)));
        return items.get(0).file();
    }

    private static String fail() {
        problem = FanCdnRows.NO_LINK;
        return null;
    }

    // The stream's own requests carry no headers of ours; 5 seconds (lines 9719-9728).
    private static String get(String url) throws IOException {
        HttpURLConnection c = Net.open(url, 5000);
        Net.Answer a = Net.send(c, null, null);
        if (a.code() >= 400) throw new IOException("HTTP " + a.code());
        return a.body();
    }
}
