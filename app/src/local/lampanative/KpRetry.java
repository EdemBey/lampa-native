package local.lampanative;

import java.util.function.Supplier;

/**
 * The Kinopoisk API helper's retry through the plugin's CORS proxy (online_mod.js KP get(), lines 2677-2715): a request
 * that fails with HTTP 429, 451 or a network failure other than a timeout is sent once more through the proxy with the
 * plugin's second key, unless it already went through the proxy. The proxy goes first once at least 10
 * direct requests were made and more than half of its own answers were good (the plugin's three counters). The proxy host and the second key are
 * read out of the public plugin at run time (PluginKeys.kpRetry); none of them is in this repository. No android.*.
 */
final class KpRetry {
    private KpRetry() {}

    // "host key" as PluginKeys.kpRetry gives it, from the plugin's loader; null: not known.
    static volatile Supplier<String> parts;

    private static int total, proxy, good; // the plugin's total_cnt, proxy_cnt, good_cnt

    // `use_proxy = total_cnt >= 10 && good_cnt > total_cnt / 2; if (!use_proxy) total_cnt++`
    static synchronized boolean proxyFirst() {
        boolean use = total >= 10 && 2 * good > total;
        if (!use) total++;
        return use;
    }

    // The failed request's turn: retry through the proxy? status 0 is a network failure, timeout tells a timed-out one.
    static synchronized boolean retry(boolean viaProxy, int status, boolean timeout) {
        boolean use = !viaProxy && (proxy < 10 || 2 * good > proxy);
        if (use && (status == 429 || status == 451 || status == 0 && !timeout)) {
            proxy++;
            return true;
        }
        return false;
    }

    static synchronized void succeeded() {
        good++;
    }

    // The proxy's host and the retry key from "host key", else null.
    static String[] split(String stored) {
        if (stored == null) return null;
        String[] p = stored.split(" ");
        return p.length == 2 && p[0].startsWith("https://") && !p[1].isEmpty() ? p : null;
    }

    // The retry's url: the proxy's host in front of the API url.
    static String url(String host, String apiUrl) {
        return host + apiUrl;
    }

    // The API may take the connection and never answer (2026-12-24): every source asked it twice, 15 s each time, and three
    // pool threads waiting for it held up the whole app. It answers within a second when it works, so one timeout is 6 s,
    // and then nobody asks for two minutes (online_mod.js, module kp-get).
    static final int TIMEOUT = 6000;
    private static final long DOWN_MS = 120_000;
    private static long downUntil;

    static synchronized boolean silent(long now) {
        return now < downUntil;
    }

    static synchronized void timedOut(long now) {
        downUntil = now + DOWN_MS;
    }

    static synchronized void reset() { // tests
        downUntil = 0;
        total = proxy = good = 0;
    }
}
