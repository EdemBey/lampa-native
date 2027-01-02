package local.lampanative;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

class PluginIndexTest {
    private static final String AT = "https://example.com/repo/plugins.json";
    private static final String SHA = "a".repeat(64);

    private static KeyPair pair() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        return g.generateKeyPair();
    }

    private static String pub(KeyPair kp) {
        return Base64.getEncoder().encodeToString(kp.getPublic().getEncoded());
    }

    private static String sign(KeyPair kp, String text) throws Exception {
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign(kp.getPrivate());
        s.update(text.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(s.sign());
    }

    private static String wrapped(String key, String signature, String index) throws Exception {
        return new JSONObject().put("key", key).put("signature", signature).put("index", index).toString();
    }

    private static String signed(KeyPair kp, String index) throws Exception {
        return wrapped(pub(kp), sign(kp, index), index);
    }

    private static String body(String name, JSONArray plugins) throws Exception {
        return new JSONObject().put("name", name).put("plugins", plugins).toString();
    }

    private static JSONObject entry(String id, String name, int version, String file, long size, String sha) throws Exception {
        return new JSONObject().put("id", id).put("name", name).put("version", version).put("api", 1)
            .put("class", "p.Plugin").put("file", file).put("size", size).put("sha256", sha);
    }

    private static JSONObject good() throws Exception {
        return entry("good", "Good", 1, "p.jar", 100, SHA);
    }

    private static List<PluginIndex.Entry> readOne(KeyPair kp, JSONObject entry) throws Exception {
        return PluginIndex.read(signed(kp, body("Repo", new JSONArray().put(entry))), AT, null).plugins();
    }

    // What tools/plugins.sh put into the APK: signed by the app's own key, each jar there whole, and none a plugin this app can't run.
    void testTheApksPlugins() throws Exception {
        java.nio.file.Path dir = java.nio.file.Path.of("app/assets/plugins");
        PluginIndex i = PluginIndex.read(java.nio.file.Files.readString(dir.resolve("plugins.json")), PluginIndex.OUR_URL, PluginIndex.OUR_KEY);
        java.io.File[] jars = dir.toFile().listFiles((d, n) -> n.endsWith(".jar"));
        assert jars != null && jars.length > 0;
        for (java.io.File jar : jars) {
            PluginIndex.Entry e = i.plugins().stream().filter(x -> x.file().equals(jar.getName())).findFirst().orElse(null);
            assert e != null && e.api() <= Plugin.API && e.ours() : jar + " isn't the newest of its plugin";
            byte[] b = java.nio.file.Files.readAllBytes(jar.toPath());
            assert b.length == e.size() && Update.hex(java.security.MessageDigest.getInstance("SHA-256").digest(b)).equals(e.sha256()) : jar;
        }
    }

    // Every way a user may type a repository address, and the ones that are not one.
    void testAddress() {
        String raw = "https://raw.githubusercontent.com/owner/repo/HEAD/plugins.json";
        assert PluginIndex.address("owner/repo").equals(raw);
        assert PluginIndex.address("https://github.com/owner/repo").equals(raw);
        assert PluginIndex.address("github.com/owner/repo.git").equals(raw);
        assert PluginIndex.address("owner/repo/").equals(raw);
        assert PluginIndex.address("https://example.com/x/plugins.json").equals("https://example.com/x/plugins.json");
        for (String bad : new String[] {"http://example.com/plugins.json", "", "owner", "a b/c", "javascript:alert(1)", "file:///x/plugins.json"}) {
            assert PluginIndex.address(bad) == null : bad;
        }
    }

    // A good index reads; a changed byte, another key, a pinned key mismatch, non-JSON and broken keys are IOException.
    void testReadAndSignature() throws Exception {
        KeyPair kp = pair(), other = pair();
        String index = body("Repo", new JSONArray().put(good()));
        PluginIndex ok = PluginIndex.read(signed(kp, index), AT, null);
        assert ok.key().equals(pub(kp)) && ok.name().equals("Repo") && ok.plugins().size() == 1 : ok;
        assert ok.plugins().get(0).url().equals("https://example.com/repo/p.jar") : ok.plugins().get(0);

        String changed = body("Repq", new JSONArray().put(good()));
        try {
            PluginIndex.read(wrapped(pub(kp), sign(kp, index), changed), AT, null);
            assert false : "a changed index passed";
        } catch (IOException expected) {
            // refused
        }
        try {
            PluginIndex.read(wrapped(pub(kp), sign(other, index), index), AT, null);
            assert false : "another key's signature passed";
        } catch (IOException expected) {
            // refused
        }
        assert PluginIndex.read(signed(kp, index), AT, pub(kp)).plugins().size() == 1;
        try {
            PluginIndex.read(signed(kp, index), AT, pub(other));
            assert false : "a changed pinned key passed";
        } catch (IOException e) {
            assert e.getMessage().equals(PluginIndex.FOREIGN) : e.getMessage();
        }
        for (String bad : new String[] {"not json", wrapped(pub(kp), "", index), wrapped("!!!not-base64!!!", sign(kp, index), index),
            wrapped("AAAA", sign(kp, index), index)}) {
            try {
                PluginIndex.read(bad, AT, null);
                assert false : bad;
            } catch (IOException expected) {
                // refused
            }
        }
    }

    // An entry that is not whole is left out; a duplicate id is kept once; a relative file sits beside the index.
    void testEntriesLeftOutAndDuplicates() throws Exception {
        KeyPair kp = pair();
        assert readOne(kp, good()).size() == 1;
        JSONObject[] bad = {
            entry("../evil", "Good", 1, "p.jar", 100, SHA),
            entry("good", "", 1, "p.jar", 100, SHA),
            entry("good", "a,b", 1, "p.jar", 100, SHA),
            entry("good", "x".repeat(41), 1, "p.jar", 100, SHA),
            entry("good", "Good", 0, "p.jar", 100, SHA),
            entry("good", "Good", 1, "http://example.com/p.jar", 100, SHA),
            entry("good", "Good", 1, "p.jar", 0, SHA),
            entry("good", "Good", 1, "p.jar", PluginIndex.MAX + 1, SHA),
            entry("good", "Good", 1, "p.jar", 100, "abc"),
        };
        for (JSONObject e : bad) assert readOne(kp, e).isEmpty() : e;
        JSONArray dup = new JSONArray().put(entry("dup", "First", 1, "p.jar", 100, SHA)).put(entry("dup", "Second", 2, "p.jar", 100, SHA));
        List<PluginIndex.Entry> kept = PluginIndex.read(signed(kp, body("Repo", dup)), AT, null).plugins();
        assert kept.size() == 1 && kept.get(0).name().equals("First") : kept;
    }

    // What is installed and the repositories keep their fields through save and read; empty or garbage is nothing.
    void testSaveAndInstalledRoundTrip() throws Exception {
        PluginIndex.Entry e = new PluginIndex.Entry("id", "Name", 2, 1, "p.Plugin", "https://example.com/p.jar", 123L, SHA, "KEY");
        List<PluginIndex.Entry> back = PluginIndex.installed(PluginIndex.save(List.of(e)));
        assert back.size() == 1 && back.get(0).equals(e) : back;
        assert back.get(0).url().equals("https://example.com/p.jar") && back.get(0).key().equals("KEY");
        assert PluginIndex.installed("").isEmpty() && PluginIndex.installed("garbage").isEmpty();
        PluginIndex.Repo r = new PluginIndex.Repo("https://example.com/plugins.json", "KEY", "Repo");
        assert PluginIndex.repos(PluginIndex.saveRepos(List.of(r))).equals(List.of(r));
        assert PluginIndex.repos("").isEmpty() && PluginIndex.repos("garbage").isEmpty();
    }

    // Refusals name the reason; an update is only a newer version of the same plugin from the same key.
    void testRefusalAndUpdates() throws Exception {
        PluginIndex.Entry installed = new PluginIndex.Entry("id", "Name", 2, 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, "KEY");
        PluginIndex.Entry newer = new PluginIndex.Entry("other", "Other", 1, Plugin.API + 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, "KEY");
        assert PluginIndex.refusal(newer, List.of(installed), List.of("Name")) != null;
        PluginIndex.Entry otherKey = new PluginIndex.Entry("id", "Other", 1, 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, "OTHER");
        assert PluginIndex.refusal(otherKey, List.of(installed), List.of("Name")) != null;
        PluginIndex.Entry sameName = new PluginIndex.Entry("other", "nAmE", 1, 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, "KEY");
        assert PluginIndex.refusal(sameName, List.of(installed), List.of("Name")) != null;
        PluginIndex.Entry ordinary = new PluginIndex.Entry("other", "Other", 1, 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, "KEY");
        assert PluginIndex.refusal(ordinary, List.of(installed), List.of("Name")) == null;
        // the names of the app's own sources are for its own plugins, though none of that name is there
        assert PluginIndex.refusal(new PluginIndex.Entry("x", "collaps", 1, 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, "KEY"), List.of(), List.of()) != null;
        assert PluginIndex.refusal(new PluginIndex.Entry("x", "Collaps", 1, 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, PluginIndex.OUR_KEY), List.of(), List.of()) == null;
        PluginIndex.Entry v3 = new PluginIndex.Entry("id", "Name", 3, 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, "KEY");
        PluginIndex.Entry v2 = new PluginIndex.Entry("id", "Name", 2, 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, "KEY");
        PluginIndex.Entry v1 = new PluginIndex.Entry("id", "Name", 1, 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, "KEY");
        assert PluginIndex.updates(v3, installed);
        assert !PluginIndex.updates(v2, installed) && !PluginIndex.updates(v1, installed);
        assert !PluginIndex.updates(new PluginIndex.Entry("id", "Name", 3, 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, "OTHER"), installed);
        assert !PluginIndex.updates(new PluginIndex.Entry("other", "Name", 3, 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, "KEY"), installed);
    }

    // A name goes into a saved list and into rows' keys: what splits those, a line feed anywhere in it too, is no name.
    void testNamesThatSplitAreLeftOut() throws Exception {
        KeyPair kp = pair();
        for (String bad : new String[] {"a,b", "a:b", "a\n\nb", "a\tb"}) assert readOne(kp, good().put("name", bad)).isEmpty() : bad;
        assert readOne(kp, good().put("name", "Моя (HD) 2.0")).size() == 1;
    }

    private static PluginIndex versions(JSONObject... all) throws Exception {
        KeyPair kp = pair();
        String index = new JSONObject(body("Repo", new JSONArray().put(good()))).put("versions", new JSONArray(List.of(all))).toString();
        return PluginIndex.read(signed(kp, index), AT, null);
    }

    // "versions" is read in place of "plugins": the newest one this app can run is offered, the rest can be picked.
    void testVersions() throws Exception {
        int next = Plugin.API + 1;
        PluginIndex i = versions(entry("a", "A", 1, "a-1.jar", 100, SHA).put("date", "2026-12-01").put("about", "First"),
            entry("a", "A", 3, "a-3.jar", 100, SHA).put("api", next), entry("a", "A", 2, "a-2.jar", 100, SHA).put("api", Plugin.API),
            entry("a", "A", 2, "again.jar", 100, SHA), entry("b", "B", 1, "b-1.jar", 100, SHA).put("api", next),
            entry("snow", "Snow", 1, "snow-1.jar", 100, SHA).put("kind", "interface"),
            new JSONObject().put("id", "lists").put("name", "Lists").put("version", 1).put("api", 1).put("kind", "interface").put("part", "lists")); // data only: no class, no file
        assert i.plugins().size() == 2 : i.plugins();
        PluginIndex.Entry a = i.plugins().stream().filter(e -> e.id().equals("a")).findFirst().orElseThrow();
        assert a.version() == 2 && a.url().endsWith("a-2.jar") : a;
        assert i.plugins().stream().anyMatch(e -> e.id().equals("b") && PluginIndex.refusal(e, List.of(), List.of()) != null); // says it needs a newer LampaX
        PluginIndex.Entry had = new PluginIndex.Entry("a", "A", 1, 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, a.key(), "2026-12-01", "First");
        List<PluginIndex.Entry> pick = PluginIndex.choice(had, List.of(i));
        assert pick.size() == 2 && pick.get(0).version() == 2 && pick.get(1).about().equals("First") && pick.get(1).date().equals("2026-12-01") : pick;
    }

    // A repository that doesn't list what the APK brought, or no longer has the version installed.
    void testChoiceJoinsTheApksAndTheInstalled() {
        PluginIndex repo = new PluginIndex("K", "R", List.of(), List.of(ver("a", 1, "K"), ver("a", 1, "OTHER"), ver("b", 9, "K"))), apk = new PluginIndex("K", "R", List.of(), List.of(ver("a", 2, "K"), ver("a", 1, "K")));
        List<Integer> got = PluginIndex.choice(ver("a", 5, "K"), List.of(repo, apk)).stream().map(PluginIndex.Entry::version).toList();
        assert got.equals(List.of(5, 2, 1)) : got;
    }

    private static PluginIndex.Entry ver(String id, int version, String key) {
        return new PluginIndex.Entry(id, id, version, 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, key);
    }

    // The plugins inside the APK: put in place when there is none or an older one, never over a version the user keeps.
    void testBundled() {
        List<PluginIndex.Entry> inside = List.of(ver("a", 2, "K"));
        assert PluginIndex.bundled(inside, List.of(), e -> false, java.util.Set.of()).equals(inside);
        assert PluginIndex.bundled(inside, List.of(ver("a", 1, "K")), e -> true, java.util.Set.of()).equals(inside);
        assert PluginIndex.bundled(inside, List.of(ver("a", 1, "K")), e -> false, java.util.Set.of()).isEmpty(); // he keeps 1
        assert PluginIndex.bundled(inside, List.of(ver("a", 2, "K")), e -> true, java.util.Set.of()).isEmpty();
        assert PluginIndex.bundled(inside, List.of(ver("a", 3, "K")), e -> true, java.util.Set.of()).isEmpty(); // the repository's is newer
        assert PluginIndex.bundled(inside, List.of(ver("a", 9, "OTHER")), e -> true, java.util.Set.of()).equals(inside); // ours has the id
        // 3 closed the app: the APK's own is back, unless that one did too
        assert PluginIndex.bundled(inside, List.of(ver("a", 3, "K")), e -> true, java.util.Set.of("a-3.jar")).equals(inside);
        assert PluginIndex.bundled(inside, List.of(ver("a", 3, "K")), e -> true, java.util.Set.of("a-3.jar", "a-2.jar")).isEmpty();
        // 2 closed the app and 1 works: an APK that brings 2 leaves 1
        assert PluginIndex.bundled(inside, List.of(ver("a", 1, "K")), e -> true, java.util.Set.of("a-2.jar")).isEmpty();
    }

    private static JSONObject lists(String id, String name, Object data) throws Exception {
        JSONObject o = new JSONObject().put("id", id).put("name", name).put("version", 1).put("api", 1).put("kind", "interface").put("part", "lists");
        return data == null ? o : o.put("data", data);
    }

    // An interface plugin that is data has no class, file, size or sha256; its data is kept as text, whole.
    void testInterfaceDataEntries() throws Exception {
        KeyPair kp = pair();
        List<PluginIndex.Entry> got = readOne(kp, lists("mine", "Мои подборки", new JSONObject().put("base", "https://example.com/lists/")));
        assert got.size() == 1 : got;
        PluginIndex.Entry e = got.get(0);
        assert e.kind().equals("interface") && e.part().equals("lists") && !e.code() && e.cls().isEmpty() && e.url().isEmpty() && e.size() == 0 : e;
        assert new JSONObject(e.data()).getString("base").equals("https://example.com/lists/");
        // what is installed comes back the same, and a source's fields stay empty
        List<PluginIndex.Entry> back = PluginIndex.installed(PluginIndex.save(got));
        assert back.equals(got) : back;
        assert readOne(kp, good()).get(0).kind().equals("source") && readOne(kp, good()).get(0).code();
    }

    // Unknown parts and kinds, a part without its data, a part with code that is data, and bad data are left out; the index stays whole.
    void testInterfaceEntriesNotUnderstoodAreLeftOut() throws Exception {
        KeyPair kp = pair();
        JSONObject ok = new JSONObject().put("base", "https://example.com/lists/");
        JSONObject[] bad = {
            lists("a", "A", ok).put("part", "theme"), // a part a later LampaX knows
            lists("a", "A", ok).put("part", ""), lists("a", "A", ok).put("kind", "theme"),
            lists("a", "A", null), lists("a", "A", "text"), lists("a", "A", new JSONObject()),
            lists("a", "A", new JSONObject().put("base", "http://example.com/lists/")),
            lists("a", "A", new JSONObject().put("base", "https://example.com/lists")),
            lists("a", "A", new JSONObject().put("base", "https://example.com/l ists/")),
            lists("a", "A", new JSONObject().put("base", "https://user@example.com/lists/")),
            lists("a", "A", new JSONObject().put("base", "https://example.com/lists/?x=1")),
            lists("a", "A", ok).put("class", "p.Plugin").put("file", "p.jar").put("size", 100).put("sha256", SHA), // lists are data only
            lists("a", "A", new JSONObject().put("base", "https://example.com/" + "x".repeat(300) + "/")),
            lists("a", "A", ok).put("version", 0), lists("a", "A", ok).put("api", 0),
        };
        for (JSONObject e : bad) assert readOne(kp, e).isEmpty() : e;
        // an entry LampaX doesn't understand doesn't spoil the ones next to it
        String index = body("Repo", new JSONArray().put(good()).put(lists("a", "A", ok).put("part", "theme")).put(lists("b", "B", ok)));
        assert PluginIndex.read(signed(kp, index), AT, null).plugins().stream().map(PluginIndex.Entry::id).toList().equals(List.of("good", "b"));
    }

    // Names are compared among the plugins of one kind: a source called Trakt doesn't keep a collections plugin Trakt out, nor the other way round.
    void testNamesAreOfOneKind() {
        PluginIndex.Entry source = new PluginIndex.Entry("s", "Trakt", 1, 1, "p.Plugin", "https://example.com/p.jar", 100L, SHA, "KEY");
        PluginIndex.Entry list = new PluginIndex.Entry("l", "Trakt", 1, 1, "", "", 0L, "", "KEY", "", "", "interface", "lists", "{}");
        assert PluginIndex.refusal(list, List.of(), List.of("Trakt")) != null; // the app's own list of that name
        assert PluginIndex.refusal(list, List.of(), List.of("Other")) == null;
        assert PluginIndex.refusal(source, List.of(), List.of("Other")) == null;
        assert PluginIndex.refusal(list, List.of(source), List.of()) == null;
    }

    // A ratings plugin is code, an interface plugin with a class and a jar; as data it is not one.
    void testRatingsPluginIsCode() throws Exception {
        KeyPair kp = pair();
        JSONObject ok = entry("omdb", "OMDb", 1, "plugins/omdb-1.jar", 100, SHA).put("api", 2).put("kind", "interface").put("part", "ratings");
        List<PluginIndex.Entry> got = readOne(kp, ok);
        assert got.size() == 1 && got.get(0).kind().equals("interface") && got.get(0).part().equals("ratings") && got.get(0).code() && got.get(0).url().endsWith("/plugins/omdb-1.jar") : got;
        assert readOne(kp, new JSONObject(ok.toString()).put("data", new JSONObject().put("base", "https://example.com/l/"))).isEmpty();
        assert readOne(kp, new JSONObject(ok.toString()).put("sha256", "abc")).isEmpty() && readOne(kp, new JSONObject(ok.toString()).put("class", "a b")).isEmpty();
        assert PluginIndex.installed(PluginIndex.save(got)).equals(got);
    }

    // A skip-marks plugin is code as well: a class and a jar; as data, or with another part's name, it is left out. An app that doesn't
    // know the part (2.1.1) leaves the entry out in the same way, whatever its api.
    void testSkipsPluginIsCode() throws Exception {
        KeyPair kp = pair();
        JSONObject ok = entry("skips", "AniSkip and TheIntroDB", 1, "plugins/skips-1.jar", 100, SHA).put("api", 2).put("kind", "interface").put("part", "skips");
        List<PluginIndex.Entry> got = readOne(kp, ok);
        assert got.size() == 1 && got.get(0).part().equals("skips") && got.get(0).code() && got.get(0).url().endsWith("/plugins/skips-1.jar") : got;
        assert readOne(kp, new JSONObject(ok.toString()).put("data", new JSONObject().put("base", "https://example.com/l/"))).isEmpty() : "as data";
        assert readOne(kp, new JSONObject(ok.toString()).put("data", "{}")).isEmpty();
        assert readOne(kp, new JSONObject(ok.toString()).put("part", "skip")).isEmpty() && readOne(kp, new JSONObject(ok.toString()).put("kind", "source")).size() == 1 : "a source has no part";
        assert PluginIndex.installed(PluginIndex.save(got)).equals(got);
    }

    // A sync plugin is code too (API 3: SyncPlugin came with it). A LampaX from before it leaves the entry out as a part it doesn't know.
    void testSyncPluginIsCode() throws Exception {
        KeyPair kp = pair();
        JSONObject ok = entry("sync", "Sync", 1, "plugins/sync-1.jar", 100, SHA).put("api", 3).put("kind", "interface").put("part", "sync");
        List<PluginIndex.Entry> got = readOne(kp, ok);
        assert got.size() == 1 && got.get(0).part().equals("sync") && got.get(0).code() && got.get(0).api() <= Plugin.API && got.get(0).url().endsWith("/plugins/sync-1.jar") : got;
        assert readOne(kp, new JSONObject(ok.toString()).put("data", new JSONObject().put("base", "https://example.com/l/"))).isEmpty() : "as data";
        assert readOne(kp, new JSONObject(ok.toString()).put("part", "syncs")).isEmpty();
        assert PluginIndex.installed(PluginIndex.save(got)).equals(got);
    }
}
