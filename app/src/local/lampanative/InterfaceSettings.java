package local.lampanative;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;
import java.util.Set;

/**
 * Settings → Interface → Interface plugins (the owner's call, 2026-12-26): one list of the parts of the interface that can be turned
 * off or put in place of another. What the app has built in (the scores of Kinopoisk, IMDb and Shikimori, CUB's and Trakt's
 * collections, snow, the garland) and the plugins installed from the repositories, each with its switch; what the repositories
 * offer is under them. Built like Manage sources, on its code (SourcesSettings).
 */
final class InterfaceSettings extends Main.Part {
    InterfaceSettings(Main m) {
        super(m);
    }

    private final SourcesSettings.Focus here = new SourcesSettings.Focus();
    private int pageAt; // the row of a plugin's page the focus is on: kept when the page is drawn again
    private View sheet; // the list while it shows

    // Which parts are on, for the row in Settings.
    int count() {
        int decor = 0;
        for (Settings.Decor d : Settings.DECOR) if (d.state(m.settings()).equals("On")) decor++;
        Set<String> off = PluginStore.off(m);
        int plugins = 0;
        for (PluginIndex.Entry e : PluginStore.installed(m)) if (e.kind().equals(PluginIndex.INTERFACE) && InterfaceParts.on(off, e.id())) plugins++;
        return InterfaceParts.count(off, decor, plugins);
    }

    // fromSheet: opened from the Settings sheet (Back goes to it), else from the tab.
    void manage(boolean fromSheet) {
        here.at = "add";
        draw(fromSheet);
        m.sourcesSettings.refresh(this::open, () -> draw(fromSheet));
    }

    private boolean open() {
        return sheet != null && sheet.isAttachedToWindow();
    }

    private void again(boolean fromSheet) {
        if (open()) draw(fromSheet);
        else m.settingsScreen.again(); // closed meanwhile: the row in Settings
    }

    private void draw(boolean fromSheet) {
        String focus = here.at;
        LinearLayout list = m.ux.sheet("Interface plugins", "Hold OK on a plugin: its settings and versions", null);
        sheet = list;
        m.overlayBack = fromSheet ? () -> m.settingsScreen.showSettings("Interface plugins") : null;
        Runnable redraw = () -> again(fromSheet);
        m.sourcesSettings.row(here, list, focus, "add", "Add a repository", SourcesSettings.ADD_ABOUT, "", v -> m.sourcesSettings.askRepo(here, redraw));
        List<PluginIndex.Entry> installed = PluginStore.installed(m);
        Set<String> off = PluginStore.off(m);
        list.addView(m.ux.divider());
        // the scores beside TMDB's: the app's, then the plugins' by id
        for (String[] s : new String[][] {{InterfaceParts.KP, "Kinopoisk and IMDb"}, {InterfaceParts.SHIKI, "Shikimori"}}) {
            boolean on = InterfaceParts.on(off, s[0]);
            m.sourcesSettings.row(here, list, focus, s[0], s[1], kind("Rating") + Lang.t("Built in"), Ui.check(on), v -> {
                PluginStore.turn(m, s[0], !on);
                redraw.run();
            });
        }
        for (PluginIndex.Entry e : InterfaceParts.of(installed, "ratings")) plugin(list, focus, "Rating", e, off, fromSheet);
        for (PluginIndex.Entry e : InterfaceParts.of(installed, "skips")) plugin(list, focus, "Skip marks", e, off, fromSheet);
        for (PluginIndex.Entry e : InterfaceParts.of(installed, "sync")) plugin(list, focus, "Sync", e, off, fromSheet);
        for (Rules.Part p : Rules.ALL) for (PluginIndex.Entry e : InterfaceParts.of(installed, p.part())) plugin(list, focus, p.label(), e, off, fromSheet);
        list.addView(m.ux.divider());
        // Collections: one source at a time
        ListSource now = m.menus.collectionSource();
        for (String k : new String[] {"cub", "trakt"}) {
            m.sourcesSettings.row(here, list, focus, "list:" + k, k.equals("cub") ? "CUB" : "Trakt", kind("Collections") + Lang.t("Built in"),
                Ui.check(k.equals("trakt") ? now == ListSource.TRAKT : now == null), v -> pick(k, redraw));
        }
        for (PluginIndex.Entry e : InterfaceParts.of(installed, "lists")) {
            m.sourcesSettings.row(here, list, focus, "plugin:" + e.id(), e.name(), kind("Collections") + SourcesSettings.version(e), Ui.check(now != null && now.id().equals(e.id())),
                v -> pick("list:" + e.id(), redraw)).setOnLongClickListener(v -> open(e.id(), fromSheet));
        }
        list.addView(m.ux.divider());
        for (Settings.Decor d : Settings.DECOR) {
            m.sourcesSettings.row(here, list, focus, "decor:" + d.title(), d.title(), Lang.t("Built in"), Lang.t(d.state(m.settings())),
                v -> m.settingsScreen.decorSheet(d, () -> draw(fromSheet)));
        }
        m.sourcesSettings.repoRows(here, list, focus, PluginIndex.INTERFACE, installed, "It comes with the app and can't be removed.", redraw);
    }

