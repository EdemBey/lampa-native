package local.lampanative;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The pure part of Turbo: the page's hidden playlist read, its rows built, the hosts told apart. */
final class TurboRows {
    private TurboRows() {}

    // The marker PlayerJS splices into its base64: "//" then btoa("c/c/c") for every letter and digit.
    private static final String ALNUM = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    // One quality of a voice: "[720]https://...", "[auto]https://..." (a label, then the url).
    private static final Pattern PART = Pattern.compile("^\\s*\\[([^\\]]+)]\\s*(\\S+)");

    // PlayerJS hides its config as junk, then base64(JSON) with every "//" + btoa("c/c/c") marker taken back out.
    static JSONObject decode(String html) {
        int at = html.indexOf("new Player(\"");
        if (at < 0) return null;
        String s = html.substring(at + 12);
        int end = s.indexOf('"');
        s = end < 0 ? "" : s.substring(0, end);
        int start = s.indexOf("eyJ");
        if (start < 0) return null;
        String b64 = s.substring(start);
        for (char c : ALNUM.toCharArray()) {
            b64 = b64.replace("//" + Base64.getEncoder().encodeToString((c + "/" + c + "/" + c)
                .getBytes(StandardCharsets.UTF_8)), "");
        }
        b64 += "=".repeat((4 - b64.length() % 4) % 4);
        try {
            return new JSONObject(new String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException | JSONException e) {
            return null;
        }
    }

    // The asked episode's voices, one row per quality: a film is one flat voice list (sometimes a folder down), a
    // series is season -> episode -> voices. The playlist counts from 0, the app from 1.
    static List<Online.Row> rows(JSONArray file, String embed, String title, int season, int episode) {
        List<Online.Row> rows = new ArrayList<>();
        JSONObject first = file == null ? null : file.optJSONObject(0);
        JSONArray folded = first == null ? null : first.optJSONArray("folder");
        JSONObject inner = folded == null ? null : folded.optJSONObject(0);
        JSONArray voices;
        if (folded == null) {
            voices = file;
        } else if (inner == null || inner.optJSONArray("folder") == null) {
            voices = folded;
        } else {
            JSONObject se = file.optJSONObject(Math.max(season - 1, 0));
            JSONArray eps = se == null ? null : se.optJSONArray("folder");
            JSONObject ep = null;
            for (int i = 0; eps != null && i < eps.length() && ep == null; i++) {
                // turbo(): an episode's number is the first number in its title, else its place (episodeNum)
                if (season < 1 || episode < 1 ? i == 0 : episodeNum(eps.optJSONObject(i), i) == episode) ep = eps.optJSONObject(i);
            }
            voices = ep == null ? null : ep.optJSONArray("folder");
        }
        for (int i = 0; voices != null && i < voices.length(); i++) {
            JSONObject voice = voices.optJSONObject(i);
            if (voice == null) continue;
            String name = voice.optString("title").trim();
            if (name.isEmpty()) name = title; // filtred(): media.title || select_title
            List<String[]> parts = parts(voice.optString("file"));
            // "auto" is the whole manifest obrut itself plays: the voice's first line, its qualities after it.
            for (String[] p : parts) {
                if (p[0].toLowerCase(Locale.ROOT).contains("auto")) {
                    rows.add(row(title, name, p[0], p[1], embed));
                    break;
                }
            }
            List<String[]> rest = new ArrayList<>();
            for (String[] p : parts) {
                if (!p[0].toLowerCase(Locale.ROOT).contains("auto")) rest.add(p);
            }
            rest.sort((a, b) -> Integer.compare(number(b[0]), number(a[0]))); // highest first, no number last
            for (String[] p : rest) rows.add(row(title, name, p[0], p[1], embed));
        }
        return rows;
    }

    static int episodeNum(JSONObject ep, int i) {
        Matcher m = Pattern.compile("(\\d+)").matcher(ep == null ? "" : ep.optString("title"));
        try {
            return m.find() ? Integer.parseInt(m.group(1)) : i + 1;
        } catch (NumberFormatException e) {
            return i + 1; // JS would read a huge number; no episode has one
        }
    }

    private static int number(String label) {
        Matcher m = Pattern.compile("\\d{1,6}").matcher(label);
        return m.find() ? Integer.parseInt(m.group()) : -1;
    }

    // "[720]url,[1080]url,[auto]url" as its labels and urls; a part without one of ours is dropped.
    private static List<String[]> parts(String file) {
        List<String[]> out = new ArrayList<>();
        for (String part : file.split(",")) {
            Matcher m = PART.matcher(part);
            if (!m.find() || !m.group(2).startsWith("https://")) continue;
            out.add(new String[] {m.group(1).trim(), m.group(2)});
        }
        return out;
    }

    private static Online.Row row(String title, String voice, String label, String url, String embed) {
        String quality = label.matches("\\d{2,4}") ? label + "p" : label;
        return new Online.Row("Turbo", title, voice, quality, "", url, embed, Map.of());
    }

    static String host(URI uri) {
        String h = uri.getHost();
        return h == null ? "" : h.toLowerCase(Locale.ROOT);
    }


    // The obrut stream link's answer: its Location as the CDN link the player gets, null when it names no CDN host over
    // https. z.superdupercdn.com often stalls 20+ s from home networks before redirecting to its edge, and the edge
    // serves the same path, so the player gets the edge host directly.
    // shortcut: the edge name is hard-coded (always lucky.z so far); look it up again if the CDN renames it.
    static String edge(URI target, String location) {
        URI next = target.resolve(location);
        String to = host(next);
        if (!"https".equals(next.getScheme()) || !cdn(to)) return null;
        if (to.equals("z.superdupercdn.com")) {
            return "https://lucky.z.superdupercdn.com" + next.getRawPath()
                + (next.getRawQuery() == null ? "" : "?" + next.getRawQuery());
        }
        return next.toString();
    }

    // The embed url comes from a third-party API: https on obrut only.
    static boolean trusted(String url) {
        try {
            URI u = URI.create(url);
            return "https".equals(u.getScheme()) && obrut(host(u));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // obrut.show and its subdomains, superdupercdn.com and its own.
    static boolean obrut(String host) {
        return host.equals("obrut.show") || host.endsWith(".obrut.show");
    }

    static boolean cdn(String host) {
        return host.equals("superdupercdn.com") || host.endsWith(".superdupercdn.com");
    }
}
