package local.lampanative;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Where the app finds the public keys other people's files carry (PluginKeys, KpKeyLoader): the file's address and the shape of
 * the text around the key. Both are data, so a plugin of the interface (part "keys") can put others in their place when a file moves
 * or is rewritten, with no new version of the app; these are the app's own. No android.* here.
 *
 * A shape is NOT a regular expression. On Android java.util.regex is native (ICU), copies the text and can't be stopped, so a
 * runaway pattern from data would hang the app. It is a small template that this class matches by itself, with a hard budget of steps and
 * a deadline: literal text; a space is any run of whitespace, also none; {@code <400>} is a gap of up to that many characters (at most
 * 3000), the shortest first; and the key, either {@code <ints>} (digits, commas, whitespace) followed later by {@code <base64>}, which
 * the app decodes as the plugins do, or one {@code <key>} (letters, digits, _ . -, 8 to 64 of them). It starts with a literal of at
 * least 4 characters (the text is searched for it), or with a gap and then such a literal: then it is tried only where the caller
 * starts it. A capture takes the longest run it can and is followed by a literal that can't be part of it, so there is nothing to back
 * up into but the gaps; a shape where that doesn't hold is refused.
 */
final class KeyRules {
    private KeyRules() {}

    /** copies: the same file at other addresses, for where a provider blocks the first (TMDB's alone). */
    record Rule(String url, String shape, List<String> copies) {
        Rule(String url, String shape) {
            this(url, shape, List.of());
        }
    }

    static final String PART = "keys";
    static final String RATING = "rating", KODIK = "kodik", KP_RETRY = "kp_retry", TMDB = "tmdb";

    // The same file at other addresses, for where a provider blocks GitHub's raw one: with no TMDB key every screen is empty.
    private static final List<String> TMDB_COPIES = List.of("https://yumata.github.io/lampa/app.min.js",
        "https://cdn.jsdelivr.net/gh/yumata/lampa@main/app.min.js");

    private static final Map<String, Rule> OWN = new LinkedHashMap<>();

    static {
        // rating.js: headers: { 'X-API-KEY': decodeSecret([ints...], atob('...')) }
        OWN.put(RATING, new Rule("https://nb557.github.io/plugins/rating.js",
            "'X-API-KEY' : decodeSecret( [<ints>] , atob('<base64>'))"));
        // online_mod.js, inside the kodik() component: var token = Utils.decodeSecret([ints...], atob('...'));
        // (the same call shape names a different secret elsewhere in the file; "kodik-api.com" close by tells the two apart)
        OWN.put(KODIK, new Rule("https://edembey.github.io/lampa-torbox/plugin/online_mod.js",
            "token = Utils.decodeSecret( [<ints>] , atob('<base64>'))<400>kodik-api.com"));
        // online_mod.js KP get(), from just after `kp_prox = 'https://host/'`: the first key after the proxied request
        // (`kp_prox + url`), the plugin's other key, for the direct request, comes before it. Only the KEY is read by this
        // shape: the proxy it goes to is PluginKeys.KP_HOST's, never data's.
        OWN.put(KP_RETRY, new Rule("https://edembey.github.io/lampa-torbox/plugin/online_mod.js",
            "<1500>kp_prox + url<300>'X-API-KEY' : Utils.decodeSecret( [<ints>] , atob('<base64>'))"));
        // Lampa's own app.min.js, plain: "Получить ключ TMDB ... function key() { return '<32 hex>'; }" (PluginKeys checks the 32 hex)
        OWN.put(TMDB, new Rule("https://raw.githubusercontent.com/yumata/lampa/main/app.min.js",
            "TMDB<80>function key() { return '<key>'", TMDB_COPIES));
    }

    private static volatile Map<String, Rule> now = Collections.unmodifiableMap(OWN);

    // The rule of one of the names above, a plugin's or the app's own. Never another name's.
    static Rule rule(String name) {
        return now.get(name);
    }

