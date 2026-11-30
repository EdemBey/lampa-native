package local.lampanative;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The pure part of PlayProxy: a playlist's URIs rewritten to point at the proxy. Knows nothing of Alloha's state. */
final class HlsRewrite {
    private HlsRewrite() {}

    /**
     * The playlist with every URI pointing at this proxy: a segment carries the second it starts at (the sum of the
     * #EXTINF above it), an init map, a key or another playlist does not.
     */
    static String rewrite(String text, String key) {
        StringBuilder out = new StringBuilder(text.length() + 512);
        double at = 0;         // the second of the episode the next segment starts at
        double duration = -1;  // of the #EXTINF above it, -1 when there is none
        boolean variant = false; // the URI under an #EXT-X-STREAM-INF is a playlist, not a segment
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXTINF:")) {
                duration = seconds(line);
                out.append(line).append('\n');
            } else if (line.startsWith("#")) {
                variant = line.startsWith("#EXT-X-STREAM-INF");
                out.append(tags(line, key)).append('\n');
            } else {
                out.append(proxied(line, key, variant || duration < 0 ? -1 : (int) Math.floor(at))).append('\n');
                if (!variant && duration > 0) at += duration;
                duration = -1;
                variant = false;
            }
        }
        return out.toString();
    }

    // #EXTINF:6.006, -> 6.006; a line that names no number counts as nothing.
    private static double seconds(String line) {
        int comma = line.indexOf(',');
        try {
            return Double.parseDouble((comma < 0 ? line.substring(8) : line.substring(8, comma)).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // URI="..." inside a tag (EXT-X-MAP, EXT-X-KEY, EXT-X-MEDIA): a file of the episode, but never a segment.
    private static final Pattern ATTRIBUTE = Pattern.compile("URI=\"([^\"]*)\"");

    private static String tags(String line, String key) {
        Matcher m = ATTRIBUTE.matcher(line);
        StringBuffer b = new StringBuffer(line.length() + 64); // appendReplacement takes a StringBuilder only from API 34
        while (m.find()) {
            m.appendReplacement(b, Matcher.quoteReplacement("URI=\"" + proxied(m.group(1), key, -1) + "\""));
        }
        m.appendTail(b);
        return b.toString();
    }

    private static String proxied(String uri, String key, int t) {
        if (uri.isEmpty()) return uri;
        return "/seg?u=" + encode(uri) + "&k=" + encode(key) + (t < 0 ? "" : "&t=" + t);
    }

    // encodeURIComponent: a space is %20, not a plus (a '+' in a signed url is its own).
    static String encode(String s) {
        return Url.enc(s).replace("+", "%20");
    }
}
