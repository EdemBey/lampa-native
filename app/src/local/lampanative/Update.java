package local.lampanative;

import java.net.URI;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Settings → Update: what GitHub's latest release says (its notes, its APK and the APK's digest), whether it is newer than
 * this build, the words Settings shows for it, and what has to hold before the APK is handed to Android. No android.*:
 * tested on the Mac (UpdateTest). The reading and installing are Updater's.
 */
final class Update {
    private Update() {}

    static final String API = "https://api.github.com/repos/fedossayenko/lampa-native/releases/latest";
    // The release key's certificate (SHA-256 of its DER, as apksigner prints it). A build with another one was made by
    // hand: Android refuses an update signed with a different key, so that is said before anything is downloaded. If the
    // release key ever changes this goes stale, and the signature read from the download itself still decides.
    static final String CERT = "b4cd5cfcf0ee9f778038ec2b892d211c4638c4bab16156fa242b54ec10fb822e";
    static final long EVERY_MS = 4 * 3_600_000L; // Settings asks GitHub at most this often (60 requests an hour per address)
    static final String HAND = "This build was made by hand, so it can't be updated from here (README, Updating).";
    static final int MAX_BYTES = 100 << 20; // an APK of ours is a few hundred KB
    static final int NOTES_CHARS = 80; // the board's two lines
    private static final Pattern VERSION = Pattern.compile("v?(\\d+(?:\\.\\d+)+)(?:-\\d+-g[0-9a-f]+)?(?:-dirty)?");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]*)]\\([^)]*\\)");

    // The release's tag, its notes as written (cut at 4000 characters) and its APK: name, bytes, address, SHA-256 (hex).
    record Release(String tag, String body, String name, long size, String url, String sha256) {
        String notes() {
            return Update.notes(body);
        }

        // What is kept between two openings of Settings: GitHub's own shape, cut to what parse reads.
        String json() {
            try {
                return new JSONObject().put("tag_name", tag).put("body", body).put("assets", new JSONArray().put(
                    new JSONObject().put("name", name).put("size", size).put("digest", "sha256:" + sha256)
                        .put("browser_download_url", url))).toString();
            } catch (JSONException e) {
                throw new IllegalStateException(e); // only a NaN number or a null key throws
            }
        }
    }

    // The release in releases/latest's answer (or json() of one): null unless its tag is a version and an asset
    // lampa-native-*.apk has a SHA-256 digest, a size and a GitHub address.
    static Release parse(String json) {
        try {
            JSONObject o = new JSONObject(json);
            String tag = o.getString("tag_name");
            if (version(tag) == null) return null;
            String body = o.isNull("body") ? "" : o.getString("body");
            JSONArray assets = o.getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                String name = a.getString("name");
                String digest = a.isNull("digest") ? "" : a.getString("digest");
                String url = a.getString("browser_download_url");
                long size = a.getLong("size");
                if (name.matches("lampa-native-.*\\.apk") && digest.matches("sha256:[0-9a-f]{64}") && size > 0
                    && size <= MAX_BYTES && github(url)) {
                    return new Release(tag, body.length() > 4000 ? body.substring(0, 4000) : body, name, size, url,
                        digest.substring(7));
                }
            }
        } catch (JSONException e) {
            // not a release we can use
        }
        return null;
    }

    // https on GitHub's own hosts (the download is a redirect from github.com to githubusercontent.com).
    static boolean github(String url) {
        try {
            URI u = URI.create(url);
            String h = u.getHost();
            return "https".equals(u.getScheme()) && u.getUserInfo() == null && h != null
                && (h.equals("github.com") || h.endsWith(".github.com") || h.endsWith(".githubusercontent.com"));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // "v0.2.0" or git describe's "v0.2.0-5-gabc1234" as numbers (0, 2, 0); null for "dev" or a bare hash.
    static int[] version(String v) {
        Matcher m = VERSION.matcher(v);
        if (!m.matches()) return null;
        String[] parts = m.group(1).split("\\.");
        int[] n = new int[parts.length];
        for (int i = 0; i < n.length; i++) {
            try {
                n[i] = Integer.parseInt(parts[i]);
            } catch (NumberFormatException e) {
                return null; // a part too big for an int
            }
        }
        return n;
    }

    // The tag is a later version than the one this build is (or is past: v0.2.0-5-g… is v0.2.0 and five commits).
    static boolean newer(String tag, String have) {
        int[] a = version(tag), b = version(have);
        if (a == null || b == null) return false;
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? a[i] : 0, y = i < b.length ? b[i] : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    static String shown(String v) {
        return v.startsWith("v") ? v.substring(1) : v;
    }

    // The "## New" bullets of the notes as a short list: each one's bold lead (or its words up to the first colon, dash or
    // full stop), as many as fit; "" when there is no such section.
    static String notes(String body) {
        StringBuilder out = new StringBuilder();
        boolean in = false, more = false;
        for (String line : body.split("\\R")) {
            String t = line.strip();
            if (t.startsWith("## ")) {
                in = t.equals("## New");
                continue;
            }
            if (!in || !(t.startsWith("- ") || t.startsWith("* "))) continue;
            String head = head(t.substring(2));
            if (head.isEmpty() || more) continue;
            if (out.length() > 0 && out.length() + 2 + head.length() > NOTES_CHARS) {
                more = true;
                continue;
            }
            out.append(out.length() > 0 ? ", " : "").append(head);
        }
        String s = out.length() > NOTES_CHARS ? out.substring(0, NOTES_CHARS - 1) + "…" : out.toString();
        return more ? s + " and more" : s;
    }

    private static String head(String bullet) {
        String s = LINK.matcher(bullet.replace("`", "")).replaceAll("$1").strip();
        int end = s.startsWith("**") ? s.indexOf("**", 2) : -1;
        if (end > 0) s = s.substring(2, end);
        else {
            for (String cut : new String[] {" — ", ": ", ". ", " ("}) {
                int at = s.indexOf(cut);
                if (at > 0) s = s.substring(0, at);
            }
        }
        return s.replace("*", "").replaceAll("[.:,\\s]+$", "");
    }

    // The notes mention setup.sh: the worker needs it run again too (README, Updating).
    static boolean setup(String body) {
        return body.contains("setup.sh");
    }

    // The row's value, and the lines at the right of Settings (headline, detail, then warn in orange).
    static String out(Release r) {
        return shown(r.tag()) + " is out";
    }

    static String headline(Release r, String have) {
        return out(r) + ". You have " + shown(have) + ".";
    }

    static String detail(Release r, boolean byHand) {
        String notes = r.notes();
        String load = byHand ? "" : size(r.size()) + " from GitHub. OK downloads it and Fire TV asks to install. Your "
            + "settings and history stay.";
        return notes.isEmpty() ? load : load.isEmpty() ? "New: " + notes + "." : "New: " + notes + ".\n\n" + load;
    }

    static String warn(Release r, boolean byHand, boolean askInstall) {
        if (byHand) return HAND;
        String setup = setup(r.body()) ? "Your worker needs ./setup.sh run again after this (README, Updating)." : "";
        String ask = askInstall ? "The first time, Fire TV asks to let Lampa Native install apps." : "";
        return setup.isEmpty() || ask.isEmpty() ? setup + ask : setup + "\n" + ask;
    }

    static String size(long bytes) {
        return bytes < 1 << 20 ? Math.round(bytes / 1024.0) + " KB" : String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0);
    }

    // Signed with something other than the release key.
    static boolean byHand(Set<String> certs) {
        return !certs.equals(Set.of(CERT));
    }

    // Why the downloaded APK must not be installed, null when it may: it is ours, signed by whoever signed this build
    // (else Android refuses the update in place), and newer.
    static String refusal(String pkg, long code, Set<String> certs, String ownPkg, long ownCode, Set<String> ownCerts) {
        if (!pkg.equals(ownPkg)) return "That isn't Lampa Native, so it wasn't installed.";
        if (certs.isEmpty()) return "Couldn't tell who signed the download, so it wasn't installed.";
        if (!certs.equals(ownCerts)) return HAND;
        return code > ownCode ? null : "That isn't newer than what you have.";
    }

    static boolean due(long now, long at) {
        return at <= 0 || now < at || now - at >= EVERY_MS;
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x));
        return s.toString();
    }
}
