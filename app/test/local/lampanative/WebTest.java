package local.lampanative;

import java.util.List;

// The URL and JavaScript behaviours the helper's routes lean on, against what Node gives for them.
class WebTest {
    void testParseAndResolve() {
        assert Web.parse("https://Rezka.AG:443/a/../b c?x=1 2#f").href().equals("https://rezka.ag/b%20c?x=1%202#f");
        assert Web.parse("https://x.y:8080/").port().equals("8080") && Web.parse("https://x.y:/").port().isEmpty();
        assert Web.parse("ftp://x/") == null && Web.parse("https://") == null && Web.parse("junk") == null;
        assert Web.parse("https://rezka.ag@evil.com/").host().equals("evil.com");
        assert Web.parse("https://x/#").hash().isEmpty() && Web.parse("https://x").path().equals("/");
        String base = "https://c.example/a/b/list.m3u8?q=1";
        assert Web.resolve("seg.ts", base).equals("https://c.example/a/b/seg.ts");
        assert Web.resolve("../seg.ts", base).equals("https://c.example/a/seg.ts");
        assert Web.resolve("/r/s.ts?z=1", base).equals("https://c.example/r/s.ts?z=1");
        assert Web.resolve("//o.example/p", base).equals("https://o.example/p");
        assert Web.resolve("?n=2", base).equals("https://c.example/a/b/list.m3u8?n=2");
        assert Web.resolve("https://o.example/x", base).equals("https://o.example/x");
        assert Web.resolve("10.mp4:hls:m.m3u8", base).equals("https://c.example/a/b/10.mp4:hls:m.m3u8");
    }

    void testServerPathnameAndSearch() {
        assert Web.pathname("/a/./b/../page?x=1").equals("/a/page") && Web.pathname("/%2e%2e/page").equals("/page");
        assert Web.pathname("//") == null && Web.pathname("//[") == null : "a malformed path is a 400";
        assert Web.pathname("//host/qualities").equals("/qualities");
        assert Web.search("/p?a=1&b=2").equals("?a=1&b=2") && Web.search("/p?").isEmpty() && Web.search("/p").isEmpty();
    }

    void testParams() {
        var p = Web.params("?url=a%2Bb+c&a=1:x&a=2:y&e");
        assert p.get("url").equals(List.of("a+b c")) && p.get("a").equals(List.of("1:x", "2:y")) && p.get("e").equals(List.of(""));
        assert Web.params("").isEmpty();
    }

    void testComponentCoding() {
        assert Web.encodeURIComponent("a b/é!~*'()-_.").equals("a%20b%2F%C3%A9!~*'()-_.");
        assert Web.decodeComponent("a%20b%C3%A9").equals("a bé") && Web.decodeComponent("%E0%A4%A") == null
            && Web.decodeComponent("%zz") == null && Web.decodeComponent("%FF") == null;
    }

    void testNumbers() {
        assert Web.number("720") == 720 && Web.number(" 12 ") == 12 && Web.number("") == 0 && Web.number("0x2d0") == 720;
        assert Double.isNaN(Web.number("abc")) && Double.isNaN(Web.number("1d")) && Double.isNaN(Web.number("NaN1"));
        assert Web.parseInt("1080p") == 1080 && Web.parseInt("Auto") == null && Web.parseInt("  -5x") == -5;
    }

    void testBase64IsLenient() {
        assert new String(Web.base64("aGk=")).equals("hi") && new String(Web.base64("aGk")).equals("hi");
        assert new String(Web.base64("a-Gk_")).length() >= 1 && Web.base64("!!!").length == 0;
    }

    void testJsTrim() {
        assert Web.jsTrim("\u00a0 a b\uFEFF\n").equals("a b");
    }
}
