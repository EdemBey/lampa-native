package local.lampanative;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The parts of the interface that Settings → Interface plugins turns on and off (plan-interface.md §5). A plugin is turned off
 * by its id; a part of the app by a name with a colon, which no id may have (PluginIndex.ID). Snow and the garland keep their
 * own switches (SnowModel.ENABLED, garlandfx_enabled): no second one. No android.* here.
 */
final class InterfaceParts {
    private InterfaceParts() {}

    static final String KP = "app:kp", SHIKI = "app:shikimori";

    // What a plugin of the interface may not be called: the app's own parts, in English and in the user's language.
    static List<String> names() {
        List<String> out = new ArrayList<>();
        for (String n : new String[] {"CUB", "Trakt", "Snow", "Garland", "Kinopoisk and IMDb", "Shikimori"}) {
            out.add(n);
            out.add(Lang.t(n));
        }
        return out;
    }

    static boolean on(Set<String> off, String id) {
        return !off.contains(id);
    }

    // The set with id turned on or off; the one given stays as it was.
    static Set<String> turned(Set<String> off, String id, boolean on) {
        Set<String> out = new HashSet<>(off);
        if (on) out.remove(id);
        else out.add(id);
        return out;
    }

    // The installed plugins of one part, by id: an update puts a plugin last in the installed list.
    static List<PluginIndex.Entry> of(List<PluginIndex.Entry> installed, String part) {
        List<PluginIndex.Entry> out = new ArrayList<>();
        for (PluginIndex.Entry e : installed) if (e.kind().equals(PluginIndex.INTERFACE) && e.part().equals(part)) out.add(e);
        out.sort(Comparator.comparing(PluginIndex.Entry::id));
        return out;
    }

    // What the row in Settings shows: the two scores of the app, snow and the garland when they are on, the plugins not turned off.
    static int count(Set<String> off, int decorOn, int pluginsOn) {
        return (on(off, KP) ? 1 : 0) + (on(off, SHIKI) ? 1 : 0) + decorOn + pluginsOn;
    }
}
