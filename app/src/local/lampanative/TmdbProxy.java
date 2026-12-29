package local.lampanative;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Lampa's built-in TMDB Proxy (app.min.js init$1g "TMDB Proxy" 1.0.6, ImageMirror, vpn task$4): where geo.<CUB> answers
 * ru, by or nothing, or doesn't answer, TMDB's API goes through apitmdb.<CUB>/3/ and its pictures through the
 * imagetmdb mirrors, as TMDB is blocked there. Net.open rewrites every address through url(). No android.* here
 * (TmdbProxyTest).
 */
final class TmdbProxy {
    private TmdbProxy() {}

    static final String API = "https://api.themoviedb.org/3/";
    static final String IMAGE = "https://image.tmdb.org/";
    // The proxy's addresses (geo.<CUB>, apitmdb.<CUB>/3/) and ImageMirror's mirrors are a plugin's data: Hosts.

    interface Geo {
        String get() throws Exception; // geo.<CUB>'s text; throws where it doesn't answer
    }

    private static volatile Geo geo;
    private static volatile Boolean on; // null: geo not asked yet
    static volatile String lastMirror = ""; // Storage 'tmdb_img_mirror'
    static volatile Consumer<String> saveMirror = m -> { };
    // By mirror, as the list of mirrors can change: a mirror taken out of it is forgotten with it, one that stays keeps its ban.
    private static final Map<String, List<Long>> errors = new HashMap<>();
    private static final Set<String> banned = new HashSet<>();

    static void install(Geo g, String savedMirror, Consumer<String> save) {
        geo = g;
        lastMirror = savedMirror;
        saveMirror = save;
    }

    // task$4: the proxy for ru, by, an empty or garbled answer (> 10 letters), and for no answer at all (null).
    static boolean wanted(String country) {
        if (country == null) return true;
        String c = country.trim().toLowerCase(java.util.Locale.ROOT);
        return c.isEmpty() || c.length() > 10 || c.equals("ru") || c.equals("by");
    }

    // Lampa asks geo once at start, before the first TMDB request; here the first TMDB address asks it (off the UI
    // thread, as every request is), and the rest wait for that one answer.
    private static boolean on() {
        Boolean o = on;
        if (o != null) return o;
        synchronized (TmdbProxy.class) {
            if (on == null) {
                Geo g = geo;
                if (g == null) return false; // host tests and the app before install: direct
                String answer;
                try {
                    answer = g.get();
                } catch (Exception e) {
                    answer = null;
                }
                on = wanted(answer);
            }
            return on;
        }
    }

    static void set(boolean value) { // tests
        on = value;
    }

    // The address to ask: TMDB's through the proxy when it is on, with Lampa's email= (the app keeps no account
    // email: empty, as Lampa sends for a device with no account), anything else as it is.
    static String url(String url) {
        boolean api = url.startsWith(API);
        if (!api && !url.startsWith(IMAGE)) return url;
        if (!on()) return url;
        String out = api ? Hosts.TMDB_PROXY.url() + url.substring(API.length()) : "https://" + current() + url.substring(IMAGE.length());
        return filter(out) + (out.contains("?") ? "&" : "?") + "email=";
    }

    // filter(): double slashes past the scheme made single (an image path "/abc.jpg" after "w300").
    static String filter(String u) {
        return u.substring(0, 8) + u.substring(8).replaceAll("/+", "/");
    }

    // ImageMirror.current(): the saved mirror while it isn't banned, else the first free one (saved), else the first.
    static synchronized String current() {
        List<String> mirrors = Hosts.mirrors();
        String last = lastMirror;
        if (mirrors.contains(last) && !banned.contains(last)) return last;
        for (String m : mirrors) {
            if (!banned.contains(m)) {
                lastMirror = m;
                saveMirror.accept(lastMirror);
                return m;
            }
        }
        return mirrors.get(0);
    }

    // ImageMirror.broken(url): a picture that didn't load; 20 within 10 s ban that mirror for this run.
    static void broken(String proxied) {
        broken(proxied, System.currentTimeMillis());
    }

    static synchronized void broken(String proxied, long now) {
        for (String m : Hosts.mirrors()) {
            if (!proxied.contains("://" + m)) continue;
            List<Long> e = errors.computeIfAbsent(m, k -> new ArrayList<>());
            e.add(now);
            e.removeIf(t -> now - t >= 10000);
            if (e.size() >= 20) {
                banned.add(m);
                e.clear();
            }
        }
    }

    static synchronized void reset() { // tests
        on = null;
        geo = null;
        lastMirror = "";
        saveMirror = m -> { };
        banned.clear();
        errors.clear();
    }
}
