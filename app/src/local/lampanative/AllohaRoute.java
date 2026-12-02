package local.lampanative;

import android.util.Log;

/** /sub.vtt, /skips and /voiceovers of alloha.mjs, the helper routes the app still serves (Alloha hands them to the player). */
final class AllohaRoute {
    private AllohaRoute() {}

    private static final String VTT = "text/vtt; charset=utf-8";

    static boolean info(HelperHttp.Req req, HelperHttp.Reply w) throws Exception {
        if ("/voiceovers".equals(req.path())) {
            // alloha.mjs asks by the iframe url; the app's own address names the episode by its key (the item's /hls query).
            String k = req.get("k");
            if (k == null || !Alloha.known(k)) {
                w.text(400, "bad url");
                return true;
            }
            w.send(200, "application/json; charset=utf-8", Alloha.voiceovers(k, req.get("a")));
            return true;
        }
        if (!"/sub.vtt".equals(req.path()) && !"/skips".equals(req.path())) return false;
        String src = req.get("url");
        if (!AllohaApi.isAllowedIframe(src)) {
            w.text(400, "bad url");
            return true;
        }
        if ("/skips".equals(req.path())) { // alloha.mjs /skips: the episode's marks, from its own resolve
            w.send(200, "application/json; charset=utf-8", new org.json.JSONObject(Alloha.iframeInfo(src).skips).toString());
            return true;
        }
        subtitle(req, w, src);
        return true;
    }

    // /sub.vtt: by label, so the plugin can hand the player links for episodes it has not resolved yet. An external
    // player fails the whole episode when one of its subtitle links fails, so what cannot be served is an empty track.
    private static void subtitle(HelperHttp.Req req, HelperHttp.Reply w, String src) throws Exception {
        Alloha.Info info = Alloha.iframeInfo(src);
        String label = req.get("label");
        AllohaSign.Subtitle sub = null;
        for (AllohaSign.Subtitle x : info.subtitles) {
            if (x.label().equals(label)) {
                sub = x;
                break;
            }
        }
        String why = null;
        String text = null;
        Web.Url target = sub == null ? null : Web.parse(sub.src());
        if (sub == null) why = "no such label";
        else if (target == null) why = "bad url";
        else if (!AllohaApi.isSubtitleHost(sub.src())) why = "foreign host"; // the helper must not fetch arbitrary hosts
        else {
            text = Alloha.subtitle(info, target.href());
            if (text == null) why = "cdn";
        }
        if (text == null) {
            Log.i(Main.TAG, "helper: sub.vtt empty, " + why);
            w.send(200, VTT, "WEBVTT\n\n");
        } else {
            w.send(200, VTT, text);
        }
    }
}
