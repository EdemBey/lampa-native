package local.lampanative;

import android.util.Log;

/** /sub.vtt of alloha.mjs: the one helper route the app still serves (Alloha.subtitles hands it to the player). */
final class AllohaRoute {
    private AllohaRoute() {}

    private static final String VTT = "text/vtt; charset=utf-8";

    static boolean info(HelperHttp.Req req, HelperHttp.Reply w) throws Exception {
        if (!"/sub.vtt".equals(req.path())) return false;
        String src = req.get("url");
        if (!AllohaApi.isAllowedIframe(src)) {
            w.text(400, "bad url");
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
