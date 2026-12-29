package local.lampanative;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The app's own rules that a plugin of the interface can put others in place of, as data: no code of its own runs. Each has the
 * app's values built in (what works with no plugin, or with one turned off or broken) and a plugin with the same ones inside the
 * APK's index, on by default, so a rule is mended by an update of the plugin and not of the app. A new one is a line here, a class
 * that reads it, and its plugin in lampax-plugins. No android.* here.
 */
final class Rules {
    private Rules() {}

    /**
     * part: PluginIndex.Entry's; label: what Settings calls the part; ok: whether the data can be used (an entry that can't is left
     * out of the index); use: the data of the plugins that are on, the first that can be used wins, none: the app's own.
     */
    record Part(String part, String label, Predicate<String> ok, Consumer<List<String>> use) {}

    static final List<Part> ALL = List.of(
        new Part(Kinds.PART, "Filter", d -> Kinds.parse(d) != null, Kinds::use),
        new Part(Popular.PART, "Filter", d -> Popular.parse(d) != null, Popular::use));

    // null: not one of them
    static Part of(String part) {
        for (Part p : ALL) if (p.part.equals(part)) return p;
        return null;
    }
}
