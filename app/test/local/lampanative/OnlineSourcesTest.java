package local.lampanative;

import java.util.ArrayList;
import java.util.List;

class OnlineSourcesTest {
    // A plugin whose id is its name.
    private static Online.Provider provider(String name, boolean specials) {
        return provider(name, specials, false);
    }

    private static Online.Provider provider(String name, boolean specials, boolean parts) {
        return new PluginSource(name, name, new Plugin() {
            @Override public List<Item> find(Title title) {
                return List.of();
            }

            @Override public boolean specials() {
                return specials;
            }

            @Override public boolean parts() {
                return parts;
            }
        }, 1000, true);
    }

    private static List<String> names(List<Online.Provider> ps) {
        List<String> out = new ArrayList<>();
        for (Online.Provider p : ps) out.add(p.name());
        return out;
    }

    // A removed built-in is out of all() and of(), but stays known() and the other sources keep their order.
    void testRemovedHidesFromAllAndOf() {
        try {
            List<String> known = names(Online.known());
            assert known.contains("Kodik") : known;
            Online.removed(List.of("Kodik"));
            List<String> all = names(Online.all());
            assert !all.contains("Kodik") : all;
            assert names(Online.known()).contains("Kodik");
            assert !names(Online.of(1, 0)).contains("Kodik");
            assert !names(Online.of(0, 0, true)).contains("Kodik");
            List<String> expected = new ArrayList<>(known);
            expected.remove("Kodik");
            assert all.equals(expected) : all + " vs " + expected;
            assert names(Online.of(0, 0)).equals(all);
            for (Online.Provider p : Online.of(1, 0)) assert p.specials() && all.contains(p.name());
            for (Online.Provider p : Online.of(0, 0, true)) assert p.specials() && all.contains(p.name());
        } finally {
            Online.removed(List.of());
        }
    }

    // Every source removed: all() and of() are empty and nothing throws.
    void testAllRemovedIsEmpty() {
        try {
            Online.removed(names(Online.known()));
            assert Online.all().isEmpty();
            assert Online.of(0, 0).isEmpty();
            assert Online.of(1, 0).isEmpty();
            assert Online.of(0, 0, true).isEmpty();
        } finally {
            Online.removed(List.of());
        }
    }

    // A plugin comes after the built-ins; a second with a taken name is ignored; unregister takes only it away.
    void testRegisteredPluginOrderAndDuplicate() {
        String name = "TestPluginOrder";
        try {
            Online.Provider first = provider(name, false);
            Online.register(first);
            List<Online.Provider> all = Online.all();
            assert all.get(all.size() - 1) == first : names(all);
            assert all.get(0).name().equals("Kodik") : names(all);
            int count = all.size();
            Online.register(provider(name, true));
            List<Online.Provider> again = Online.all();
            assert again.size() == count : names(again);
            assert again.get(again.size() - 1) == first : "the first stays";
            Online.unregister(name);
            List<String> left = names(Online.all());
            assert !left.contains(name) && left.contains("Kodik") : left;
            assert left.size() == count - 1 : left;
        } finally {
            Online.unregister(name);
        }
    }

    // A plugin with specials() is asked for episode 0, one without is not; for an OVA only one that takes parts: another
    // can't be told which OVA it is.
    void testSpecialsFilter() {
        String with = "TestPluginSpecials", without = "TestPluginPlain", parts = "TestPluginParts";
        try {
            Online.register(provider(with, true));
            Online.register(provider(without, false));
            Online.register(provider(parts, false, true));
            assert names(Online.of(1, 0)).contains(with);
            assert !names(Online.of(1, 0)).contains(without) && !names(Online.of(1, 0)).contains(parts);
            assert !names(Online.of(0, 0, true)).contains(with);
            assert !names(Online.of(0, 0, true)).contains(without);
            assert names(Online.of(0, 0, true)).contains(parts) && names(Online.of(0, 0, true)).contains("Kodik");
            assert names(Online.of(0, 0)).contains(with) && names(Online.of(0, 0)).contains(without);
            assert names(Online.of(1, 1)).contains(with) && names(Online.of(1, 1)).contains(without);
        } finally {
            Online.unregister(with);
            Online.unregister(without);
            Online.unregister(parts);
        }
    }

    // What is asked of a plugin itself (its paths on the local server) goes to its own source, not to one of its also().
    void testPluginById() {
        String name = "TestPluginMain";
        try {
            PluginSource main = new PluginSource(name, name, new Plugin() {
                @Override public List<Item> find(Title title) {
                    return List.of();
                }

                @Override public java.util.Map<String, Plugin> also() {
                    return java.util.Map.of("A twin first by name", this);
                }
            }, 1000, true);
            main.also.forEach(Online::register);
            Online.register(main);
            assert Online.plugin(name) == main && Online.plugin("none") == null;
        } finally {
            Online.unregister(name);
        }
    }
}
