package local.lampanative;

import android.util.Log;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URI;

/** /turbo/voiceovers and /turbo/stream.m3u8 of turbo.mjs, the helper routes the app serves for DDD (Turbo hands them out). */
final class TurboRoute {
    private TurboRoute() {}

    private static final String JSON = "application/json; charset=utf-8";

    static boolean info(HelperHttp.Req req, HelperHttp.Reply w) throws Exception {
        if (web(req, w)) return true;
        boolean voices = "/turbo/voiceovers".equals(req.path());
        if (!voices && !"/turbo/stream.m3u8".equals(req.path())) return false;
        String u = req.get("u");
        String e = req.get("e");
        URI target;
        try {
            target = URI.create(u == null ? "" : u);
        } catch (IllegalArgumentException x) {
            target = null;
        }
        // Only obrut's own embed and stream links, over https (the embed page is the referrer the link wants). The voices
        // ask needs no u (turbo.mjs reads it with a default); with one it must be obrut's.
        boolean linkOk = target != null && "https".equals(target.getScheme()) && TurboRows.obrut(TurboRows.host(target));
        if (e == null || !TurboRows.trusted(e) || (voices ? u != null && !u.isEmpty() && !linkOk : !linkOk)) {
            w.send(400, JSON, "{\"error\":\"not a turbo url\"}");
            return true;
        }
        if (voices) {
            // turbo.mjs: s and ep are digits; without them the episode is the one holding u
            int s = number(req.get("s")), ep = number(req.get("ep"));
            if ((s < 0 || ep < 0) && (u == null || u.isEmpty())) {
                w.send(400, JSON, "{\"error\":\"bad episode\"}");
                return true;
            }
            Turbo.Voices v = Turbo.voiceovers(u, e, s, ep);
            w.send(v.code(), JSON, v.body());
            return true;
        }
        String playlist = Turbo.stream(u, e);
        if (playlist == null) {
            Log.w(Main.TAG, "turbo: stream.m3u8 not served");
            w.text(502, "playlist");
        } else {
            w.send(200, "application/vnd.apple.mpegurl", playlist);
        }
        return true;
    }

    private static int number(String s) {
        return s != null && s.matches("\\d{1,6}") ? Integer.parseInt(s) : -1;
    }

    private static final String HLS = "application/vnd.apple.mpegurl";

    // The routes the plugin asks from a browser page (Lampa in LampaX Mobile): handleTurbo() of turbo.mjs.
    private static boolean web(HelperHttp.Req req, HelperHttp.Reply w) throws Exception {
        String path = req.path();
        if ("/turbo/playlist".equals(path) || "/turbo/verify".equals(path)) {
            String embed = req.get("url");
            if (embed == null || Web.parse(embed) == null) w.send(400, JSON, "{\"error\":\"bad url\"}");
            else if (!TurboRows.trusted(embed)) w.send(400, JSON, "{\"error\":\"not a turbo url\"}");
            else if ("/turbo/verify".equals(path)) {
                // turbo.mjs redirects to obrut's checkbox page proxied through itself; the app opens its own check
                // screen on that page (TurboCheck) and the plugin's frame stays empty under it.
                Turbo.verify(embed);
                w.send(200, "text/html; charset=utf-8", "<!doctype html>");
            } else {
                int[] got = new int[2];
                JSONArray file = Turbo.webPlaylist(embed, got);
                // turbo.mjs: obrut's 404 (no such title, past the check) is an empty list, not the check again
                if (file != null) w.send(200, JSON, new JSONObject().put("file", TurboRows.slim(file)).toString());
                else if (got[1] == 1 || got[0] == 0) w.send(200, JSON, "{\"verify\":true}");
                else if (got[0] == 404) w.send(200, JSON, "{\"file\":[]}");
                else w.send(502, JSON, "{\"error\":\"turbo " + got[0] + "\"}");
            }
            return true;
        }
        if ("/turbo/status".equals(path)) { // the plugin's poll while the check is open
            w.send(200, JSON, "{\"approved\":" + Turbo.approved() + "}");
            return true;
        }
        if ("/turbo/stream".equals(path)) {
            String u = req.get("u");
            if (u == null || Web.parse(u) == null) w.send(400, JSON, "{\"error\":\"bad stream url\"}");
            else if (!TurboRows.trusted(u)) w.send(400, JSON, "{\"error\":\"not a turbo stream\"}");
            else {
                String cdn = Turbo.cdn(u);
                // Lampa asks with json=1 and hands the link to its player: a redirect from here to the CDN makes the
                // browser send Origin: null, which the CDN refuses.
                if (cdn == null) w.send(502, JSON, "{\"error\":\"stream\"}");
                else if (req.get("json") != null && !req.get("json").isEmpty()) {
                    w.send(200, JSON, new JSONObject().put("url", TurboRows.cdnProxyUrl(cdn, req.base())).toString());
                } else w.redirect(TurboRows.cdnProxyUrl(cdn, req.base()));
            }
            return true;
        }
        Matcher cdn = Pattern.compile("^/turbo/cdn/([^/]+)(/.*)?$").matcher(path);
        if (cdn.find()) {
            cdn(req, w, cdn.group(1), cdn.group(2) == null ? "/" : cdn.group(2));
            return true;
        }
        if ("/turbo/master.m3u8".equals(path)) {
            master(req, w);
            return true;
        }
        return false;
    }

