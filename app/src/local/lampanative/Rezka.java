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
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * HDrezka: the site's own live search names the film's page, the page carries the film's id, its voices (translations)
 * and, for a series, the season's episode tabs; the CDN answer holds the playlist of qualities, base64 under junk. Its
 * bot check (Anubis) challenges a browser's user agent only, so the app asks with the OkHttp one the site lets past.
 */
final class Rezka implements Online.Provider {

    // The site is the mirror setting's (RezkaSite.site), so the calls' addresses are made when asked.
    private static String site() {
        return RezkaSite.site;
    }

    private static String search() {
        return site() + "/engine/ajax/search.php";
    }

    private static String cdn() {
        return site() + "/ajax/get_cdn_series/";
    }
    private static final String UA = "okhttp/4.12.0";
    private static final String LANG = "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7";
    private static final String HTML = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8";
    private static final String XHR = "application/json, text/javascript, */*; q=0.01";
    // The junk the site weaves into its base64: decode() drops each one, with the base64 of its encoded form.
    private static final List<String> TRASH = List.of("$$!!@$$@^!@#$$@", "@@@@@!##!^^^", "####^!!##!@@", "^^^!@##!!##",
        "$$#!!@#!@##");

    private static final Pattern SERIES = Pattern.compile("\\.initCDNSeriesEvents\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,");
    private static final Pattern MOVIE = Pattern.compile("\\.initCDNMoviesEvents\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,");
    private static final Pattern VOICE_LIST = Pattern.compile("<ul\\b[^>]*id=[\"']translators-list[\"'][^>]*>(.*?)</ul>", Pattern.DOTALL);
    // The marked element first, then whatever else the page names a translation by.
    private static final Pattern VOICE = Pattern.compile("<(li|a|option|div|span)\\b([^>]*data-translator_id=[^>]*)>(.*?)</\\1>", Pattern.DOTALL);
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
    private static volatile int accountBest; // what this account played at best, once seen (kept in the settings); the rows say it

    static int accountBest() { // WhereScreen's badge cap (Where.rezkaCap)
        return accountBest;
    }
    // Anubis' cookies ("a=1; b=2"), kept in the settings apart from the account's: they say "not a bot", not who.
    private static volatile String anubis;
    private static volatile String searchProblem; // what the search's answer said, used only if it named no page
    private static final SecureRandom RANDOM = new SecureRandom();
    private static SharedPreferences prefs;

    // One answer: its status, its body and its Set-Cookie values.
    private record Answer(int code, String body, List<String> cookies) {}

    // One translation of the film, with what the movie's call wants of it (a series' call takes its id alone).
    private record Voice(String id, String name, String camrip, String ads, String director) {}

    static void install(SharedPreferences settings) {
        prefs = settings;
        jar = settings.getString("rezka_cookies", null);
        anubis = settings.getString("rezka_anubis", null);
        accountBest = settings.getInt("rezka_best", 0);
        RezkaSite.site = RezkaSite.mirror(settings.getString("rezka_mirror", ""));
        settings.edit().remove("rezka_user").remove("rezka_hash").apply(); // the two cookies of a build never released
        Online.register(new Rezka());
    }

    // Settings → HDrezka mirror: the setting's text (rezka2Mirror reads it as an https origin; empty is the default site).
    static String mirror() {
        return prefs.getString("rezka_mirror", "");
    }

    static void setMirror(String text) {
        prefs.edit().putString("rezka_mirror", text.trim()).apply();
        RezkaSite.site = RezkaSite.mirror(text);
    }

    // Settings → Cookie for HDrezka: the account's cookies as one text. A PHPSESSID in it is the session, the rest the jar.
    static String cookie() {
        return jar == null ? "" : jar;
    }

    static void setCookie(String text) {
        List<String> parts = new ArrayList<>();
        for (String part : text.split(";")) {
            String t = part.trim();
            if (t.startsWith("PHPSESSID=") && t.length() > 10) session = t.substring(10);
            else parts.add(t);
        }
        jar = RezkaSite.mergeCookies(null, parts);
        if (jar.isEmpty()) jar = null;
        prefs.edit().putString("rezka_cookies", jar == null ? "" : jar).apply();
    }

