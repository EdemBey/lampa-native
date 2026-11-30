package local.lampanative;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

class RezkaSiteTest {
    // The search page's href is third-party text: only https rezka.ag (and hdrezka.ag), no port, subdomains too.
    void testPageHostGuards() {
        assert RezkaSite.page("https://rezka.evil.com/x") == null;
        assert RezkaSite.page("https://evil.com/") == null;
        assert RezkaSite.page("//evil.com/x") == null;
        assert RezkaSite.page("http://rezka.ag/x") == null;
        assert RezkaSite.page("https://rezka.ag:8080/x") == null;
        assert RezkaSite.page("https://rezka.ag@evil.com/x") == null;
        assert RezkaSite.page("https://xrezka.ag/x") == null;
        assert RezkaSite.page("https://hdrezka.ag/x") != null;
        assert RezkaSite.page("https://m.rezka.ag/x") != null;
    }

    // The bug: an absolute href got the site put in front of it a second time. Absolute or relative, one site only.
    void testPageIsOneAbsoluteUrl() {
        assert "https://rezka.ag/films/1-a.html".equals(RezkaSite.page("/films/1-a.html"));
        assert "https://rezka.ag/films/1-a.html".equals(RezkaSite.page("https://rezka.ag/films/1-a.html"));
    }

    void testLoginForm() {
        assert "login_name=a+b&login_password=p%26w%3D%2B+%D0%BF&login_not_save=0".equals(RezkaSite.loginForm("a b", "p&w=+ \u043f"));
    }

    void testLoginAnswer() {
        assert RezkaSite.login("{\"success\":true}").ok();
        RezkaSite.Login no = RezkaSite.login("{\"success\":false,\"message\":\"Wrong\"}");
        assert !no.ok() && "Wrong".equals(no.message());
        assert !RezkaSite.login("<html>").ok();
    }

    void testCookieValues() {
        List<String> h = List.of("PHPSESSID=x; path=/", "dle_user_id=deleted; expires=Thu, 01-Jan-1970", "dle_user_id=77; path=/; HttpOnly",
            "dle_password=abc123; Max-Age=999", "other=dle_user_id=9");
        assert "77".equals(RezkaSite.cookieValue(h, "dle_user_id"));
        assert "abc123".equals(RezkaSite.cookieValue(h, "dle_password"));
        assert RezkaSite.cookieValue(List.of("dle_password=deleted"), "dle_password") == null;
        assert RezkaSite.cookieValue(h, "nope") == null;
    }

    void testAlreadySignedInIsSuccess() {
        assert RezkaSite.login("{\"success\":false,\"message\":\"\u0423\u0436\u0435 \u0430\u0432\u0442\u043e\u0440\u0438\u0437\u043e\u0432\u0430\u043d \u043d\u0430 \u0441\u0430\u0439\u0442\u0435. \u041d\u0435\u043e\u0431\u0445\u043e\u0434\u0438\u043c\u043e \u043e\u0431\u043d\u043e\u0432\u0438\u0442\u044c \u0441\u0442\u0440\u0430\u043d\u0438\u0446\u0443!\"}").ok();
    }

    void testMergeCookies() {
        // every name kept, PHPSESSID out, attributes ignored, order stable, a changed value stays in place
        String jar = RezkaSite.mergeCookies("", List.of("PHPSESSID=s; path=/", "a=1; path=/; HttpOnly", "b=2", "junk"));
        assert "a=1; b=2".equals(jar);
        jar = RezkaSite.mergeCookies(jar, List.of("c=3", "a=9; Max-Age=5"));
        assert "a=9; b=2; c=3".equals(jar);
        // "deleted" removes; removing what isn't there is harmless
        assert "a=9; c=3".equals(RezkaSite.mergeCookies(jar, List.of("b=deleted; expires=Thu", "zz=deleted")));
        assert RezkaSite.mergeCookies(null, List.of()).isEmpty();
        assert RezkaSite.mergeCookies("x=1", List.of("x=deleted")).isEmpty();
    }

    void testCookieHeader() {
        assert "PHPSESSID=s; a=1; b=2".equals(RezkaSite.cookieHeader("s", "a=1; b=2"));
        assert "a=1".equals(RezkaSite.cookieHeader(null, "a=1"));
        assert "PHPSESSID=s".equals(RezkaSite.cookieHeader("s", null));
        assert RezkaSite.cookieHeader(null, "") == null;
    }

