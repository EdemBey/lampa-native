package local.lampanative;

import java.util.List;

class RulesTest {
    // Each rule has its plugin inside the APK, and a fresh install puts it in place: on by default (the owner's ask, 2026-12-29)
    void testEveryRuleHasItsPluginInTheApk() throws Exception {
        PluginIndex i = PluginIndex.read(java.nio.file.Files.readString(java.nio.file.Path.of("app/assets/plugins/plugins.json")), PluginIndex.OUR_URL, PluginIndex.OUR_KEY);
        List<PluginIndex.Entry> placed = PluginIndex.bundled(i.plugins(), List.of(), e -> true, java.util.Set.of());
        for (Rules.Part p : Rules.ALL) {
            PluginIndex.Entry e = placed.stream().filter(x -> x.part().equals(p.part())).findFirst().orElse(null);
            assert e != null && !e.code() && e.ours() && e.api() <= Plugin.API && p.takes(e.key(), e.data()) : p.part();
            assert InterfaceParts.on(java.util.Set.of(), e.id());
        }
        Rules.Part ours = new Rules.Part("x", "", true, d -> true, d -> { });
        assert ours.takes(PluginIndex.OUR_KEY, "{}") && !ours.takes("someone's", "{}") : "an address or a key's pattern of someone else is never taken";
        for (String p : new String[] {"hosts", "keys"}) assert Rules.of(p).ours() : p;
        assert Rules.of("lists") == null && Rules.of("theme") == null;
    }
}
