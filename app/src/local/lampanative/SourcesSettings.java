package local.lampanative;

import android.app.AlertDialog;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;

/**
 * Settings → Sources (the owner's call, 2026-12-26): a link to each source's own page, that page's Remove row and a plugin's own
 * texts, and Manage sources: the sources there are, the removed ones, the plugin repositories and what they offer.
 */
final class SourcesSettings extends Main.Part {
    SourcesSettings(Main m) {
        super(m);
    }

    private static final String REMOVE = "remove", OPTION = "opt:", AUTO = "auto", VERSIONS = "versions";
    private View sheet; // Manage sources while it shows
    private String at = ""; // the row of it the focus is on: kept when the rows are drawn again
    private boolean busy; // a plugin or a repository is being fetched (no second at once)

    private static PluginSource plugin(String name) {
        for (Online.Provider p : Online.known()) if (p instanceof PluginSource s && p.name().equals(name)) return s; // one turned off has its page too
        return null;
    }

    // ---- the rows in Settings (Settings.settingsRows) ----

    // The first row of a source's page that Settings.SECTIONS has none for.
    static String first(String name) {
        PluginSource p = plugin(name);
        return p == null ? REMOVE : p.options.isEmpty() ? AUTO : OPTION + p.options.get(0).key();
    }

    void links(LinearLayout list, TextView help) {
        for (Online.Provider p : Online.all()) link(list, help, OnlinePicker.label(p), p instanceof PluginSource ? "Plugin" : "Built in");
        link(list, help, OnlinePicker.TORBOX, "Built in"); // the torrents: always there, so a TV with no other source still plays
    }

    private void link(LinearLayout list, TextView help, String name, String kind) {
        m.settingsScreen.setting(list, help, Settings.SRC + name, name, kind, "The source's own settings. OK opens them.", v -> m.settingsScreen.openSource(name));
    }

    // A plugin's page: the texts it asks for, whether it updates by itself, its versions.
    void options(LinearLayout list, TextView help, String name) {
        String page = Settings.SRC + name + "\n";
        PluginSource p = plugin(name);
        PluginIndex.Entry e = p == null ? null : PluginStore.installed(m, p);
        if (e == null) return;
        for (Plugin.Option o : p.options) {
            String now = PluginStore.option(m, e, o.key());
            m.settingsScreen.setting(list, help, page + OPTION + o.key(), o.title(), now.isEmpty() ? "Not specified" : "Set", o.about(),
                v -> m.settingsScreen.askRezkaText(o.title(), now, t -> PluginStore.option(m, e, o.key(), t.trim())));
        }
        boolean on = PluginStore.auto(m, e);
        m.settingsScreen.setting(list, help, page + AUTO, "Update automatically", on ? "On" : "Off",
            "New versions of this plugin install themselves from its repository.", v -> {
                PluginStore.auto(m, e, !on);
                if (!on) Main.thread("plugins", () -> {
                    PluginStore.update(m);
                    m.ui.post(() -> {
                        if (!m.isDestroyed()) m.settingsScreen.again(); // its version may be another now
                    });
                });
                m.settingsScreen.again();
            });
        m.settingsScreen.setting(list, help, page + VERSIONS, "Versions", version(e),
            "Put another version of the plugin in place. An older one turns its automatic updates off.", v -> versions(name, e));
    }

    // ---- the versions of a plugin its repository has ----