    static boolean signedIn() {
        return jar != null && !jar.isEmpty();
    }

    // Signs in (off the UI thread): null when it worked, else what to tell the user. The cookies the answer sets are
    // kept whole (the plugin's rezka2Login), then the site's front page is asked for with them and its own are kept too.
    static String signIn(String login, String password) {
        try {
            Answer a = anubisFetch(site() + "/ajax/login/", RezkaSite.loginForm(login, password), XHR);
            RezkaSite.Login r = RezkaSite.login(a.body());
            if (a.code() >= 300 || !r.ok()) {
                Log.w(Main.TAG, "rezka: sign-in refused: " + (r.message().isEmpty() ? "HTTP " + a.code() : r.message()));
                return r.message().isEmpty() ? Lang.t("HDrezka didn't accept it") : r.message();
            }
            jar = RezkaSite.mergeCookies(jar, a.cookies());
            try {
                jar = RezkaSite.mergeCookies(jar, anubisFetch(site() + "/", null, HTML).cookies());
            } catch (IOException e) {
                Log.w(Main.TAG, "rezka: front page failed: " + e.getClass().getSimpleName()); // the sign-in stands
            }
            if (jar.isEmpty()) {
                jar = null;
                return Lang.t("HDrezka sent no session");
            }
            prefs.edit().putString("rezka_cookies", jar).apply();
            Log.i(Main.TAG, "rezka: signed in");
            return null;
        } catch (IOException e) {
            Log.w(Main.TAG, "rezka: sign-in failed: " + e.getClass().getSimpleName());
            return Lang.t("HDrezka doesn't answer");
        }
    }

