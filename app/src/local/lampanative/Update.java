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

    static final String HAND = "Your build was made by hand (another signature), so it can't be updated from here. See README, Updating.";
    static final String ALLOW = "Let LampaX install apps (Fire TV: Settings > My Fire TV > Developer options > "
        + "Install unknown apps), then press OK on Update again.";
    static final long MAX_BYTES = 20 << 20; // an APK of ours: under 1 MB, the cronet one about 6 MB
    static final int NOTES_CHARS = 80; // three lines beside the rows
    private static final Pattern VERSION = Pattern.compile("v?(\\d+(?:\\.\\d+)+)(?:-\\d+-g[0-9a-f]+)?");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]*)]\\([^)]*\\)");

    // A release: its notes as the row shows them (cut once, when read: that is all Settings keeps of them), and its APK's bytes, address and SHA-256 (hex).
    record Release(String tag, String notes, long size, String url, String sha256) {
        // Kept between two openings of Settings.
        String json() {
            try {
                return new JSONObject().put("tag", tag).put("notes", notes).put("size", size)
                    .put("url", url).put("sha256", sha256).toString();
            } catch (JSONException e) {
                throw new IllegalStateException(e); // only a NaN number or a null key throws
            }
        }

        static Release of(String json) {
            try {
                JSONObject o = new JSONObject(json);
                return new Release(o.getString("tag"), o.getString("notes"), o.getLong("size"),
                    o.getString("url"), o.getString("sha256"));
            } catch (JSONException e) {
                return null; // none kept
            }
        }
    }

    // The build's releases: repo is its UPDATE_REPO, "owner/name".
    static String api(String repo) {
        return "https://api.github.com/repos/" + repo + "/releases/latest";
    }

    // The page of the latest release: it leads to .../releases/tag/<tag>. Asked first, at every start: the API answers only 60
    // times an hour per address, which everyone behind one provider's address or a VPN shares.
    static String page(String repo) {
        return "https://github.com/" + repo + "/releases/latest";
    }

    // The tag in that page's Location, "" when there is none (no release yet).
    static String tag(String location) {
        int at = location == null ? -1 : location.indexOf("/releases/tag/");
        return at < 0 ? "" : location.substring(at + "/releases/tag/".length());
    }

    // The release in releases/latest's answer: null unless its tag is a version and an asset lampa-native-*.apk has a
    // SHA-256 digest, a size and a GitHub address.
    static Release parse(String json) {
        return parse(json, false);
    }

    // cronet: this box needs the APK with Cronet inside (below Android 14, app/build.sh CRONET=1), lampa-native-*-cronet.apk;
    // else the plain one. A release that has no cronet APK (before v1.2) still updates such a box, to its plain APK.
    static Release parse(String json, boolean cronet) {
        Release own = pick(json, cronet);
        return own != null || !cronet ? own : pick(json, false);
    }

    // DDD Player Plus's releases (Playback offers it when another player is picked); its APK: app-release.apk, 50 MB
    static final String PLAYER_REPO = "EdemBey/dddplayer";
    static final long PLAYER_MAX_BYTES = 150 << 20;

    // The player's latest release: its first APK with a digest, size and GitHub address; null: none
    static Release player(String json) {
        return pick(json, n -> n.endsWith(".apk"), PLAYER_MAX_BYTES);
    }

    // The APK for this Android: below 9 only lampa-native-*-legacy.apk or lampax-mobile-*-legacy.apk (the others are minSdk 28 and can't install there),
    // with no fallback; from 9 up as parse(json, cronet) with cronet below Android 14.
    static Release parse(String json, int sdk) {
        return sdk < 28 ? pick(json, n -> n.matches("(lampa-native|lampax-mobile)-.*-legacy\\.apk"), MAX_BYTES) : parse(json, sdk < 34);
    }

    private static Release pick(String json, boolean cronet) {
        return pick(json, n -> n.matches("(lampa-native|lampax-mobile)-.*\\.apk") && !n.endsWith("-legacy.apk") && n.endsWith("-cronet.apk") == cronet, MAX_BYTES);
    }

    private static Release pick(String json, java.util.function.Predicate<String> named, long max) {
        try {
            JSONObject o = new JSONObject(json);
            String tag = o.getString("tag_name");
            if (version(tag) == null) return null;
            String body = o.isNull("body") ? "" : o.getString("body");
            JSONArray assets = o.getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                String digest = a.isNull("digest") ? "" : a.getString("digest");
                String url = a.getString("browser_download_url");
                long size = a.getLong("size");
                String name = a.getString("name");
                if (named.test(name) && digest.matches("sha256:[0-9a-f]{64}") && size > 0 && size <= max && github(url)) {
                    return new Release(tag, notes(body), size, url, digest.substring(7));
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
                && (h.equals("github.com") || h.endsWith(".githubusercontent.com"));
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

    // Whether this start is the first of a newer version. was: the one that ran last, "" when that was not kept yet (2.1.1 and before):
    // updated says then that the app was put over another.
    static boolean arrived(String was, String now, boolean updated) {
        return updated && (was.isEmpty() || newer(now, was));
    }

    // newer(), and a build whose own version isn't one (a bare commit hash, "dev") is older than any release: LampaX Mobile's first tagged release.
    static boolean newerOrUnknown(String tag, String have) {
        return version(have) == null ? version(tag) != null : newer(tag, have);
    }

    static String shown(String v) {
        return v.startsWith("v") ? v.substring(1) : v;
    }

    // The "## New" bullets of the notes as a short list: each one's bold lead (or its words up to the first colon, dash or
    // full stop), as many as fit; "" when there is no such section (GitHub's own "## New Contributors" isn't one).
    static String notes(String body) {
        StringBuilder out = new StringBuilder();
        boolean in = false;
        for (String line : body.split("\\R")) {
            if (line.startsWith("## ")) {
                in = line.strip().equals("## New");
                continue;
            }
            if (!in || !(line.startsWith("- ") || line.startsWith("* "))) continue; // a bullet under a bullet isn't one
            String head = head(line.substring(2));
            if (head.isEmpty()) continue;
            if (out.length() > 0 && out.length() + 2 + head.length() > NOTES_CHARS) return out.append(Lang.t(" and more")).toString();
            out.append(out.length() > 0 ? ", " : "").append(head);
        }
        return out.toString();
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
        s = s.replace("*", "").replaceAll("[.:,\\s]+$", "");
        if (s.length() <= NOTES_CHARS) return s;
        int space = s.lastIndexOf(' ', NOTES_CHARS - 1);
        return s.substring(0, space > 0 ? space : NOTES_CHARS - 1) + "…";
    }

    // The row's value, and the paragraphs at the right of Settings (headline, detail, then warn in orange).
    static String out(Release r) {
        return Lang.f("{v} is out", "v", shown(r.tag()));
    }

    static String headline(Release r, String have) {
        return out(r) + ". " + Lang.f("You have {v}.", "v", shown(have));
    }

    static String[] detail(Release r) {
        String load = Lang.f("{size} from GitHub. OK downloads it and Fire TV asks to install. Your settings and history stay.",
            "size", size(r.size()));
        if (r.notes().isEmpty()) return new String[] {load};
        return new String[] {Lang.f("New: {notes}", "notes", r.notes()) + (r.notes().endsWith("…") ? "" : "."), load};
    }

    static String warn(Release r, boolean askInstall) {
        return askInstall ? Lang.t("The first time, Fire TV asks to let LampaX install apps.") : "";
    }

    static String size(long bytes) {
        return bytes < 1 << 20 ? Lang.f("{n} KB", "n", String.valueOf(Math.round(bytes / 1024.0)))
            : Lang.f("{n} MB", "n", String.format(Locale.ROOT, "%.1f", bytes / 1048576.0));
    }

    // Why the downloaded APK must not be installed, null when it may: it is ours, signed by whoever signed this build
    // (else Android refuses the update in place), and newer.
    static String refusal(String pkg, long code, Set<?> certs, String ownPkg, long ownCode, Set<?> ownCerts) {
        if (!pkg.equals(ownPkg)) return Lang.t("That isn't LampaX, so it wasn't installed.");
        if (certs.isEmpty()) return Lang.t("Couldn't tell who signed the download, so it wasn't installed.");
        if (!certs.equals(ownCerts)) return Lang.t(HAND);
        return code > ownCode ? null : Lang.t("That isn't newer than what you have.");
    }

    // What to say when Android ends an install with a PackageInstaller.STATUS_FAILURE…; null: nothing, the user refused.
    static String failed(int status, String message) {
        return switch (status) {
            case 3 -> message != null && message.contains("VERIFICATION") ? Lang.t("Fire TV blocked the update: ") + message : null; // ABORTED
            case 5 -> Lang.t(HAND); // CONFLICT: the APK installed has another signature
            case 6 -> Lang.t("Not enough free space for the update."); // STORAGE
            default -> message == null ? Lang.t("Couldn't install the update.") : Lang.f("Couldn't install the update: {m}", "m", message);
        };
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x));
        return s.toString();
    }
}
