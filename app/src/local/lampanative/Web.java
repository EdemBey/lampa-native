package local.lampanative;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The bits of the WHATWG URL and of JavaScript that the helper's routes lean on (new URL, URLSearchParams,
 * encodeURIComponent, decodeURIComponent, Number, parseInt), so a route decides what Node's did. No android.*.
 */
final class Web {
    private Web() {}

    // line 2340: online_mod.js's Chrome user agent (Utils.baseUserAgent)
    static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/153.0.0.0 Safari/537.36";

    // Utils.fixLink (line 2509): a link with a scheme stays, else it hangs off the referrer.
    static String fix(String link, String referrer) {
        if (link.isEmpty() || referrer == null || referrer.isEmpty() || link.contains("://")) return link;
        java.net.URI u = java.net.URI.create(referrer);
        String origin = u.getScheme() + "://" + u.getRawAuthority();
        if (link.startsWith("//")) return u.getScheme() + ":" + link;
        if (link.startsWith("/")) return origin + link;
        String path = u.getRawPath() == null ? "" : u.getRawPath();
        if (link.startsWith("?")) return origin + path + link;
        return origin + path.substring(0, path.lastIndexOf('/') + 1) + link;
    }

    // shortcut: http(s) only and no IDNA/IPv4 forms; every host the helper accepts is a plain ASCII name.
    record Url(String scheme, String userinfo, String host, String port, String path, String search, String hash) {
        // url.origin: no credentials.
        String origin() {
            return scheme + "://" + host + (port.isEmpty() ? "" : ":" + port);
        }

        // What an href starts with, credentials included.
        String prefix() {
            return scheme + "://" + (userinfo.isEmpty() ? "" : userinfo + "@") + host + (port.isEmpty() ? "" : ":" + port);
        }

        String href() {
            return prefix() + path + search + hash;
        }
    }

    private static final Pattern SCHEME = Pattern.compile("^([A-Za-z][A-Za-z0-9+.-]*):");

