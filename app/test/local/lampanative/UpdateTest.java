package local.lampanative;

import java.util.Set;

class UpdateTest {
    static final String SHA = "e7fc4de3376763de8e9063822001b93d4e608792a38da7af2d7e3b832fa319de";
    static final String URL = "https://github.com/fedossayenko/lampa-native/releases/download/v0.2.1/lampa-native-v0.2.1.apk";
    static final String BODY = "The first.\n\n## Upgrading\n- **Worker first:** run `./setup.sh` again.\n\n## New\n"
        + "- **Home:** Netflix's own Top 10.\n- **For you explains its picks:** focus a card.\n"
        + "- **Search themes** (\"Tonight\") with grades.\n- **Where to watch** on the film page. More text.\n"
        + "- **Play log and \"Your 2026\"**: what you played.\n\n## Fixed\n- A crash.\n";

    // GitHub's releases/latest, cut to what we read: the notes, and the APK among the assets (not its .sha256 file).
    static String api(String tag, String body, String name, String digest, String url) {
        String d = digest == null ? "null" : "\"" + digest + "\"";
        return "{\"tag_name\":\"" + tag + "\",\"draft\":false,\"body\":" + (body == null ? "null" : org.json.JSONObject.quote(body))
            + ",\"assets\":[{\"name\":\"" + name + ".sha256\",\"size\":90,\"digest\":\"sha256:" + "0".repeat(64)
            + "\",\"browser_download_url\":\"" + url + ".sha256\"},{\"name\":\"" + name + "\",\"size\":168475,\"digest\":" + d
            + ",\"browser_download_url\":\"" + url + "\"}]}";
    }

    void testParse() {
        Update.Release r = Update.parse(api("v0.2.1", BODY, "lampa-native-v0.2.1.apk", "sha256:" + SHA, URL));
        assert r != null && r.tag().equals("v0.2.1") && r.size() == 168475 && r.url().equals(URL) && r.sha256().equals(SHA) : r;
        assert r.name().equals("lampa-native-v0.2.1.apk");
        Update.Release back = Update.parse(r.json());
        assert r.equals(back) : "kept as read: " + back;
    }

    // Anything unusable is no release at all: the row stays away and Settings says About.
    void testParseRefuses() {
        String ok = "lampa-native-v0.2.1.apk";
        assert Update.parse("") == null && Update.parse("{}") == null && Update.parse("[1]") == null;
        assert Update.parse(api("v0.2.1", BODY, ok, null, URL)) == null : "no digest, nothing to check it against";
        assert Update.parse(api("v0.2.1", BODY, ok, "sha1:abc", URL)) == null;
        assert Update.parse(api("v0.2.1", BODY, "notes.txt", "sha256:" + SHA, URL)) == null : "no APK";
        assert Update.parse(api("nightly", BODY, ok, "sha256:" + SHA, URL)) == null : "not a version";
        assert Update.parse(api("v0.2.1", BODY, ok, "sha256:" + SHA, "http://github.com/a.apk")) == null : "https only";
        assert Update.parse(api("v0.2.1", BODY, ok, "sha256:" + SHA, "https://evil.example/a.apk")) == null : "GitHub only";
        assert Update.parse(api("v0.2.1", null, ok, "sha256:" + SHA, URL)) != null : "no notes is fine";
        assert Update.parse(api("v0.2.1", null, ok, "sha256:" + SHA, URL)).notes().isEmpty();
    }

    void testGithubHosts() {
        assert Update.github("https://github.com/x/y.apk");
        assert Update.github("https://release-assets.githubusercontent.com/a?b=c");
        assert Update.github("https://objects.githubusercontent.com/a");
        assert !Update.github("http://github.com/x") && !Update.github("https://evilgithub.com/x");
        assert !Update.github("https://github.com.evil.example/x") && !Update.github("https://evil.example/github.com");
        assert !Update.github("https://user@evil.example:443@github.com/") : "a userinfo trick";
        assert !Update.github("not a url") && !Update.github("");
    }

