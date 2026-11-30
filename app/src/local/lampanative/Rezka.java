package local.lampanative;

import android.content.SharedPreferences;
import android.util.Log;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * HDrezka: the site's own live search names the film's page, the page carries the film's id, its voices (translations)
 * and, for a series, the season's episode tabs; the CDN answer holds the playlist of qualities, base64 under junk. Its
 * bot check (Anubis) challenges a browser's user agent only, so the app asks with the OkHttp one the site lets past.
 */
final class Rezka implements Online.Provider {

    private static final String SITE = RezkaSite.SITE;
    private static final String SEARCH = SITE + "/engine/ajax/search.php";
    private static final String CDN = SITE + "/ajax/get_cdn_series/";
    private static final String UA = "okhttp/4.12.0";
    private static final String LANG = "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7";
    private static final String HTML = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8";
    private static final String XHR = "application/json, text/javascript, */*; q=0.01";
    // The junk the site weaves into its base64: decode() drops each one, with the base64 of its encoded form.
    private static final List<String> TRASH = List.of("$$!!@$$@^!@#$$@", "@@@@@!##!^^^", "####^!!##!@@", "^^^!@##!!##",
        "$$#!!@#!@##");
    // What a link's requests need once link() has it: the CDN takes the site as its referrer.
    private static final Map<String, String> PLAY = Map.of("User-Agent", UA, "Referer", SITE + "/");

    private static final Pattern SERIES = Pattern.compile("\\.initCDNSeriesEvents\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,");
    private static final Pattern MOVIE = Pattern.compile("\\.initCDNMoviesEvents\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,");
    private static final Pattern VOICE_LIST = Pattern.compile("<ul\\b[^>]*id=[\"']translators-list[\"'][^>]*>(.*?)</ul>", Pattern.DOTALL);
    // The marked element first, then whatever else the page names a translation by.
    private static final Pattern VOICE = Pattern.compile("<(li|a|option|div|span)\\b([^>]*data-translator_id=[^>]*)>(.*?)</\\1>", Pattern.DOTALL);
    private static final Pattern TAB = Pattern.compile("<li\\b([^>]*b-simple_episode__item[^>]*)>(.*?)</li>", Pattern.DOTALL);
    private static final Pattern FAVS = Pattern.compile("<input type=\"hidden\" id=\"ctrl_favs\" value=\"([^\"]*)\"");
    private static final Pattern TRANSLATION = Pattern.compile("<h2>В переводе</h2>.*?<td>(.*?)</td>", Pattern.DOTALL);
    private static final Pattern NUMBER = Pattern.compile("(\\d+)");
    private static final Pattern TAGS = Pattern.compile("<[^>]*>");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern QUALITY = Pattern.compile("(\\d{3,4})");
    private static final Pattern KILOS = Pattern.compile("(\\d)\\s*[Kk]");

    // The session a page handed out: the CDN's answers keep it (Anubis' own check reads it too).
    private static volatile String session;
    // Every cookie the site set at sign-in ("a=1; b=2", the login hash among them, never the password), kept in the
    // app's settings; null: not signed in.
    private static volatile String jar;
    // Why the last find() or link() gave nothing, for the screen to show; null when it wasn't the site's doing.
    private static volatile String problem;
    private static volatile int accountBest; // what this account played at best, once seen; the rows say it
    private static volatile String searchProblem; // what the search's answer said, used only if it named no page
    private static final SecureRandom RANDOM = new SecureRandom();
    private static SharedPreferences prefs;

    // One answer: its status, its body and its Set-Cookie values.
    private record Answer(int code, String body, List<String> cookies) {}

    // One translation of the film, with what the movie's call wants of it (a series' call takes its id alone).
    private record Voice(String id, String name, String camrip, String ads, String director) {}

    // The ids the CDN call wants in place of the numbers: the page's own episode tab carries them.
    private record Tab(String season, String episode) {}

    static void install(SharedPreferences settings) {
        prefs = settings;
        jar = settings.getString("rezka_cookies", null);
        settings.edit().remove("rezka_user").remove("rezka_hash").apply(); // the two cookies of a build never released
        Online.register(new Rezka());
    }

    static boolean signedIn() {
        return jar != null && !jar.isEmpty();
    }

