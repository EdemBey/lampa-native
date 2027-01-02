package local.lampanative;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The addresses of the services the app asks (CUB, Kinopoisk, Alloha's API, the mirrors of TMDB's pictures…). A service moves
 * now and then, and what is built in here is only what works today: they are data that a plugin of the interface (part "hosts")
 * can replace, so a moved service is mended by an update of the plugin and not of the app. Read at the moment of use, never copied
 * into a static field. TMDB's own (api.themoviedb.org, image.tmdb.org), Google's, GitHub's and the plugin repository stay in the
 * code: they are what the rest is measured against. No android.* here.
 */
enum Hosts {
    CUB("cub", "https://cub.best/api/"), // Lampa's first mirror (its Manifest.cub_mirrors)
    CUB_ACTIVATE("cub_activate", "https://cub.red/activate"), // where the sign-in code is typed when device/code names none
    CUB_TMDB("cub_tmdb", "https://tmdb.cub.best/"), // 'https://tmdb.' + the CUB domain: Lampa's cub source url()
    CUB_GEO("cub_geo", "https://geo.cub.best"), // 'geo.' + the CUB domain: the TMDB Proxy's country check
    TMDB_PROXY("tmdb_proxy", "https://apitmdb.cub.best/3/"), // tmdb_proxy.path_api
    KINOBOX("kinobox", "https://api.kinobox.tv/api/players?"),
    ALLOHA("alloha", "https://api.alloha.tv/"),
    ALLOHA_MIRROR("alloha_mirror", "https://api.apbugall.org/"),
    ALLOHA_PARENT("alloha_parent", "https://on.kinohub.vip"), // the site kinobox's Alloha links are issued to
    KP_API("kp_api", "https://kinopoiskapiunofficial.tech/"),
    KP_XML("kp_xml", "https://rating.kinopoisk.ru/"),
    KP_TABLE("kp_table", "https://edembey.github.io/kp-mirror/i/"),
    KP_LISTS("kp_lists", "https://edembey.github.io/kp-mirror/lists/"),
    SHIKIMORI("shikimori", "https://shikimori.io/api/animes"),
    YANI_MIRROR("yani_mirror", "https://edembey.github.io/yani-mirror/"),
    ARM("arm", "https://arm.haglund.dev/api/v2/ids"),
    KITSU("kitsu", "https://kitsu.app/api/edge/mappings"),
    COLLECTIONS("collections", "https://edembey.github.io/lampax-collections/"),
    WIKIPEDIA("wikipedia", "https://en.wikipedia.org/w/api.php"),
    SPEED("speed", "https://speed.cloudflare.com/__down"),
    // The app's own fallback only: the plugin of skip marks (part "skips") has its addresses in its code and is mended by its own update
    ANISKIP("aniskip", "https://api.aniskip.com/v2/skip-times/"),
    THEINTRODB("theintrodb", "https://api.theintrodb.org/v4/media"),
    INTRODB("introdb", "https://api.introdb.app/segments");

    static final String PART = "hosts";
    static final int MAX_LENGTH = 200, MAX_MIRRORS = 12;

    /** hosts: name → address, only the names the data gave; mirrors: ImageMirror's, in order; apiMirrors: the API's proxies after TMDB_PROXY. */
    record Data(Map<String, String> hosts, List<String> mirrors, List<String> apiMirrors) {}

    // ImageMirror's mirrors (a premium account's imagetmdb.<CUB> first is left out: the app doesn't know the premium)
    private static final List<String> OWN_MIRRORS = List.of("imagetmdb.com/", "nl.imagetmdb.com/", "de.imagetmdb.com/", "pl.imagetmdb.com/",
        "lampa.byskaz.ru/tmdb/img/");
    // Lampa's other CUB domains (Manifest.cub_mirrors) have the same proxy as TMDB_PROXY
    private static final List<String> OWN_API_MIRRORS = List.of("apitmdb.cub.black/3/", "apitmdb.cubnotrip.top/3/", "apitmdb.durex.monster/3/");
    private static final Data OWN = new Data(Map.of(), OWN_MIRRORS, OWN_API_MIRRORS);
    private static volatile Data now = OWN;

    final String key, own;

    Hosts(String key, String own) {
        this.key = key;
        this.own = own;
    }

    /** The address to ask now: the plugin's, else the built-in one. */
    String url() {
        String u = now.hosts.get(key);
        return u != null ? u : own;
    }

    static List<String> mirrors() {
        return now.mirrors;
    }

    static List<String> apiMirrors() {
        List<String> all = new ArrayList<>(List.of(TMDB_PROXY.url().substring("https://".length())));
        all.addAll(now.apiMirrors);
        return all;
    }

    // The first of these plugins whose data can be read; none: the app's own.
    static void use(List<String> data) {
        for (String d : data) {
            Data p = parse(d);
            if (p != null) {
                now = p;
                return;
            }
        }
        now = OWN;
    }

    // null: not usable. A name this app doesn't know is left out (a newer plugin may have more); a known one with a bad address, or a
    // bad mirror, refuses the whole data: half of a mended set is worse than the built-in one.
    static Data parse(String data) {
        if (data == null) return null;
        try {
            JSONObject o = new JSONObject(data);
            Map<String, String> hosts = new HashMap<>();
            if (o.has("hosts")) {
                if (!(o.get("hosts") instanceof JSONObject j)) return null;
                for (Hosts h : values()) {
                    if (!j.has(h.key)) continue;
                    if (!(j.get(h.key) instanceof String s) || !h.fits(s)) return null;
                    hosts.put(h.key, s);
                }
            }
            List<String> mirrors = list(o, "mirrors", OWN_MIRRORS), api = list(o, "api_mirrors", OWN_API_MIRRORS);
            return mirrors == null || api == null ? null : new Data(Map.copyOf(hosts), mirrors, api);
        } catch (JSONException e) {
            return null;
        }
    }

    // The data's list of mirrors, the built-in one when it has none; null: a bad one.
    private static List<String> list(JSONObject o, String name, List<String> own) throws JSONException {
        if (!o.has(name)) return own;
        if (!(o.get(name) instanceof JSONArray a) || a.length() < 1 || a.length() > MAX_MIRRORS) return null;
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < a.length(); i++) {
            if (!(a.get(i) instanceof String s) || !valid("https://" + s, '/') || !seen.add(s)) return null;
        }
        return List.copyOf(seen);
    }

    // Whether s can stand where the built-in one does: the code appends to it, so it must end as that one does.
    boolean fits(String s) {
        return valid(s, own.endsWith("/") ? '/' : own.endsWith("?") ? '?' : 0);
    }

    private static final Pattern ADDRESS = Pattern.compile("https://([A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?\\.)+[A-Za-z]{2,}(/[A-Za-z0-9._~-]*)*");

    // https, a real host name with a dot (no user, port, IP, fragment, space, backslash or %), a plain path of a few characters, and
    // no query but the one "?" a built-in address may end with. end: '/', '?' or 0 for neither of them.
    static boolean valid(String s, char end) {
        if (s == null || s.length() > MAX_LENGTH) return false;
        if (end == '?') {
            if (!s.endsWith("?")) return false;
            s = s.substring(0, s.length() - 1);
        } else if (s.endsWith("/") != (end == '/')) {
            return false;
        }
        if (!ADDRESS.matcher(s).matches() || s.indexOf("//", "https://".length()) >= 0) return false;
        for (String part : s.substring("https://".length()).split("/")) if (part.equals(".") || part.equals("..")) return false;
        return true;
    }
}