    // Where to look for a name's file, in order
    static List<String> urls(String name) {
        Rule r = rule(name);
        List<String> out = new ArrayList<>(List.of(r.url()));
        out.addAll(r.copies());
        return out;
    }

    static Rule own(String name) {
        return OWN.get(name);
    }

    // What tells that a stored key was found by another rule than the one in use (KpKeyLoader): nothing of the key in it.
    static int hash(Rule r) {
        return (r.url() + "\n" + r.shape()).hashCode();
    }

    // The rules of the first of these plugins whose data can be read; none: the app's own.
    static void use(List<String> data) {
        for (String d : data) {
            Map<String, Rule> r = parse(d);
            if (r != null) {
                now = r;
                return;
            }
        }
        now = Collections.unmodifiableMap(OWN);
    }

    // {"keys": {"rating": {"url": "https://…", "shape": "…"}, …}}: a name that is left out keeps the app's own, one the app doesn't
    // know is ignored, one it knows that can't be used refuses the whole of the data. null: refused; else all four.
    static Map<String, Rule> parse(String data) {
        if (data == null) return null;
        try {
            JSONObject keys = new JSONObject(data).getJSONObject("keys");
            Map<String, Rule> out = new LinkedHashMap<>(OWN);
            for (String name : OWN.keySet()) {
                if (!keys.has(name)) continue;
                JSONObject o = keys.optJSONObject(name);
                if (o == null) return null;
                Object url = o.opt("url"), shape = o.opt("shape"); // a JSON null is not a text, in either org.json
                if (!(url instanceof String u) || !(shape instanceof String s) || !https(u) || !fits(name, s)) return null;
                // the proxy the second key is sent to is read out of this file (PluginKeys.KP_HOST): another file would be another proxy
                if (name.equals(KP_RETRY) && !u.equals(OWN.get(name).url())) return null;
                List<String> copies = u.equals(OWN.get(name).url()) ? OWN.get(name).copies() : List.of(); // none said: an older plugin
                if (name.equals(TMDB) && o.has("copies")) {
                    JSONArray a = o.getJSONArray("copies");
                    if (a.length() > 5) return null;
                    copies = new ArrayList<>();
                    for (int i = 0; i < a.length(); i++) {
                        if (!(a.get(i) instanceof String c) || !https(c)) return null;
                        copies.add(c);
                    }
                }
                out.put(name, new Rule(u, s, copies));
            }
            return Collections.unmodifiableMap(out);
        } catch (JSONException e) {
            return null;
        }
    }

