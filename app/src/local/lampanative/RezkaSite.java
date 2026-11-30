package local.lampanative;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/** The pure part of Rezka: the site's address and the check of a page link the search names. */
final class RezkaSite {
    private RezkaSite() {}

    static final String SITE = "https://rezka.ag";
    private static final Pattern HOST = Pattern.compile("(.+\\.)?(hd)?rezka\\.ag", Pattern.CASE_INSENSITIVE);

    // The search page's href as the full page url: https, no port, rezka.ag or hdrezka.ag and their subdomains; null
    // for anything else (the page is third-party text, and the fetch carries the session cookie).
    static String page(String href) {
        try {
            URI u = URI.create(SITE + "/").resolve(href);
            String host = u.getHost();
            boolean ok = "https".equals(u.getScheme()) && u.getPort() < 0 && host != null
                && HOST.matcher(host).matches();
            return ok ? u.toString() : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // The answer's subtitle list, "[Русский]url,[English]url" (the plugin's parseSubtitles): https files only, the first
    // of a label's "a or b" addresses; "" or the site's "false" give none.
    static List<Online.Track> subtitles(String list) {
        List<Online.Track> out = new ArrayList<>();
        if (list == null) return out;
        for (String item : list.split(",")) {
            int close = item.indexOf(']');
            if (!item.startsWith("[") || close < 0) continue;
            String url = item.substring(close + 1).split(" or ")[0].trim();
            if (url.startsWith("//")) url = "https:" + url;
            if (url.startsWith("https://")) out.add(new Online.Track(item.substring(1, close).trim(), url));
        }
        return out;
    }

    private static final String ALREADY = "Уже авторизован на сайте. Необходимо обновить страницу!";

    /** The login's answer: whether the site took it, and its words when it didn't. */
    record Login(boolean ok, String message) {}

    // The login ajax's body: the site's own field names, the values URL-encoded (a password may hold & = + or Cyrillic).
    static String loginForm(String login, String password) {
        return "login_name=" + Url.enc(login) + "&login_password="
            + Url.enc(password) + "&login_not_save=0";
    }

    // {"success":true} or {"success":false,"message":"..."}; an answer that isn't that JSON is a refusal too. The site's
    // "already signed in" refusal counts as signed in, as in the Lampa plugin's rezka2Login.
    static Login login(String body) {
        try {
            JSONObject o = new JSONObject(body);
            String message = o.optString("message");
            return new Login(o.optBoolean("success") || ALREADY.equals(message), message);
        } catch (org.json.JSONException e) {
            return new Login(false, "");
        }
    }

    // One cookie's value out of Set-Cookie header values, null when absent or "deleted" (the site's way to drop one).
    static String cookieValue(List<String> setCookies, String name) {
        String found = null;
        for (String h : setCookies) {
            String pair = h.split(";", 2)[0].trim();
            if (!pair.startsWith(name + "=")) continue;
            String v = pair.substring(name.length() + 1);
            if (!v.isEmpty() && !v.equals("deleted")) found = v;
        }
        return found;
    }

    // The cookie jar ("a=1; b=2") with a answer's Set-Cookie values merged in: every name=value the site sets stays, a
    // value "deleted" drops the cookie, PHPSESSID is the session's (kept in memory, not in the jar), attributes after
    // ";" are ignored. A cookie keeps its place in the jar when its value changes.
    static String mergeCookies(String jar, List<String> setCookies) {
        Map<String, String> all = new LinkedHashMap<>();
        if (jar != null) {
            for (String part : jar.split(";")) {
                int eq = part.indexOf('=');
                if (eq > 0) all.put(part.substring(0, eq).trim(), part.substring(eq + 1).trim());
            }
        }
        for (String h : setCookies) {
            String pair = h.split(";", 2)[0];
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String name = pair.substring(0, eq).trim();
            String value = pair.substring(eq + 1).trim();
            if (name.isEmpty() || name.equals("PHPSESSID")) continue;
            if (value.equals("deleted")) all.remove(name);
            else all.put(name, value);
        }
        StringBuilder b = new StringBuilder();
        all.forEach((k, v) -> b.append(b.length() > 0 ? "; " : "").append(k).append('=').append(v));
        return b.toString();
    }

    // Whether the session's cookies may go to this address: rezka.ag and its subdomains, not hdrezka.ag.
    static boolean own(String url) {
        try {
            String h = URI.create(url).getHost();
            h = h == null ? "" : h.toLowerCase(java.util.Locale.ROOT);
            return h.equals("rezka.ag") || h.endsWith(".rezka.ag");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // The Cookie header: the session, then the jar; null when neither.
    static String cookieHeader(String sessionId, String jar) {
        String s = sessionId == null || sessionId.isEmpty() ? "" : "PHPSESSID=" + sessionId;
        String j = jar == null ? "" : jar;
        String both = s.isEmpty() || j.isEmpty() ? s + j : s + "; " + j;
        return both.isEmpty() ? null : both;
    }

    // A session id of the plugin's own kind (Utils.randomId(26)): lowercase letters and digits, for a request that
    // has none from the site yet.
    static String sessionId(Random r) {
        String chars = "0123456789abcdefghijklmnopqrstuvwxyz";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 26; i++) b.append(chars.charAt(r.nextInt(chars.length())));
        return b.toString();
    }

    static final String LOGIN_NEEDED = "HDrezka needs sign-in: Settings \u2192 HDrezka";
    static final String PREMIUM = "HDrezka: this voice needs Premium";
    private static final Pattern LOGIN_FORM = Pattern.compile(
        "<form id=\"check-form\" class=\"check-form\" method=\"post\" action=\"/ajax/login/\">|<form id=\"loginForm\" action=\"/ajax/login/\"");
    private static final Pattern ERROR_FORM = Pattern.compile(
        "<div class=\"error-code\">([^<]*)<div>([^<]*)</div>[^<]*</div>\\s*<div class=\"error-title\">([^<]*)</div>");

    // Why a page that should have held the player doesn't (the markers of the plugin's checkErrorForm and of its
    // extract's `blocked`), as a short reason for the user; null when none of them is there.
    static String problem(String body) {
        if (body == null) return null;
        if (LOGIN_FORM.matcher(body).find()) return LOGIN_NEEDED;
        Matcher e = ERROR_FORM.matcher(body);
        if (e.find()) return ("HDrezka: " + e.group(1).trim() + " " + e.group(2).trim() + " " + e.group(3).trim()).replaceAll("\\s+", " ");
        if (body.contains("<script id=\"anubis_challenge\"")) return "HDrezka's bot check (Anubis) can't be passed by the app";
        if (body.contains("b-player__restricted__block_message")) return "HDrezka blocked this title for your region";
        return null;
    }

    // A site's placeholder quality: the shared video it serves without Premium (the plugin's dropPremiumStubs).
    private static final Pattern STUB_FILE = Pattern.compile("/zrkms\\.mp4$", Pattern.CASE_INSENSITIVE);
    private static final Pattern KEY_HEAD = Pattern.compile("^[a-z]+://[^/]+/[^/]*:[^/]*:[^/]*", Pattern.CASE_INSENSITIVE);
    private static final Pattern KEY_TAIL = Pattern.compile(":hls:manifest\\.m3u8$", Pattern.CASE_INSENSITIVE);

    // What two qualities share when they are the same video: the link without its host and signed first part, and
    // without the manifest suffix (the plugin's videoKey).
    static String videoKey(String link) {
        return KEY_TAIL.matcher(KEY_HEAD.matcher(link == null ? "" : link).replaceFirst("")).replaceFirst("");
    }

    // Items {label, url}: those not pointing at a placeholder, i.e. a key under /1/5/3/6/4/2/4/, a key ending in
    // /zrkms.mp4, or a key that two different labels share.
    static List<String[]> dropPremiumStubs(List<String[]> items) {
        Map<String, Set<String>> labels = new HashMap<>();
        for (String[] it : items) labels.computeIfAbsent(videoKey(it[1]), k -> new HashSet<>()).add(it[0]);
        List<String[]> kept = new ArrayList<>();
        for (String[] it : items) {
            String key = videoKey(it[1]);
            if (key.isEmpty()) kept.add(it);
            else if (!key.startsWith("/1/5/3/6/4/2/4/") && !STUB_FILE.matcher(key).find() && labels.get(key).size() < 2) kept.add(it);
        }
        return kept;
    }

    // The best resolution the account plays, from the labels left after the stubs went (the plugin's rezkaBest): 2160,
    // 1080 for "Ultra"/2K, else 720; 0 when nothing was dropped and 720 says nothing about the account.
    static int accountBest(List<String> labels, int offered) {
        int best = 720;
        for (String l : labels) {
            if (l.contains("4K") || l.matches(".*\\b2160.*")) return 2160;
            if (l.matches("(?is).*(ultra|2K|1440).*")) best = 1080;
        }
        return best == 720 && labels.size() >= offered ? 0 : best;
    }

    // The row's quality line before any stream is asked (the plugin's): a film's voice "360p ~ 1080p"; an episode
    // "360p ~ " the account's best (720p until one stream has shown more).
    static String range(boolean series, int accountBest) {
        if (!series) return "360p ~ 1080p";
        int max = accountBest > 0 ? accountBest : 720;
        return "360p ~ " + (max >= 2160 ? "2160p" : max + "p");
    }

    // One search result (the plugin's items of display() / query_more()): the page, the shown title, the original one
    // when the line names it, the year; 0: none.
    record Card(String link, String title, String orig, int year) {}

    private static final Pattern LIVE = Pattern.compile("<li><a href=\"([^\"]*)\"[^>]*>(.*?)</a>");
    private static final Pattern ENTY = Pattern.compile("<span class=\"enty\">(.*?)</span>");
    private static final Pattern RATING = Pattern.compile("<span class=\"rating\">.*?</span>");
    private static final Pattern YEAR_TAIL = Pattern.compile("\\((.*,\\s*)?\\b(\\d{4})(\\s*-\\s*[\\d.]*)?\\)$");
    private static final Pattern LATIN_NAME = Pattern.compile("^([^а-яА-ЯёЁ]+),");
    private static final Pattern FULL = Pattern.compile(
        "<div class=\"b-content__inline_item-link\">\\s*<a [^>]*?href=\"([^\"]*)\"[^>]*>([^<]*)</a>\\s*<div>([^<]*)</div>\\s*</div>");
    private static final Pattern FIRST_YEAR = Pattern.compile("^(\\d{4})\\b");
    private static final Pattern HELP = Pattern.compile("/help/([A-Za-z0-9+/=%]+?)/?[\"']");
    private static final Pattern TEXT = Pattern.compile("<[^>]*>");

    // The plugin's cleanTitle: the marks it treats as spaces are one space, the ends trimmed (the search is asked so).
    static String cleanTitle(String s) {
        return s.replaceAll("[\\s.,:;’'`!?]+", " ").trim();
    }

    // The live search's answer ("<li><a href><span class=enty>Title</span> (Original, 2026) <span class=rating>..."): a
    // page link that is not the site's own is dropped.
    static List<Card> liveCards(String body) {
        List<Card> out = new ArrayList<>();
        Matcher m = LIVE.matcher(body.replaceAll("[\\r\\n]", ""));
        while (m.find()) {
            String link = page(m.group(1));
            if (link == null) continue;
            Matcher enty = ENTY.matcher(m.group(2));
            String title = enty.find() ? text(enty.group(1)) : "";
            String line = text(RATING.matcher(ENTY.matcher(m.group(2)).replaceAll("")).replaceAll(""));
            String orig = "";
            int year = 0;
            Matcher y = YEAR_TAIL.matcher(line);
            if (y.find()) {
                if (y.group(1) != null) {
                    Matcher alt = LATIN_NAME.matcher(y.group(1));
                    if (alt.find()) orig = alt.group(1).trim();
                }
                year = Integer.parseInt(y.group(2));
            }
            out.add(new Card(link, title, orig, year));
        }
        return out;
    }

    // Whether the live answer was cut: the "show all" link is there.
    static boolean haveMore(String body) {
        return body.contains("<a class=\"b-search__live_all\"");
    }

    // The full search page's items: the title, and the year the info line starts with (no original title).
    static List<Card> fullCards(String body) {
        List<Card> out = new ArrayList<>();
        Matcher m = FULL.matcher(body.replaceAll("[\\r\\n]", ""));
        while (m.find()) {
            String link = page(m.group(1));
            if (link == null) continue;
            Matcher y = FIRST_YEAR.matcher(m.group(3).trim());
            out.add(new Card(link, m.group(2).trim(), "", y.find() ? Integer.parseInt(y.group(1)) : 0));
        }
        return out;
    }

    private static String text(String html) {
        return TEXT.matcher(html).replaceAll("").trim();
    }

    private static boolean has(Card c, List<String> titles, boolean whole) {
        for (String t : titles) {
            if (t.isEmpty()) continue;
            for (String s : new String[] {c.title(), c.orig()}) {
                if (s.isEmpty()) continue;
                if (whole ? AniLibriaRows.norm(s).equals(AniLibriaRows.norm(t)) : AniLibriaRows.norm(s).contains(AniLibriaRows.norm(t))) return true;
            }
        }
        return false;
    }

    private static boolean within(int year, int of) {
        return year > 0 && year > of - 2 && year < of + 2;
    }

    /** What display() settles on: the cards left, and whether the one left is "sure" (taken without asking its ids). */
    record Narrowed(List<Card> cards, boolean sure) {
        // The one page the plugin opens without a check: a single sure card.
        Card taken() {
            return cards.size() == 1 && sure ? cards.get(0) : null;
        }
    }

    // The plugin's display(): the cards that contain an original title of the card, then the shown one; with several
    // left and a year, the exact year, else within one; a single card is sure when its year is within one of the
    // card's (if both have one) and a name of it equals one of the card's.
    static Narrowed narrow(List<Card> items, List<String> originals, String title, int year) {
        List<Card> cards = items;
        boolean sure = false;
        for (List<String> want : List.of(originals, title == null || title.isEmpty() ? List.<String>of() : List.of(title))) {
            if (want.isEmpty() || cards.isEmpty()) continue;
            List<Card> tmp = new ArrayList<>();
            for (Card c : cards) if (has(c, want, false)) tmp.add(c);
            if (!tmp.isEmpty()) {
                cards = tmp;
                sure = true;
            }
        }
        if (cards.size() > 1 && year > 0) {
            List<Card> tmp = new ArrayList<>();
            for (Card c : cards) if (c.year() == year) tmp.add(c);
            if (tmp.isEmpty()) for (Card c : cards) if (within(c.year(), year)) tmp.add(c);
            if (!tmp.isEmpty()) cards = tmp;
        }
        if (cards.size() == 1 && sure) {
            Card c = cards.get(0);
            if (year > 0 && c.year() > 0) sure = within(c.year(), year);
            if (sure) sure = has(c, originals, true) || has(c, title == null || title.isEmpty() ? List.of() : List.of(title), true);
        }
        return new Narrowed(cards, sure);
    }

    // rezkaNear: the cards whose year is within one of the card's, the nearest first.
    static List<Card> near(List<Card> items, int year) {
        List<Card> out = new ArrayList<>();
        if (year <= 0) return out;
        for (Card c : items) if (c.year() > 0 && Math.abs(c.year() - year) <= 1) out.add(c);
        out.sort((a, b) -> Integer.compare(Math.abs(a.year() - year), Math.abs(b.year() - year))); // stable: ties keep the site's order
        return out;
    }

    /** The ids of a page: IMDb "tt123" and Kinopoisk "123", "" when absent. */
    record Ids(String imdb, String kp) {}

    // rezkaPageIds: the rating links go through /help/<base64 of the URL-encoded address>/.
    static Ids pageIds(String body) {
        String imdb = "";
        String kp = "";
        Matcher m = HELP.matcher(body == null ? "" : body);
        while (m.find()) {
            try {
                String b64 = URLDecoder.decode(m.group(1), "UTF-8");
                b64 += "=".repeat((4 - b64.length() % 4) % 4);
                String target = URLDecoder.decode(new String(Base64.getDecoder().decode(b64), "UTF-8"), "UTF-8");
                Matcher i = Pattern.compile("imdb\\.com/title/(tt\\d+)").matcher(target);
                Matcher k = Pattern.compile("kinopoisk\\.ru/film/(\\d+)").matcher(target);
                if (i.find()) imdb = i.group(1);
                if (k.find()) kp = k.group(1);
            } catch (java.io.UnsupportedEncodingException | IllegalArgumentException e) {
                // a link that is not one of those is skipped
            }
        }
        return new Ids(imdb, kp);
    }

    // rezkaIdMatches: a page is the card's when one of its ids equals the card's.
    static boolean sameIds(Ids page, String imdb, String kp) {
        return !imdb.isEmpty() && page.imdb().equals(imdb) || !kp.isEmpty() && page.kp().equals(kp);
    }
}
