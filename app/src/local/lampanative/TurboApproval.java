package local.lampanative;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * What obrut's human check leaves behind, as turbo.mjs keeps it (state = {host, cookies, ua}): the cookies the check
 * earned and the user agent of the browser that earned them, because obrut wants both back. Pure: no Android here.
 */
final class TurboApproval {
    private TurboApproval() {}

    // host: the embed's host the cookies belong to; cookies: a Cookie header ("a=b; c=d"); time: when, in ms.
    record Approval(String host, String cookies, String ua, long time) {}

    // The check page loads wsdk.js; the page that carries the player is the one after the check.
    static boolean isCheck(String html) {
        return html != null && html.contains("wsdk.js");
    }

    // The check's own cookie: the site set it once the box was ticked (the screen starts with no cookies).
    static boolean hasApproval(String cookies) {
        return cookies != null && cookies.matches("(?s)(.*;)?\\s*wd_approval=.*");
    }

    static boolean isPlayer(String html) {
        return html != null && html.contains("new Player(\"");
    }

    // A header value that can't carry a second header: no control characters.
    private static boolean plain(String s) {
        if (s == null || s.isBlank()) return false;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) < ' ' || s.charAt(i) == 127) return false;
        }
        return true;
    }

    // null when the pieces can't be an approval (a host that isn't obrut's, an empty or multi-line header).
    static Approval make(String host, String cookies, String ua, long time) {
        if (host == null || !TurboRows.obrut(host) || !plain(cookies) || !plain(ua)) return null;
        return new Approval(host, cookies.trim(), ua.trim(), time);
    }

    // The cookies for a request to this host: only the host the check was passed on. The stream links are on a
    // cdn- host of their own, IP-bound, and are asked without the site's cookies.
    static String cookiesFor(Approval a, String host) {
        return a != null && a.host().equals(host) ? a.cookies() : null;
    }

    static String encode(Approval a) {
        try {
            return new JSONObject().put("host", a.host()).put("cookies", a.cookies()).put("ua", a.ua())
                .put("time", a.time()).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    // null for anything that isn't a stored approval (and so for a record someone edited into a bad one).
    static Approval decode(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(s);
            return make(o.optString("host"), o.optString("cookies"), o.optString("ua"), o.optLong("time"));
        } catch (JSONException e) {
            return null;
        }
    }
}