    // /turbo/cdn/<host>/<path>: all CDN traffic (playlists and segments) through this origin, so the page's player
    // never asks the CDN itself.
    private static void cdn(HelperHttp.Req req, HelperHttp.Reply w, String host, String rest) throws Exception {
        if (!TurboRows.cdn(host.toLowerCase(Locale.ROOT))) {
            w.send(400, JSON, "{\"error\":\"bad cdn host\"}");
            return;
        }
        HttpURLConnection c = Turbo.cdnOpen("https://" + host + rest + req.search(), req.headers().get("range"));
        try {
            int code = c.getResponseCode();
            if (!TurboRows.cdn(c.getURL().getHost().toLowerCase(Locale.ROOT))) {
                w.send(502, JSON, "{\"error\":\"unexpected cdn host\"}");
                return;
            }
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (rest.endsWith(".m3u8")) {
                String text = in == null ? "" : new String(Body.read(in, -1), StandardCharsets.UTF_8);
                if (!text.contains("#EXTM3U")) w.send(502, JSON, "{\"error\":\"playlist\"}");
                else w.send(200, HLS, TurboRows.proxyPlaylist(text, c.getURL().toString(), req.base()));
                return;
            }
            Map<String, String> out = new LinkedHashMap<>();
            for (String h : new String[] {"Content-Type", "Content-Length", "Content-Range", "Accept-Ranges"}) {
                if (h.equals("Content-Length") && c.getHeaderField("Content-Encoding") != null) continue;
                String v = c.getHeaderField(h);
                if (v != null) out.put(h, v);
            }
            w.stream(code, out, in);
        } finally {
            c.disconnect();
        }
    }

    // /turbo/master.m3u8: one playlist with every voice as an audio track, its links in this server's /turbo/cdn/ form.
    private static void master(HelperHttp.Req req, HelperHttp.Reply w) throws Exception {
        Web.Url b = req.get("base") == null ? null : Web.parse(req.get("base"));
        Web.Url own = Web.parse(req.base());
        boolean proxyForm = b != null && own != null && b.origin().equals(own.origin()) && b.path().startsWith("/turbo/cdn/")
            && b.path().endsWith("/") && b.search().isEmpty() && b.hash().isEmpty()
            && TurboRows.cdn(b.path().substring("/turbo/cdn/".length()).split("/")[0].toLowerCase(Locale.ROOT));
        if (!proxyForm) {
            w.send(400, JSON, "{\"error\":\"bad base\"}");
            return;
        }
        List<String> asked = req.params().getOrDefault("a", List.of());
        List<TurboRows.Track> tracks = new ArrayList<>();
        for (String a : asked) {
            Matcher m = Pattern.compile("^(\\d{1,2}):([\\s\\S]*)$").matcher(a);
            if (m.find()) tracks.add(new TurboRows.Track(Integer.parseInt(m.group(1)), m.group(2)));
        }
        if (asked.isEmpty() || asked.size() > 32 || tracks.size() != asked.size()) {
            w.send(400, JSON, "{\"error\":\"bad tracks\"}");
            return;
        }
        String d = req.get("d");
        int audioQ = req.get("aq") == null ? 240 : number(req.get("aq"));
        String[] qs = (req.get("q") != null ? req.get("q") : req.get("qs") != null ? req.get("qs") : "240,360,480,720,1080").split(",", -1);
        int[] qualities = new int[qs.length];
        boolean known = TurboRows.knownQuality(audioQ);
        for (int i = 0; i < qs.length; i++) {
            qualities[i] = number(qs[i]);
            known &= TurboRows.knownQuality(qualities[i]);
        }
        if ((d != null && !d.matches("\\d{1,2}")) || !known) {
            w.send(400, JSON, "{\"error\":\"bad quality\"}");
            return;
        }
        w.send(200, HLS, TurboRows.masterPlaylist(b.href(), tracks, d == null ? tracks.get(0).n() : Integer.parseInt(d), qualities, audioQ));
    }
}