    private void versions(String name, PluginIndex.Entry have) {
        PluginIndex.Repo repo = PluginStore.repos(m).stream().filter(r -> r.key().equals(have.key())).findFirst().orElse(null);
        if (repo == null) {
            Toast.makeText(m, Lang.t("Its repository was removed"), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(m, Lang.t("Loading…"), Toast.LENGTH_SHORT).show();
        m.load(null, "plugin versions", () -> {
            try {
                return PluginStore.read(repo.url(), repo.key());
            } catch (IOException e) {
                PluginIndex seen = PluginStore.seen(repo); // as last read, or the APK's
                if (seen == null || PluginIndex.FOREIGN.equals(e.getMessage())) throw e;
                return seen;
            }
        }, i -> versions(name, have, i), () -> Toast.makeText(m, Lang.t("Couldn't reach the repository"), Toast.LENGTH_LONG).show());
    }

    private void versions(String name, PluginIndex.Entry have, PluginIndex i) {
        LinearLayout list = m.ux.sheet("Versions", have.name(), null);
        m.overlayBack = () -> m.settingsScreen.openSource(name);
        List<PluginIndex.Entry> all = PluginStore.versions(have, i);
        for (PluginIndex.Entry e : all) {
            boolean now = e.version() == have.version(), newest = e == all.get(0);
            String about = e.date().isEmpty() || e.about().isEmpty() ? e.date() + e.about() : e.date() + " · " + e.about();
            LinearLayout r = m.ux.sheetRow(Lang.f("Version {n}", "n", String.valueOf(e.version())), about, Ui.check(now), v -> {
                if (now) m.settingsScreen.openSource(name);
                else work("plugin " + e.id(), () -> PluginStore.choose(m, e, newest), () -> {
                    if (list.isAttachedToWindow()) m.settingsScreen.openSource(name);
                });
            });
            list.addView(r);
            if (now) r.requestFocus();
        }
    }

    void remove(LinearLayout list, TextView help, String name) {
        if (name.equals(OnlinePicker.TORBOX)) return;
        if (PluginStore.removed(m).contains(name)) {
            m.settingsScreen.setting(list, help, Settings.SRC + name + "\n" + REMOVE, "Bring the source back", "Removed", "The app asks it again.", v -> {
                PluginStore.keep(m, name, true);
                m.settingsScreen.again();
            });
            return;
        }
        PluginSource p = plugin(name);
        PluginIndex.Entry e = p == null || PluginStore.bundled(p.id) ? null : PluginStore.installed(m, p); // null: one of the app's own, only turned off
        m.settingsScreen.setting(list, help, Settings.SRC + name + "\n" + REMOVE, "Remove source", e == null ? "Built in" : version(e),
            "The app stops asking it. Manage sources brings it back.", v -> {
                if (e != null) removePlugin(e, () -> m.settingsScreen.removed(name));
                else {
                    if (Online.known().stream().anyMatch(x -> x.name().equals(name))) PluginStore.keep(m, name, false); // not one gone meanwhile
                    m.settingsScreen.showSettings("Manage sources");
                }
            });
    }

    private static String version(PluginIndex.Entry e) {
        return Lang.f("Plugin, version {n}", "n", String.valueOf(e.version()));
    }

    // ---- Manage sources ----

    // sheet: opened from the Settings sheet (Back goes to it), else from the tab.
    void manage(boolean fromSheet) {
        at = "add";
        draw(fromSheet);
        for (PluginIndex.Repo r : PluginStore.repos(m)) { // what they offer now: asked when this opens, never by itself
            m.load(null, "plugins " + r.url(), () -> {
                try {
                    PluginStore.read(r.url(), r.key());
                    return "";
                } catch (IOException e) {
                    if (PluginIndex.FOREIGN.equals(e.getMessage())) return PluginIndex.FOREIGN; // the user must know; a repository that is only down is as last read
                    throw e;
                }
            }, why -> {
                if (!open()) return;
                if (!why.isEmpty()) Toast.makeText(m, r.name() + ": " + Lang.t(why), Toast.LENGTH_LONG).show();
                draw(fromSheet);
            }, () -> { });
        }
    }

    private boolean open() {
        return sheet != null && sheet.isAttachedToWindow();
    }

    private void again(boolean fromSheet) {
        if (open()) draw(fromSheet);
        else m.settingsScreen.again(); // closed meanwhile: the links to the sources
    }

    private void draw(boolean fromSheet) {
        String focus = at;
        LinearLayout list = m.ux.sheet("Manage sources", "Hold OK on a source: its settings and versions", null);
        sheet = list;
        m.overlayBack = fromSheet ? () -> m.settingsScreen.showSettings("Manage sources") : null;
        row(list, focus, "add", "Add a repository", busy ? "Loading…" : "Plugins with sources, by its author's GitHub name", "", v -> askRepo(fromSheet));
        List<PluginIndex.Entry> installed = PluginStore.installed(m);
        Set<String> removed = PluginStore.removed(m);
        List<Online.Provider> own = new ArrayList<>(Online.known());
        own.removeIf(p -> p instanceof PluginSource s && !PluginStore.bundled(s.id));
        list.addView(m.ux.divider());
        for (Online.Provider p : own) {
            boolean on = !removed.contains(p.name());
            row(list, focus, "own:" + p.name(), p.name(), on ? "Built in" : "Removed. OK brings it back", Ui.check(on), v -> {
                PluginStore.keep(m, p.name(), !on);
                again(fromSheet);
            }).setOnLongClickListener(v -> page(p.name(), "own:" + p.name(), fromSheet));
        }
        for (PluginIndex.Entry e : installed) {
            String why = PluginStore.FAILED.get(e.id());
            if (why == null && PluginStore.bundled(e.id())) continue; // among the app's own above
            row(list, focus, "plugin:" + e.id(), e.name(), why == null ? version(e) : why, Ui.check(why == null), v -> {
                if (!PluginStore.bundled(e.id())) removePlugin(e, () -> again(fromSheet));
            }).setOnLongClickListener(v -> why == null && page(e.name(), "plugin:" + e.id(), fromSheet));
        }
        for (PluginIndex.Repo r : PluginStore.repos(m)) {
            list.addView(m.ux.divider());
            if (r.url().equals(PluginIndex.OUR_URL)) row(list, focus, "repo:" + r.url(), "LampaX's plugins", "The app's own repository", "",
                v -> Toast.makeText(m, Lang.t("It comes with the app and can't be removed. Its sources are turned off one by one, above."), Toast.LENGTH_LONG).show());
            else row(list, focus, "repo:" + r.url(), r.name(), "Plugin repository. OK removes it", "", v -> confirm(r.name(), "Remove the repository? Its installed plugins stay, without updates.",
                "Remove", () -> work("repository", () -> {
                    PluginStore.removeRepo(m, r);
                    return null;
                }, "add", fromSheet)));
            PluginIndex i = PluginStore.seen(r);
            if (i == null) continue; // not read yet, or it didn't answer
            for (PluginIndex.Entry e : i.plugins()) {
                PluginIndex.Entry have = installed.stream().filter(x -> x.id().equals(e.id()) && x.key().equals(e.key())).findFirst().orElse(null);
                boolean newer = have != null && PluginIndex.updates(e, have), failed = have != null && PluginStore.FAILED.containsKey(e.id());
                if (have != null && !newer && !failed) continue; // among the installed ones above
                row(list, focus, "get:" + r.url() + e.id(), e.name(), version(e), Lang.t(have == null ? "Install" : newer ? "Update" : "Install again"),
                    v -> work("plugin " + e.id(), () -> PluginStore.add(m, e), "plugin:" + e.id(), fromSheet));
            }
        }
    }

    // A source's page over the list; Back is to the list, on the same row.
    private boolean page(String name, String row, boolean fromSheet) {
        m.settingsScreen.openSource(name);
        m.overlayBack = () -> {
            at = row;
            draw(fromSheet);
        };
        return true;
    }

    private LinearLayout row(LinearLayout list, String focus, String key, String title, String detail, CharSequence end, View.OnClickListener action) {
        LinearLayout r = m.ux.sheetRow(title, detail, end, action);
        r.setOnFocusChangeListener((v, focused) -> {
            if (focused) at = key;
        });
        list.addView(r);
        if (key.equals(focus)) r.requestFocus();
        return r;
    }

    // Slow or someone else's work on a thread of its own; what it returns is why it didn't go, null: done, and the focus goes to
    // the row `then`.
    private void work(String what, Callable<String> task, String then, boolean fromSheet) {
        boolean[] done = {false};
        work(what, () -> {
            String why = task.call();
            done[0] = why == null;
            return why;
        }, () -> {
            if (done[0]) at = then;
            again(fromSheet);
        });
    }

    // after: on the UI thread, done or not.
    private void work(String what, Callable<String> task, Runnable after) {
        if (busy) return;
        busy = true;
        Toast.makeText(m, Lang.t("Loading…"), Toast.LENGTH_SHORT).show();
        Main.thread(what, () -> {
            String[] why = {"Couldn't start"};
            try {
                why[0] = task.call();
            } catch (IOException e) { // PluginIndex says why itself; the network's own words are no help
                boolean told = PluginIndex.BAD.equals(e.getMessage()) || PluginIndex.FOREIGN.equals(e.getMessage());
                why[0] = told ? e.getMessage() : "Couldn't reach the repository";
            } catch (Exception e) {
                android.util.Log.w(Main.TAG, what, e);
            } finally {
                m.ui.post(() -> {
                    busy = false;
                    if (m.isDestroyed()) return;
                    if (why[0] != null) Toast.makeText(m, Lang.t(why[0]), Toast.LENGTH_LONG).show();
                    after.run();
                });
            }
        });
    }

    private void confirm(String title, String text, String yes, Runnable action) {
        new AlertDialog.Builder(m).setTitle(Lang.t(title)).setMessage(Lang.t(text)).setPositiveButton(Lang.t(yes), (d, w) -> action.run())
            .setNegativeButton(Lang.t("Cancel"), null).show();
    }

    private void removePlugin(PluginIndex.Entry e, Runnable then) {
        confirm(e.name(), "Remove the plugin and what was entered in its settings?", "Remove", () ->
            Main.thread("remove plugin", () -> {
                PluginStore.remove(m, e);
                m.ui.post(() -> {
                    if (!m.isDestroyed()) then.run();
                });
            }));
    }

    private void askRepo(boolean fromSheet) {
        EditText input = new EditText(m);
        input.setSingleLine();
        input.setHint("owner/repo");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(m).setTitle(Lang.t("Add a repository")).setMessage(Lang.t("A plugin is someone else's program inside LampaX: it can read your "
            + "TorBox key and your sign-ins. Add only a repository whose author you trust.")).setView(input).setPositiveButton("OK", (d, w) -> {
                String url = PluginIndex.address(input.getText().toString());
                if (url == null) Toast.makeText(m, Lang.t("Write it as owner/repo"), Toast.LENGTH_LONG).show();
                else work("repository", () -> {
                    try {
                        PluginStore.addRepo(m, url);
                        return null;
                    } catch (Net.Status e) {
                        return PluginIndex.BAD; // GitHub: no such repository, or no plugins.json in it
                    }
                }, "repo:" + url, fromSheet); // what it offers is right under it
            }).setNegativeButton(Lang.t("Cancel"), null).show();
    }
}
