package local.lampanative;

import java.util.HashSet;
import java.util.Set;

class GroundsTest {
    // Ten to pick from, each once; graphite until one is picked, and for a key no longer known
    void testPalette() {
        assert Grounds.ALL.size() == 10 : Grounds.ALL.size();
        Set<String> keys = new HashSet<>();
        for (Grounds.Ground g : Grounds.ALL) assert keys.add(g.key()) : g.key();
        assert Grounds.of(null).key().equals("graphite") && Grounds.of("gone").key().equals("graphite");
        assert Grounds.of("indigo").glow() == 0xff212b55 : "the one shown before the choice";
        assert Grounds.of("black").glow() == 0 : "black: no glow at all";
    }
}
