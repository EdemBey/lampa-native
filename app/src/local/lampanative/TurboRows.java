package local.lampanative;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.function.UnaryOperator;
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
    // series is season -> episode -> voices. The playlist counts from 0, the app from 1. A series row's size is its
    // place "season:episode" (from 0, the helper's s and ep): what /turbo/voiceovers is asked with; a film's is "".
    static List<Online.Row> rows(JSONArray file, String embed, String title, int season, int episode) {
        JSONObject first = file == null ? null : file.optJSONObject(0);
        JSONArray folded = first == null ? null : first.optJSONArray("folder");
        JSONObject inner = folded == null ? null : folded.optJSONObject(0);
        if (folded == null) return voiceRows(file, embed, title, "");
        if (inner == null || inner.optJSONArray("folder") == null) return voiceRows(folded, embed, title, "");
        int si = Math.max(season - 1, 0);
        JSONObject se = file.optJSONObject(si);
        JSONArray eps = se == null ? null : se.optJSONArray("folder");
        for (int i = 0; eps != null && i < eps.length(); i++) {
            // turbo(): an episode's number is the first number in its title, else its place (episodeNum)
            if (season < 1 || episode < 1 ? i == 0 : episodeNum(eps.optJSONObject(i), i) == episode) {
                return voiceRows(eps.optJSONObject(i).optJSONArray("folder"), embed, title, si + ":" + i);
            }
        }
        return new ArrayList<>();
    }

    // One episode's (or a film's) voices as rows, "auto" first, then the qualities best first.
    static List<Online.Row> voiceRows(JSONArray voices, String embed, String title, String place) {
        List<Online.Row> rows = new ArrayList<>();
        Map<String, Integer> seen = new java.util.HashMap<>();
        for (int i = 0; voices != null && i < voices.length(); i++) {
            JSONObject voice = voices.optJSONObject(i);
            if (voice == null) continue;
            String name = voice.optString("title").trim();
            if (name.isEmpty()) name = title; // filtred(): media.title || select_title
            // Two voices of one name (Goliath S3: "TVShows" English and Russian) would merge, rows go by name: the later
            // ones get " 2", " 3", as the plugin's shape() numbers them (turbo(), online_mod.js).
            int n = seen.merge(name, 1, Integer::sum);
            if (n > 1) name = name + " " + n;
            List<String[]> parts = parts(voice.optString("file"));
            // "auto" is the whole manifest obrut itself plays: the voice's first line, its qualities after it.
            for (String[] p : parts) {
                if (p[0].toLowerCase(Locale.ROOT).contains("auto")) {
                    rows.add(row(title, name, p[0], p[1], embed, place));
                    break;
                }
            }
            List<String[]> rest = new ArrayList<>();
            for (String[] p : parts) {
                if (!p[0].toLowerCase(Locale.ROOT).contains("auto")) rest.add(p);
            }
            rest.sort((a, b) -> Integer.compare(number(b[0]), number(a[0]))); // highest first, no number last
            for (String[] p : rest) rows.add(row(title, name, p[0], p[1], embed, place));
        }
        return rows;
    }

    // turbo.mjs /turbo/voiceovers: file[s].folder[ep].folder, from the request's own s and ep (from 0); null when not there.
    static JSONArray episodeVoices(JSONArray file, int s, int ep) {
        JSONObject se = file == null || s < 0 ? null : file.optJSONObject(s);
        JSONArray eps = se == null ? null : se.optJSONArray("folder");
        JSONObject item = eps == null || ep < 0 ? null : eps.optJSONObject(ep);
        return item == null ? null : item.optJSONArray("folder");
    }

    // The episode whose voices hold the stream link u, for a request that carries no s and ep; null when none does.
    static JSONArray episodeOf(JSONArray file, String u) {
        for (int s = 0; u != null && !u.isEmpty() && file != null && s < file.length(); s++) {
            JSONObject se = file.optJSONObject(s);
            JSONArray eps = se == null ? null : se.optJSONArray("folder");
            for (int e = 0; eps != null && e < eps.length(); e++) {
                JSONArray voices = episodeVoices(file, s, e);
                for (int v = 0; voices != null && v < voices.length(); v++) {
                    for (String[] p : parts(voices.optJSONObject(v) == null ? "" : voices.optJSONObject(v).optString("file"))) {
                        if (p[1].equals(u)) return voices;
                    }
                }
            }
        }
        return null;
    }

    // A series' playlist: season -> episode -> voices (rows()' third shape).
    static boolean series(JSONArray file) {
        JSONObject first = file == null ? null : file.optJSONObject(0);
        JSONArray folded = first == null ? null : first.optJSONArray("folder");
        JSONObject inner = folded == null ? null : folded.optJSONObject(0);
        return inner != null && inner.optJSONArray("folder") != null;
    }

    // seasonSpan() of the plugin's turbo(): each season's [min, max] episode number (episodeNum), null for an empty one.
    static int[][] span(JSONArray file) {
        int[][] out = new int[file.length()][];
        for (int i = 0; i < file.length(); i++) {
            JSONObject se = file.optJSONObject(i);
            JSONArray eps = se == null ? null : se.optJSONArray("folder");
            for (int j = 0; eps != null && j < eps.length(); j++) {
                int n = episodeNum(eps.optJSONObject(j), j);
                out[i] = out[i] == null ? new int[] {n, n} : new int[] {Math.min(out[i][0], n), Math.max(out[i][1], n)};
            }
        }
        return out;
    }

    // A row's place "season:episode" back as numbers; null for a film's row.
    static int[] place(String size) {
        Matcher m = Pattern.compile("^(\\d{1,6}):(\\d{1,6})$").matcher(size == null ? "" : size);
        return m.find() ? new int[] {Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))} : null;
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

    private static Online.Row row(String title, String voice, String label, String url, String embed, String place) {
        String quality = label.matches("\\d{2,4}") ? label + "p" : label;
        return new Online.Row("Turbo", title, voice, quality, place, url, embed, Map.of());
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

    // The user's fields filled from a kinobox Turbo iframe (https://<domain>/embed/<id>/...): [domain, id], null when it
    // is not that shape. The host is kept whole (92d73433.obrut.show), which ownEmbed takes as it is.
    static String[] ownParts(String embed) {
        if (embed == null) return null;
        Matcher m = Pattern.compile("^https://([^/]+\\.obrut\\.show)/embed/([^/]+)/").matcher(embed);
        return m.find() ? new String[]{m.group(1), m.group(2)} : null;
    }

    // The user's own obrut link (Settings → Turbo domain, Turbo id): obrut opens a title by its Kinopoisk or IMDb id
    // itself (/embed/<id>/kinopoisk/6712328 is the same Clayface page as /embed/<id>/content/1gDO4ETM; checked
    // 2026-12-03, an unknown id answers 404), so no catalog id is needed. A bare subdomain gets .obrut.show; "" when a
    // setting or both title ids are missing.
    static String ownEmbed(String domain, String id, int kp, String imdb) {
        String d = domain == null ? "" : domain.trim().replaceFirst("^https?://", "").replaceAll("/.*", "");
        String i = id == null ? "" : id.trim();
        String tt = imdb == null ? "" : imdb.trim();
        if (d.isEmpty() || i.isEmpty()) return "";
        if (!d.contains(".")) d += ".obrut.show";
        if (kp > 0) return "https://" + d + "/embed/" + i + "/kinopoisk/" + kp;
        return tt.matches("tt\\d+") ? "https://" + d + "/embed/" + i + "/imdb/" + tt : "";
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

    // How many voices the rows of one episode name.
    static int voices(List<Online.Row> rows) {
        return (int) rows.stream().map(Online.Row::voice).distinct().count();
    }

    // dddVoiceovers() of turbo.mjs: one entry per voice of the episode, "auto" (else the best quality) its own stream,
    // the qualities best first; the voice holding row url u is selected, else the first. link(url) is the proxy's address.
    static String voiceovers(List<Online.Row> rows, String u, UnaryOperator<String> link) throws JSONException {
        Map<String, List<Online.Row>> by = new LinkedHashMap<>();
        for (Online.Row r : rows) by.computeIfAbsent(r.voice(), k -> new ArrayList<>()).add(r);
        JSONArray out = new JSONArray();
        boolean any = false;
        for (Map.Entry<String, List<Online.Row>> v : by.entrySet()) {
            List<Online.Row> quals = new ArrayList<>();
            Online.Row auto = null;
            for (Online.Row r : v.getValue()) {
                if (r.quality().toLowerCase(Locale.ROOT).contains("auto")) {
                    if (auto == null) auto = r;
                } else if (number(r.quality()) >= 0) {
                    quals.add(r);
                }
            }
            quals.sort((a, b) -> Integer.compare(number(b.quality()), number(a.quality())));
            if (auto == null && !quals.isEmpty()) auto = quals.get(0);
            if (auto == null) continue;
            boolean selected = v.getValue().stream().anyMatch(r -> r.url().equals(u));
            any |= selected;
            JSONArray qualities = new JSONArray();
            for (Online.Row r : quals) {
                qualities.put(new JSONObject().put("name", number(r.quality()) + "p").put("url", link.apply(r.url())));
            }
            out.put(new JSONObject().put("id", v.getKey()).put("name", v.getKey()).put("selected", selected)
                .put("url", link.apply(auto.url())).put("qualities", qualities));
        }
        if (!any && out.length() > 0) out.getJSONObject(0).put("selected", true);
        return new JSONObject().put("voiceovers", out).toString();
    }

    // The playlist with every URI absolute (proxyPlaylist() of turbo.mjs without its CDN proxy: the player and the
    // app share a device), a URI="" inside a tag too.
    static String absolute(String text, String playlistUrl) {
        StringBuilder out = new StringBuilder(text.length() + 256);
        for (String line : text.split("\n", -1)) {
            String t = line.trim();
            if (t.startsWith("#")) {
                Matcher m = Pattern.compile("URI=\"([^\"]*)\"").matcher(line);
                StringBuffer b = new StringBuffer();
                while (m.find()) {
                    String r = Web.resolve(m.group(1), playlistUrl);
                    m.appendReplacement(b, Matcher.quoteReplacement(r == null ? m.group() : "URI=\"" + r + "\""));
                }
                m.appendTail(b);
                out.append(b);
            } else {
                String r = t.isEmpty() ? null : Web.resolve(t, playlistUrl);
                out.append(r == null ? line : r);
            }
            out.append('\n');
        }
        return out.toString().stripTrailing() + "\n";
    }

    // The edge link of one quality derived from another's, as getStream (~17236): same directory and audio track,
    // base + N + ".mp4:hls:manifest" + track + ".m3u8"; null when the link has no such shape.
    static String derived(String edge, int n) {
        int q = edge.indexOf('?');
        String path = q < 0 ? edge : edge.substring(0, q);
        Matcher m = Pattern.compile("(-v\\d+-a\\d+)\\.m3u8$").matcher(path);
        return path.lastIndexOf('/') < 0 ? null
            : path.substring(0, path.lastIndexOf('/') + 1) + n + ".mp4:hls:manifest" + (m.find() ? m.group(1) : "") + ".m3u8";
    }

    // ---- the plugin's own-server routes (turbo.mjs), served to Lampa itself by LampaX Mobile ------------------------

    // slim(): only what online_mod needs, titles and quality strings, no ads or player options.
    static JSONArray slim(JSONArray list) throws JSONException {
        JSONArray out = new JSONArray();
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject n = list.optJSONObject(i);
            JSONObject o = new JSONObject();
            if (n != null && n.has("title")) o.put("title", n.get("title"));
            if (n != null && !n.optString("t1").isEmpty()) o.put("t1", n.get("t1"));
            if (n != null && !n.optString("file").isEmpty()) o.put("file", n.get("file"));
            if (n != null && n.optJSONArray("folder") != null) o.put("folder", slim(n.optJSONArray("folder")));
            out.put(o);
        }
        return out;
    }

    record Track(int n, String name) {}

    // Bandwidth and resolution from the CDN's own hls.m3u8.
    private static final Map<Integer, String[]> QUALITY = Map.of(240, new String[] {"406000", "426x240"},
        360, new String[] {"696000", "640x360"}, 480, new String[] {"1328000", "854x480"},
        720, new String[] {"2892000", "1280x720"}, 1080, new String[] {"5592000", "1920x1080"});

    static boolean knownQuality(int q) {
        return QUALITY.containsKey(q);
    }

    // masterPlaylist(): each voice is an audio rendition of the same file, each quality a video variant.
    static String masterPlaylist(String base, List<Track> tracks, int def, int[] qualities, int audioQ) {
        StringBuilder b = new StringBuilder("#EXTM3U\n");
        for (Track t : tracks) {
            String name = Web.jsTrim(t.name().replaceAll("[\"\\r\\n,]", " "));
            if (name.length() > 80) name = name.substring(0, 80);
            b.append("#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aud\",NAME=\"").append(name).append("\",DEFAULT=")
                .append(t.n() == def ? "YES" : "NO").append(",AUTOSELECT=YES,URI=\"").append(base).append(audioQ)
                .append(".mp4:hls:manifest-v1-a").append(t.n()).append(".m3u8\"\n");
        }
        int[] sorted = qualities.clone();
        java.util.Arrays.sort(sorted);
        for (int q : sorted) {
            String[] known = QUALITY.get(q);
            if (known == null) continue;
            b.append("#EXT-X-STREAM-INF:BANDWIDTH=").append(known[0]).append(",RESOLUTION=").append(known[1])
                .append(",AUDIO=\"aud\"\n").append(base).append(q).append(".mp4:hls:manifest-v1.m3u8\n");
        }
        return b.toString();
    }

    // cdnProxyUrl(): a CDN url as this server's own, so the page's player never asks the CDN itself.
    static String cdnProxyUrl(String cdnUrl, String base) {
        Web.Url u = Web.parse(cdnUrl);
        return u == null ? cdnUrl : base + "/turbo/cdn/" + u.host() + u.path() + u.search();
    }

    private static String proxied(String resolved, String base) {
        Web.Url u = Web.parse(resolved);
        return u != null && cdn(u.host()) ? cdnProxyUrl(resolved, base) : resolved;
    }

    // proxyPlaylist(): each URI resolved against the playlist's address, the CDN's ones through cdnProxyUrl.
    static String proxyPlaylist(String text, String playlistUrl, String base) {
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.startsWith("#")) {
                Matcher m = Pattern.compile("URI=\"([^\"]*)\"").matcher(line);
                StringBuffer b = new StringBuffer();
                while (m.find()) {
                    String r = Web.resolve(m.group(1), playlistUrl);
                    m.appendReplacement(b, Matcher.quoteReplacement(r == null ? m.group() : "URI=\"" + proxied(r, base) + "\""));
                }
                m.appendTail(b);
                lines[i] = b.toString();
            } else {
                String t = Web.jsTrim(line);
                String r = t.isEmpty() ? null : Web.resolve(t, playlistUrl);
                if (r != null) lines[i] = proxied(r, base);
            }
        }
        return String.join("\n", lines);
    }
}
