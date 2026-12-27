package local.lampanative;

import android.util.Log;
import java.util.List;

/** /sub.vtt, /skips, /voiceovers, /search and /kp of alloha.mjs, the helper routes the app still serves (Alloha hands them to the player). */
final class AllohaRoute {
    private AllohaRoute() {}

    private static final String VTT = "text/vtt; charset=utf-8";
    private static final String JSON = "application/json; charset=utf-8";

    static boolean info(HelperHttp.Req req, HelperHttp.Reply w) throws Exception {
        if ("/voiceovers".equals(req.path())) {
            // alloha.mjs asks by the iframe url; the app's own address names the episode by its key (the item's /hls query).
            // The plugin's item (LampaX Mobile's AndroidJS hands it to DDD) names the episode by its iframe url and voice.
            String src = req.get("url");
            if (src != null && AllohaApi.isAllowedIframe(src)) {
                w.send(200, JSON, Alloha.voiceovers(Alloha.key(src), AllohaSign.param(src, "audio")));
                return true;
            }
            String k = req.get("k");
            if (k == null || !Alloha.known(k)) {
                w.text(400, "bad url");
                return true;
            }
            w.send(200, JSON, Alloha.voiceovers(k, req.get("a")));
            return true;
        }
        if ("/search".equals(req.path())) { // alloha.mjs /search; its ALLOHA_TOKEN is the token kinobox's answers carried
            Alloha.setToken(req.get("token")); // the plugin's own field (online_mod_alloha_token), next to its server address
            Turbo.setKeys(req.get("domain"), req.get("id")); // the plugin's Turbo fields, as its Settings → Turbo does
            String query = AllohaApi.searchQuery(req.get("kinopoisk"), req.get("imdb"));
            if (query.isEmpty()) {
                w.text(400, "bad query");
                return true;
            }
            // The plugin comes here when kinobox refused its page or named no player. The app asks kinobox as Chrome on
            // kinohub does (Alloha.players); what that lacks comes from the user's own keys, as the app's own search takes
            // them: Alloha's API by the token, Turbo's own obrut link first (Turbo.search).
            String kp = query.startsWith("kp=") ? query.substring(3) : "";
            String imdb = query.startsWith("imdb=") ? query.substring(5) : "";
            // As the app's own search: with the keys kinobox is not asked (it bans what asks too often); without them it is
            // asked once, and the keys its answer carries are kept (Alloha.rememberToken, Turbo.rememberOwn)
            String body = Alloha.ownSearch(query); // null: no Alloha token
            String alloha = body == null ? "" : AllohaApi.player(AllohaApi.searchAnswer(body), "Alloha");
            String turbo = Turbo.ownEmbed(kp.length() > 0 && kp.length() < 10 ? Integer.parseInt(kp) : 0, imdb);
            String players = body == null || turbo.isEmpty() ? Alloha.players(kp.isEmpty() ? query : "kinopoisk=" + kp) : "";
            if (body == null) {
                alloha = AllohaApi.player(players, "Alloha");
                Alloha.setToken(AllohaApi.token(players));
            }
            if (turbo.isEmpty()) {
                turbo = AllohaApi.player(players, "Turbo");
                String[] own = TurboRows.ownParts(turbo);
                if (own != null) Turbo.setKeys(own[0], own[1]);
            }
            Alloha.trust(alloha); // the plugin comes back with this page: /tracks, /play.m3u8
            if (alloha.isEmpty() && turbo.isEmpty()) w.text(503, "no ALLOHA_TOKEN");
            else w.send(200, JSON, AllohaApi.playersAnswer(alloha, turbo));
            return true;
        }
        if ("/kp".equals(req.path())) { // server/kp.mjs: LampaX Mobile's plugin asks what our table of Kinopoisk ids lacks
            Alloha.setToken(req.get("token"));
            String type = "tv".equals(req.get("type")) ? "tv" : "movie";
            String imdb = AllohaApi.matched(req.get("imdb"), "tt\\d{1,10}");
            String tmdb = AllohaApi.matched(req.get("tmdb"), "\\d{1,9}");
            String year = AllohaApi.matched(req.get("year"), "\\d{4}");
            String name = req.get("name") == null ? "" : req.get("name").trim();
            Alloha.Named n = Alloha.named(name, imdb, tmdb.isEmpty() ? 0 : Integer.parseInt(tmdb), year.isEmpty() ? 0 : Integer.parseInt(year), type);
            if (n.at() == 0) {
                w.text(503, "no answer"); // not «none»: the plugin asks again
                return true;
            }
            int kp = n.id() > 0 || year.isEmpty() ? n.id()
                : KpRatings.decide(n.titles(), imdb, List.of(), name, Integer.parseInt(year), type).id();
            w.send(200, JSON, "{\"kp\":" + kp + "}");
            return true;
        }
        if (!List.of("/sub.vtt", "/skips", "/page", "/tracks", "/qualities", "/audios", "/subs").contains(req.path())) return false;
        String src = req.get("url");
        if (!AllohaApi.isAllowedIframe(src)) {
            w.text(400, "bad url");
            return true;
        }
        if ("/page".equals(req.path()) || "/tracks".equals(req.path())) {
            Alloha.Page page = Alloha.playerPage(src);
            w.send(page.code(), JSON, page.fileList());
            return true;
        }
        if ("/qualities".equals(req.path())) {
            // Without real=1 answered right away: Lampa asks this for every episode of the season before playback starts.
            List<String> labels = AllohaApi.QUALITIES;
            if ("1".equals(req.get("real"))) {
                AllohaSign.Source chosen = AllohaVoices.chosen(Alloha.iframeInfo(src).sources, AllohaSign.param(src, "audio"));
                labels = chosen == null ? List.of() : AllohaApi.real(chosen.qualities());
            }
            w.send(200, JSON, AllohaApi.qualitiesAnswer(req.base(), src, labels));
            return true;
        }
        if ("/audios".equals(req.path())) {
            w.send(200, JSON, AllohaApi.audiosAnswer(Alloha.iframeInfo(src).sources));
            return true;
        }
        if ("/subs".equals(req.path())) {
            w.send(200, JSON, AllohaApi.subsAnswer(Alloha.iframeInfo(src).subtitles));
            return true;
        }
        if ("/skips".equals(req.path())) { // alloha.mjs /skips: the episode's marks, from its own resolve
            w.send(200, JSON, new org.json.JSONObject(Alloha.iframeInfo(src).skips).toString());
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
