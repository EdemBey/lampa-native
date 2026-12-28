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
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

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
    private final Focus here = new Focus(); // the row of it the focus is on: kept when the rows are drawn again
    private boolean busy; // a plugin or a repository is being fetched (no second at once)

    /** Which row of a sheet the focus is on, kept when the sheet is drawn again (Manage sources, Interface plugins). */
    static final class Focus {
        String at = "";
    }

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
        if (Online.finder() != null) link(list, help, "Torrents", "Plugin");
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
            m.settingsScreen.setting(list, help, page + OPTION + o.key(), o.title(), optionValue(o, now, p.shown.get(o.key())), o.about(),
                v -> optionPress(o, now, t -> set(p, e, o.key(), t), () -> action(p, o)));
        }
        boolean on = PluginStore.auto(m, e);
        m.settingsScreen.setting(list, help, page + AUTO, "Update automatically", on ? "On" : "Off", AUTO_ABOUT, v -> auto(e, on, m.settingsScreen::again));
        m.settingsScreen.setting(list, help, page + VERSIONS, "Versions", version(e), VERSIONS_ABOUT, v -> versions(e, () -> m.settingsScreen.openSource(name)));
    }

    static final String AUTO_ABOUT = "New versions of this plugin install themselves from its repository.",
        VERSIONS_ABOUT = "Put another version of the plugin in place. An older one turns its automatic updates off.";

    // What an option's row shows: what the plugin says (says, null: nothing), else by its kind.
    static String optionValue(Plugin.Option o, String now, String says) {
        boolean shown = o.kind().equals(Plugin.SHOWN);
        return says != null ? says : switch (o.kind()) {
            case Plugin.SWITCH -> now.isEmpty() ? "Off" : "On";
            case Plugin.CHOICE -> now.isEmpty() && !o.list().isEmpty() ? o.list().get(0) : now;
            case Plugin.ACTION -> "";
            default -> now.isEmpty() ? "Not specified" : shown ? now : "Set";
        };
    }

    // OK on an option's row: a switch flips, a choice takes the next, an action runs, a text is asked.
    void optionPress(Plugin.Option o, String now, Consumer<String> set, Runnable action) {
        switch (o.kind()) {
            case Plugin.SWITCH -> set.accept(now.isEmpty() ? "1" : "");
            case Plugin.CHOICE -> {
                int i = o.list().indexOf(now) + (now.isEmpty() ? 2 : 1); // the next one, round
                if (!o.list().isEmpty()) set.accept(i >= o.list().size() ? "" : o.list().get(i));
            }
            case Plugin.ACTION -> action.run();
            default -> m.settingsScreen.askRezkaText(o.title(), now, t -> set.accept(t.trim()));
        }
    }

    // Automatic updates on or off; on: asked at once, and `again` runs when it has been (its version may be another now).
    void auto(PluginIndex.Entry e, boolean was, Runnable again) {
        PluginStore.auto(m, e, !was);
        if (!was) Main.thread("plugins", () -> {
            PluginStore.update(m);
            m.ui.post(() -> {
                if (!m.isDestroyed()) again.run();
            });
        });
        again.run();
    }

    private void set(PluginSource p, PluginIndex.Entry e, String key, String value) {
        PluginStore.option(m, e, key, value);
        told(p::shown);
    }

    // Work of the plugin's, then the page with what its rows show now.
    private void told(Runnable work) {
        Main.thread("plugin option", () -> {
            work.run();
            m.ui.post(() -> {
                if (!m.isDestroyed()) m.settingsScreen.again();
            });
        });
    }

    // An ACTION row: what it asks for is typed in a dialog, as HDrezka's sign-in was, and kept nowhere.
    private void action(PluginSource p, Plugin.Option o) {
        if (o.list().isEmpty()) {
            act(p, o, java.util.Map.of());
            return;
        }
        LinearLayout box = new LinearLayout(m);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(m.dp(24), m.dp(8), m.dp(24), 0);
        java.util.Map<String, EditText> fields = new java.util.LinkedHashMap<>();
        for (String f : o.list()) {
            boolean secret = f.startsWith("*");
            EditText t = new EditText(m);
            t.setSingleLine();
            t.setHint(Lang.t(secret ? f.substring(1) : f));
            t.setInputType(InputType.TYPE_CLASS_TEXT | (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD : 0));
            box.addView(t, new LinearLayout.LayoutParams(-1, -2));
            fields.put(secret ? f.substring(1) : f, t);
        }
        new AlertDialog.Builder(m).setTitle(Lang.t(o.title())).setView(box).setPositiveButton("OK", (d, w) -> {
            java.util.Map<String, String> entered = new java.util.HashMap<>();
            fields.forEach((k, t) -> entered.put(k, t.getText().toString()));
            act(p, o, entered);
        }).setNegativeButton(Lang.t("Cancel"), null).show();
    }

    private void act(PluginSource p, Plugin.Option o, java.util.Map<String, String> entered) {
        Main.thread("plugin act", () -> {
            Plugin.Done d = p.act(o.key(), entered);
            m.ui.post(() -> {
                if (m.isDestroyed()) return;
                if (d.again() > 0) waiting(p, o, d);
                else {
                    if (!d.text().isEmpty()) Toast.makeText(m, d.text(), Toast.LENGTH_LONG).show();
                    m.settingsScreen.torboxAt = 0; // another key, another account
                    m.settingsScreen.again();
                }
            });
        });
    }

    // The plugin waits for the user to do something elsewhere (a code typed on a site): its text stays, and it is asked again until
    // it is done or this is closed (then nothing is left posted).
    private void waiting(PluginSource p, Plugin.Option o, Plugin.Done first) {
        boolean[] open = {true};
        Runnable[] tick = new Runnable[1];
        TextView text = m.ux.text(first.text(), 20, 0xffffffff);
        text.setPadding(m.dp(24), m.dp(16), m.dp(24), m.dp(8));
        AlertDialog d = new AlertDialog.Builder(m).setTitle(Lang.t(o.title())).setView(text).setNegativeButton(Lang.t("Cancel"), null).create();
        d.setOnDismissListener(x -> {
            open[0] = false;
            m.ui.removeCallbacks(tick[0]);
            told(p::shown);
        });
        tick[0] = () -> Main.thread("plugin act", () -> {
            Plugin.Done now = p.act(o.key(), java.util.Map.of());
            m.ui.post(() -> {
                if (!open[0] || m.isDestroyed()) return;
                if (now.again() > 0) {
                    if (!now.text().isEmpty()) text.setText(now.text());
                    m.ui.postDelayed(tick[0], now.again() * 1000L);
                } else {
                    if (!now.text().isEmpty()) Toast.makeText(m, now.text(), Toast.LENGTH_LONG).show();
                    d.dismiss();
                }
            });
        });
        d.show();
        m.ui.postDelayed(tick[0], first.again() * 1000L);
    }

    // ---- the versions of a plugin its repository has ----

    // back: what the Back key and a chosen version go to; null: the sheet closes.
    void versions(PluginIndex.Entry have, Runnable back) {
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
        }, i -> versions(have, i, back), () -> Toast.makeText(m, Lang.t("Couldn't reach the repository"), Toast.LENGTH_LONG).show());
    }

    private void versions(PluginIndex.Entry have, PluginIndex i, Runnable back) {
        LinearLayout list = m.ux.sheet("Versions", have.name(), null);
        m.overlayBack = back;
        List<PluginIndex.Entry> all = PluginStore.versions(have, i);
        for (PluginIndex.Entry e : all) {
            boolean now = e.version() == have.version(), newest = e == all.get(0);
            String about = e.date().isEmpty() || e.about().isEmpty() ? e.date() + e.about() : e.date() + " · " + e.about();
            LinearLayout r = m.ux.sheetRow(Lang.f("Version {n}", "n", String.valueOf(e.version())), about, Ui.check(now), v -> {
                if (now) {
                    if (back != null) back.run();
                    else m.closeOverlay();
                } else work("plugin " + e.id(), () -> PluginStore.choose(m, e, newest), () -> {
                    if (list.isAttachedToWindow() && back != null) back.run();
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

    static String version(PluginIndex.Entry e) {
        return Lang.f("Plugin, version {n}", "n", String.valueOf(e.version()));
    }

    // ---- Manage sources ----

    // sheet: opened from the Settings sheet (Back goes to it), else from the tab.
    void manage(boolean fromSheet) {
        here.at = "add";
        draw(fromSheet);
        refresh(this::open, () -> draw(fromSheet));
    }

    // What the repositories offer now: asked when a list of them opens, never by itself. redraw runs on the UI thread while open says
    // the list is still there.
    void refresh(BooleanSupplier open, Runnable redraw) {
        for (PluginIndex.Repo r : PluginStore.repos(m)) {
            m.load(null, "plugins " + r.url(), () -> {
                try {
                    PluginStore.read(r.url(), r.key());
                    return "";
                } catch (IOException e) {
                    if (PluginIndex.FOREIGN.equals(e.getMessage())) return PluginIndex.FOREIGN; // the user must know; a repository that is only down is as last read
                    throw e;
                }
            }, why -> {
                if (!open.getAsBoolean()) return;
                if (!why.isEmpty()) Toast.makeText(m, r.name() + ": " + Lang.t(why), Toast.LENGTH_LONG).show();
                redraw.run();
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
        String focus = here.at;
        LinearLayout list = m.ux.sheet("Manage sources", "Hold OK on a source: its settings and versions", null);
        sheet = list;
        m.overlayBack = fromSheet ? () -> m.settingsScreen.showSettings("Manage sources") : null;
        row(here, list, focus, "add", "Add a repository", busy ? "Loading…" : ADD_ABOUT, "", v -> askRepo(here, () -> again(fromSheet)));
        List<PluginIndex.Entry> installed = PluginStore.installed(m);
        Set<String> removed = PluginStore.removed(m);
        List<Online.Provider> own = new ArrayList<>(Online.known());
        own.removeIf(p -> p instanceof PluginSource s && !PluginStore.bundled(s.id));
        list.addView(m.ux.divider());
        for (Online.Provider p : own) {
            boolean on = !removed.contains(p.name());
            row(here, list, focus, "own:" + p.name(), p.name(), on ? "Built in" : "Removed. OK brings it back", Ui.check(on), v -> {
                PluginStore.keep(m, p.name(), !on);
                again(fromSheet);
            }).setOnLongClickListener(v -> page(p.name(), "own:" + p.name(), fromSheet));
        }
        for (PluginIndex.Entry e : installed) {
            String why = PluginStore.FAILED.get(e.id());
            if (why == null && PluginStore.bundled(e.id())) continue; // among the app's own above
            if (!e.kind().equals(PluginIndex.SOURCE)) continue;
            row(here, list, focus, "plugin:" + e.id(), e.name(), why == null ? version(e) : why, Ui.check(why == null), v -> {
                if (!PluginStore.bundled(e.id())) removePlugin(e, () -> again(fromSheet));
            }).setOnLongClickListener(v -> why == null && page(e.name(), "plugin:" + e.id(), fromSheet));
        }
        repoRows(here, list, focus, PluginIndex.SOURCE, installed, "It comes with the app and can't be removed. Its sources are turned off one by one, above.", () -> again(fromSheet));
    }

    static final String ADD_ABOUT = "Plugins, by its author's GitHub name";

    // The repositories and what each offers of one kind: one to install, one with a newer version, one that didn't start. Under
    // each, its plugins that aren't among the installed ones above. redraw: the list again, on the row `here.at` names.
    void repoRows(Focus f, LinearLayout list, String focus, String kind, List<PluginIndex.Entry> installed, String ownNote, Runnable redraw) {
        for (PluginIndex.Repo r : PluginStore.repos(m)) {
            list.addView(m.ux.divider());
            if (r.url().equals(PluginIndex.OUR_URL)) row(f, list, focus, "repo:" + r.url(), "LampaX's plugins", "The app's own repository", "",
                v -> Toast.makeText(m, Lang.t(ownNote), Toast.LENGTH_LONG).show());
            else row(f, list, focus, "repo:" + r.url(), r.name(), "Plugin repository. OK removes it", "", v -> confirm(r.name(), "Remove the repository? Its installed plugins stay, without updates.",
                "Remove", () -> work("repository", () -> {
                    PluginStore.removeRepo(m, r);
                    return null;
                }, "add", f, redraw)));
            PluginIndex i = PluginStore.seen(r);
            if (i == null) continue; // not read yet, or it didn't answer
            for (PluginIndex.Entry e : i.plugins()) {
                if (!e.kind().equals(kind)) continue;
                PluginIndex.Entry have = installed.stream().filter(x -> x.id().equals(e.id()) && x.key().equals(e.key())).findFirst().orElse(null);
                boolean newer = have != null && PluginIndex.updates(e, have), failed = have != null && PluginStore.FAILED.containsKey(e.id());
                if (have != null && !newer && !failed) continue; // among the installed ones above
                row(f, list, focus, "get:" + r.url() + e.id(), e.name(), version(e), Lang.t(have == null ? "Install" : newer ? "Update" : "Install again"),
                    v -> work("plugin " + e.id(), () -> PluginStore.add(m, e), "plugin:" + e.id(), f, redraw));
            }
        }
    }

    // A source's page over the list; Back is to the list, on the same row.
    private boolean page(String name, String row, boolean fromSheet) {
        m.settingsScreen.openSource(name);
        m.overlayBack = () -> {
            here.at = row;
            draw(fromSheet);
        };
        return true;
    }

    LinearLayout row(Focus f, LinearLayout list, String focus, String key, String title, String detail, CharSequence end, View.OnClickListener action) {
        LinearLayout r = m.ux.sheetRow(title, detail, end, action);
        r.setOnFocusChangeListener((v, focused) -> {
            if (focused) f.at = key;
        });
        list.addView(r);
        if (key.equals(focus)) r.requestFocus();
        return r;
    }

    // Slow or someone else's work on a thread of its own; what it returns is why it didn't go, null: done, and the focus goes to
    // the row `then`.
    void work(String what, Callable<String> task, String then, Focus f, Runnable redraw) {
        boolean[] done = {false};
        work(what, () -> {
            String why = task.call();
            done[0] = why == null;
            return why;
        }, () -> {
            if (done[0]) f.at = then;
            redraw.run();
        });
    }

    // after: on the UI thread, done or not.
    void work(String what, Callable<String> task, Runnable after) {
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

    void confirm(String title, String text, String yes, Runnable action) {
        new AlertDialog.Builder(m).setTitle(Lang.t(title)).setMessage(Lang.t(text)).setPositiveButton(Lang.t(yes), (d, w) -> action.run())
            .setNegativeButton(Lang.t("Cancel"), null).show();
    }

    void removePlugin(PluginIndex.Entry e, Runnable then) {
        confirm(e.name(), "Remove the plugin and what was entered in its settings?", "Remove", () ->
            Main.thread("remove plugin", () -> {
                PluginStore.remove(m, e);
                m.ui.post(() -> {
                    if (!m.isDestroyed()) then.run();
                });
            }));
    }

    void askRepo(Focus f, Runnable redraw) {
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
                }, "repo:" + url, f, redraw); // what it offers is right under it
            }).setNegativeButton(Lang.t("Cancel"), null).show();
    }
}
