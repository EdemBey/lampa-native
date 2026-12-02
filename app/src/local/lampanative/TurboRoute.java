package local.lampanative;

import android.util.Log;
import java.net.URI;

/** /turbo/voiceovers and /turbo/stream.m3u8 of turbo.mjs, the helper routes the app serves for DDD (Turbo hands them out). */
final class TurboRoute {
    private TurboRoute() {}

    private static final String JSON = "application/json; charset=utf-8";

    static boolean info(HelperHttp.Req req, HelperHttp.Reply w) throws Exception {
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
}