    // A tag, or git describe after one ("v0.2.0-5-gabc1234"): a build past a tag is not older than it.
    void testVersions() {
        assert Update.newer("v0.2.1", "v0.2.0") && Update.newer("v0.10.0", "v0.9.9") && Update.newer("v1.0", "v0.9.9");
        assert !Update.newer("v0.2.0", "v0.2.0") && !Update.newer("v0.2.0", "v0.2.1");
        assert !Update.newer("v0.2.0", "v0.2.0-5-gabc1234") : "five commits past 0.2.0 is not older than 0.2.0";
        assert Update.newer("v0.2.1", "v0.2.0-5-gabc1234-dirty");
        assert !Update.newer("v0.2.1", "dev") && !Update.newer("v0.2.1", "c1e6410") && !Update.newer("v0.2.1", "1234567")
            : "not a tag: nothing to compare";
        assert Update.newer("v0.2.0.1", "v0.2.0") && !Update.newer("v0.2", "v0.2.0") : "a missing part is 0";
        assert Update.shown("v0.2.0").equals("0.2.0") && Update.shown("dev").equals("dev");
    }

    void testNotes() {
        assert Update.notes(BODY).equals("Home, For you explains its picks, Search themes, Where to watch and more") : Update.notes(BODY);
        assert Update.notes("## New\n- One\n- Two\n").equals("One, Two");
        assert Update.notes("## New\n* **A**: x\n* `b` [link](http://x) y\n").equals("A, b link y");
        assert Update.notes("## Fixed\n- A crash\n").isEmpty() && Update.notes("").isEmpty();
        assert Update.notes("## New\n\n## Fixed\n- A\n").isEmpty();
        assert Update.notes("## New\n- " + "x".repeat(200) + "\n").length() <= 81 : "the board has room for two lines";
    }

    void testSetupMentioned() {
        assert Update.setup(BODY) && !Update.setup("## New\n- A") && !Update.setup("");
    }

    void testTexts() {
        Update.Release r = Update.parse(api("v0.2.1", BODY, "lampa-native-v0.2.1.apk", "sha256:" + SHA, URL));
        assert Update.out(r).equals("0.2.1 is out");
        assert Update.headline(r, "v0.2.0").equals("0.2.1 is out. You have 0.2.0.");
        String d = Update.detail(r, false);
        assert d.startsWith("New: Home, ") && d.contains("165 KB from GitHub. OK downloads it and Fire TV asks to install.")
            && d.endsWith("Your settings and history stay.") : d;
        assert !Update.detail(r, true).contains("OK downloads") : "by hand: nothing to download";
        assert Update.size(168475).equals("165 KB") && Update.size(5_700_000).equals("5.4 MB") : Update.size(5_700_000);
        assert Update.warn(r, true, false).equals(Update.HAND) && Update.HAND.contains("made by hand") && Update.HAND.contains("README, Updating");
        assert Update.warn(r, false, false).contains("./setup.sh") : "the notes say so";
        assert Update.warn(r, false, true).contains("let Lampa Native install apps");
        String none = Update.warn(Update.parse(api("v0.2.1", null, "lampa-native-v0.2.1.apk", "sha256:" + SHA, URL)), false, false);
        assert none.isEmpty() : none;
    }

    // Before the install: the package, the signature (a hand-built one can't be updated in place) and a higher code.
    void testRefusal() {
        Set<String> mine = Set.of("aa"), other = Set.of("bb");
        String p = "local.lampanative";
        assert Update.refusal(p, 200, mine, p, 100, mine) == null;
        assert Update.refusal("evil.app", 200, mine, p, 100, mine) != null;
        assert Update.refusal(p, 200, other, p, 100, mine).equals(Update.HAND);
        assert Update.refusal(p, 200, Set.of(), p, 100, mine) != null : "no signature read";
        assert Update.refusal(p, 100, mine, p, 100, mine) != null && Update.refusal(p, 99, mine, p, 100, mine) != null;
        assert Update.refusal(p, 200, Set.of("aa", "bb"), p, 100, mine) != null : "more signers than ours";
    }

    void testBuiltByHand() {
        assert !Update.byHand(Set.of(Update.CERT)) && Update.byHand(Set.of("bb")) && Update.byHand(Set.of());
    }

    void testWhenToAsk() {
        long h = 3_600_000L;
        assert Update.due(1000, 0) : "never asked";
        assert !Update.due(2 * h, h) && Update.due(h + Update.EVERY_MS, h);
        assert Update.due(h, 2 * h) : "the clock went back";
    }

    void testHex() {
        assert Update.hex(new byte[] {0, 15, (byte) 255, 16}).equals("000fff10");
    }
}
