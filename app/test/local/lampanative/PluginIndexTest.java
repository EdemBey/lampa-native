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
}