    // A file's address: https, a name with a dot and letters at its end (so no IP address), no user, port, query, fragment, ".." or
    // escapes: the app downloads from it, so it can't be made to reach anything but a public file.
    private static boolean https(String u) {
        if (u.length() > 200 || !u.startsWith("https://")) return false;
        String rest = u.substring(8);
        int slash = rest.indexOf('/');
        String host = slash < 0 ? rest : rest.substring(0, slash), path = slash < 0 ? "" : rest.substring(slash);
        String[] labels = host.split("\\.", -1);
        if (labels.length < 2) return false;
        for (String l : labels) {
            if (l.isEmpty() || l.length() > 63 || l.charAt(0) == '-' || l.charAt(l.length() - 1) == '-') return false;
            for (int i = 0; i < l.length(); i++) if (l.charAt(i) != '-' && !alnum(l.charAt(i))) return false;
        }
        if (!Character.isLetter(labels[labels.length - 1].charAt(0)) || path.contains("..")) return false;
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (!alnum(c) && c != '.' && c != '_' && c != '/' && c != '-') return false;
        }
        return true;
    }

    // Whether a shape can be used for this name: TMDB's is one key, the others' are the plugins' two parts of a secret.
    static boolean fits(String name, String shape) {
        Shape s = compile(shape);
        return s != null && s.key == name.equals(TMDB);
    }

    // ---- the template ----

    private static final int LIT = 0, WS = 1, GAP = 2, INTS = 3, B64 = 4, KEY = 5;
    private static final int MAX_SHAPE = 400, MAX_GAP = 3000, CAP = 100_000;
    private static final long STEPS = 50_000_000L, LIMIT_NS = 2_000_000_000L; // compared characters, and 2 s

    private record El(int kind, String text, int n) {}

    private record Shape(El[] els, boolean key) {}

    private static boolean alnum(int c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9';
    }

    private static boolean ws(char c) { // regex's \s
        return c == ' ' || c >= 9 && c <= 13;
    }

    private static boolean in(int kind, char c) {
        return switch (kind) {
            case INTS -> c >= '0' && c <= '9' || c == ',' || ws(c);
            case B64 -> alnum(c) || c == '+' || c == '/' || c == '=';
            default -> alnum(c) || c == '_' || c == '.' || c == '-';
        };
    }

    // null: not a shape that can be used
    private static Shape compile(String shape) {
        if (shape == null || shape.isEmpty() || shape.length() > MAX_SHAPE) return null;
        List<El> out = new ArrayList<>();
        StringBuilder lit = new StringBuilder();
        for (int i = 0; i < shape.length(); i++) {
            char c = shape.charAt(i);
            if (c < ' ' || c > '~') return null;
            if (c != ' ' && c != '<') {
                lit.append(c);
                continue;
            }
            if (lit.length() > 0) out.add(new El(LIT, lit.toString(), 0));
            lit.setLength(0);
            if (c == ' ') {
                if (out.isEmpty() || out.get(out.size() - 1).kind != WS) out.add(new El(WS, "", 0));
                continue;
            }
            int end = shape.indexOf('>', i);
            if (end < 0) return null;
            String name = shape.substring(i + 1, end);
            i = end;
            switch (name) {
                case "ints" -> out.add(new El(INTS, "", 0));
                case "base64" -> out.add(new El(B64, "", 0));
                case "key" -> out.add(new El(KEY, "", 0));
                default -> {
                    if (name.isEmpty() || name.length() > 4) return null;
                    int n = 0;
                    for (int k = 0; k < name.length(); k++) {
                        if (name.charAt(k) < '0' || name.charAt(k) > '9') return null;
                        n = n * 10 + name.charAt(k) - '0';
                    }
                    if (n < 1 || n > MAX_GAP) return null;
                    out.add(new El(GAP, "", n));
                }
            }
        }
        if (lit.length() > 0) out.add(new El(LIT, lit.toString(), 0));
        int n = out.size(), at = n > 0 && out.get(0).kind == GAP ? 1 : 0, ints = 0, b64 = 0, keys = 0;
        if (n <= at || out.get(at).kind != LIT || out.get(at).text.length() < 4) return null;
        for (int i = 0; i < n; i++) {
            El e = out.get(i), next = i + 1 < n ? out.get(i + 1) : null;
            switch (e.kind) {
                case GAP -> {
                    if (next == null || next.kind == GAP) return null; // two in a row would multiply, one at the end finds nothing
                }
                case WS -> {
                    if (next != null && next.kind == INTS) return null; // whitespace is the ints' own
                }
                case INTS, B64, KEY -> {
                    if (e.kind == INTS) ints++;
                    else if (e.kind == B64) b64++;
                    else keys++;
                    // nothing to back up into: what follows can't be taken by the capture
                    if (next != null && (next.kind != LIT || in(e.kind, next.text.charAt(0)))) return null;
                }
                default -> { }
            }
        }
        boolean secret = ints == 1 && b64 == 1 && keys == 0, plain = ints == 0 && b64 == 0 && keys == 1;
        if (!secret && !plain) return null;
        if (secret) { // the ints come first, as the plugins' call has them
            int a = -1, b = -1;
            for (int i = 0; i < n; i++) {
                if (out.get(i).kind == INTS) a = i;
                if (out.get(i).kind == B64) b = i;
            }
            if (a > b) return null;
        }
        return new Shape(out.toArray(new El[0]), plain);
    }

    /**
     * The captures of the first place in the text, from `from` on, where the shape matches: {ints, base64} or {key}; null: no such, or
     * the budget or the deadline ran out first (a text or a shape made to be slow). accept, if given, also has to take the key (TMDB's
     * 32 hex), as the regex's own class did: a key that fails it is no match and the search goes on. The shape comes from data: never
     * use what it finds to decide where something is sent.
     */
    static String[] find(String text, String shape, int from, Predicate<String> accept) {
        Shape s = compile(shape);
        if (text == null || s == null) return null;
        Run r = new Run(text, s.els, accept);
        try {
            if (s.els[0].kind == GAP) return from <= text.length() ? r.at(Math.max(from, 0)) : null;
            String first = s.els[0].text;
            for (int at = text.indexOf(first, from); at >= 0; at = text.indexOf(first, at + 1)) {
                String[] got = r.at(at);
                if (got != null) return got;
            }
        } catch (Over e) {
            return null; // took too long
        }
        return null;
    }

    private static final class Over extends RuntimeException {
        private static final long serialVersionUID = 1L;

        @Override
        public synchronized Throwable fillInStackTrace() { // one shared object: the constructor without a stack is API 24
            return this;
        }
    }

    private static final Over OVER = new Over();

    // One search. The only choices are the gaps' lengths, so what is kept of a try is a stack of them, not the call's stack: its depth
    // is the shape's, never the text's.
    private static final class Run {
        private final String t;
        private final El[] s;
        private final Predicate<String> accept;
        private final int[] gs, gl, stack; // a gap's start and the length it is at; a capture's start and length
        private long left = STEPS;
        private final long end = System.nanoTime() + LIMIT_NS;
        private int tick;

        Run(String t, El[] s, Predicate<String> accept) {
            this.t = t;
            this.s = s;
            this.accept = accept;
            gs = new int[s.length];
            gl = new int[s.length];
            stack = new int[s.length];
        }

        private void spend(long n) {
            left -= n;
            if (left < 0 || (++tick & 1023) == 0 && System.nanoTime() > end) throw OVER;
        }

        String[] at(int start) {
            int n = s.length, i = 0, p = start, top = 0;
            for (;;) {
                if (i == n) return result();
                El e = s[i];
                boolean ok = true;
                switch (e.kind) {
                    case LIT -> {
                        if (t.startsWith(e.text, p)) {
                            spend(e.text.length());
                            p += e.text.length();
                            i++;
                        } else {
                            spend(1);
                            ok = false;
                        }
                    }
                    case WS -> {
                        int q = p;
                        while (q < t.length() && ws(t.charAt(q))) q++;
                        spend(q - p + 1);
                        p = q;
                        i++;
                    }
                    case GAP -> {
                        spend(1);
                        gs[i] = p;
                        gl[i] = 0;
                        stack[top++] = i++;
                    }
                    default -> {
                        int max = e.kind == KEY ? 64 : CAP, q = p;
                        while (q < t.length() && q - p < max && in(e.kind, t.charAt(q))) q++;
                        spend(q - p + 1);
                        int len = q - p;
                        if (e.kind == KEY ? len < 8 : len == 0 || len == CAP) ok = false;
                        else if (e.kind == KEY && accept != null && !accept.test(t.substring(p, q))) ok = false;
                        else {
                            gs[i] = p;
                            gl[i] = len;
                            p = q;
                            i++;
                        }
                    }
                }
                if (ok) continue;
                while (top > 0) { // back up to the latest gap that can be longer
                    int g = stack[top - 1];
                    if (gl[g] < s[g].n && gs[g] + gl[g] < t.length()) {
                        gl[g]++;
                        spend(1);
                        p = gs[g] + gl[g];
                        i = g + 1;
                        break;
                    }
                    top--;
                }
                if (top == 0) return null;
            }
        }

        private String[] result() {
            List<String> got = new ArrayList<>();
            for (int i = 0; i < s.length; i++) if (s[i].kind >= INTS) got.add(t.substring(gs[i], gs[i] + gl[i]));
            return got.toArray(new String[0]);
        }
    }
}