    // new URL(s) for an http(s) address; null where it throws (or names another scheme).
    static Url parse(String input) {
        String s = input.strip();
        java.util.regex.Matcher m = SCHEME.matcher(s);
        if (!m.find()) return null;
        String scheme = m.group(1).toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) return null;
        String rest = s.substring(m.end());
        int i = 0;
        while (i < rest.length() && (rest.charAt(i) == '/' || rest.charAt(i) == '\\')) i++;
        rest = rest.substring(i);
        String hash = "";
        int h = rest.indexOf('#');
        if (h >= 0) {
            hash = rest.length() - h > 1 ? rest.substring(h) : "";
            rest = rest.substring(0, h);
        }
        String query = "";
        int q = rest.indexOf('?');
        if (q >= 0) {
            query = rest.substring(q + 1);
            rest = rest.substring(0, q);
        }
        int end = 0;
        while (end < rest.length() && rest.charAt(end) != '/' && rest.charAt(end) != '\\') end++;
        String authority = rest.substring(0, end);
        String path = rest.substring(end).replace('\\', '/');
        int at = authority.lastIndexOf('@');
        String userinfo = at < 0 ? "" : authority.substring(0, at);
        String hostport = authority.substring(at + 1);
        String host = hostport;
        String port = "";
        if (hostport.startsWith("[")) {
            int close = hostport.indexOf(']');
            if (close < 0) return null;
            host = hostport.substring(0, close + 1);
            String after = hostport.substring(close + 1);
            if (!after.isEmpty() && !after.startsWith(":")) return null;
            port = after.isEmpty() ? "" : after.substring(1);
        } else {
            int colon = hostport.lastIndexOf(':');
            if (colon >= 0) {
                host = hostport.substring(0, colon);
                port = hostport.substring(colon + 1);
            }
            String decoded = decodeComponent(host);
            if (decoded == null) return null;
            host = decoded.toLowerCase(Locale.ROOT);
            for (char c : host.toCharArray()) {
                if (c <= ' ' || "#%/:<>?@[\\]^|".indexOf(c) >= 0 || c == 0x7f) return null;
            }
        }
        if (host.isEmpty()) return null;
        if (!port.isEmpty()) {
            if (!port.matches("\\d{1,5}") || Integer.parseInt(port) > 65535) return null;
            port = String.valueOf(Integer.parseInt(port));
            if (port.equals(scheme.equals("https") ? "443" : "80")) port = "";
        }
        return new Url(scheme, userinfo, host, port, encodePath(dots(path.isEmpty() ? "/" : path)),
            query.isEmpty() ? "" : "?" + encodeQuery(query), hash);
    }

    // new URL(ref, base).href; null where it throws. Another scheme comes back as written.
    static String resolve(String ref, String base) {
        String r = ref.strip();
        java.util.regex.Matcher m = SCHEME.matcher(r);
        if (m.find()) {
            String sc = m.group(1).toLowerCase(Locale.ROOT);
            if (!sc.equals("http") && !sc.equals("https")) return r;
            Url u = parse(r);
            return u == null ? null : u.href();
        }
        Url b = parse(base);
        if (b == null) return null;
        String joined;
        if (r.startsWith("//") || r.startsWith("\\\\")) joined = b.scheme() + ":" + r;
        else if (r.startsWith("/") || r.startsWith("\\")) joined = b.prefix() + r;
        else if (r.startsWith("?")) joined = b.prefix() + b.path() + r;
        else if (r.startsWith("#")) joined = b.prefix() + b.path() + b.search() + r;
        else if (r.isEmpty()) joined = b.prefix() + b.path() + b.search();
        else joined = b.prefix() + b.path().substring(0, b.path().lastIndexOf('/') + 1) + r;
        Url u = parse(joined);
        return u == null ? null : u.href();
    }

    // "." and ".." segments, also in their %2e spellings.
    private static String dots(String path) {
        List<String> out = new ArrayList<>();
        String[] parts = path.split("/", -1);
        for (int i = 1; i < parts.length; i++) {
            String p = parts[i].toLowerCase(Locale.ROOT);
            boolean last = i == parts.length - 1;
            if (p.equals(".") || p.equals("%2e")) {
                if (last) out.add("");
            } else if (p.equals("..") || p.equals(".%2e") || p.equals("%2e.") || p.equals("%2e%2e")) {
                if (!out.isEmpty()) out.remove(out.size() - 1);
                if (last) out.add("");
            } else {
                out.add(parts[i]);
            }
        }
        return "/" + String.join("/", out);
    }

    private static String encodePath(String s) {
        return encodeSet(s, " \"<>`{}");
    }

    private static String encodeQuery(String s) {
        return encodeSet(s, " \"<>'");
    }

    private static String encodeSet(String s, String set) {
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (byte x : s.getBytes(StandardCharsets.UTF_8)) {
            int c = x & 0xff;
            if (c <= 0x20 || c >= 0x7f || set.indexOf(c) >= 0) b.append('%').append(String.format("%02X", c));
            else b.append((char) c);
        }
        return b.toString();
    }

    // The pathname the server routes on: new URL(target, 'http://x'). Null where that throws (a malformed //host).
    static String pathname(String target) {
        String joined = resolve(target, "http://x/");
        Url u = joined == null ? null : parse(joined);
        return u == null ? null : u.path();
    }

    // The search part ("?a=b", "" when empty) of the same URL.
    static String search(String target) {
        String joined = resolve(target, "http://x/");
        Url u = joined == null ? null : parse(joined);
        return u == null ? "" : u.search();
    }

    private static final String UNRESERVED = "-_.!~*'()";

    // encodeURIComponent
    static String encodeURIComponent(String s) {
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (byte x : s.getBytes(StandardCharsets.UTF_8)) {
            int c = x & 0xff;
            if (c < 0x80 && (Character.isLetterOrDigit(c) || UNRESERVED.indexOf(c) >= 0)) b.append((char) c);
            else b.append('%').append(String.format("%02X", c));
        }
        return b.toString();
    }

    // decodeURIComponent: null where JavaScript throws (a bad escape, or bytes that are not UTF-8).
    static String decodeComponent(String s) {
        return unescape(s, true, false);
    }

    private static String unescape(String s, boolean strict, boolean plus) {
        java.io.ByteArrayOutputStream raw = new java.io.ByteArrayOutputStream(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%') {
                int hi = i + 2 < s.length() ? Character.digit(s.charAt(i + 1), 16) : -1;
                int lo = hi >= 0 ? Character.digit(s.charAt(i + 2), 16) : -1;
                if (hi >= 0 && lo >= 0) {
                    raw.write(hi * 16 + lo);
                    i += 2;
                    continue;
                }
                if (strict) return null;
            }
            byte[] bytes = (plus && c == '+' ? " " : String.valueOf(c)).getBytes(StandardCharsets.UTF_8);
            if (Character.isHighSurrogate(c) && i + 1 < s.length()) {
                bytes = s.substring(i, i + 2).getBytes(StandardCharsets.UTF_8);
                i++;
            }
            raw.write(bytes, 0, bytes.length);
        }
        if (!strict) return new String(raw.toByteArray(), StandardCharsets.UTF_8);
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw.toByteArray())).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    // new URLSearchParams(search): every name with its values in order. A leading ? is dropped.
    static Map<String, List<String>> params(String search) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        String s = search.startsWith("?") ? search.substring(1) : search;
        for (String pair : s.split("&")) {
            if (pair.isEmpty()) continue;
            int eq = pair.indexOf('=');
            String k = unescape(eq < 0 ? pair : pair.substring(0, eq), false, true);
            String v = eq < 0 ? "" : unescape(pair.substring(eq + 1), false, true);
            out.computeIfAbsent(k, x -> new ArrayList<>()).add(v);
        }
        return out;
    }

    private static final Pattern DECIMAL = Pattern.compile("[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?");

    // Number(s): NaN where JavaScript gives it.
    static double number(String s) {
        String t = jsTrim(s);
        if (t.isEmpty()) return 0;
        if (t.matches("0[xX][0-9a-fA-F]+")) return Long.parseLong(t.substring(2), 16);
        if (t.matches("0[bB][01]+")) return Long.parseLong(t.substring(2), 2);
        if (t.matches("0[oO][0-7]+")) return Long.parseLong(t.substring(2), 8);
        if (t.matches("[+-]?Infinity")) return t.startsWith("-") ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        return DECIMAL.matcher(t).matches() ? Double.parseDouble(t) : Double.NaN;
    }

    // parseInt(s, 10): null for NaN.
    static Integer parseInt(String s) {
        java.util.regex.Matcher m = Pattern.compile("^[\\s\\uFEFF]*([+-]?\\d+)").matcher(s);
        if (!m.find()) return null;
        try {
            return Integer.parseInt(m.group(1).startsWith("+") ? m.group(1).substring(1) : m.group(1));
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    // String.prototype.trim: white space and line terminators, the no-break space and the BOM among them.
    static String jsTrim(String s) {
        int a = 0, b = s.length();
        while (a < b && space(s.charAt(a))) a++;
        while (b > a && space(s.charAt(b - 1))) b--;
        return s.substring(a, b);
    }

    private static boolean space(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\uFEFF';
    }

    // Buffer.from(s, 'base64'): lenient, as Node's decoder is. Characters outside the alphabet are skipped, '=' ends it,
    // and the url-safe alphabet is taken too.
    static byte[] base64(String s) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int acc = 0, bits = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int v;
            if (c >= 'A' && c <= 'Z') v = c - 'A';
            else if (c >= 'a' && c <= 'z') v = c - 'a' + 26;
            else if (c >= '0' && c <= '9') v = c - '0' + 52;
            else if (c == '+' || c == '-') v = 62;
            else if (c == '/' || c == '_') v = 63;
            else if (c == '=') break;
            else continue;
            acc = (acc << 6) | v;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out.write((acc >> bits) & 0xff);
                acc &= (1 << bits) - 1;
            }
        }
        return out.toByteArray();
    }

    static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}