    // Off the UI thread: the site's /logout/ with the cookies, then they are forgotten, the session too, whether
    // or not the site answered.
    static void signOut() {
        try {
            anubisFetch(site() + "/logout/", null, HTML);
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
        return problem == null ? null : Lang.t(problem); // set in English, shown in the interface language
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

    // What the plugin keeps after its search while the component is open (rezka2: extract, parts): the page it settled on,
    // its text, and the list left to choose from (the settled replay's, once it ran). body null: nothing playable there.
    private record Held(String link, String body, Online.Similars left, String problem) {}

    // Per card, a few for ten minutes (a failure for seconds): the playlist asks once per episode, the Where screen once more.
    private static final TitleKeep<Held> HELD = new TitleKeep<>();
    // Per page, each voice's own episode tabs (extract.voice_data), asked once per voice while the page is kept.
    private static final TitleKeep<Map<String, List<RezkaSite.Tab>>> EPISODES = new TitleKeep<>();
    // Per page, "watch all parts" (mergeParts): the franchise's TV parts with their pages, in the parts' order; each is a season.
    private static final TitleKeep<List<RezkaSite.Part>> PARTS = new TitleKeep<>();

    private static final TitleKeep<Boolean> CLOSED = new TitleKeep<>(); // per page: closed in the user's region, its voices give no link

    private static String key(Home.Card card) {
        return card.type() + "_" + card.id();
    }

    private static void keep(String key, Held h) {
        HELD.put(key, h, h.body() != null || h.left() != null ? TitleKeep.LIFE : TitleKeep.SHORT);
    }

    // Reload, a picked or forgotten title: the next find searches again.
    @Override
    public void forget(Home.Card card) {
        Held h = HELD.get(key(card));
        if (h != null) {
            EPISODES.drop(h.link());
            CLOSED.drop(h.link());
            PARTS.drop(h.link());
        }
        HELD.drop(key(card));
    }

    // The kept title serves every episode and season without a request (the plugin filters the one page it has); only the
    // first find of a card runs the search, the saved choice's replay included, and leaves its final list with the page.
    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        String key = key(card);
        Held h = HELD.get(key);
        if (h != null) return serve(h, film, season, episode);
        List<Online.Row> rows = Online.replay(this, film, card, season, episode);
        Held now = HELD.get(key);
        if (now != null) keep(key, new Held(now.link(), now.body(), similars(), now.problem()));
        return rows;
    }

    private List<Online.Row> serve(Held h, Film film, int season, int episode) {
        problem = h.problem();
        KEPT.clear();
        Online.leave(name(), h.left());
        if (h.body() == null) return new ArrayList<>();
        List<RezkaSite.Part> parts = PARTS.get(h.link());
        if (parts != null && season >= 1) {
            // merged parts are numbered in their order, a part's page has its own season id for its episodes
            if (season > parts.size()) return new ArrayList<>();
            RezkaSite.Part p = parts.get(season - 1);
            Matcher own = SERIES.matcher(p.body());
            if (!own.find()) return new ArrayList<>();
            try {
                return rows(film, p.link(), p.body(), Integer.parseInt(RezkaSite.seasonIds(p.body(), own.group(3)).get(0)), episode);
            } catch (NumberFormatException e) {
                return new ArrayList<>();
            }
        }
        return rows(film, h.link(), h.body(), season, episode);
    }

    // mergeParts: an anime's TV parts (each its own page with one season, the page's own ids) are seasons 1..N in the
    // parts' order; a film of the franchise has other ids and stays out. Every part is opened and matched by its ids, one at
    // a time, and one that cannot be read (an error, a bot check) leaves the pages as they are: a season missing in the
    // middle would shift every number after it. Kept for the page: null when the title has none.
    private List<RezkaSite.Part> mergeParts(String link, String body) {
        List<RezkaSite.Part> list = RezkaSite.parts(body);
        RezkaSite.Ids own = RezkaSite.pageIds(body);
        Matcher series = SERIES.matcher(body);
        // shortcut: a list longer than eight (a big franchise of films) is not merged; raise it if a long anime shows up
        if (!series.find() || RezkaSite.seasonIds(body, series.group(3)).size() != 1 || list.size() < 2 || list.size() > 8
            || own.imdb().isEmpty() && own.kp().isEmpty()) return null;
        List<RezkaSite.Part> keep = new ArrayList<>();
        for (RezkaSite.Part p : list) {
            if (p.current()) {
                keep.add(new RezkaSite.Part(p.num(), p.title(), link, true, body));
                continue;
            }
            String url = p.link().isEmpty() ? null : RezkaSite.page(p.link());
            if (url == null) return null;
            // a page already known to be another title is not opened again
            Known known = PAGE_IDS.get(url);
            if (known != null && !RezkaSite.sameIds(known.ids(), own.imdb(), own.kp())) continue;
            try {
                Answer a = anubisFetch(url, null, HTML);
                if (a.code() >= 300) return null;
                String page = a.body().replaceAll("[\\r\\n]", "");
                RezkaSite.Ids ids = RezkaSite.pageIds(page);
                // a real page without rating links is another title; anything else (a bot check, an error) stops the merge
                if (ids.imdb().isEmpty() && ids.kp().isEmpty()) {
                    if (page.contains("b-post__partcontent")) continue;
                    return null;
                }
                PAGE_IDS.put(url, new Known(ids, page.contains(".initCDNSeriesEvents("), p.num()));
                if (RezkaSite.partFits(page, own, ids)) keep.add(new RezkaSite.Part(p.num(), p.title(), url, false, page));
            } catch (IOException e) {
                return null;
            }
        }
        return keep.size() >= 2 ? keep : null;
    }

    // pick: a title chosen from the list the search left (getPage(data[0].link)): it replaces what is kept; null: search for it.
    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode, Online.Candidate pick) {
        String key = key(card);
        Held h = pick == null ? HELD.get(key) : null;
        if (h == null) {
            h = load(film, card, pick);
            keep(key, h);
        }
        return serve(h, film, season, episode);
    }

