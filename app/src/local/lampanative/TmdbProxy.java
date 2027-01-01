package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Where TMDB's API and pictures are asked (the owner's call, 2027-01-01, in place of Lampa's TMDB Proxy by country and its
 * ImageMirror): TMDB itself and its proxies are asked for one and the same answer at the app's start, in every country, and the
 * first to give it whole is kept until the app starts again. Only when nobody does is it Lampa's way (app.min.js init$1g "TMDB
 * Proxy" 1.0.6, vpn task$4): the proxy where geo.<CUB> answers ru, by or nothing. Net.open rewrites every address through
 * url(). No android.* here (TmdbProxyTest).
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

    interface Probe {
        boolean loads(String url) throws Exception; // the answer at url came whole
    }

    static final long WAIT = 8000; // ms a request waits for the race
    // The last winner runs alone for this long: the disk cache keeps answers by address, another host loads them all again.
    static final long LEAD = 1000;
    // ms after which a race nobody won (no network) is run again, with nobody waiting for it: three pictures that each waited
    // would hold the whole pool every time.
    static long again = 10000;
    private static volatile String key = ""; // TMDB's, of the last address asked: loading it here could be a 2.5 MB download

    // Over 16 KB as sent, both samples: a provider that cuts a host off there must lose, which a ping wouldn't show.
    // Lampa's other CUB domains (Manifest.cub_mirrors) have the same proxy.
    static final Mirrors APIS = new Mirrors("api.themoviedb.org/3/", () -> List.of(Hosts.TMDB_PROXY.url().substring(8),
        "apitmdb.cub.black/3/", "apitmdb.cubnotrip.top/3/", "apitmdb.durex.monster/3/"),
        () -> "movie/550?append_to_response=credits,images&api_key=" + key + "&email=");
    static final Mirrors IMAGES = new Mirrors("image.tmdb.org/", Hosts::mirrors, () -> "t/p/w300/pB8BM7pdSp6B6Ih7QZ4DrQ3PmJK.jpg");

    /** TMDB's own host and the proxies of it: the race between them and the one in use. */
    static final class Mirrors {
        final String direct;
        private final Supplier<List<String>> proxies;
        private final Supplier<String> sample;
        private volatile String last = ""; // the last race's winner, kept over starts
        private volatile Consumer<String> save = m -> { };
        private volatile Probe probe;
        private Race race; // under this

        Mirrors(String direct, Supplier<List<String>> proxies, Supplier<String> sample) {
            this.direct = direct;
            this.proxies = proxies;
            this.sample = sample;
        }

        private static final class Race {
            final long at = System.nanoTime();
            final CountDownLatch done = new CountDownLatch(1);
            final boolean quiet; // nobody waits for it
            volatile String won; // null: nobody yet, or nobody at all once done
            final List<Long> errors = new ArrayList<>(), dead = new ArrayList<>(); // the winner's, under Mirrors

            Race(boolean quiet) {
                this.quiet = quiet;
            }

            long age() {
                return (System.nanoTime() - at) / 1_000_000;
            }
        }

        // The app's start. A screen made again keeps the winner. now: the race is run at once, else with the first address.
        synchronized void install(Probe p, String saved, Consumer<String> s, boolean now) {
            probe = p;
            save = s;
            if (race != null) return;
            last = saved;
            if (now) race = start(true, false);
        }

        private List<String> hosts() {
            List<String> all = new ArrayList<>(List.of(direct));
            for (String p : proxies.get()) if (!all.contains(p)) all.add(p);
            return all;
        }

        private Race start(boolean lead, boolean quiet) {
            Race r = new Race(quiet);
            Probe p = probe;
            List<String> all = hosts();
            String first = lead && all.contains(last) ? last : null;
            CountDownLatch led = new CountDownLatch(first == null ? 0 : 1);
            AtomicInteger left = new AtomicInteger(all.size());
            for (String h : all) {
                Thread t = new Thread(() -> {
                    try {
                        if (!h.equals(first)) led.await(LEAD, TimeUnit.MILLISECONDS);
                        if (r.won == null && p.loads("https://" + h + sample.get())) win(r, h);
                    } catch (Exception e) {
                        // it lost
                    } finally {
                        if (h.equals(first)) led.countDown();
                        if (left.decrementAndGet() == 0) r.done.countDown();
                    }
                }, "mirror");
                t.setDaemon(true);
                t.start();
            }
            return r;
        }

        private synchronized void win(Race r, String host) {
            if (r != race || r.won != null) return; // another is run since
            r.won = host;
            if (!host.equals(last)) {
                last = host;
                save.accept(host);
            }
            r.done.countDown();
        }

        // The host to ask. No winner (no network, or none in time): the last one, else as Lampa, by the country.
        String host() {
            Race r;
            synchronized (this) {
                if (probe != null && race == null) race = start(true, false);
                else if (probe != null && race.won == null && race.age() > again) race = start(true, true);
                r = race;
            }
            if (r != null) {
                if (!r.quiet) try {
                    r.done.await(Math.max(0, WAIT - r.age()), TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                if (r.won != null) return r.won;
            }
            return hosts().contains(last) ? last : on() ? proxies.get().get(0) : direct;
        }

        // An address that didn't load. The winner failing 20 within 10 s (ImageMirror.broken), or with no answer at all (silent,
        // reset) three times in a minute (a few threads that wait 20 s each never fail 20 within 10 s), is raced against the
        // rest again, with no lead.
        synchronized void broken(String asked, boolean dead, long now) {
            Race r = race;
            if (r == null || r.won == null || !asked.startsWith("https://" + r.won)) return; // not the host in use
            boolean many = failed(r.errors, now, 10000, 20), gone = dead && failed(r.dead, now, 60000, 3);
            if (many || gone) race = start(false, false);
        }

        private static boolean failed(List<Long> times, long now, long within, int limit) {
            times.add(now);
            times.removeIf(t -> now - t >= within);
            return times.size() >= limit;
        }

        synchronized void reset() { // tests
            race = null;
            probe = null;
            last = "";
            save = m -> { };
        }
    }

    static void install(Geo g) {
        geo = g;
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

    // The address to ask: TMDB's at the host in use, a proxy's with Lampa's email= (the app keeps no account email: empty,
    // as Lampa sends for a device with no account), anything else as it is.
    static String url(String url) {
        boolean api = url.startsWith(API);
        if (!api && !url.startsWith(IMAGE)) return url;
        int k = api ? url.indexOf("api_key=") : -1;
        if (k >= 0) key = url.substring(k + 8).replaceFirst("&.*", "");
        Mirrors m = api ? APIS : IMAGES;
        String host = m.host();
        if (host.equals(m.direct)) return url;
        String out = "https://" + host + url.substring((api ? API : IMAGE).length());
        return filter(out) + (out.contains("?") ? "&" : "?") + "email=";
    }

    // filter(): double slashes past the scheme made single (an image path "/abc.jpg" after "w300").
    static String filter(String u) {
        return u.substring(0, 8) + u.substring(8).replaceAll("/+", "/");
    }

    // An address of url() that didn't load (dead: no HTTP answer at all).
    static void broken(String asked, boolean dead) {
        long now = System.currentTimeMillis();
        APIS.broken(asked, dead, now);
        IMAGES.broken(asked, dead, now);
    }

    static synchronized void reset() { // tests
        on = null;
        geo = null;
        APIS.reset();
        IMAGES.reset();
    }
}