    void testSessionId() {
        String id = RezkaSite.sessionId(new java.util.Random(1));
        assert id.length() == 26 && id.matches("[0-9a-z]+");
    }

    void testProblemMarkers() {
        assert RezkaSite.LOGIN_NEEDED.equals(RezkaSite.problem("<form id=\"check-form\" class=\"check-form\" method=\"post\" action=\"/ajax/login/\">"));
        assert RezkaSite.LOGIN_NEEDED.equals(RezkaSite.problem("x<form id=\"loginForm\" action=\"/ajax/login/\" y"));
        String err = RezkaSite.problem("<div class=\"error-code\">Error <div>403</div> </div>\n<div class=\"error-title\">Forbidden</div>");
        assert err != null && err.contains("403") && err.contains("Forbidden");
        String anubis = RezkaSite.problem("<script id=\"anubis_challenge\" type=\"application/json\">");
        assert anubis != null && anubis.contains("Anubis");
        String blocked = RezkaSite.problem("<div class=\"b-player__restricted__block_message\">");
        assert blocked != null && blocked.contains("blocked");
        assert RezkaSite.problem("<html>fine</html>") == null && RezkaSite.problem(null) == null;
    }

    void testVideoKey() {
        assert "/1/5/x.mp4".equals(RezkaSite.videoKey("https://h.ex/a:b:c/1/5/x.mp4"));
        assert "/p/v".equals(RezkaSite.videoKey("https://h.ex/a:b:c/p/v:hls:manifest.m3u8"));
        // no signed part: the link itself is the key
        assert "https://h.ex/p/v.mp4".equals(RezkaSite.videoKey("https://h.ex/p/v.mp4"));
    }

    private static String[] q(String label, String url) {
        return new String[] {label, url};
    }

    void testDropPremiumStubs() {
        List<String[]> in = List.of(
            q("360p", "https://h.ex/a:b:c/1/5/3/6/4/2/4/x.mp4"), // placeholder directory
            q("480p", "https://h.ex/a:b:c/v/real480.mp4"),
            q("720p", "https://h.ex/a:b:c/v/zrkms.MP4"), // placeholder file
            q("1080p", "https://h.ex/a:b:c/v/same.mp4"), q("1080p Ultra", "https://h.ex/a:b:c/v/same.mp4"), // one url, two labels
            q("1440p", "https://h.ex/a:b:c/v/ok1440.mp4"));
        List<String[]> out = RezkaSite.dropPremiumStubs(in);
        assert out.size() == 2 && out.get(0)[0].equals("480p") && out.get(1)[0].equals("1440p");
        // the same label twice on one url is not two labels
        assert RezkaSite.dropPremiumStubs(List.of(q("720p", "https://h.ex/a:b:c/v/r.mp4"), q("720p", "https://h.ex/a:b:c/v/r.mp4"))).size() == 2;
        // a link without a key is kept
        assert RezkaSite.dropPremiumStubs(new java.util.ArrayList<>(java.util.Collections.singleton(q("720p", "")))).size() == 1;
        assert RezkaSite.dropPremiumStubs(List.of()).isEmpty();
    }

    void testSubtitleList() {
        List<Online.Track> t = RezkaSite.subtitles("[Русский]https://a/ru.vtt,[English]//b/en.vtt or https://c/en.vtt,[x]http://insecure/x.vtt");
        assert t.size() == 2 && t.get(0).label().equals("Русский") && t.get(1).url().equals("https://b/en.vtt") : t;
        assert RezkaSite.subtitles("false").isEmpty() && RezkaSite.subtitles(null).isEmpty();
    }

    void testRowRange() {
        assert RezkaSite.range(false, 0).equals("360p ~ 1080p");
        assert RezkaSite.range(true, 0).equals("360p ~ 720p");
        assert RezkaSite.range(true, 1080).equals("360p ~ 1080p") && RezkaSite.range(true, 2160).equals("360p ~ 2160p");
        assert RezkaSite.accountBest(List.of("360p", "720p"), 2) == 0; // nothing dropped: says nothing
        assert RezkaSite.accountBest(List.of("360p", "720p"), 4) == 720;
        assert RezkaSite.accountBest(List.of("720p", "1080p Ultra"), 3) == 1080;
        assert RezkaSite.accountBest(List.of("720p", "4K"), 3) == 2160;
    }

