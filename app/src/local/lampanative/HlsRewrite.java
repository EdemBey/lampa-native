package local.lampanative;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The pure part of PlayProxy: a playlist's URIs rewritten to point at the proxy. Knows nothing of Alloha's state. */
final class HlsRewrite {
    private HlsRewrite() {}

    /**
     * The playlist with every URI pointing at this proxy: a segment carries the second it starts at (the sum of the
     * #EXTINF above it) and its number, an init map, a key or another playlist does not.
     */
    static String rewrite(String text, String key) {
        return new String(bytes(text, key), StandardCharsets.UTF_8);
    }

    // The same, straight to UTF-8 and line by line: a film's playlist runs to megabytes, and Android 6's 48 MB heap ran
    // out holding it split, in a StringBuilder, as a String and as bytes at once (a 173-minute film at 720p, 2026-12-08).
    static byte[] bytes(String text, String key) {
        return bytes(text, key, UnaryOperator.identity());
    }

    // each: what the line becomes first (Alloha makes its URIs absolute), in the same pass: a second copy of a film's
    // playlist as a String was the next OOM on Android 6 (The Odyssey at 720p, 2026-12-08).
    static byte[] bytes(String text, String key, UnaryOperator<String> each) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(text.length() + text.length() / 2);
        int n = 0;             // the next segment's number
        double at = 0;         // the second of the episode the next segment starts at
        double duration = -1;  // of the #EXTINF above it, -1 when there is none
        boolean variant = false; // the URI under an #EXT-X-STREAM-INF is a playlist, not a segment
        for (int from = 0, end; from < text.length(); from = end + 1) {
            end = text.indexOf('\n', from);
            if (end < 0) end = text.length();
            String line = text.substring(from, end).trim();
            if (line.isEmpty()) continue;
            line = each.apply(line);
            String put;
            if (line.startsWith("#EXTINF:")) {
                duration = seconds(line);
                put = line;
            } else if (line.startsWith("#")) {
                variant = line.startsWith("#EXT-X-STREAM-INF");
                put = tags(line, key);
            } else {
                boolean segment = !variant && duration >= 0;
                put = proxied(line, key) + (segment ? "&t=" + (int) Math.floor(at) + "&n=" + n++ : "");
                if (!variant && duration > 0) at += duration;
                duration = -1;
                variant = false;
            }
            byte[] b = put.getBytes(StandardCharsets.UTF_8);
            out.write(b, 0, b.length);
            out.write('\n');
        }
        return out.toByteArray();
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
            m.appendReplacement(b, Matcher.quoteReplacement("URI=\"" + proxied(m.group(1), key) + "\""));
        }
        m.appendTail(b);
        return b.toString();
    }

    private static String proxied(String uri, String key) {
        if (uri.isEmpty()) return uri;
        return "/seg?u=" + encode(uri) + "&k=" + encode(key);
    }

    // encodeURIComponent: a space is %20, not a plus (a '+' in a signed url is its own).
    static String encode(String s) {
        return Url.enc(s).replace("+", "%20");
    }
}
