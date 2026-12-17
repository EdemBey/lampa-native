package local.lampanative;

class TurboApprovalTest {
    private static TurboApproval.Approval ok() {
        return TurboApproval.make("a.obrut.show", "wd_approval=1; x=2", "Mozilla/5.0 (wv)", 5);
    }

    void testMarkers() {
        assert TurboApproval.isCheck("<script src=\"/build/wsdk.js\"></script>");
        assert !TurboApproval.isCheck("<script>new Player(\"x\")</script>");
        assert TurboApproval.isPlayer("<script>new Player(\"x\")</script>");
        assert !TurboApproval.isPlayer(null) && !TurboApproval.isCheck(null);
    }

    void testApprovalCookie() {
        assert TurboApproval.hasApproval("wd_approval=1");
        assert TurboApproval.hasApproval("x=2; wd_approval=1");
        assert !TurboApproval.hasApproval("x_wd_approval=1; y=2");
        assert !TurboApproval.hasApproval("x=wd_approval=1") && !TurboApproval.hasApproval(null);
    }

    void testRecordRoundTrip() {
        TurboApproval.Approval a = ok();
        assert a != null;
        assert a.equals(TurboApproval.decode(TurboApproval.encode(a)));
    }

    void testRefusesWhatIsNotAnApproval() {
        assert TurboApproval.make("evil.com", "a=b", "ua", 1) == null;
        assert TurboApproval.make("a.obrut.show", "", "ua", 1) == null;
        assert TurboApproval.make("a.obrut.show", "a=b\r\nX: y", "ua", 1) == null;
        assert TurboApproval.make("a.obrut.show", "a=b", "ua\n", 1) == null;
        assert TurboApproval.decode("{") == null && TurboApproval.decode("") == null && TurboApproval.decode(null) == null;
        assert TurboApproval.decode("{\"host\":\"evil.com\",\"cookies\":\"a=b\",\"ua\":\"u\"}") == null;
    }

    // The cookies go to the host the check was passed on, not to the CDN edge, onomovie or a sibling host.
    void testCookiesOnlyToTheirHost() {
        TurboApproval.Approval a = ok();
        assert "wd_approval=1; x=2".equals(TurboApproval.cookiesFor(a, "a.obrut.show"));
        assert TurboApproval.cookiesFor(a, "cdn-a.obrut.show") == null;
        assert TurboApproval.cookiesFor(a, "b.obrut.show") == null;
        assert TurboApproval.cookiesFor(a, "onomovie.ru") == null;
        assert TurboApproval.cookiesFor(a, "lucky.z.superdupercdn.com") == null;
        assert TurboApproval.cookiesFor(null, "a.obrut.show") == null;
    }
}
