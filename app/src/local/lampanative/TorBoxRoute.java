package local.lampanative;

import android.util.Log;

/**
 * /torbox/<hash>/<file name>?s=&e= of PlayProxy: an item of a release's playlist whose TorBox link is asked only when the
 * player opens it (TorBoxDirect.lazyLink), so the playlist is ready at once and the TorBox key is in no address the
 * player holds. Answers 302 to the CDN link.
 */
final class TorBoxRoute {
    private TorBoxRoute() {}

    static boolean info(HelperHttp.Req req, HelperHttp.Reply w) throws Exception {
        String[] at = TorBoxRows.lazyPath(req.path());
        if (at == null) return false;
        int season = number(req.get("s")), episode = number(req.get("e"));
        if (season < 1 || episode < 1) {
            w.text(400, "bad episode");
        } else if (!TorBoxDirect.hasKey()) {
            w.text(403, "no key");
        } else {
            LocalMine.Result r = TorBoxDirect.lazyLink(at[0], at[1], season, episode);
            if (r.code() == 302) w.redirect(r.body());
            else {
                Log.i(Main.TAG, "torbox route: S" + season + "E" + episode + " HTTP " + r.code()); // no hash, no key
                w.text(r.code(), r.body());
            }
        }
        return true;
    }

    private static int number(String s) {
        try {
            return s == null ? 0 : Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
