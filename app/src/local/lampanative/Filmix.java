package local.lampanative;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Filmix, the plugin's balancer on the Filmix app's API (no key): a search names the post, the post's player_links
 * hold the voices and the qualities an account's tier allows. Without an account the plugin plays as the free tier
 * (480p). The account is the plugin's device code: the user types a code on the site, the app then holds a token.
 */
final class Filmix implements Online.Provider {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static volatile String problem;
    private static volatile Store prefs;
    private static volatile int cap = FilmixRows.FREE; // the ceiling the profile of capToken gave
    private static volatile String capToken = "";
    private static final String DEV_ID = randomHex(); // one device for a sign-in's request and its polls (line 8705)
    private static volatile String pending; // the token a device request handed out, until the site accepts it

    // The app's private settings (FilmixPrefs wraps them): this class stays free of android.* for the host tests.
    interface Store {
        String get(String key); // null: none

        void put(String key, String value); // null: forget it
    }

    // Once at start, with the app's settings; without it the app plays as the free tier.
    static void install(Store settings) {
        prefs = settings;
    }

    private static String randomHex() {
        byte[] b = new byte[8];
        RANDOM.nextBytes(b);
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x));
        return s.toString();
    }

    private static String token() {
        Store p = prefs;
        String t = p == null ? null : p.get("filmix_token");
        return t == null ? "" : t;
    }

    @Override
    public String name() {
        return FilmixRows.NAME;
    }

    // The plugin searches by the card's title and year, not by a name alone.
    @Override
    public List<Online.Row> find(String title, int season, int episode) {
        return List.of();
    }

    @Override
    public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
        problem = null;
        List<Online.Row> rows = new ArrayList<>();
        try {
            int year = 0;
            try {
                year = Integer.parseInt(card.year().trim());
            } catch (RuntimeException e) {
                // no year
            }
            String token = token();
            String dev = randomHex();
            String clean = FilmixRows.cleanTitle(film.name(), year);
            List<String> originals = film.original() == null || film.original().isEmpty() ? List.of() : List.of(film.original());
            JSONArray found = search(dev, token, clean);
            int id = FilmixRows.pick(found, originals, film.name(), year);
            if (id == 0) {
                if (found.length() > 0) problem = FilmixRows.NO_MATCH;
                return rows;
            }
            int ceiling = ceiling(token);
            Net.Answer a = ask(FilmixRows.postUrl(dev, token, id), FilmixRows.APP_UA, false);
            if (a.code() >= 400) throw new IOException("HTTP " + a.code());
            JSONObject post = new JSONObject(a.body());
            rows = FilmixRows.rows(post, ceiling, season, episode, film.name());
            if (rows.isEmpty() && FilmixRows.blockedPost(post)) problem = FilmixRows.BLOCKED;
        } catch (IOException | JSONException e) {
            problem = FilmixRows.DOWN; // the page says so, no log here: nothing of the answer is worth keeping
            rows.clear();
        }
        return rows;
    }

    // The app API first; when it errs or has nothing, the site's own suggestions (the plugin's siteSearch).
    private static JSONArray search(String dev, String token, String clean) throws IOException, JSONException {
        try {
            Net.Answer a = ask(FilmixRows.searchUrl(dev, token, clean), FilmixRows.APP_UA, false);
            if (a.code() < 400 && a.body().trim().startsWith("[")) {
                JSONArray list = new JSONArray(a.body());
                if (list.length() > 0) return list;
            }
        } catch (IOException | JSONException e) {
            // falls to the site
        }
        Net.Answer a = ask(FilmixRows.siteSearchUrl(clean), FilmixRows.SITE_UA, true);
        if (a.code() >= 400) throw new IOException("HTTP " + a.code());
        JSONArray posts = new JSONObject(a.body()).optJSONArray("posts");
        return posts == null ? new JSONArray() : posts;
    }

    // The account's ceiling: asked once per token (the plugin once per start), the free one's with none or on an error.
    private static int ceiling(String token) {
        if (token.isEmpty()) return FilmixRows.FREE;
        if (token.equals(capToken)) return cap;
        try {
            Net.Answer a = ask(FilmixRows.profileUrl(randomHex(), token), FilmixRows.APP_UA, false);
            JSONObject u = FilmixRows.userData(a.body());
            if (u != null) {
                cap = FilmixRows.cap(new JSONObject().put("user_data", u));
                capToken = token;
                return cap;
            }
        } catch (IOException | JSONException e) {
            // the free tier, as the plugin
        }
        return FilmixRows.FREE;
    }

    private static Net.Answer ask(String url, String ua, boolean site) throws IOException {
        HttpURLConnection c = Net.open(url, 15000);
        c.setRequestProperty("User-Agent", ua);
        if (site) { // what the plugin sends to the site on Android
            c.setRequestProperty("Origin", FilmixRows.SITE);
            c.setRequestProperty("Referer", FilmixRows.SITE + "/");
            c.setRequestProperty("X-Requested-With", "XMLHttpRequest");
        }
        return Net.send(c, null, null);
    }

    @Override
    public String problem() {
        return problem;
    }

    @Override
    public List<Online.Track> qualities(Online.Row row) {
        return FilmixRows.qualities(row);
    }

    @Override
    public String link(Online.Row row) {
        return row.url().startsWith("https://") ? FilmixRows.link(row) : null;
    }

    // ---- the account (settings: "Add Device to Filmix", "Add TOKEN from Filmix"); all off the UI thread ----

    static boolean signedIn() {
        return !token().isEmpty();
    }

    // The settings page's status line.
    static String status() {
        Store p = prefs;
        String kept = p == null ? null : p.get("filmix_status");
        try {
            return FilmixRows.status(kept == null ? null : new JSONObject(kept));
        } catch (JSONException e) {
            return FilmixRows.NO_DEVICE;
        }
    }

    // Starts the device flow: the code the user types at FilmixRows.DEVICE_TEXT's page, or null with why in
    // lastError(); then poll() every 10 s until it says yes or the dialog is closed (cancel()).
    static String startDevice() {
        pending = null;
        try {
            Net.Answer a = ask(FilmixRows.tokenRequestUrl(DEV_ID), FilmixRows.APP_UA, false);
            FilmixRows.Device d = FilmixRows.device(a.body());
            if (d == null) {
                lastError = FilmixRows.REFUSED;
                return null;
            }
            pending = d.token();
            return d.userCode();
        } catch (IOException e) {
            lastError = "No connection: " + e.getClass().getSimpleName();
            return null;
        }
    }

    private static volatile String lastError = "";

    static String lastError() {
        return lastError;
    }

    // One poll: true once the site accepted the device (the token and the status are kept; the dialog closes).
    static boolean poll() {
        String t = pending;
        return t != null && accept(t);
    }

    static void cancel() {
        pending = null;
    }

    // The token typed by hand (the plugin keeps it as typed, then checks the profile): null when the profile
    // answered, else why not. An empty one is the same as signing out.
    static String setToken(String token) {
        if (token.isEmpty()) {
            signOut();
            return null;
        }
        return accept(token) ? null : lastError;
    }

    static void signOut() {
        pending = null;
        capToken = "";
        Store p = prefs;
        if (p != null) {
            p.put("filmix_token", null);
            p.put("filmix_status", null);
        }
    }

    // The profile for this token: kept (with the token) when it names a user.
    private static boolean accept(String token) {
        try {
            Net.Answer a = ask(FilmixRows.profileUrl(DEV_ID, token), FilmixRows.APP_UA, false);
            JSONObject u = FilmixRows.userData(a.body());
            if (u == null) {
                lastError = FilmixRows.REFUSED;
                return false;
            }
            Store p = prefs;
            if (p != null) {
                p.put("filmix_token", token);
                p.put("filmix_status", u.toString());
            }
            capToken = "";
            return true;
        } catch (IOException e) {
            lastError = "No connection: " + e.getClass().getSimpleName();
            return false;
        }
    }
}
