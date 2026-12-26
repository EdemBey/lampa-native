package local.lampanative;

import static local.lampanative.Net.*;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.icu.util.ULocale;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import android.text.InputType;
import android.text.SpannableString;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import org.json.JSONObject;

/**
 * Settings: the tab's rows and what each one does (drawing, stats, the CUB account and profile, TorBox, the audio languages, the
 * play pick), the sheets they open, and the stats meter. The small readers every screen uses (account(), langs(), software(),
 * settings()) stay in Main.
 */
final class Settings extends Main.Part {
    Settings(Main m) {
        super(m);
    }

    String settingsAt; // the row showSettings focuses (back from its sub-sheet), else its first
    MeterView meter; // Settings → Stats overlay, while shown
    LinearLayout settingsList; // the Settings tab's rows: drawn again when a sheet or a level over them goes
    TextView settingsHelp; // beside them: what the focused one does
    String torboxLine = "…"; // Settings' TorBox line as last read: drawn again with the rows, asked again after a minute
    String speedLine = ""; // Settings → Speed test: the last result, "Testing…" while one runs (no second at once)
    long torboxAt;

    // ≡ or Home's Settings: a side sheet over whatever is shown: each setting's name and
    // value, what the focused one does at the sheet's foot. OK flips or picks. Drawing restarts the app: a window's
    // GPU is chosen before it is shown, and the GPU's context and driver pools stay with the process once made.
    void showSettings() {
        showSettings(null);
    }

    // ≡ on the remote: the sheet, except on the Settings tab itself (its rows are there).
    void menu() {
        if (settingsList == null || !settingsList.isAttachedToWindow()) showSettings();
    }

    // Reference's .settings: the sheet lists folders; OK opens one in the same sheet (rebuilt: it is built when opened),
    // Back goes up one level, then closes. at: a row (its folder opens, focused on it) or a folder (the list, on it).
    static final String[][] FOLDERS = {
        {"Interface", "Interface language", "Interface size", "Where to watch", "Hide anime and cartoons in Movies and Series", "Block LGBT content", "Collections", "Drawing", "Appearance", "Background", "Background color", "Cards in a row", "Snow", "Garland", "Stats overlay"},
        {"Player", "Default video quality", "Play picks", "Playlist size", "Reset default player", "Audio languages"},
        {"Sources", "Manage sources", "Prefer stream over HTTP", "Prefer MP4 stream"}, // and a link to each source's own page
        {"Account", "CUB account", "Profile", "Google Drive", "Synchronize"},
        {"Other", "Speed test", "About", "Country", "Update"}}; // Update: the sheet shows only its folder's rows
    // A source's own page (the owner's call, 2026-12-26: a section each), opened by its link in Sources: its settings, then its
    // Remove row. A page's key is SRC and the source's name; a row that is only there, that key, a line feed and its own.
    static final String SRC = "src:";
    static final String[][] SECTIONS = {
        {SRC + "HDrezka", "HDrezka", "Mirror for HDrezka", "Cookie for HDrezka", "Show Premium voices", "Fix video stream for HDrezka",
            "Proxy video stream (Ukr)", "Proxy server for HDrezka (Ukr)"},
        {SRC + "FanCDN", "Cookie for FanSerials", "Fill cookie for FanSerials"},
        {SRC + "Filmix", "Filmix"},
        {SRC + "Alloha", "Alloha token"},
        {SRC + "Turbo", "Turbo domain", "Turbo id"},
        {SRC + OnlinePicker.TORBOX, "TorBox", "TorBox key", "Torrent parsers", "Comet"}};
    private View panel; // the sheet showing sheetPage
    String sheetPage; // the folder the sheet shows, null: the tab's rows (all of them)

    // Rows scrolled up under the title fade out instead of being cut at its baseline.
    private void fade(LinearLayout rows) {
        ScrollView sv = (ScrollView) rows.getParent();
        sv.setVerticalFadingEdgeEnabled(true);
        sv.setFadingEdgeLength(m.dp(14));
    }

    private static String folderOf(String row) {
        if (row.startsWith(SRC)) return row.indexOf('\n') < 0 ? "Sources" : row.substring(0, row.indexOf('\n'));
        for (String[][] all : new String[][][] {FOLDERS, SECTIONS}) {
            for (String[] f : all) if (List.of(f).subList(1, f.length).contains(row)) return f[0];
        }
        return null;
    }

    // A plugin is gone: its page, if it is still the one shown, gives way to the list it was in.
    void removed(String name) {
        if (m.overlay != null && m.overlay == panel && (SRC + name).equals(sheetPage)) showSettings("Manage sources");
        else again();
    }

    // A source's page, on its first row.
    void openSource(String name) {
        String first = SRC + name + "\n" + SourcesSettings.first(name);
        for (String[] f : SECTIONS) if (f[0].equals(SRC + name)) first = f[1];
        showSettings(first);
    }

    // The tab's rows are under what is shown.
    private boolean onTab() {
        return settingsList != null && settingsList.isAttachedToWindow();
    }

    void showSettings(String at) {
        String folder = at == null ? null : folderOf(at);
        if (folder != null) {
            LinearLayout rows = m.ux.sheet(folder.startsWith(SRC) ? folder.substring(SRC.length()) : folder, null, null);
            panel = m.overlay;
            settingsAt = at; // after the sheet: the one it closes draws the tab's rows again, which sets both
            sheetPage = folder;
            fade(rows);
            TextView foot = m.ux.footer(rows); // what the focused row does: the rows stay title + value, 6 to a screen
            foot.setTextSize(13);
            foot.setMinLines(4);
            foot.setMaxLines(7);
            foot.setEllipsize(TextUtils.TruncateAt.END);
            settingsRows(rows, foot, true);
            m.overlayBack = onTab() ? null : () -> showSettings(folder); // the tab has the links itself
            return;
        }
        LinearLayout list = m.ux.sheet("Settings", null, null);
        settingsAt = at;
        sheetPage = null;
        fade(list);
        for (int i = 0; i < FOLDERS.length; i++) {
            String[] f = FOLDERS[i];
            String name = f[0];
            LinearLayout r = m.ux.sheetRow(name, null, "", v -> showSettings(f[1]));
            r.setPadding(m.dp(18), m.dp(17), m.dp(18), m.dp(17));
            View icon = new View(m);
            icon.setBackground(new SettingsIcon(i, m.dp));
            icon.setDuplicateParentStateEnabled(true);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(m.dp(23), m.dp(23));
            ip.setMarginEnd(m.dp(17));
            r.addView(icon, 0, ip);
            list.addView(r);
            if (name.equals(at)) r.requestFocus();
        }
    }