    private void pick(String source, Runnable redraw) {
        m.settings().edit().putString("collections_source", source).apply();
        redraw.run();
    }

    // "Rating · ": the part a row belongs to, before what it is.
    private static String kind(String part) {
        return Lang.t(part) + " · ";
    }

    // An installed plugin's row: ✓ when the app asks it; OK opens its page.
    private void plugin(LinearLayout list, String focus, String part, PluginIndex.Entry e, Set<String> off, boolean fromSheet) {
        RatingRunner run = PluginStore.RATINGS.get(e.id());
        SkipRunner skip = PluginStore.SKIPS.get(e.id());
        SyncRunner sync = PluginStore.SYNCS.get(e.id());
        String why = PluginStore.FAILED.get(e.id());
        if (why == null && (run != null && run.down() || skip != null && skip.down() || sync != null && sync.down())) why = Lang.f(PluginSource.DOWN, "name", e.name());
        boolean on = why == null && InterfaceParts.on(off, e.id());
        String shown = why;
        m.sourcesSettings.row(here, list, focus, "plugin:" + e.id(), e.name(), kind(part) + (shown != null ? Lang.t(shown) : SourcesSettings.version(e)), Ui.check(on),
            v -> open(e.id(), fromSheet)).setOnLongClickListener(v -> open(e.id(), fromSheet));
    }

    private boolean open(String id, boolean fromSheet) {
        pageAt = 0;
        return page(id, fromSheet);
    }

    // A plugin's page: off and on, the texts it asks for, automatic updates, versions, removal.
    private boolean page(String id, boolean fromSheet) {
        PluginIndex.Entry e = PluginStore.installed(m).stream().filter(x -> x.id().equals(id)).findFirst().orElse(null);
        if (e == null) {
            draw(fromSheet);
            return true;
        }
        LinearLayout list = m.ux.sheet(e.name(), SourcesSettings.version(e), null);
        TextView foot = m.ux.footer(list); // what the focused row does
        foot.setTextSize(13);
        foot.setMinLines(3);
        m.overlayBack = () -> draw(fromSheet);
        Runnable again = () -> page(id, fromSheet);
        boolean on = PluginStore.on(m, id);
        if (!e.part().equals("lists")) { // a source of collections is on when it is the one chosen
            row(list, foot, on ? "Disable" : "Turn on", SourcesSettings.version(e), e.code() ? "The app stops asking it. Its settings stay." : "Off, the app goes by its own rules.", v -> {
                PluginStore.turn(m, id, !on);
                again.run();
            });
        }
        RatingRunner run = PluginStore.RATINGS.get(id);
        if (run != null) for (Plugin.Option o : run.options) { // what the plugin asks the user for (a key of its service)
            String now = PluginStore.option(m, e, o.key());
            row(list, foot, o.title(), SourcesSettings.optionValue(o, now, null), o.about(), v -> m.sourcesSettings.optionPress(o, now, t -> {
                PluginStore.option(m, e, o.key(), t);
                m.extra.forget(id); // what it answered without the key, or with another, is not kept
                again.run();
            }, () -> { }));
        }
        boolean auto = PluginStore.auto(m, e);
        row(list, foot, "Update automatically", auto ? "On" : "Off", SourcesSettings.AUTO_ABOUT, v -> m.sourcesSettings.auto(e, auto, again));
        row(list, foot, "Versions", SourcesSettings.version(e), SourcesSettings.VERSIONS_ABOUT, v -> m.sourcesSettings.versions(e, again));
        if (!PluginStore.bundled(id)) { // the app's own are turned off, not deleted
            row(list, foot, "Remove plugin", "", "Remove the plugin and what was entered in its settings?", v -> m.sourcesSettings.removePlugin(e, () -> {
                m.extra.forget(id);
                draw(fromSheet);
            }));
        }
        for (int i = Math.min(pageAt, list.getChildCount() - 1); i >= 0; i--) { // the row it was on, or the nearest before it
            if (list.getChildAt(i).isFocusable()) {
                list.getChildAt(i).requestFocus();
                break;
            }
        }
        return true;
    }

    private LinearLayout row(LinearLayout list, TextView foot, String title, String value, String about, View.OnClickListener action) {
        LinearLayout r = m.ux.sheetRow(title, value.isEmpty() ? null : value, null, action);
        r.setOnFocusChangeListener((v, focused) -> {
            if (focused) {
                foot.setText(Lang.t(about));
                pageAt = list.indexOfChild(v);
            }
        });
        list.addView(r);
        return r;
    }
}