    // The site's search, the page it names: the title-level requests, made once per card.
    private Held load(Film film, Home.Card card, Online.Candidate pick) {
        problem = null;
        try {
            String link;
            Online.Similars left = null;
            if (pick != null) {
                link = (String) pick.data();
            } else {
                Found f = search(film, card);
                link = f.link();
                left = f.left();
            }
            if (link.isEmpty()) {
                Log.w(Main.TAG, "rezka: no page for " + film.name());
                return new Held(link, null, left, searchProblem);
            }
            Answer up = anubisFetch(link, null, HTML);
            String body = up.body().replaceAll("[\\r\\n]", "");
            if (up.code() >= 300) {
                Log.w(Main.TAG, "rezka: page HTTP " + up.code() + " " + link);
                return new Held(link, null, left, null);
            }
            if (!SERIES.matcher(body).find() && !MOVIE.matcher(body).find()) {
                String why = RezkaSite.problem(body);
                Log.w(Main.TAG, "rezka: no player on " + link + (why == null ? "" : ": " + why));
                return new Held(link, null, left, why);
            }
            List<RezkaSite.Part> parts = mergeParts(link, body);
            if (parts != null) PARTS.put(link, parts, TitleKeep.LIFE);
            return new Held(link, body, left, null);
        } catch (Exception e) {
            Log.w(Main.TAG, "rezka: find " + film.name(), e);
            return new Held("", null, null, null);
        }
    }

    // One row per voice for the asked episode, from the page alone: the CDN call the row leads to is built here (the
    // plugin asks the CDN only in getStream, when a row is played).
    private static final java.util.Set<String> BLOCKED = java.util.concurrent.ConcurrentHashMap.newKeySet(); // the site's ids of titles closed in the user's region