    void testCookiesGoToRezkaAgOnly() {
        assert RezkaSite.own("https://rezka.ag/films/x.html") && RezkaSite.own("https://m.rezka.ag/a");
        assert !RezkaSite.own("https://hdrezka.ag/a") && !RezkaSite.own("https://evilrezka.ag/a")
            && !RezkaSite.own("https://rezka.ag.evil.com/a") && !RezkaSite.own("x y");
    }

    private static String live(String link, String title, String orig, int year) {
        return "<li><a href=\"https://rezka.ag/films/" + link + ".html\"><span class=\"enty\">" + title + "</span> (" + orig
            + (orig.isEmpty() ? "" : ", ") + year + ") <span class=\"rating\"><i class=\"b-icon\"></i>6.1</span></a></li>";
    }

    void testLiveCardsAreParsed() {
        List<RezkaSite.Card> c = RezkaSite.liveCards(live("a-1", "Street Fighter", "Street Fighter", 1994) + "\n<li><a href=\"https://evil.com/x\">x</a></li>");
        assert c.size() == 1 && c.get(0).title().equals("Street Fighter") && c.get(0).orig().equals("Street Fighter") && c.get(0).year() == 1994 : c;
        List<RezkaSite.Card> f = RezkaSite.fullCards("<div class=\"b-content__inline_item-link\"><a href=\"/films/b-2.html\">Street Fighter</a><div>2026, USA, action</div></div>");
        assert f.size() == 1 && f.get(0).year() == 2026 && f.get(0).link().equals("https://rezka.ag/films/b-2.html");
    }

    // The bug: two films of one name, the card is the 2026 one.
    void testNarrowTakesTheCardsYear() {
        List<RezkaSite.Card> c = RezkaSite.liveCards(live("a-1", "Street Fighter", "Street Fighter", 1994) + live("b-2", "Street Fighter", "Street Fighter", 2026));
        RezkaSite.Narrowed n = RezkaSite.narrow(c, List.of("Street Fighter"), "Street Fighter", 2026);
        assert n.taken() != null && n.taken().year() == 2026 : n;
        // only the old film, no id proof: not sure, so the ids decide (and none: no page)
        RezkaSite.Narrowed old = RezkaSite.narrow(c.subList(0, 1), List.of("Street Fighter"), "Street Fighter", 2026);
        assert old.taken() == null && old.cards().size() == 1;
        // no year on the card: two stay, none taken
        assert RezkaSite.narrow(c, List.of("Street Fighter"), "Street Fighter", 0).taken() == null;
        // a name that only contains the title is not equal: not sure
        assert RezkaSite.narrow(RezkaSite.liveCards(live("c-3", "Street Fighter II", "", 2026)), List.of(), "Street Fighter", 2026).taken() == null;
    }

    void testPageIdsAndMatch() {
        String kp = Base64.getEncoder().encodeToString("https%3A%2F%2Fwww.kinopoisk.ru%2Ffilm%2F4300%2F".getBytes(StandardCharsets.UTF_8));
        String im = Base64.getEncoder().encodeToString("https%3A%2F%2Fwww.imdb.com%2Ftitle%2Ftt123%2F".getBytes(StandardCharsets.UTF_8));
        RezkaSite.Ids ids = RezkaSite.pageIds("<a href=\"/help/" + kp + "/\">k</a><a href=\"/help/" + im + "/\">i</a>");
        assert ids.kp().equals("4300") && ids.imdb().equals("tt123") : ids;
        assert RezkaSite.sameIds(ids, "", "4300") && RezkaSite.sameIds(ids, "tt123", "") && !RezkaSite.sameIds(ids, "tt9", "5") && !RezkaSite.sameIds(ids, "", "");
        assert RezkaSite.near(List.of(new RezkaSite.Card("l", "t", "", 1994), new RezkaSite.Card("m", "t", "", 2027)), 2026).size() == 1;
    }
}
