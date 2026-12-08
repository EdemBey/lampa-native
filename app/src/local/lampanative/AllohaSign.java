package local.lampanative;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The pure part of Alloha's signing (mirrors alloha-sign.mjs): the Borth header and the episode's key. */
final class AllohaSign {
    private AllohaSign() {}

    // The lower-case host of an address, "" when it names none (a data: URI, a name with a space, a registry name).
    static String hostOf(String url) {
        try {
            String h = URI.create(url).getHost();
            return h == null ? "" : h.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    // An empty host is never trusted: it would equal the empty host of every address that names none.
    static void trust(java.util.Set<String> hosts, String url) {
        String h = hostOf(url);
        if (!h.isEmpty()) hosts.add(h);
    }

    // A segment's address: https, no port, no user, and a host the playlists named.
    static boolean cdn(java.util.Set<String> hosts, String url) {
        try {
            URI u = URI.create(url);
            String h = hostOf(url);
            return "https".equals(u.getScheme()) && u.getPort() < 0 && u.getUserInfo() == null && !h.isEmpty()
                && hosts.contains(h);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // A bounded memory: past max entries, some go (shortcut: arbitrary ones, not the oldest — a ConcurrentHashMap keeps
    // no order; an episode re-puts its page on every resolve, so one dropped is only asked again).
    static void cap(Map<String, String> m, int max) {
        for (java.util.Iterator<String> it = m.keySet().iterator(); m.size() > max && it.hasNext(); ) {
            it.next();
            it.remove();
        }
    }

    // The fingerprint hash of the browser the player expects: the Borth header and the vanilla /sarn handshake use it.
    static final String YB = "e25a003f3c581b3202043118d9aa32bbfbfe66857bdae8a4d6d0334092cd99ad";

    // The Borth header: the page's viewport fingerprint, shuffled twice and knit through, behind the hash above.
    static String borthFor(String viewport) {
        return YB + "|" + shuffle(weave(weave(viewport, AllohaSign::bitLength, false), AllohaSign::trailingZeros, true));
    }

    private interface Group {
        int of(int i, int k);
    }

    // app.js YX: the characters move along the odd steps modulo a prime past the length.
    static String shuffle(String s) {
        int n = s.length();
        if (n <= 1) return s;
        int p = Math.max(2, n + 1);
        while (!isPrime(p)) p++;
        boolean[] used = new boolean[n];
        int[] order = new int[n];
        int cur = 0;
        int k = 0;
        while (k < n) {
            cur = (cur + 2) % p;
            if (cur < n && !used[cur]) {
                order[k++] = cur;
                used[cur] = true;
            }
        }
        char[] out = new char[n];
        for (int i = 0; i < n; i++) out[order[i]] = s.charAt(i);
        return new String(out);
    }

    private static boolean isPrime(int n) {
        if (n < 2) return false;
        if (n % 2 == 0) return n == 2;
        for (int d = 3; (long) d * d <= n; d += 2) if (n % d == 0) return false;
        return true;
    }

    // app.js YS and Yg: the characters are grouped by a bit property of their index and the groups are laid down.
    private static String weave(String s, Group group, boolean up) {
        int n = s.length();
        if (n <= 1) return s;
        int k = 0;
        while ((1 << k) < n) k++;
        int[] count = new int[k + 1];
        for (int i = 0; i < n; i++) count[group.of(i, k)]++;
        String[] parts = new String[k + 1];
        int pos = 0;
        for (int step = 0; step <= k; step++) {
            int g = up ? step : k - step;
            parts[g] = s.substring(pos, pos + count[g]);
            pos += count[g];
        }
        int[] at = new int[k + 1];
        char[] out = new char[n];
        for (int i = 0; i < n; i++) {
            int g = group.of(i, k);
            out[i] = parts[g].charAt(at[g]++);
        }
        return new String(out);
    }

    private static int bitLength(int c, int k) {
        return 32 - Integer.numberOfLeadingZeros(c);
    }

    private static int trailingZeros(int c, int k) {
        return c == 0 ? k : Integer.numberOfTrailingZeros(c);
    }

    // One key per episode: every cache here is keyed by it, so two episodes must never collide. The player's
    // cache-busting parameters are ignored; the film's ids, the translation and the episode number are not.
    static String episodeKey(String src) {
        try {
            URI u = URI.create(src);
            return u.getHost() + u.getPath() + "?token_movie=" + param(src, "token_movie") + "&token=" + param(src, "token")
                + "&id=" + param(src, "id") + "&translation=" + param(src, "translation")
                + "&season=" + param(src, "season") + "&episode=" + param(src, "episode");
        } catch (IllegalArgumentException e) {
            return src; // not an address: the row itself is the key
        }
    }

    // The plugin's iframe for one episode of a series (online_mod.js, filtred()): without season and episode the page
    // answers its first episode whatever was picked. A film (season 0) keeps its page.
    static String withEpisode(String page, int season, int episode) {
        return season > 0 ? page.replaceAll("&(season|episode)=[^&]*", "") + "&season=" + season + "&episode=" + episode : page;
    }

    // Same as new URL(url).origin: scheme and host in lower case, the port only when it is not the scheme's default.
    // The CDN answers origin_mismatch to "https://Host".
    static String originOf(String url) {
        URI u = URI.create(url);
        String scheme = u.getScheme().toLowerCase(Locale.ROOT);
        int port = u.getPort();
        if (port == ("https".equals(scheme) ? 443 : 80)) port = -1;
        return scheme + "://" + u.getHost().toLowerCase(Locale.ROOT) + (port < 0 ? "" : ":" + port);
    }

    // One query parameter of an address, "" when it has none.
    static String param(String url, String name) {
        try {
            String query = URI.create(url).getRawQuery();
            if (query == null) return "";
            for (String pair : query.split("&")) {
                int at = pair.indexOf('=');
                if (at > 0 && pair.substring(0, at).equals(name)) {
                    return Url.dec(pair.substring(at + 1));
                }
            }
        } catch (IllegalArgumentException e) {
            // not an address: no parameter either
        }
        return "";
    }

    // What /events says of the stream (alloha.mjs info.meta[q]); 0 stands for what the playlist did not give.
    record Meta(String manifestUrl, long bitrate, double fps, long width, long height, double duration) {
        static final Meta NONE = new Meta(null, 0, 0, 0, 0, 0);
    }

    private static final Pattern BANDWIDTH = Pattern.compile("BANDWIDTH=(\\d+)");
    private static final Pattern FRAME_RATE = Pattern.compile("FRAME-RATE=([\\d.]+)");
    private static final Pattern WIDTH = Pattern.compile("RESOLUTION=(\\d+)x");
    private static final Pattern HEIGHT = Pattern.compile("RESOLUTION=\\d+x(\\d+)");

    // playlist() in alloha.mjs: the first #EXT-X-STREAM-INF of the master and the sum of the variant's #EXTINF.
    static Meta meta(String manifestUrl, String master, String variant) {
        String inf = "";
        for (String l : master.split("\n")) {
            if (l.startsWith("#EXT-X-STREAM-INF")) {
                inf = l;
                break;
            }
        }
        double seconds = 0;
        // indexOf, not split(): a film's variant is megabytes, and Android 6's 48 MB heap held it twice
        for (int at = variant.indexOf("#EXTINF:"); at >= 0; at = variant.indexOf("#EXTINF:", at + 8)) {
            int end = variant.indexOf('\n', at);
            String l = variant.substring(at, end < 0 ? variant.length() : end);
            int comma = l.indexOf(',');
            seconds += number(comma < 0 ? l.substring(8) : l.substring(8, comma));
        }
        return new Meta(manifestUrl, (long) num(inf, BANDWIDTH), num(inf, FRAME_RATE), (long) num(inf, WIDTH),
            (long) num(inf, HEIGHT), seconds);
    }

    private static double num(String s, Pattern re) {
        Matcher m = re.matcher(s);
        return m.find() ? number(m.group(1)) : 0;
    }

    private static double number(String s) {
        try {
            double d = Double.parseDouble(s.trim());
            return Double.isFinite(d) ? d : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // report() in alloha.mjs: what the player tells the websocket. pos is NaN until a segment named its second. track:
    // the playing track's audioId, as the player's A0() sends yN (app.595711bd.js, AA on readyhls/audiochange); "1" unknown.
    static String report(String type, double pos, String q, String track, long ts) throws JSONException {
        return new JSONObject().put("type", type).put("current_time", (long) Math.floor(secs(pos))).put("resolution", q)
            .put("track_id", track == null || track.isEmpty() ? "1" : track).put("speed", 1).put("subtitle", -1).put("ts", ts).toString();
    }

    private static double secs(double pos) {
        return Double.isNaN(pos) ? 0 : pos;
    }

    /** What one tick decided: the state to keep, and whether /events goes out with this many seconds played. */
    record Tick(boolean paused, double reportedPos, boolean flush, double played) {}

    /**
     * The playback part of the 30 s interval in alloha.mjs. State moves only on a report that went out (send says
     * so), so a tick without a live socket is retried on the next one. reportedPos is NaN until the first playing.
     */
    static Tick tick(double pos, double reportedPos, boolean paused, Predicate<String> send) {
        if (Double.compare(pos, reportedPos) != 0) {
            if (paused && !send.test("resumed")) return new Tick(true, reportedPos, false, 0);
            if (!send.test("playing")) return new Tick(false, reportedPos, false, 0);
            // A seek is not playback, so the seconds played are capped.
            double played = Math.max(0, Math.min(45, pos - (Double.isNaN(reportedPos) ? pos : reportedPos)));
            return new Tick(false, pos, true, played);
        }
        if (!paused && !Double.isNaN(reportedPos) && send.test("paused")) return new Tick(true, reportedPos, false, 0);
        return new Tick(paused, reportedPos, false, 0);
    }

    private static Object some(long n) {
        return n > 0 ? (Object) n : JSONObject.NULL;
    }

    private static Object some(double d) {
        return d > 0 ? (Object) d : JSONObject.NULL;
    }

    private static Object some(String s) {
        return s == null || s.isEmpty() ? JSONObject.NULL : s;
    }

    // Number(q): the quality's label as the player's number, null when it is not one.
    private static Object quality(String q) {
        try {
            return Long.parseLong(q.trim());
        } catch (RuntimeException e) {
            return JSONObject.NULL;
        }
    }

    // postEvents() in alloha.mjs: the /events payload. now, lastFlush (0: none yet) and requestId come in so a test is
    // exact; first says view_start and playback_ready have not gone out yet. dBytes is what came in since the last one.
    static String events(String token, String domain, String audio, String q, Meta m, double pos, double played,
        long bytes, long dBytes, long playerInitAt, long lastFlush, String sessionId, String requestId, boolean first,
        long now) throws JSONException {
        long base = lastFlush != 0 ? lastFlush : playerInitAt;
        double p = secs(pos);
        JSONArray events = new JSONArray();
        if (first) {
            events.put(event("view_start", now, now - base, m, p, audio, q).put("fileChangeType", JSONObject.NULL)
                .put("autoplay", false).put("resumeFrom", p).put("startupQuality", quality(q))
                .put("startupAudio", some(audio)));
            events.put(event("playback_ready", now, now - base, m, p, audio, q).put("timeToPlaybackReadyMs", 1500)
                .put("bandwidthEstimate", 50000000));
        }
        for (int i = 2; i >= 0; i--) {
            long at = now - i * 10000L;
            events.put(event("heartbeat", at, at - base, m, Math.max(0, p - (i * played) / 3), audio, q)
                .put("bandwidthEstimate", 50000000).put("droppedFrames", 0).put("droppedFramesDelta", 0)
                .put("playedSecondsDelta", Math.round((played / 3) * 1000) / 1000.0).put("isBuffering", false)
                .put("isSeeking", false).put("playbackRate", 1).put("currentBitrate", some(m.bitrate()))
                .put("currentFrameRate", some(m.fps())).put("videoWidth", some(m.width()))
                .put("videoHeight", some(m.height())).put("isUpscaling", false).put("rebufferCountSession", 0)
                .put("rebufferTotalMsSession", 0).put("bytesLoadedTotal", bytes)
                .put("bytesLoadedDelta", Math.round(dBytes / 3.0)));
        }
        return new JSONObject().put("token", token).put("domain", domain).put("isTrailer", false).put("dropped", 0)
            .put("playerInitAt", playerInitAt).put("clientSessionId", sessionId).put("clientRequestId", requestId)
            .put("env", new JSONObject().put("connectionType", "4g").put("downlink", 10).put("pixelRatio", 1)
                .put("screenW", 1920).put("screenH", 1080))
            .put("events", events).toString();
    }

    private static JSONObject event(String type, long at, long since, Meta m, double pos, String audio, String q)
        throws JSONException {
        return new JSONObject().put("url", JSONObject.NULL).put("manifestUrl", some(m.manifestUrl()))
            .put("currentTime", pos).put("duration", some(m.duration())).put("bufferLength", 30).put("paused", false)
            .put("audioTrack", some(audio)).put("quality", quality(q)).put("subtitle", JSONObject.NULL)
            .put("event_type", type).put("at", at).put("since", since);
    }

    /** One audio track of an episode (a hlsSource entry of bnsi): its label, Alloha's id, and a link per quality. */
    record Source(String label, String audioId, boolean isDefault, Map<String, String> qualities) {}

    /** One subtitle track of bnsi. */
    record Subtitle(String label, boolean isDefault, String src) {}

    // skipsOf(): bnsi.skipTime, an intro and a credits slot in seconds ("0-0,1345-1441"), in TheIntroDB v4 shape.
    static Map<String, Object> skipsOf(String skipTime) {
        List<Object> intro = new java.util.ArrayList<>();
        List<Object> credits = new java.util.ArrayList<>();
        String[] parts = (skipTime == null ? "" : skipTime).split(",", -1);
        for (int i = 0; i < Math.min(2, parts.length); i++) {
            String[] ab = parts[i].split("-", -1);
            double a = Web.number(ab[0]);
            double b = ab.length > 1 ? Web.number(ab[1]) : Double.NaN;
            if (a >= 0 && b > a) {
                Map<String, Object> slot = new LinkedHashMap<>();
                slot.put("start_ms", (long) (a * 1000));
                slot.put("end_ms", (long) (b * 1000));
                (i == 0 ? intro : credits).add(slot);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("intro", intro);
        out.put("credits", credits);
        return out;
    }
}