    private List<Online.Row> rows(Film film, String link, String body, int season, int episode) {
        String title = film.name();
        List<Online.Row> rows = new ArrayList<>();
        Matcher series = SERIES.matcher(body);
        boolean isSeries = series.find();
        Matcher movie = MOVIE.matcher(body);
        String filmId;
        if (isSeries) filmId = series.group(1);
        else if (movie.find()) filmId = movie.group(1);
        else return rows;
        if (RezkaSite.blocked(body)) BLOCKED.add(filmId);
        else BLOCKED.remove(filmId);
        // A film the app asked no season of: the page's own season and episode stand for the numbers.
        String seasonId = String.valueOf(isSeries && season < 1 ? series.group(3) : season);
        String episodeId = String.valueOf(isSeries && season < 1 ? series.group(4) : episode);
        List<Voice> voices = voices(body);
        if (voices.isEmpty()) {
            // No voice list: the page's own translation, the one its player starts with.
            String name = value(TRANSLATION, body);
            voices.add(isSeries ? new Voice(series.group(2), name, "", "", "")
                : new Voice(movie.group(2), name, movie.group(3), movie.group(4), movie.group(5)));
        }
        String favs = value(FAVS, body);
        Map<String, List<RezkaSite.Tab>> own = isSeries ? voiceTabs(link, filmId, favs, voices) : null;
        for (Voice v : voices) {
            String query = "id=" + filmId + "&translator_id=" + v.id();
            if (isSeries) {
                // filter(): a voice is offered where its own tabs have the season's episode, with its own ids
                RezkaSite.Tab tab = RezkaSite.tab(own.get(v.id()), seasonId, episodeId);
                if (tab == null) continue;
                query += "&season=" + tab.season() + "&episode=" + tab.episode() + "&favs=" + encode(favs)
                    + "&action=get_stream";
            } else {
                query += "&is_camrip=" + or0(v.camrip()) + "&is_ads=" + or0(v.ads()) + "&is_director="
                    + or0(v.director()) + "&favs=" + encode(favs) + "&action=get_movie";
            }
            rows.add(new Online.Row("HDrezka", title, v.name(), RezkaSite.range(isSeries, RezkaSite.titleBest(prefs.getString("rezka_titles", ""), filmId),
                accountBest, showPremium()), "", cdn() + "?" + query, link, Map.of()));
        }
        // The owner's call (2026-12-26), not in the plugin, which lists the voices and says it on the press: a title closed in the
        // user's region is no source. The mark alone doesn't prove it (the plugin tries the link all the same), so one voice is asked.
        if (RezkaSite.blocked(body) && !rows.isEmpty()) {
            if (CLOSED.get(link) == null && link(rows.get(0)) == null && Online.BLOCKED.equals(problem)) CLOSED.put(link, true, TitleKeep.LIFE);
            problem = CLOSED.get(link) == null ? null : Online.BLOCKED;
            if (problem != null) return new ArrayList<>();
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
            if (at < 0 || !url.startsWith(cdn())) return null; // the cookies go to the site's own address only
            // The plugin's cache-buster: the answer is asked for afresh each time.
            Answer a = paced(url.substring(0, at), url.substring(at + 1));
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
            // proxyStream comes after the stubs went (they are told by the host's own address)
            for (String[] i : items) i[1] = RezkaSite.proxyStream(i[1], flag("rezka_stream_proxy"), flag("rezka_fix_stream"),
                prefs.getString("rezka_prx_ukr", "prx.ukrtelcdn.net"));
            if (items.isEmpty() && !all.isEmpty()) problem = RezkaSite.PREMIUM; // every quality is the placeholder
            Matcher film = Pattern.compile("[?&]id=(\\d+)").matcher(url);
            String filmId = film.find() ? film.group(1) : "";
            if (all.isEmpty() && BLOCKED.contains(filmId)) problem = Online.BLOCKED; // line 6003
            String picked = best(items, null); // the row's quality is a range for the list, no ceiling
            List<String> shown = new ArrayList<>();
            for (String[] i : items) shown.add(i[0]);
            int learned = RezkaSite.accountBest(shown, all.size());
            if (!items.isEmpty()) {
                List<String> offered = new ArrayList<>();
                for (String[] i : all) offered.add(i[0]);
                if (!filmId.isEmpty()) prefs.edit().putString("rezka_titles", RezkaSite.saveTitle(prefs.getString("rezka_titles", ""), filmId, RezkaSite.offered(offered))).apply();
            }
            if (learned > 0 && learned != accountBest) { // a title without premium tiers leaves it alone
                accountBest = learned;
                prefs.edit().putInt("rezka_best", learned).apply();
            }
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

    // The app's own pacing (the plugin's calls each cross its proxy and never come fast): the site answered 503 to a
    // playlist's calls after ~89 at ~160 ms apiece, so calls start 400 ms apart at the least, and a 503 is retried once
    // after 1.5 s. The first call after a quiet spell is not delayed. Runs under the provider's lock, one item at a time.
    private static final long GAP_MS = 400;
    private static final long RETRY_MS = 1500;
    private static long lastCall; // guarded by Rezka.class

    private static void pace() throws InterruptedException {
        long wait;
        synchronized (Rezka.class) {
            long now = System.currentTimeMillis();
            long at = Math.max(now, lastCall + GAP_MS);
            lastCall = at;
            wait = at - now;
        }
        if (wait > 0) Thread.sleep(wait);
    }

    private static Answer paced(String cdn, String query) throws IOException {
        try {
            pace();
            Answer a = fetch(cdn + "?t=" + System.currentTimeMillis(), query, XHR);
            if (a.code() == 503) {
                Thread.sleep(RETRY_MS);
                pace();
                a = fetch(cdn + "?t=" + System.currentTimeMillis(), query, XHR);
            }
            return a;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted");
        }
    }

    // dddKey(): the player's stable key for the row, from the CDN call the row holds.
    @Override
    public String itemKey(Online.Row row) {
        return RezkaSite.itemKey(row.url());
    }

    // Nothing is signed: the CDN takes the site as its referrer for every one of the playlist's requests.
    @Override
    public Map<String, String> headers(Online.Row row) {
        return Map.of("User-Agent", UA, "Referer", site() + "/");
    }

    // What the search made of the card: the page to open, or (link "") the list the plugin shows to choose from.
    private record Found(String link, Online.Similars left) {}

    // The plugin's search (rezka2.search, online_mod.js ~4036): the live search by the cleaned title, the cards narrowed
    // by titles and year, a sure one taken, else the candidates' pages checked by the card's ids (byIds), else the full
    // search's titles near the year; with no single page the list (settle): the live cards, the pages that matched the
    // ids, or the full search's first page, "Show more" being the next page of the full search.
    private Found search(Film film, Home.Card card) throws IOException {
        searchProblem = null;
        // rezka2.search: the Russian title is the query, orig_titles every alternative title + the originals
        SearchTitles.Titles st = SearchTitles.of(card.type(), card.id(), film.name(), film.original());
        String title = st.shown();
        int year = KpId.year(card.year());
        String clean = RezkaSite.cleanTitle(title);
        Answer a = fetch(search(), "q=" + encode(clean), XHR);
        searchProblem = RezkaSite.problem(a.body());
        if (a.code() >= 300) {
            Log.w(Main.TAG, "rezka: search HTTP " + a.code());
            return new Found("", null);
        }
        List<RezkaSite.Card> items = RezkaSite.liveCards(a.body());
        if (items.isEmpty()) return new Found("", null);
        RezkaSite.Narrowed n = RezkaSite.narrow(items, st.originals(), title, year);
        if (n.taken() != null) {
            SearchTitles.log("rezka: searched \"" + clean + "\", picked \"" + n.taken().title() + "\" " + n.taken().year() + " " + n.taken().link());
            return new Found(n.taken().link(), null);
        }
        String imdb = film.imdb() == null ? "" : film.imdb();
        int kpId = KpId.resolve(card.type(), card.id(), title, film.original(), year, imdb);
        String kp = kpId > 0 ? String.valueOf(kpId) : "";
        List<RezkaSite.Card> held = items;
        boolean more = RezkaSite.haveMore(a.body());
        int next = 1;
        List<RezkaSite.Card> matches = byIds(n.cards().isEmpty() ? items : n.cards(), imdb, kp, 5);
        if (matches.isEmpty() && more && year > 0 && !(imdb.isEmpty() && kp.isEmpty())) {
            // The live search shows a few matches and the title may be further: the full search's first page, its titles
            // near the year checked by their ids, and without a single match it is the list.
            Answer full = fetch(site() + "/search/?do=search&subaction=search&q=" + encode(clean) + "&page=1", null, HTML);
            if (full.code() < 300) {
                List<RezkaSite.Card> page = RezkaSite.fullCards(full.body());
                matches = byIds(RezkaSite.near(page, year), imdb, kp, 6);
                if (matches.isEmpty() && !page.isEmpty()) {
                    held = page;
                    more = RezkaSite.haveNext(full.body());
                    next = 2;
                }
            }
        }
        if (matches.size() == 1) {
            SearchTitles.log("rezka: searched \"" + clean + "\", picked by id " + matches.get(0).link());
            return new Found(matches.get(0).link(), null);
        }
        // several series pages with the card's ids are an anime's parts: the oldest is opened, the rest join it as seasons
        Known first = null;
        String firstLink = null;
        for (RezkaSite.Card c : matches) {
            Known k = PAGE_IDS.get(c.link());
            if (k == null || !k.series()) continue;
            if (first == null || k.part() < first.part()) {
                first = k;
                firstLink = c.link();
            }
        }
        if (matches.size() > 1 && first != null) {
            SearchTitles.log("rezka: searched \"" + clean + "\", parts: opening " + firstLink);
            return new Found(firstLink, null);
        }
        // several pages with the card's ids (an anime's parts): only those are offered
        if (matches.size() > 1) {
            held = matches;
            more = false;
        }
        SearchTitles.log("rezka: searched \"" + clean + "\", none sure: " + held.size() + " candidates");
        return new Found("", new Online.Similars(RezkaSite.candidates(held), more ? pages(clean, next) : null));
    }

    // search_more: the full search's page `page`, and the one after it when the site has it.
    private Supplier<Online.Similars> pages(String clean, int page) {
        return () -> {
            try {
                Answer full = fetch(site() + "/search/?do=search&subaction=search&q=" + encode(clean) + "&page=" + page, null, HTML);
                if (full.code() >= 300) return null;
                List<Online.Candidate> list = RezkaSite.candidates(RezkaSite.fullCards(full.body()));
                return list.isEmpty() ? null : new Online.Similars(list, RezkaSite.haveNext(full.body()) ? pages(clean, page + 1) : null);
            } catch (IOException e) {
                return null;
            }
        };
    }

    // The page ids kept for the session (a bot check or an error page has none, and is asked again).
    // With what the parts choice needs (rezkaIds): a series page, and which part of its franchise it is (999: none shown).
    private record Known(RezkaSite.Ids ids, boolean series, int part) {}

    private static final Map<String, Known> PAGE_IDS = new java.util.concurrent.ConcurrentHashMap<>();

    private static int part(String body) {
        for (RezkaSite.Part p : RezkaSite.parts(body)) if (p.current()) return p.num();
        return 999;
    }

    // byIds: up to max candidates' pages, one at a time (a page's ids kept for the session); the pages that hold the card's
    // id. Several are an anime's parts: the plugin opens the oldest and merges the rest, the app lists them (settle).
    private List<RezkaSite.Card> byIds(List<RezkaSite.Card> cards, String imdb, String kp, int max) {
        List<RezkaSite.Card> hits = new ArrayList<>();
        if (imdb.isEmpty() && kp.isEmpty()) return hits; // no ids of the card: nothing to check them by
        for (RezkaSite.Card c : cards.subList(0, Math.min(max, cards.size()))) {
            Known known = PAGE_IDS.get(c.link());
            RezkaSite.Ids ids = known == null ? null : known.ids();
            if (ids == null) {
                try {
                    Answer p = anubisFetch(c.link(), null, HTML);
                    ids = RezkaSite.pageIds(p.body());
                    known = new Known(ids, p.body().contains(".initCDNSeriesEvents("), part(p.body()));
                } catch (IOException e) {
                    continue;
                }
                if (!ids.imdb().isEmpty() || !ids.kp().isEmpty()) PAGE_IDS.put(c.link(), known);
            }
            if (RezkaSite.sameIds(ids, imdb, kp)) hits.add(c);
        }
        return hits;
    }

    private static boolean flag(String key) {
        return prefs != null && prefs.getBoolean(key, false);
    }

    private static boolean showPremium() {
        return flag("rezka_show_premium");
    }

    // The page's translations, the premium ones left out unless the setting shows them (they play a placeholder without the
    // site's own premium). The list repeats every voice: a mark on any copy hides it.
    private static List<Voice> voices(String body) {
        List<Voice> voices = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Set<String> premium = new HashSet<>();
        Matcher list = VOICE_LIST.matcher(body);
        String where = list.find() ? list.group(1) : body;
        if (!showPremium()) {
            Matcher marks = VOICE.matcher(where);
            while (marks.find()) if (marks.group(2).contains("b-prem_translator")) premium.add(attr(marks.group(2), "data-translator_id"));
        }
        Matcher m = VOICE.matcher(where);
        while (m.find()) {
            String tag = m.group(2);
            String id = attr(tag, "data-translator_id");
            if (id.isEmpty() || !seen.add(id) || premium.contains(id)) continue;
            String title = attr(tag, "title");
            voices.add(new Voice(id, title.isEmpty() ? words(m.group(3)) : title, attr(tag, "data-camrip"),
                attr(tag, "data-ads"), attr(tag, "data-director")));
        }
        return voices;
    }

    // getEpisodes (online_mod.js ~4790): every voice is asked once, action=get_episodes with its translator id; the answer's
    // "episodes" html (extractEpisodes ~4832) holds that voice's own tabs. A failed voice has none kept (the plugin stores
    // nothing for it) and is asked again by the next find.
    private static synchronized Map<String, List<RezkaSite.Tab>> voiceTabs(String link, String filmId, String favs, List<Voice> voices) {
        Map<String, List<RezkaSite.Tab>> all = EPISODES.get(link);
        if (all == null) {
            all = new java.util.concurrent.ConcurrentHashMap<>();
            EPISODES.put(link, all, TitleKeep.LIFE);
        }
        for (Voice v : voices) {
            if (all.containsKey(v.id())) continue;
            try {
                Answer a = fetch(cdn() + "?t=" + System.currentTimeMillis(), "id=" + filmId + "&translator_id=" + v.id()
                    + "&favs=" + encode(favs) + "&action=get_episodes", XHR);
                if (a.code() >= 300) {
                    Log.w(Main.TAG, "rezka: episodes HTTP " + a.code());
                    continue;
                }
                List<RezkaSite.Tab> tabs = RezkaSite.tabs(new JSONObject(a.body()).optString("episodes"));
                all.put(v.id(), tabs);
            } catch (Exception e) {
                Log.w(Main.TAG, "rezka: episodes " + v.name(), e);
            }
        }
        return all;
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
    // the mp4 ones (prefer_mp4) or the m3u8 ones, else all; the first of them, fixLinkProtocol(link, prefer_http, 'full').
    static List<String[]> entries(String playlist) {
        List<String[]> out = new ArrayList<>();
        for (String item : playlist.split(",")) {
            int close = item.indexOf(']');
            if (!item.startsWith("[") || close < 0) continue;
            String label = SPACES.matcher(TAGS.matcher(item.substring(1, close)).replaceAll("")).replaceAll(" ").trim();
            String[] alts = item.substring(close + 1).split(" or ");
            String url = alts[0].trim();
            String ext = Prefs.mp4() ? ".mp4" : ".m3u8";
            for (String alt : alts) {
                if (alt.trim().toLowerCase(Locale.ROOT).endsWith(ext)) {
                    url = alt.trim();
                    break;
                }
            }
            url = Prefs.fix(url, Prefs.FULL);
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
        return fetch(url, form, accept, null);
    }

    // verification: a cookie of Anubis' own, sent ahead of the others (its pass-challenge call).
    private static Answer fetch(String url, String form, String accept, String verification) throws IOException {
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
            c.setRequestProperty("Origin", site());
            c.setRequestProperty("Referer", site() + "/");
            if (form != null) c.setRequestProperty("X-Requested-With", "XMLHttpRequest");
            // No session from the site yet: one of the plugin's own kind, kept until the site sets its own.
            if (session == null) session = RezkaSite.sessionId(RANDOM);
            String cookie = RezkaSite.own(url) ? RezkaSite.cookieHeader(session, both(jar, anubis)) : null; // the login goes to the site only
            if (cookie != null && verification != null) cookie = verification + "; " + cookie;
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

    private static String both(String a, String b) {
        return a == null || a.isEmpty() ? b : b == null || b.isEmpty() ? a : a + "; " + b;
    }

    // anubisFetch: the page, and if it is Anubis' challenge, solved (the nonce for its hash), passed, and the same
    // request made once more with the cookie it handed out. A refusal (HTTP error) is not solved, as in the plugin.
    private static Answer anubisFetch(String url, String form, String accept) throws IOException {
        Answer a = fetch(url, form, accept);
        RezkaSite.Challenge ch = a.code() < 300 ? RezkaSite.challenge(a.body()) : null;
        if (ch == null) return a;
        try {
            RezkaSite.Solved solved = RezkaSite.solve(ch);
            String verification = RezkaSite.cookieFrom(a.cookies(), "techaro.lol-anubis-cookie-verification");
            Answer pass = fetch(RezkaSite.passUrl(url, ch, solved), null, HTML, verification.isEmpty() ? null : verification);
            String auth = RezkaSite.cookieFrom(pass.cookies(), "techaro.lol-anubis-auth");
            if (!auth.isEmpty()) {
                anubis = RezkaSite.storeAnubis(anubis, auth);
                prefs.edit().putString("rezka_anubis", anubis).apply();
            }
        } catch (IOException e) {
            return a; // the plugin hands over the challenge page when the pass fails
        }
        return fetch(url, form, accept);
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