    // Signs in (off the UI thread): null when it worked, else what to tell the user. The cookies the answer sets are
    // kept whole (the plugin's rezka2Login), then the site's front page is asked for with them and its own are kept too.
    static String signIn(String login, String password) {
        try {
            Answer a = fetch(SITE + "/ajax/login/", RezkaSite.loginForm(login, password), XHR);
            RezkaSite.Login r = RezkaSite.login(a.body());
            if (a.code() >= 300 || !r.ok()) {
                Log.w(Main.TAG, "rezka: sign-in refused: " + (r.message().isEmpty() ? "HTTP " + a.code() : r.message()));
                return r.message().isEmpty() ? "HDrezka didn't accept it" : r.message();
            }
            jar = RezkaSite.mergeCookies(jar, a.cookies());
            try {
                jar = RezkaSite.mergeCookies(jar, fetch(SITE + "/", null, HTML).cookies());
            } catch (IOException e) {
                Log.w(Main.TAG, "rezka: front page failed: " + e.getClass().getSimpleName()); // the sign-in stands
            }
            if (jar.isEmpty()) {
                jar = null;
                return "HDrezka sent no session";
            }
            prefs.edit().putString("rezka_cookies", jar).apply();
            Log.i(Main.TAG, "rezka: signed in");
            return null;
        } catch (IOException e) {
            Log.w(Main.TAG, "rezka: sign-in failed: " + e.getClass().getSimpleName());
            return "HDrezka doesn't answer";
        }
    }

    // Off the UI thread: the site's /logout/ with the cookies, then they are forgotten, the session too, whether
    // or not the site answered.
    static void signOut() {
        try {
            fetch(SITE + "/logout/", null, HTML);
        } catch (IOException e) {
            Log.w(Main.TAG, "rezka: sign-out request failed: " + e.getClass().getSimpleName());
        }
        jar = null;
        session = null;
        prefs.edit().remove("rezka_cookies").apply();
    }

    // Why the last find() or link() came back empty (the site's own words or ours), null when it isn't known.
    @Override
    public String problem() {
        return problem;
    }

    @Override
    public String name() {
        return "HDrezka";
    }

    // The plugin searches by the card's titles, year and ids, not by a name alone.
    @Override
    public List<Online.Row> find(String title, int season, int episode) {
        return List.of();
    }

