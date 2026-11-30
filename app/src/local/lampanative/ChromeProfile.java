package local.lampanative;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a Chrome of one major version says about itself, so the headers match the handshake of the Chromium inside the
 * platform's Cronet. No android.* here: it runs on the host in the tests.
 */
final class ChromeProfile {
    // The Chrome the headers describe when there is no Cronet to read a version from.
    static final int DEFAULT = 143;
    private static final Pattern VERSION = Pattern.compile("(\\d+)\\.\\d+\\.\\d+\\.\\d+");
    // Chromium's GREASE: the made-up brand is spelled from the major, and the three brands change places with it.
    private static final String[] MARKS = {" ", "(", ":", "-", ".", "/", ")", ";", "=", "?", "_"};
    private static final String[] GREASE_VERSIONS = {"8", "99", "24"};
    private static final int[][] ORDERS = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
    // Where Chrome puts a header: the client hints, then what the page sets, the fetch metadata, the rest last.
    // Headers it does not know (the player's own) go with what the page sets.
    private static final List<String> RANK = List.of("sec-ch-ua", "sec-ch-ua-mobile", "sec-ch-ua-platform",
        "upgrade-insecure-requests", "user-agent", "accept", "content-type", "~custom", "origin", "sec-fetch-site",
        "sec-fetch-mode", "sec-fetch-user", "sec-fetch-dest", "referer", "accept-encoding", "accept-language", "priority");

    private ChromeProfile() {}

    // "Cronet/119.0.6045.31@hash" -> 119; -1 when there is no version in it.
    static int major(String versionString) {
        if (versionString == null) return -1;
        Matcher m = VERSION.matcher(versionString);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    // The Windows desktop string Chrome has sent since it froze the rest of the version at 0.0.0.
    static String userAgent(int major) {
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/" + major
            + ".0.0.0 Safari/537.36";
    }

    static String secChUa(int major) {
        String[] brands = new String[3];
        int[] order = ORDERS[major % 6];
        brands[order[0]] = "\"Not" + MARKS[major % 11] + "A" + MARKS[(major + 1) % 11] + "Brand\";v=\"" + GREASE_VERSIONS[major % 3] + "\"";
        brands[order[1]] = "\"Chromium\";v=\"" + major + "\"";
        brands[order[2]] = "\"Google Chrome\";v=\"" + major + "\"";
        return String.join(", ", brands);
    }

    // The headers in the order Chrome sends them, which an HTTP/2 fingerprint reads; the order given otherwise stays.
    static List<Map.Entry<String, String>> order(Map<String, String> headers) {
        List<Map.Entry<String, String>> list = new ArrayList<>(headers.entrySet());
        list.sort((a, b) -> Integer.compare(rank(a.getKey()), rank(b.getKey()))); // stable
        List<Map.Entry<String, String>> copy = new ArrayList<>(list.size());
        for (Map.Entry<String, String> e : list) copy.add(new LinkedHashMap.SimpleEntry<>(e));
        return copy;
    }

    private static int rank(String name) {
        int i = RANK.indexOf(name.toLowerCase(Locale.ROOT));
        return i >= 0 ? i : RANK.indexOf("~custom");
    }
}
