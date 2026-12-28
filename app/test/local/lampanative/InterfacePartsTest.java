package local.lampanative;

import java.util.List;
import java.util.Set;

class InterfacePartsTest {
    private static PluginIndex.Entry plugin(String id, String name) {
        return new PluginIndex.Entry(id, name, 1, 2, "p.Plugin", "https://example.com/p.jar", 100L, "a".repeat(64), "KEY", "", "", "interface", "ratings", "");
    }

    // What was turned off stays in the set until it is turned on; turning twice changes nothing more.
    void testTurningOffAndOn() {
        Set<String> off = InterfaceParts.turned(Set.of(), InterfaceParts.KP, false);
        assert off.equals(Set.of(InterfaceParts.KP));
        assert InterfaceParts.turned(off, InterfaceParts.KP, false).equals(off);
        assert InterfaceParts.turned(off, "omdb", false).equals(Set.of(InterfaceParts.KP, "omdb"));
        assert InterfaceParts.turned(off, InterfaceParts.KP, true).isEmpty();
        assert !InterfaceParts.on(off, InterfaceParts.KP) && InterfaceParts.on(off, InterfaceParts.SHIKI);
        assert off.equals(Set.of(InterfaceParts.KP)); // the set that was given is never changed
    }

    // The app's parts have a colon, which no plugin's id may have: they can't clash.
    void testBuiltInIdsNeverMeetAPluginsId() {
        for (String id : List.of(InterfaceParts.KP, InterfaceParts.SHIKI)) {
            assert id.contains(":") && !id.matches("[a-z0-9_]{1,40}") : id;
        }
    }

    // Plugins of one part go by id, not by the order of install: an update puts a plugin last.
    void testPluginsOfAPartAreByIdAndOnlyOfIt() {
        PluginIndex.Entry b = plugin("b", "B"), a = plugin("a", "A");
        PluginIndex.Entry lists = new PluginIndex.Entry("c", "C", 1, 2, "", "https://example.com/", 0L, "", "KEY", "", "", "interface", "lists", "{}");
        PluginIndex.Entry source = new PluginIndex.Entry("s", "S", 1, 1, "p.Plugin", "https://example.com/p.jar", 100L, "a".repeat(64), "KEY");
        assert InterfaceParts.of(List.of(b, lists, source, a), "ratings").equals(List.of(a, b));
        assert InterfaceParts.of(List.of(b, lists, source, a), "lists").equals(List.of(lists));
        assert InterfaceParts.of(List.of(source), "ratings").isEmpty();
    }

    // How many parts are on: the ones with a switch that is on, and the plugins not turned off.
    void testCount() {
        assert InterfaceParts.count(Set.of(), 2, 3) == 7;
        assert InterfaceParts.count(Set.of(InterfaceParts.KP), 2, 3) == 6;
        assert InterfaceParts.count(Set.of(), 0, 0) == 2; // the two built-in scores
    }
}