    // The site's search, the page it names, then one row per voice: the CDN call the row leads to is built here.
    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        String title = film.name();
        List<Online.Row> rows = new ArrayList<>();
        problem = null;
        KEPT.clear();
        try {
            String link = search(film, card);
            if (link.isEmpty()) {
                Log.w(Main.TAG, "rezka: no page for " + title);
                problem = searchProblem;
                return rows;
            }
            Answer up = fetch(link, null, HTML);
            String body = up.body().replaceAll("[\\r\\n]", "");
            if (up.code() >= 300) {
                Log.w(Main.TAG, "rezka: page HTTP " + up.code() + " " + link);
                return rows;
            }
            Matcher series = SERIES.matcher(body);
            boolean isSeries = series.find();
            Matcher movie = MOVIE.matcher(body);
            String filmId;
            if (isSeries) filmId = series.group(1);
            else if (movie.find()) filmId = movie.group(1);
            else {
                problem = RezkaSite.problem(body);
                Log.w(Main.TAG, "rezka: no player on " + link + (problem == null ? "" : ": " + problem));
                return rows;
            }
            // A film the app asked no season of: the page's own season and episode stand for the numbers.
            String seasonId = String.valueOf(isSeries && season < 1 ? series.group(3) : season);
            String episodeId = String.valueOf(isSeries && season < 1 ? series.group(4) : episode);
            if (isSeries) {
                Tab tab = tab(body, Integer.parseInt(seasonId), Integer.parseInt(episodeId));
                if (tab != null) {
                    seasonId = tab.season();
                    episodeId = tab.episode();
                }
            }
            List<Voice> voices = voices(body);
            if (voices.isEmpty()) {
                // No voice list: the page's own translation, the one its player starts with.
                String name = value(TRANSLATION, body);
                voices.add(isSeries ? new Voice(series.group(2), name, "", "", "")
                    : new Voice(movie.group(2), name, movie.group(3), movie.group(4), movie.group(5)));
            }
            String favs = value(FAVS, body);
            for (Voice v : voices) {
                String query = "id=" + filmId + "&translator_id=" + v.id();
                if (isSeries) {
                    query += "&season=" + seasonId + "&episode=" + episodeId + "&favs=" + encode(favs)
                        + "&action=get_stream";
                } else {
                    query += "&is_camrip=" + or0(v.camrip()) + "&is_ads=" + or0(v.ads()) + "&is_director="
                        + or0(v.director()) + "&favs=" + encode(favs) + "&action=get_movie";
                }
                rows.add(new Online.Row("HDrezka", title, v.name(), RezkaSite.range(isSeries, accountBest), "", CDN + "?" + query, link, Map.of()));
            }
        } catch (Exception e) {
            Log.w(Main.TAG, "rezka: find " + title, e);
            rows.clear();
        }
        return rows;
    }

    // What link() found for a row (by its url): every quality, best first, and the subtitle files; cleared when a new
    // find() starts, so it holds one film's rows at most.
    private record Kept(List<Online.Track> qualities, List<Online.Track> subtitles) {}

    private static final Map<String, Kept> KEPT = new java.util.concurrent.ConcurrentHashMap<>();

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

    // The row's url is the CDN call itself, its query the body: the answer's url is the playlist, decoded and read
    // for the best quality.
    @Override
    public String link(Online.Row row) {
        problem = null;
        try {
            String url = row.url();
            int at = url.indexOf('?');
            if (at < 0 || !url.startsWith(CDN)) return null; // the cookies go to the site's own address only
            // The plugin's cache-buster: the answer is asked for afresh each time.
            Answer a = fetch(url.substring(0, at) + "?t=" + System.currentTimeMillis(), url.substring(at + 1), XHR);
            if (a.code() >= 300) {
                Log.w(Main.TAG, "rezka: cdn HTTP " + a.code());
                return null;
            }
            JSONObject answer = new JSONObject(a.body());
            if (!answer.optBoolean("success", true)) {
                // The site's refusal: with an account, most likely the session ended (no password is kept to renew it).
                Log.w(Main.TAG, "rezka: cdn refused: " + answer.optString("message") + (signedIn()
                    ? " (the session may be no longer valid: sign in again in Settings)" : ""));
                return null;
            }
            String playlist = decode(answer.optString("url"));
            List<String[]> all = entries(playlist);
            List<String[]> items = RezkaSite.dropPremiumStubs(all);
            if (items.isEmpty() && !all.isEmpty()) problem = RezkaSite.PREMIUM; // every quality is the placeholder
            String picked = best(items, null); // the row's quality is a range for the list, no ceiling
            List<String> shown = new ArrayList<>();
            for (String[] i : items) shown.add(i[0]);
            int learned = RezkaSite.accountBest(shown, all.size());
            if (learned > 0) accountBest = learned; // a title without premium tiers leaves it alone
            List<String[]> byQuality = new ArrayList<>(items);
            byQuality.sort((x, y) -> Integer.compare(quality(y[0]), quality(x[0])));
            List<Online.Track> qs = new ArrayList<>();
            for (String[] i : byQuality) qs.add(new Online.Track(i[0], i[1]));
            KEPT.put(row.url(), new Kept(qs, RezkaSite.subtitles(decode(answer.optString("subtitle")))));
            if (picked == null) Log.w(Main.TAG, "rezka: no stream in " + row.title() + (problem == null ? "" : ": " + problem));
            return picked;
        } catch (Exception e) {
            Log.w(Main.TAG, "rezka: link " + row.title(), e);
            return null;
        }
    }

    // Nothing is signed: the CDN takes the site as its referrer for every one of the playlist's requests.
    @Override
    public Map<String, String> headers(Online.Row row) {
        return PLAY;
    }

    // The plugin's search (rezka2.search, online_mod.js ~4036): the live search by the cleaned title, the cards narrowed
    // by titles and year, a sure one taken, else the candidates' pages checked by the card's ids (byIds), else the full
    // search's titles near the year. Where the plugin would list "similars" for the user to pick, "" (no wrong film).
    private String search(Film film, Home.Card card) throws IOException {
        searchProblem = null;
        String title = film.name();
        int year = CdnVideoHubRows.year(card.year());
        String clean = RezkaSite.cleanTitle(title);
        Answer a = fetch(SEARCH, "q=" + encode(clean), XHR);
        searchProblem = RezkaSite.problem(a.body());
        if (a.code() >= 300) {
            Log.w(Main.TAG, "rezka: search HTTP " + a.code());
            return "";
        }
        List<RezkaSite.Card> items = RezkaSite.liveCards(a.body());
        if (items.isEmpty()) return "";
        List<String> originals = film.original() == null || film.original().isEmpty() ? List.of() : List.of(film.original());
        RezkaSite.Narrowed n = RezkaSite.narrow(items, originals, title, year);
        if (n.taken() != null) return n.taken().link();
        String imdb = film.imdb() == null ? "" : film.imdb();
        int kpId = KpId.resolve(card.type(), card.id(), title, film.original(), year, imdb);
        String kp = kpId > 0 ? String.valueOf(kpId) : "";
        if (imdb.isEmpty() && kp.isEmpty()) return "";
        String hit = byIds(n.cards().isEmpty() ? items : n.cards(), imdb, kp, 5);
        if (hit != null) return hit;
        if (!RezkaSite.haveMore(a.body()) || year <= 0) return "";
        // The live search shows a few matches and the title may be further: the full search's first page, its titles
        // near the year checked by their ids.
        Answer full = fetch(SITE + "/search/?do=search&subaction=search&q=" + encode(clean) + "&page=1", null, HTML);
        if (full.code() >= 300) return "";
        hit = byIds(RezkaSite.near(RezkaSite.fullCards(full.body()), year), imdb, kp, 6);
        return hit == null ? "" : hit;
    }

    // The page ids kept for the session (a bot check or an error page has none, and is asked again).
    private static final Map<String, RezkaSite.Ids> PAGE_IDS = new java.util.concurrent.ConcurrentHashMap<>();

    // byIds: up to max candidates' pages, one at a time, the page that holds the card's id; null unless exactly one does
    // (several are an anime's parts, which the plugin merges and the app does not).
    private String byIds(List<RezkaSite.Card> cards, String imdb, String kp, int max) {
        String hit = null;
        for (RezkaSite.Card c : cards.subList(0, Math.min(max, cards.size()))) {
            RezkaSite.Ids ids = PAGE_IDS.get(c.link());
            if (ids == null) {
                try {
                    Answer p = fetch(c.link(), null, HTML);
                    ids = RezkaSite.pageIds(p.body());
                } catch (IOException e) {
                    continue;
                }
                if (!ids.imdb().isEmpty() || !ids.kp().isEmpty()) PAGE_IDS.put(c.link(), ids);
            }
            if (!RezkaSite.sameIds(ids, imdb, kp)) continue;
            if (hit != null) return null;
            hit = c.link();
        }
        return hit;
    }

    // The page's translations, the premium ones left out (they play a placeholder without the site's own premium).
    private static List<Voice> voices(String body) {
        List<Voice> voices = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Matcher list = VOICE_LIST.matcher(body);
        Matcher m = VOICE.matcher(list.find() ? list.group(1) : body);
        while (m.find()) {
            String tag = m.group(2);
            String id = attr(tag, "data-translator_id");
            if (id.isEmpty() || !seen.add(id) || tag.contains("b-prem_translator")) continue;
            String title = attr(tag, "title");
            voices.add(new Voice(id, title.isEmpty() ? words(m.group(3)) : title, attr(tag, "data-camrip"),
                attr(tag, "data-ads"), attr(tag, "data-director")));
        }
        return voices;
    }

    // The asked episode's ids as the page's tabs carry them, null when its tabs belong to another season.
    private static Tab tab(String body, int season, int episode) {
        Matcher m = TAB.matcher(body);
        while (m.find()) {
            String tag = m.group(1);
            String seasonId = attr(tag, "data-season_id");
            String episodeId = attr(tag, "data-episode_id");
            if (!seasonId.equals(String.valueOf(season)) || episodeId.isEmpty()) continue;
            Matcher number = NUMBER.matcher(words(m.group(2)));
            if (number.find() && number.group(1).equals(String.valueOf(episode))) return new Tab(seasonId, episodeId);
        }
        return null;
    }

    // The site's answers hide their payload: two characters off, the junk out, the rest base64 of the text.
    static String decode(String data) {
        if (data == null || !data.startsWith("#")) return data;
        String x = data.substring(2);
        for (String trash : TRASH) {
            // The junk goes in as a script would encode it: percent-escaped, then base64 of those bytes.
            x = x.replace("//_//" + Base64.getEncoder().encodeToString(component(trash).getBytes(StandardCharsets.ISO_8859_1)), "");
        }
        x = x.replaceAll("\\s", "");
        x += "=".repeat((4 - x.length() % 4) % 4);
        try {
            return new String(Base64.getDecoder().decode(x), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    // encodeURIComponent: a letter or a digit stays, as does the handful of marks it leaves alone.
    private static String component(String s) {
        StringBuilder out = new StringBuilder();
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xff;
            if (c < 0x80 && (Character.isLetterOrDigit(c) || "-_.!~*'()".indexOf(c) >= 0)) out.append((char) c);
            else out.append(String.format("%%%02X", c));
        }
        return out.toString();
    }

    // The playlist's qualities, "[1080p]url" one after another, as {label, url}: of a label's alternatives ("a or b")
    // the m3u8 (the plugin's choice), else the first.
    static List<String[]> entries(String playlist) {
        List<String[]> out = new ArrayList<>();
        for (String item : playlist.split(",")) {
            int close = item.indexOf(']');
            if (!item.startsWith("[") || close < 0) continue;
            String label = SPACES.matcher(TAGS.matcher(item.substring(1, close)).replaceAll("")).replaceAll(" ").trim();
            String[] alts = item.substring(close + 1).split(" or ");
            String url = alts[0].trim();
            for (String alt : alts) {
                if (alt.trim().toLowerCase(Locale.ROOT).endsWith(".m3u8")) {
                    url = alt.trim();
                    break;
                }
            }
            if (url.startsWith("//")) url = "https:" + url;
            if (url.startsWith("http")) out.add(new String[] {label, url});
        }
        return out;
    }

    // The highest quality there, up to the row's own, an m3u8 before an mp4.
    static String best(List<String[]> items, String want) {
        int limit = quality(want == null ? "" : want);
        String under = null;
        String over = null;
        int underScore = -1;
        int overScore = -1;
        for (String[] item : items) {
            String url = item[1];
            int q = quality(item[0]);
            int score = q * 2 + (url.toLowerCase(Locale.ROOT).contains(".m3u8") ? 1 : 0);
            if (limit <= 0 || q <= limit) {
                if (score > underScore) {
                    underScore = score;
                    under = url;
                }
            }
            if (score > overScore) {
                overScore = score;
                over = url;
            }
        }
        return under != null ? under : over;
    }

    // A label's resolution: "1080p", "1080p Ultra" and "4K" whatever the words around the number.
    private static int quality(String label) {
        Matcher m = QUALITY.matcher(label);
        if (m.find()) return Integer.parseInt(m.group(1));
        Matcher k = KILOS.matcher(label);
        return k.find() ? Integer.parseInt(k.group(1)) * 1000 : 0;
    }

    private static Answer fetch(String url, String form, String accept) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setUseCaches(false);
            // A redirect would carry the session cookie, Origin and Referer to whatever host it names.
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept", accept);
            c.setRequestProperty("Accept-Language", LANG);
            c.setRequestProperty("Origin", SITE);
            c.setRequestProperty("Referer", SITE + "/");
            if (form != null) c.setRequestProperty("X-Requested-With", "XMLHttpRequest");
            // No session from the site yet: one of the plugin's own kind, kept until the site sets its own.
            if (session == null) session = RezkaSite.sessionId(RANDOM);
            String cookie = RezkaSite.own(url) ? RezkaSite.cookieHeader(session, jar) : null; // the login goes to rezka.ag only
            if (cookie != null) c.setRequestProperty("Cookie", cookie);
            if (form != null) {
                byte[] body = form.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setRequestMethod("POST");
                c.setFixedLengthStreamingMode(body.length);
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                try (OutputStream out = c.getOutputStream()) {
                    out.write(body);
                }
            }
            int code = c.getResponseCode();
            List<String> cookies = setCookies(c);
            String id = RezkaSite.cookieValue(cookies, "PHPSESSID");
            if (id != null) session = id;
            try (InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream()) {
                return new Answer(code, text(in), cookies);
            }
        } finally {
            c.disconnect();
        }
    }

    private static List<String> setCookies(HttpURLConnection c) {
        List<String> all = new ArrayList<>();
        for (Map.Entry<String, List<String>> h : c.getHeaderFields().entrySet()) {
            if (h.getKey() != null && h.getKey().equalsIgnoreCase("Set-Cookie")) all.addAll(h.getValue());
        }
        return all;
    }

    private static String text(InputStream in) throws IOException {
        return in == null ? "" : new String(Body.read(in, -1), StandardCharsets.UTF_8);
    }

    // One attribute of a tag, "" when it has none.
    private static String attr(String tag, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=\"([^\"]*)\"").matcher(tag);
        return m.find() ? m.group(1) : "";
    }

    // The first group's text without its tags and with its spaces collapsed, "" when it has none.
    private static String value(Pattern p, String body) {
        Matcher m = p.matcher(body);
        return m.find() ? words(m.group(1)) : "";
    }

    private static String words(String html) {
        return SPACES.matcher(TAGS.matcher(html).replaceAll(" ")).replaceAll(" ").trim();
    }

    private static String or0(String v) {
        return v == null || v.isEmpty() ? "0" : v;
    }

    private static String encode(String s) {
        return Url.enc(s).replace("+", "%20");
    }
}