    // The Settings tab (a tab, not a sheet over Home): its rows on the left, what the focused one
    // does on the right, as TV settings show it.
    void openSettings(View from) {
        m.openPage(from);
        LinearLayout tab = m.tabPage("Settings");
        LinearLayout cols = new LinearLayout(m);
        settingsList = new LinearLayout(m);
        settingsList.setOrientation(LinearLayout.VERTICAL);
        cols.addView(settingsList, m.dp(560), -2);
        settingsHelp = m.ux.text("", 18, 0xff9a9a9a);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0, -2, 1);
        hp.setMarginStart(m.dp(48));
        hp.topMargin = m.dp(12);
        cols.addView(settingsHelp, hp);
        tab.addView(cols);
        // the help stays on the screen beside the rows: a long list scrolls, it doesn't
        ((ScrollView) tab.getParent()).setOnScrollChangeListener((v, x, y, ox, oy) ->
            settingsHelp.setTranslationY(Math.max(0, y - cols.getTop())));
        m.updater.check();
        settingsAt = "Update"; // its first row (Drawing without one), as Search's first key and Coming up's first day
        settingsRows(settingsList, settingsHelp, false);
    }

    // The Settings tab shown again (a sheet over it closed, a level over it went): its values may have changed.
    void settingsAgain() {
        if (!onTab()) return;
        String page = sheetPage, at = settingsAt;
        String folder = at == null ? null : folderOf(at);
        if (folder != null && folder.startsWith(SRC)) settingsAt = folder; // a source's page was open: its link
        String link = settingsAt; // the link of a source just removed is no more: the list it was in
        if (link != null && link.startsWith(SRC) && !link.equals(SRC + OnlinePicker.TORBOX)
            && Online.all().stream().noneMatch(p -> link.equals(SRC + p.name()))) settingsAt = "Manage sources";
        settingsList.removeAllViews();
        settingsRows(settingsList, settingsHelp, false); // focus on the row it had (settingsAt)
        if (m.overlay != null) { // a sheet's page is still over them
            sheetPage = page;
            settingsAt = at;
        }
    }

    // A value OK changed, drawn at once: ≡'s sheet is built when it opens, so it opens again on this row; the tab's rows
    // are drawn again. settingsAgain alone left the sheet's value as it was until the sheet was opened again.
    void again() {
        if (sheetPage != null && m.overlay != null && m.overlay == panel) showSettings(settingsAt); // another sheet meanwhile: it stays
        else settingsAgain();
    }

    // sheet: ≡'s (Back from its sub-sheets opens it again), else the tab's (shown again by settingsAgain()).
    void settingsRows(LinearLayout list, TextView help, boolean sheet) {
        if (!sheet) sheetPage = null;
        if (!sheet || "Other".equals(sheetPage)) { // the sheet has no tab: its Update row sits in Other
            m.updater.row(list, help); // only when GitHub has a newer release
            if (!sheet && list.getChildCount() == 0 && "Update".equals(settingsAt)) settingsAt = "Drawing";
        }
        // Lampa's Settings → Interface first row: the language's name; OK opens the choice (services/settings.js init)
        setting(list, help, "Interface language", new SpannableString(Lang.CODES.get(Lang.code)), "", v -> showLanguages()); // its own name: not translated (Ui.text)
        setting(list, help, "Interface size", SIZES.get(m.settings().getString("interface_size", "normal")), "", v -> showSizes());
        setting(list, help, "Where to watch", m.settings().getBoolean("where_by_voice", true) ? "By voice" : "By source",
            "By voice: one row a voice, the best quality's source first; Right lists the other sources. By source: one row a "
            + "source, OK opens its voices. OK switches.", v -> {
                m.settings().edit().putBoolean("where_by_voice", !m.settings().getBoolean("where_by_voice", true)).apply();
                again();
            });
        setting(list, help, "Hide anime and cartoons in Movies and Series", m.settings().getBoolean(Categories.PLAIN, Categories.plainByDefault) ? "On" : "Off",
            "", v -> { // the owner's call, 2026-12-14
                m.settings().edit().putBoolean(Categories.PLAIN, !m.settings().getBoolean(Categories.PLAIN, Categories.plainByDefault)).apply();
                again();
            });
        setting(list, help, "Block LGBT content", Prefs.flag(LgbtBlock.KEY, false) ? "On" : "Off", "Lampa's setting: a title on CUB's LGBT list, or "
            + "tagged so, shows a notice instead of its page.", v -> {
                m.settings().edit().putBoolean(LgbtBlock.KEY, !Prefs.flag(LgbtBlock.KEY, false)).apply();
                again();
            });
        setting(list, help, "Collections", MenuScreens.traktCollections() ? "Trakt" : "CUB",
            "Where the left menu's Collections come from: CUB, as in Lampa (Russian), or Trakt's popular lists (English titles). OK picks.",
            v -> showCollectionsSource(sheet ? () -> showSettings("Collections") : null));
        setting(list, help, "Drawing", drawing(), "GPU (default): smoothest scrolling, ~10% of a core on the UI thread. Software: about a third of the "
            + "memory, but ~90% of a core while scrolling. OK switches and restarts the app.", v -> {
                //noinspection ApplySharedPref: on disk now, this process ends below
                m.settings().edit().putBoolean("software", !m.software()).commit();
                restart();
            });
        setting(list, help, "Appearance", ThemePreset.label(Theme.preset), "Full: shadows, every 1 dp edge, and the "
            + "billboard over Home's rows. Medium: the same without the billboard and its backdrop: the rows start under "
            + "the head bar. Light: flat cards, no edges, no gradients or shadows: the lighter one to scroll. OK picks, "
            + "and the app starts again with it (as Drawing does).", v -> showAppearance());
        // Lampa's Settings → Interface → Background (settings_interface_background): the film's backdrop behind Home's
        // billboard and the film page; off, the plain ground. OK switches.
        setting(list, help, "Background", m.backdrops() ? "On" : "Off", "The film's picture behind Home's billboard and the film page. OK switches.", v -> {
            m.settings().edit().putBoolean("background", !m.backdrops()).apply();
            again();
        });
        if (Theme.hero() && !m.soft) { // light and software drawing: the flat ground only
            setting(list, help, "Background color", Grounds.of(m.settings().getString("ground", null)).label(),
                "The dark gradient where there is no film picture. OK picks.", v -> showGrounds(sheet ? () -> showSettings("Background color") : null));
        }
        int perRow = m.settings().getInt("cards_per_row", 0);
        setting(list, help, "Cards in a row", perRow == 0 ? "Auto" : String.valueOf(perRow),
            "How many posters fit across the screen. Auto: as the appearance sizes them. OK picks, and the app starts again with it.",
            v -> showPerRow());
        for (Decor d : DECOR) {
            setting(list, help, d.title, d.state(m.settings()), d.about, v -> decorSheet(d, sheet ? () -> showSettings(d.title) : null));
        }
        setting(list, help, "Manage sources", String.valueOf(Online.all().size()), "Which sources the app asks: remove one, bring it back, or add your own from a plugin repository.",
            v -> m.sourcesSettings.manage(sheet));
        m.sourcesSettings.links(list, help);
        if (sheetPage != null && sheetPage.startsWith(SRC)) m.sourcesSettings.options(list, help, sheetPage.substring(SRC.length()));
        setting(list, help, "HDrezka", Rezka.signedIn() ? "Signed in" : "Not signed in",
            Rezka.signedIn() ? "The HDrezka account its sources play with: the site asks for one. OK signs out."
                : "The HDrezka account its sources play with: the site asks for one. OK asks for the login and password.", v -> {
                if (Rezka.signedIn()) {
                    m.async(() -> { // the site's /logout/ is a request
                        Rezka.signOut();
                        m.ui.post(this::again);
                    });
                } else askRezka();
            });
        // HDrezka's other settings (rezka2.initSettings): mirror, cookie, premium voices, the stream's host. The plugin's proxy
        // switches (online_mod_proxy_rezka2*) are not here: the app has no proxy of the plugin's kind.
        setting(list, help, "Mirror for HDrezka", Rezka.mirror().isEmpty() ? "Not specified" : Rezka.mirror(), "",
            v -> askRezkaText("Mirror for HDrezka", Rezka.mirror(), Rezka::setMirror));
        setting(list, help, "Cookie for HDrezka", Rezka.cookie().isEmpty() ? "Not specified" : "Set", "",
            v -> askRezkaText("Cookie for HDrezka", Rezka.cookie(), Rezka::setCookie));
        for (String[] f : new String[][] {{"Show Premium voices", "rezka_show_premium"}, {"Fix video stream for HDrezka", "rezka_fix_stream"},
            {"Proxy video stream (Ukr)", "rezka_stream_proxy"}}) {
            setting(list, help, f[0], m.settings().getBoolean(f[1], false) ? "On" : "Off", "", v -> {
                m.settings().edit().putBoolean(f[1], !m.settings().getBoolean(f[1], false)).apply();
                again();
            });
        }
        setting(list, help, "Proxy server for HDrezka (Ukr)", m.settings().getString("rezka_prx_ukr", "prx.ukrtelcdn.net"), "", v -> {
            String[] hosts = {"prx.ukrtelcdn.net", "prx-cogent.ukrtelcdn.net", "prx2-cogent.ukrtelcdn.net", "prx3-cogent.ukrtelcdn.net",
                "prx4-cogent.ukrtelcdn.net", "prx-ams.ukrtelcdn.net", "prx2-ams.ukrtelcdn.net"};
            new AlertDialog.Builder(m).setTitle(Lang.t("Proxy server for HDrezka (Ukr)")).setItems(hosts, (d, i) -> {
                m.settings().edit().putString("rezka_prx_ukr", hosts[i]).apply();
                again();
            }).show();
        });
        // The plugin's general settings (initSettings): the stream's scheme and container. The others have no counterpart here
        // (full episode title, last balancer, proxy, secret password).
        for (String[] f : new String[][] {{"Prefer stream over HTTP", "prefer_http", "0"}, {"Prefer MP4 stream", "prefer_mp4", "1"}}) {
            boolean on = m.settings().getBoolean(f[1], f[2].equals("1"));
            setting(list, help, f[0], on ? "On" : "Off", "", v -> {
                m.settings().edit().putBoolean(f[1], !on).apply();
                again();
            });
        }
        // The cookie FanCDN plays with (online_mod_fancdn_cookie) and the plugin's login that fills it: the login and
        // password are asked in a dialog and not kept (online_mod_fancdn_name / _password are not rows).
        String fanCookie = m.settings().getString("fancdn_cookie", "");
        setting(list, help, "Cookie for FanSerials", fanCookie.isEmpty() ? "Not specified" : "Set", "",
            v -> askRezkaText("Cookie for FanSerials", fanCookie, t -> m.settings().edit().putString("fancdn_cookie", t.trim()).apply()));
        setting(list, help, "Fill cookie for FanSerials", "", "The site's login and password are asked and sent once, not stored.", v -> askFanCdn());
        setting(list, help, "Filmix", Filmix.status(), "The Filmix account its sources play with; without one they play at "
            + "480p. The token is sent without encryption: the service only speaks plain http. "
            + "OK adds a device by a code, or a token, or signs out.", v -> {
                Runnable back = sheet ? () -> showSettings("Filmix") : null;
                filmixSheet(back);
            });
        // Not in the plugin: the user's own Alloha API token; set, Alloha is searched in its own API, kinobox not asked; never logged.
        String alloha = m.settings().getString(Alloha.TOKEN_KEY, "");
        setting(list, help, "Alloha token", alloha.isEmpty() ? "Not specified" : "Set", "Your own Alloha API token: Alloha is "
            + "searched with it in Alloha's own API instead of the players list. It shows in the player's links. OK enters it; empty forgets it.",
            v -> askRezkaText("Alloha token", alloha, t -> m.settings().edit().putString(Alloha.TOKEN_KEY, t.trim()).apply()));
        // Not in the plugin: the user's own obrut subdomain and id; Turbo then opens its own link by the Kinopoisk id.
        SharedPreferences turbo = m.getSharedPreferences("turbo", android.content.Context.MODE_PRIVATE);
        String tDomain = turbo.getString(Turbo.DOMAIN_KEY, ""), tId = turbo.getString(Turbo.ID_KEY, "");
        setting(list, help, "Turbo domain", tDomain.isEmpty() ? "Not specified" : tDomain, "Your own obrut subdomain, for example "
            + "148624aa. With Turbo id set, Turbo opens titles on your own link by their Kinopoisk or IMDb id. OK enters it; empty forgets it.",
            v -> askRezkaText("Turbo domain", tDomain, t -> turbo.edit().putString(Turbo.DOMAIN_KEY, t.trim()).apply()));
        setting(list, help, "Turbo id", tId.isEmpty() ? "Not specified" : "Set", "Your own obrut id as it stands in your link "
            + "(.../embed/<id>/content/...). OK enters it; empty forgets it.",
            v -> askRezkaText("Turbo id", tId, t -> turbo.edit().putString(Turbo.ID_KEY, t.trim()).apply()));
        if (sheetPage != null && sheetPage.startsWith(SRC)) m.sourcesSettings.remove(list, help, sheetPage.substring(SRC.length())); // the page's last row
        setting(list, help, "Stats overlay", stats(), "Memory, CPU and frames in the top right corner.", v -> {
            boolean on = !m.settings().getBoolean("stats", false);
            m.settings().edit().putBoolean("stats", on).apply();
            ((TextView) ((LinearLayout) v).getChildAt(1)).setText(Lang.t(stats())); // the value, right
            showMeter(on);
        });
        setting(list, help, "Speed test", speedLine.isEmpty() && sheetPage != null ? "Not run yet" : speedLine, "OK downloads from Cloudflare for 8 seconds over 4 connections: "
            + "the speed this TV gets from the internet, the line and the Wi-Fi together.", v -> {
                if (speedLine.equals("Testing…")) return;
                TextView value = (TextView) ((LinearLayout) v).getChildAt(1);
                speedLine = "Testing…";
                value.setText(Lang.t(speedLine));
                long end = Net.armSpeed(8000); // here: an onStop before the thread runs still stops it
                Main.thread("speed test", () -> { // its own: pool's 3 stay for posters meanwhile
                    double mbps = -1; // a throw leaves no result, and the line still resets below
                    try {
                        mbps = Net.mbpsUntil(Net.SPEED, 4, end);
                    } finally {
                        String shown = mbps < 0 ? "" : Net.speedLine(mbps); // stopped (onStop): no result
                        m.ui.post(() -> {
                            speedLine = shown;
                            if (value.isAttachedToWindow()) value.setText(Lang.t(shown));
                            else if (m.overlay == null) settingsAgain(); // the tab's rows drawn again meanwhile; a sheet
                            // open over them keeps its focus (they show the result when it closes)
                        });
                    }
                });
            });
        if (sheetPage == null) list.addView(m.ux.divider());
        Cub.Account a = m.account();
        setting(list, help, "CUB account", a == null ? "Sign in" : "Signed in", a == null ? "Lampa's account: your history on Home and in Lampa, My list, marks and grades. OK signs in with a code."
            : "Lampa's account: your history on Home and in Lampa, My list, marks and grades. OK signs out.", v -> {
                Runnable done = m::loadMine; // signed in: your rows; signed out: nothing (signOut's showMine)
                if (m.account() != null) {
                    signOut(done);
                    if (sheet) m.overlayBack = () -> showSettings("CUB account");
                    return;
                }
                m.closeOverlay();
                if (m.page == null) m.openPage(m.homeView().findFocus()); // the code needs the screen: a page over Home
                new SignIn(m, done).show();
            });
        if (a != null) {
            setting(list, help, "Profile", a.name().isEmpty() ? "Main" : a.name(), "Whose history, marks and grades: CUB "
                + "keeps them per profile, as Lampa. OK picks another.", v -> {
                    showProfiles();
                    if (sheet) m.overlayBack = () -> showSettings("Profile");
                });
        }
        // online_mod.js initSettings' Trakt row (23662-23687) for Google Drive (the owner's call, 2026-12-09): its
        // line says the state, OK signs in or out. A build without the app's Google client has none (Drive.offered).
        if (Drive.offered(m)) setting(list, help, "Google Drive", Drive.auth(m) == null ? "Sign in: a code on screen, entered on the phone"
            : "Connected. Press to sign out", "Resume points, history, My list and marks on all your devices, through your Google Drive.", v -> {
                if (Drive.auth(m) != null) {
                    Drive.logout(m);
                    Toast.makeText(m, Lang.t("Google Drive disconnected"), Toast.LENGTH_LONG).show();
                    if (sheet) showSettings("Google Drive");
                    else settingsAgain();
                    return;
                }
                m.closeOverlay();
                if (m.page == null) m.openPage(m.homeView().findFocus()); // the code needs the screen: a page over Home
                new DriveSignIn(m, () -> Drive.sync(m, null)).show(); // what this device has goes up at once
            });
        if (Drive.auth(m) != null) setting(list, help, "Synchronize", "Send this device's marks and take the other devices'",
            "Resume points, history, My list and marks go to the file lampax.json in your Google Drive and come from it "
            + "to your other devices: at a start, when the player comes back, and by this row.", v -> {
                Toast.makeText(m, Lang.t("Synchronizing…"), Toast.LENGTH_SHORT).show();
                Drive.sync(m, ok -> Toast.makeText(m, Lang.t(ok ? "Synchronized" : "Google did not answer"), Toast.LENGTH_LONG).show());
            });
        LinearLayout torbox = setting(list, help, "TorBox", torboxLine, "The TorBox account: its plan "
            + "and the torrents in it.", v -> { });
        setting(list, help, "TorBox key", TorBoxDirect.hasKey() ? "Set" : "Not specified", "Your own TorBox API key: torrents "
            + "play straight from Torrentio and TorBox. Without it DDD gets the torrent's magnet. OK enters it; "
            + "empty forgets it.", v -> askTorBoxKey());
        setting(list, help, "Torrent parsers", Prefs.flag(TorBoxDirect.PARSERS_KEY, false) ? "On" : "Off", "With your TorBox key: "
            + "also search the public Jackett parsers MaxVol and Jacred, as the TorBox plugin does (more "
            + "releases, with dates and voices, but also other titles of the same Russian name). Off: Torrentio only.", v -> {
            m.settings().edit().putBoolean(TorBoxDirect.PARSERS_KEY, !Prefs.flag(TorBoxDirect.PARSERS_KEY, false)).apply();
            TorBoxDirect.forget();
            again();
        });
        setting(list, help, "Comet", Prefs.flag(TorBoxDirect.COMET_KEY, true) ? "On" : "Off", "Also search Comet, a Stremio "
            + "addon like Torrentio (cometfortheweebs.midnightignite.me): more releases; your TorBox key goes to it too. "
            + "Off: Torrentio only.", v -> {
            m.settings().edit().putBoolean(TorBoxDirect.COMET_KEY, !Prefs.flag(TorBoxDirect.COMET_KEY, true)).apply();
            TorBoxDirect.forget();
            again();
        });
        LinearLayout about = setting(list, help, "About", m.updater.version(), Lang.t("LampaX is unofficial: not made by or affiliated with "
            + "Lampa or CUB. This application uses TMDB and the TMDB APIs but is not endorsed, certified, or otherwise "
            + "approved by TMDB. Where to watch: JustWatch.")
            + (m.updater.byHand() ? Lang.t(" Made by hand: it isn't updated from here (README, Updating).")
            : Lang.t(" OK checks for an update now.")), v -> m.updater.check(true));

        if (sheetPage != null) { // its own line between the version and the notice: beside the text it read as a bar
            View logo = new View(m);
            logo.setBackground(drawable("tmdb"));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(m.dp(154), m.dp(20)); // the logo's 273:35.5, big enough to read
            lp.topMargin = m.dp(8);
            about.addView(logo, 2, lp);
        } else {
            ((TextView) about.getChildAt(1)).setCompoundDrawablesRelativeWithIntrinsicBounds(drawable("tmdb"), null, null, null);
        }
        if (sheetPage == null) list.addView(m.ux.divider());
        setting(list, help, "Play picks", m.picks() ? "Best cached" : "Ask each time", "Best cached: a film's ▶ Play "
            + "starts the biggest release TorBox has cached in your audio languages. Ask each time: the sources list.", v -> {
                m.settings().edit().putBoolean("picks", !m.picks()).apply();
                ((TextView) ((LinearLayout) v).getChildAt(1)).setText(Lang.t(m.picks() ? "Best cached" : "Ask each time"));
            });
        String q = m.kept("online").getString("quality", ""); // the Filter's too (OnlinePicker)
        setting(list, help, "Default video quality", q.isEmpty() ? OnlineList.unset("", Build.VERSION.SDK_INT) + "p" : q,
            "Preferred video quality for viewing",
            v -> showQualities());
        setting(list, help, "Playlist size", playlistSize(m.settings().getInt("playlist_max", OnlineList.PLAYLIST_DEFAULT)),
            "How many episodes of the season go to the player around the one you pressed, as many before it as after.",
            v -> showPlaylistSizes());
        String player = m.settings().getString("player", ""); // Playback's Choose player → Set as default
        setting(list, help, "Reset default player", player.isEmpty() ? "Not set" : Playback.label(m.getPackageManager(), player),
            "The player set as default in Choose player. OK forgets it: Choose player asks each time again.", v -> {
                m.settings().edit().remove("player").apply();
                ((TextView) ((LinearLayout) v).getChildAt(1)).setText(Lang.t("Not set"));
            });
        setting(list, help, "Audio languages", m.shownLangs().replace("all languages", "All"), "Sources in these "
            + "languages first. OK picks them.", v -> {
                // no source list here: the app's default ones and those chosen, no counts
                Set<String> codes = new LinkedHashSet<>(List.of("RU", "UA", "EN"));
                codes.addAll(Sources.codes(m.langs()));
                List<Sources.Language> all = new ArrayList<>();
                for (String code : codes) all.add(new Sources.Language(code, -1));
                showLanguages(all, null);
                if (sheet) m.overlayBack = () -> showSettings("Audio languages");
            });
        setting(list, help, "Country", Home.countryName(m.country()), "Home's rows of what this country watches "
            + "this week: Netflix's Top 10 series and films, and what is popular on Disney+, HBO Max, Prime Video, Apple TV "
            + "and SkyShowtime there; a film page's where to watch it there. OK picks.", v -> {
                showCountries();
                if (sheet) m.overlayBack = () -> showSettings("Country");
            });
        if (!(SRC + OnlinePicker.TORBOX).equals(sheetPage)) return; // its row isn't shown
        long now = SystemClock.elapsedRealtime();
        if (now - torboxAt < 60_000) return; // the tab's rows drawn again after a sub-sheet: no new request, no "…"
        torboxAt = now;
        // TorBox's plan and torrents (~0.5 s)
        Consumer<String> show = line -> {
            torboxLine = line;
            if (torbox.isAttachedToWindow()) ((TextView) torbox.getChildAt(1)).setText(Lang.t(line));
            else again(); // the page drawn again meanwhile
        };
        m.load(null, "torbox", () -> {
            Answer t = m.ask("/torbox", null);
            JSONObject o = new JSONObject(t.body());
            return t.code() == 200 ? Lang.f("{plan} · {n} torrents", "plan", o.getString("plan"), "n", String.valueOf(o.getInt("torrents"))) : "Not reachable";
        }, show, () -> show.accept("Not reachable"));
    }

    // The app again from its start (Drawing, Country): Home and its rows made anew.
    void restart() {
        m.startActivity(new Intent(m, Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
            | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        Process.killProcess(Process.myPid());
    }

        // Settings → Country: Off or one of Netflix's countries, by name; OK picks and the app starts again with Home's
    // rows of that country (Netflix's Top 10, the services' popular titles: /home?country=).
    void showCountries() {
        LinearLayout list = m.ux.sheet("Country", "Home shows what it watches this week, a film page where to watch it. OK picks.", null);
        String now = m.country();
        for (String[] c : Home.COUNTRY_LIST) {
            String code = c[0];
            LinearLayout row = m.ux.sheetRow(c[1], null, Ui.check(code.equals(now)), v -> {
                if (code.equals(now)) {
                    m.closeOverlay();
                    return;
                }
                //noinspection ApplySharedPref: on disk now, this process ends below
                m.settings().edit().putString("country", code).commit();
                restart(); // the new Home asks for the country's rows (top10Rows)
            });
            list.addView(row);
            if (code.equals(now)) row.requestFocus(); // the checked one: Ukraine is ~90 presses from Off
        }
    }

    // Settings → Appearance: the three looks, the current one checked; picking one starts the app again with it (every
    // view is built in its preset: the rows alone would leave the pages in the old one).
    // Lampa's language choice (interaction/lang.js open): the languages by name, the title and subtitle in the language
    // under focus; a pick is stored as 'language' and the app starts again (window.location.reload()), Back keeps it.
    void showLanguages() {
        LinearLayout list = m.ux.sheet(Lang.title(Lang.code), Lang.subtitle(Lang.code), null);
        ViewGroup top = Theme.hero() ? (ViewGroup) list.getParent().getParent() : list; // where Ui.sheet put them
        TextView head = (TextView) top.getChildAt(0), sub = (TextView) top.getChildAt(1);
        for (var l : Lang.CODES.entrySet()) {
            String code = l.getKey();
            LinearLayout row = m.ux.sheetRow(new SpannableString(l.getValue()), null, Ui.check(code.equals(Lang.code)), v -> {
                if (code.equals(Lang.code)) {
                    m.closeOverlay();
                    return;
                }
                //noinspection ApplySharedPref: on disk now, this process ends below
                m.settings().edit().putString("language", code).commit();
                restart();
            });
            row.setOnFocusChangeListener((v, focused) -> {
                if (!focused) return;
                head.setText(Lang.title(code));
                sub.setText(Lang.subtitle(code));
            });
            list.addView(row);
            if (code.equals(Lang.code)) row.requestFocus();
        }
    }

    private static String playlistSize(int n) {
        return n <= 0 ? Lang.t("Unlimited") : String.valueOf(n);
    }

    // Lampa's Settings → Player → Default video quality (video_quality_default): 480p … 2160p, kept where the Filter keeps it.
    void showQualities() {
        String now = m.kept("online").getString("quality", "");
        LinearLayout list = m.ux.sheet("Default video quality", null, null);
        for (String q : OnlineList.PLAYER_QUALITIES) {
            boolean on = q.equals(now.isEmpty() ? OnlineList.unset("", Build.VERSION.SDK_INT) + "p" : now);
            LinearLayout row = m.ux.sheetRow(q, null, Ui.check(on), v -> {
                m.kept("online").edit().putString("quality", q).apply();
                m.closeOverlay();
                showSettings("Default video quality");
            });
            list.addView(row);
            if (on) row.requestFocus();
        }
    }

    // Settings → Playlist size: Unlimited, 1, 5, 10 … 100; OK keeps it and goes back to the row.
    void showPlaylistSizes() {
        int now = m.settings().getInt("playlist_max", OnlineList.PLAYLIST_DEFAULT);
        LinearLayout list = m.ux.sheet("Playlist size", null, null);
        for (int n : OnlineList.PLAYLIST_SIZES) {
            LinearLayout row = m.ux.sheetRow(playlistSize(n), null, Ui.check(n == now), v -> {
                m.settings().edit().putInt("playlist_max", n).apply();
                m.closeOverlay();
                showSettings("Playlist size");
            });
            list.addView(row);
            if (n == now) row.requestFocus();
        }
    }

    void showAppearance() {
        LinearLayout list = m.ux.sheet("Appearance", null, null);
        for (String p : ThemePreset.ALL) {
            LinearLayout row = m.ux.sheetRow(ThemePreset.label(p), null, Ui.check(p.equals(Theme.preset)), v -> {
                if (p.equals(Theme.preset)) {
                    m.closeOverlay();
                    return;
                }
                Theme.set(m, p);
                restart();
            });
            list.addView(row);
            if (p.equals(Theme.preset)) row.requestFocus();
        }
    }

    // Lampa's Settings → Interface → Interface size (app.min.js select('interface_size'), size()); the app starts again
    // with it, as Appearance does: every size is read once, when the screen is built (Main.attachBaseContext).
    static final java.util.Map<String, String> SIZES = new java.util.LinkedHashMap<>();
    static {
        SIZES.put("small", "Smaller");
        SIZES.put("normal", "Normal");
        SIZES.put("bigger", "Bigger");
    }

    // Settings → Collections (the owner's ask, not Lampa's): CUB or Trakt in any interface language.
    void showCollectionsSource(Runnable back) {
        String now = MenuScreens.traktCollections() ? "trakt" : "cub";
        LinearLayout list = m.ux.sheet("Collections", null, null);
        for (String k : new String[] {"cub", "trakt"}) {
            LinearLayout row = m.ux.sheetRow(k.equals("cub") ? "CUB" : "Trakt", null, Ui.check(k.equals(now)), v -> {
                m.settings().edit().putString("collections_source", k).apply();
                m.closeOverlay();
                if (back != null) back.run(); // the sheet again, on this row
                else settingsAgain();
            });
            list.addView(row);
            if (k.equals(now)) row.requestFocus();
        }
    }

    // Settings → Background color (the owner's ask, 2026-12-09; not Lampa's): the window's ground at once, no restart
    void showGrounds(Runnable back) {
        String now = Grounds.of(m.settings().getString("ground", null)).key();
        LinearLayout list = m.ux.sheet("Background color", null, null);
        for (Grounds.Ground g : Grounds.ALL) {
            LinearLayout row = m.ux.sheetRow(g.label(), null, Ui.check(g.key().equals(now)), v -> {
                m.settings().edit().putString("ground", g.key()).apply();
                m.getWindow().setBackgroundDrawable(m.ground());
                m.closeOverlay();
                if (back != null) back.run(); // the sheet again, on this row
                else settingsAgain();
            });
            list.addView(row);
            if (g.key().equals(now)) row.requestFocus();
        }
    }

    // Settings → Cards in a row (the owner's ask, 2026-12-09; not Lampa's): the posters' width is read once, in Main.onCreate.
    void showPerRow() {
        int now = m.settings().getInt("cards_per_row", 0);
        LinearLayout list = m.ux.sheet("Cards in a row", null, null);
        for (int n : new int[] {0, 5, 6, 7, 8, 9, 10}) {
            LinearLayout row = m.ux.sheetRow(n == 0 ? "Auto" : String.valueOf(n), null, Ui.check(n == now), v -> {
                if (n == now) {
                    m.closeOverlay();
                    return;
                }
                //noinspection ApplySharedPref: on disk now, this process ends below
                m.settings().edit().putInt("cards_per_row", n).commit();
                restart();
            });
            list.addView(row);
            if (n == now) row.requestFocus();
        }
    }

    void showSizes() {
        String now = m.settings().getString("interface_size", "normal");
        LinearLayout list = m.ux.sheet("Interface size", null, null);
        SIZES.forEach((k, label) -> {
            LinearLayout row = m.ux.sheetRow(label, null, Ui.check(k.equals(now)), v -> {
                if (k.equals(now)) {
                    m.closeOverlay();
                    return;
                }
                //noinspection ApplySharedPref: on disk now, this process ends below
                m.settings().edit().putString("interface_size", k).commit();
                restart();
            });
            list.addView(row);
            if (k.equals(now)) row.requestFocus();
        });
    }

    @SuppressLint("DiscouragedApi") // by name: build.sh makes no R class
    Drawable drawable(String name) {
        return m.getDrawable(m.getResources().getIdentifier(name, "drawable", m.getPackageName()));
    }

    // A setting's row: its name and value on one line; focused, what it does at the sheet's foot.
    LinearLayout setting(LinearLayout list, TextView help, String title, CharSequence value, CharSequence does,
                                 View.OnClickListener action) {
        return setting(list, help, title, title, value, does, action);
    }

    // Whether the row is on what is being drawn: the sheet's page, or the tab, which has no source's own rows but their links.
    private boolean shown(String key) {
        String folder = folderOf(key);
        return sheetPage == null ? folder == null || !folder.startsWith(SRC) : sheetPage.equals(folder);
    }

    // key: what the row is found by (settingsAt, folderOf), its title unless another row has the same.
    LinearLayout setting(LinearLayout list, TextView help, String key, String title, CharSequence value, CharSequence does,
                                 View.OnClickListener action) {
        boolean sheet = sheetPage != null; // the reference's .settings-param: name, value grey under it, then what it does
        LinearLayout r = sheet ? m.ux.sheetRow(title, value, null, action) : m.ux.sheetRow(title, null, value, action);
        r.setPadding(m.dp(sheet ? 18 : 12), m.dp(sheet ? 14 : 10), m.dp(sheet ? 18 : 12), m.dp(sheet ? 14 : 10));
        ((LinearLayout.LayoutParams) r.getLayoutParams()).bottomMargin = m.dp(2);
        if (sheet && title.equals("About")) { // a notice, too long for the foot: it stays under its row
            TextView d = m.ux.text(does, 13, 0xff8a8a8a);
            d.setTextColor(new ColorStateList(new int[][] {Main.FOCUSED, {}}, new int[] {0xff666666, 0xff8a8a8a}));
            d.setDuplicateParentStateEnabled(true);
            d.setPadding(0, m.dp(8), 0, 0);
            r.addView(d);
        }
        r.setOnFocusChangeListener((v, focused) -> {
            if (!focused) return;
            if (help != null) help.setText(sheet && title.equals("About") ? "" : does instanceof String w ? Lang.t(w) : does);
            settingsAt = key; // the tab's rows drawn again keep it
        });
        if (shown(key)) list.addView(r);
        if (r.getParent() != null && key.equals(settingsAt)) r.requestFocus();
        return r;
    }

    // HDrezka's login and password in a dialog (the system keyboard: the search one has no symbols). The cookies
    // the site sets are kept; the password goes to the site once and is not stored.
    private void askRezka() {
        LinearLayout box = new LinearLayout(m);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(m.dp(24), m.dp(8), m.dp(24), 0);
        EditText login = new EditText(m);
        login.setSingleLine();
        login.setHint(Lang.t("Login"));
        login.setInputType(InputType.TYPE_CLASS_TEXT);
        EditText pass = new EditText(m);
        pass.setSingleLine();
        pass.setHint(Lang.t("Password"));
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(login, new LinearLayout.LayoutParams(-1, -2));
        box.addView(pass, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(m).setTitle("HDrezka").setView(box).setPositiveButton(Lang.t("Sign in"), (d, w) -> {
            String l = login.getText().toString().trim();
            String p = pass.getText().toString();
            if (l.isEmpty() || p.isEmpty()) return;
            Toast.makeText(m, Lang.t("Signing in…"), Toast.LENGTH_SHORT).show();
            m.async(() -> {
                String error = Rezka.signIn(l, p);
                m.ui.post(() -> {
                    Toast.makeText(m, error == null ? Lang.t("Signed in to HDrezka") : error, Toast.LENGTH_LONG).show();
                    again();
                });
            });
        }).setNegativeButton(Lang.t("Cancel"), null).show();
    }

    // Fill cookie for FanSerials: login and password in a dialog, as askRezka; only the cookie the site gives is kept.
    private void askFanCdn() {
        LinearLayout box = new LinearLayout(m);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(m.dp(24), m.dp(8), m.dp(24), 0);
        EditText login = new EditText(m);
        login.setSingleLine();
        login.setHint(Lang.t("Login"));
        login.setInputType(InputType.TYPE_CLASS_TEXT);
        EditText pass = new EditText(m);
        pass.setSingleLine();
        pass.setHint(Lang.t("Password"));
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(login, new LinearLayout.LayoutParams(-1, -2));
        box.addView(pass, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(m).setTitle(Lang.t("Fill cookie for FanSerials")).setView(box).setPositiveButton(Lang.t("Sign in"), (d, w) -> {
            String l = login.getText().toString().trim();
            String p = pass.getText().toString();
            if (l.isEmpty() || p.isEmpty()) return;
            m.async(() -> {
                String error = FanCdn.fillCookie(l, p);
                m.ui.post(() -> {
                    Toast.makeText(m, error == null ? Lang.t("Cookie for FanSerials filled") : error, Toast.LENGTH_LONG).show();
                    again();
                });
            });
        }).setNegativeButton(Lang.t("Cancel"), null).show();
    }

    // The key typed (hidden on screen), checked once with TorBox, kept in the private settings; never logged. Empty forgets it.
    private void askTorBoxKey() {
        EditText key = new EditText(m);
        key.setSingleLine();
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout box = new LinearLayout(m);
        box.setPadding(m.dp(24), m.dp(8), m.dp(24), 0);
        box.addView(key, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(m).setTitle(Lang.t("TorBox key")).setView(box).setPositiveButton("OK", (d, w) -> {
            String k = key.getText().toString().trim();
            m.async(() -> {
                String error = TorBoxDirect.setKey(k);
                m.ui.post(() -> {
                    Toast.makeText(m, error == null ? Lang.t(k.isEmpty() ? "TorBox key forgotten" : "TorBox key saved") : error, Toast.LENGTH_LONG).show();
                    torboxAt = 0; // the TorBox line asks again
                    again();
                });
            });
        }).setNegativeButton(Lang.t("Cancel"), null).show();
    }

    // One text of HDrezka's settings in a dialog (the system keyboard); OK keeps it, empty clears it.
    void askRezkaText(String title, String current, Consumer<String> keep) {
        EditText input = new EditText(m);
        input.setSingleLine();
        input.setText(current);
        new AlertDialog.Builder(m).setTitle(Lang.t(title)).setView(input).setPositiveButton("OK", (d, w) -> {
            keep.accept(input.getText().toString());
            again();
        }).setNegativeButton(Lang.t("Cancel"), null).show();
    }

    // Settings → Filmix (the plugin's "Add Device to Filmix" / "Add TOKEN from Filmix"): the status, then the three ways.
    private void filmixSheet(Runnable back) {
        LinearLayout list = m.ux.sheet("Filmix", Filmix.status(), null);
        m.overlayBack = back;
        Runnable again = () -> filmixSheet(back);
        list.addView(m.ux.sheetRow("Add Device to Filmix", null, null, v -> {
            filmixDevice(back);
            m.overlayBack = again;
        }));
        list.addView(m.ux.sheetRow("Add TOKEN from Filmix", "Add a TOKEN to connect a subscription", null, v -> askFilmix(back)));
        if (Filmix.signedIn()) {
            list.addView(m.ux.sheetRow("Sign out", null, null, v -> {
                Filmix.signOut();
                m.closeOverlay();
                filmixSheet(back);
            }));
        }
    }

    // The code to type at the site, polled every 10 s (the plugin's interval) until the site accepts it. Closing
    // the sheet (Back, or another sheet) stops the polls: nothing is left posted.
    private void filmixDevice(Runnable back) {
        boolean[] open = {true};
        Runnable[] tick = new Runnable[1];
        LinearLayout list = m.ux.sheet("Add Device to Filmix", "", () -> {
            open[0] = false;
            m.ui.removeCallbacks(tick[0]);
            Filmix.cancel();
        });
        m.overlayBack = back;
        TextView code = m.ux.text("Waiting for the code...", 22, 0xffffffff);
        code.setGravity(Gravity.CENTER);
        code.setPadding(0, m.dp(24), 0, m.dp(12));
        TextView how = m.ux.text(FilmixRows.DEVICE_TEXT, 16, 0xff9a9a9a);
        how.setGravity(Gravity.CENTER);
        list.addView(code, new LinearLayout.LayoutParams(-1, -2));
        list.addView(how, new LinearLayout.LayoutParams(-1, -2));
        tick[0] = () -> m.async(() -> {
            boolean ok = Filmix.poll();
            m.ui.post(() -> {
                if (!open[0]) return;
                if (!ok) {
                    m.ui.postDelayed(tick[0], 10_000);
                    return;
                }
                m.closeOverlay();
                Toast.makeText(m, Lang.t("Signed in to Filmix"), Toast.LENGTH_LONG).show();
                filmixSheet(back);
            });
        });
        m.async(() -> {
            String user = Filmix.startDevice();
            m.ui.post(() -> {
                if (!open[0]) return;
                if (user == null) {
                    code.setTextSize(18);
                    code.setText(Lang.t(Filmix.lastError()));
                    return;
                }
                code.setTextSize(44);
                code.setText(user);
                m.ui.postDelayed(tick[0], 10_000);
            });
        });
    }

    // The token typed with the system keyboard, as askRezka's; never logged. Empty signs out (setToken's rule).
    private void askFilmix(Runnable back) {
        EditText token = new EditText(m);
        token.setSingleLine();
        token.setHint(Lang.t("For example: nxjekeb57385b.."));
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout box = new LinearLayout(m);
        box.setPadding(m.dp(24), m.dp(8), m.dp(24), 0);
        box.addView(token, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(m).setTitle(Lang.t("Add TOKEN from Filmix")).setView(box).setPositiveButton("OK", (d, w) -> {
            String t = token.getText().toString().trim();
            m.async(() -> {
                String error = Filmix.setToken(t);
                m.ui.post(() -> {
                    Toast.makeText(m, error == null ? "Filmix: " + Lang.t(Filmix.status()) : error, Toast.LENGTH_LONG).show();
                    m.closeOverlay();
                    filmixSheet(back);
                });
            });
        }).setNegativeButton(Lang.t("Cancel"), null).show();
    }

    // Settings → Profile: the account's CUB profiles (Lampa's; history, marks and grades are each one's), the one used
    // ✓. OK switches: Home's rows are that profile's.
    void showProfiles() {
        Cub.Account a = m.account();
        LinearLayout list = m.ux.sheet("Profile", "Lampa uses the main one unless switched there", null);
        TextView wait = m.ux.text("Asking CUB…", 16, 0xff9a9a9a);
        wait.setPadding(m.dp(12), 0, 0, 0);
        list.addView(wait);
        View panel = m.overlay;
        m.load(null, "profiles", () -> Cub.profiles(cub("profiles/all", null, a.token()).body()), all -> {
            if (m.overlay != panel) return;
            list.removeView(wait);
            for (Cub.Profile p : all) {
                list.addView(m.ux.sheetRow(p.name(), p.main() ? "Main profile" : null, Ui.check(p.id() == a.profile()), v -> {
                    try {
                        m.saveAccount(new Cub.Account(a.token(), p.id(), p.name()));
                    } catch (IOException e) {
                        Toast.makeText(m, Lang.t("Couldn't save it: ") + e.getMessage(), Toast.LENGTH_LONG).show();
                        return;
                    }
                    m.closeOverlay();
                    m.loadMine(); // that profile's rows
                }));
            }
            panel.requestFocus();
        }, () -> wait.setText(Lang.t("CUB doesn't answer. Try again later.")));
    }

    void signOut(Runnable done) {
        LinearLayout list = m.ux.sheet("CUB account", m.account().name().isEmpty() ? null : m.account().name(), null);
        list.addView(m.ux.sheetRow("Sign out", "History leaves Home; CUB keeps it, and Lampa stays signed in", null, v -> {
            //noinspection ResultOfMethodCallIgnored: gone or never there, signed out either way
            m.cubFile().delete();
            //noinspection ResultOfMethodCallIgnored: the same
            m.mineFile().delete();
            m.cubAccount = Optional.empty();
            m.closeOverlay();
            m.showMine("");
            done.run();
        }));
    }

    // One option of the snow's or the garland's settings: the plugin's name, key, default and value list (index `first` is
    // the first value). values null: a switch.
    record Opt(String name, String key, String about, boolean on, String[] values, int first, int def) {
        static Opt flag(String name, String key, String about, boolean on) {
            return new Opt(name, key, about, on, null, 0, 0);
        }

        // The master switch: on in the full (reference-look) preset only. Read when asked: the preset loads after this class.
        static Opt master(String name, String key, String about) {
            return new Opt(name, key, about, false, null, 0, -1);
        }

        boolean dflt() {
            return def < 0 ? Theme.hero() : on;
        }

        static Opt list(String name, String key, String about, int first, int def, String... values) {
            return new Opt(name, key, about, false, values, first, def);
        }

        String value(SharedPreferences sp) {
            if (values == null) return sp.getBoolean(key, dflt()) ? "On" : "Off";
            int i = sp.getInt(key, def) - first;
            return values[i < 0 || i >= values.length ? Math.max(0, def - first) : i];
        }

        void next(SharedPreferences sp) {
            if (values == null) {
                sp.edit().putBoolean(key, !sp.getBoolean(key, dflt())).apply();
            } else {
                int i = sp.getInt(key, def) - first;
                sp.edit().putInt(key, first + (i < 0 || i >= values.length ? 0 : (i + 1) % values.length)).apply();
            }
        }
    }

    // Settings → Interface → Snow, Garland: the plugins' own components. The master switch is on in the full look only.
    record Decor(String title, String about, Opt... opts) {
        String state(SharedPreferences sp) {
            return opts[0].value(sp);
        }
    }

    static final String[] AUTO_SPEED = {"Auto", "Slow", "Medium", "Fast"};
    static final Decor[] DECOR = {
        new Decor("Snow", "Falling snow, snow settling on the posters and shaken off by the focus. OK opens its settings.",
            Opt.master("Snow on screens", SnowModel.ENABLED, "Home / Movies / Series / Categories"),
            Opt.flag("Snow inside cards", SnowModel.IN_CARD, "Show snow on the details page", true),
            Opt.flag("Simpler shake-off on fast scrolling", SnowModel.FAST_LITE,
                "The cap falls as one piece, without scattering. Needed on a TV; can be turned off on a computer", true),
            Opt.list("Snow density", SnowModel.DENSITY, "How many flakes fall", 0, 0, "Auto", "Low", "Medium", "High"),
            Opt.list("Flake type", SnowModel.STYLE, "Choose the flake style.", 0, 0, "Auto", "Dots", "Flakes", "Mixed"),
            Opt.list("Flake size", SnowModel.SIZE, "Applies to all styles.", 0, 0, "Auto", "Small", "Medium", "Large", "Huge"),
            Opt.list("Fall speed", SnowModel.FALL_SPEED, "Speed of falling flakes.", 0, 0, AUTO_SPEED),
            Opt.flag("Settle on cards", SnowModel.SETTLE, "Settling resets while scrolling.", true),
            Opt.list("Settle speed", SnowModel.SETTLE_SPEED,
                "How fast settled \"snow dots\" accumulate (works only when settling is enabled).", 0, 0, AUTO_SPEED),
            Opt.list("Settle grain size", SnowModel.PILE_SIZE,
                "Size of the grains of snow settling on cards (applies to new grains).", 1, 3, "Small", "Medium", "Large", "Huge")),
        new Decor("Garland", "A garland along the top of the screen. OK opens its settings.",
            Opt.master("Garland on screens", "garlandfx_enabled",
                "Home / Movies / TV Shows / Categories (hidden in player and overlays)"),
            Opt.list("Render mode", "garlandfx_mode", "Auto: on TV/Tizen/mobile uses Canvas", 0, 0,
                "Auto (recommended)", "Canvas (fast)", "DOM (pretty, heavier)"),
            Opt.list("Effect quality", "garlandfx_quality", "Affects performance and visuals. On TV/Tizen, use Auto/Low", 0, 0,
                "Auto", "Low", "Medium", "High"))};

    // A sheet of options: OK on one flips it or takes the next value; the focused one's text at the foot.
    private void decorSheet(Decor d, Runnable back) {
        LinearLayout list = m.ux.sheet(d.title, null, null);
        fade(list);
        TextView foot = m.ux.footer(list);
        foot.setTextSize(13);
        foot.setMinLines(3);
        m.overlayBack = back;
        for (Opt o : d.opts) {
            LinearLayout row = m.ux.sheetRow(o.name, o.value(m.settings()), null, v -> {
                o.next(m.settings());
                ((TextView) ((LinearLayout) v).getChildAt(1)).setText(Lang.t(o.value(m.settings())));
                m.snow.refresh();
            });
            row.setOnFocusChangeListener((v, focused) -> {
                if (focused) foot.setText(Lang.t(o.about));
            });
            list.addView(row);
            if (o == d.opts[0]) row.requestFocus();
        }
    }

    String drawing() {
        return m.software() ? "Software" : "GPU";
    }

    String stats() {
        return m.settings().getBoolean("stats", false) ? "On" : "Off";
    }

    // The stats overlay goes on the window's decor, so it stays over Home and pages alike.
    void showMeter(boolean on) {
        if (on == (meter != null)) return;
        ViewGroup decor = (ViewGroup) m.getWindow().getDecorView();
        if (on) {
            meter = new MeterView(m, m.getWindow(), !m.soft, m.background, m.ui); // not the poster threads
            decor.addView(meter, new FrameLayout.LayoutParams(m.dp(330), m.dp(150),
                Gravity.TOP | Gravity.END));
            meter.start();
        } else {
            meter.stop();
            decor.removeView(meter);
            meter = null;
        }
    }

    // A side sheet: OK on a language adds or removes it, All languages takes them all. Saved for next time; when it
    // closes with the choice changed, reload runs (the source list asks again; null from Settings). releases < 0: not
    // counted (from Settings).
    void showLanguages(List<Sources.Language> all, Runnable reload) {
        String before = m.langs();
        LinearLayout list = m.ux.sheet("Audio languages", "OK adds or removes one.", () -> {
            if (reload != null && !m.langs().equals(before)) reload.run();
        });
        list.addView(m.ux.sheetRow("All languages", null, null, v -> {
            m.setLangs("");
            m.closeOverlay();
        }));
        list.addView(m.ux.divider());
        for (Sources.Language l : all) {
            String code = l.code();
            list.addView(m.ux.sheetRow(language(code), l.releases() < 0 ? code : Lang.f("{code} · {n} releases", "code", code, "n", String.valueOf(l.releases())),
                Ui.check(Sources.selected(m.langs(), code)), v -> {
                    m.setLangs(Sources.toggle(m.langs(), code));
                    ((TextView) ((LinearLayout) v).getChildAt(1)).setText(Ui.check(Sources.selected(m.langs(), code)));
                }));
        }
    }

    // A Torrentio flag's language, in English: its country's likely one, from the platform's own data (UA →
    // Ukrainian, BR → Portuguese). EN is the flag's own (🇬🇧, or no flag).
    static String language(String code) {
        if (code == null || code.equals("EN")) return "English";
        if (Build.VERSION.SDK_INT < 24) return code; // no android.icu below Android 7: the flag's code stands in
        String name = ULocale.addLikelySubtags(new ULocale("und_" + code)).getDisplayLanguage(ULocale.ENGLISH);
        return name.isEmpty() || name.startsWith("Unknown") || name.equalsIgnoreCase("und") ? code : name;
    }
}
