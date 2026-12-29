package local.lampanative;

import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Settings' Update row: asks GitHub for the latest release when the Settings tab opens (and at every start, the answer
 * kept in the settings file), and on OK downloads the APK, checks it (size, digest, package, signature, newer) and hands it
 * to Android's installer. Nothing runs between two presses and nothing depends on this process surviving: Android may end
 * it when the install permission changes and does when the update installs. The decisions are Update's.
 */
final class Updater extends Main.Part {
    private static final String TAG = "update";
    // One download a process: an activity made anew while the last one's still runs would write over its file
    private static final AtomicBoolean FETCHING = new AtomicBoolean();

    Updater(Main m) {
        super(m);
    }

    record Own(String version, long code, Set<Signature> certs) {}

    private Own own; // read once
    private boolean loading; // the row says "Downloading…" (no second at once)
    private boolean waiting; // a newer release is known: the bar has its button
    private final Set<TextView> buttons = Collections.newSetFromMap(new WeakHashMap<>()); // each page's bar has one
    private TextView rowValue; // the row's, as last drawn

    private Own own() {
        if (own == null) own = own(m);
        return own;
    }

    // What this build is (LampaX Mobile's auto-update asks it too).
    static Own own(Context c) {
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), signFlag());
            return new Own(p.versionName, code(p), certs(p));
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e); // our own package
        }
    }

    // The certificates this package is signed with.
    // Android 9 has signingInfo for what is installed but gives none for a file (getPackageArchiveInfo), so no update went through there
    @SuppressWarnings("deprecation") // signatures: all there is below Android 9
    private static Set<Signature> certs(PackageInfo p) {
        if (Build.VERSION.SDK_INT < 29) return p.signatures == null ? Set.of() : new HashSet<>(List.of(p.signatures));
        return p.signingInfo == null ? Set.of() : new HashSet<>(List.of(p.signingInfo.getApkContentsSigners()));
    }

    @SuppressWarnings("deprecation") // GET_SIGNATURES: as in certs
    private static int signFlag() {
        return Build.VERSION.SDK_INT < 29 ? PackageManager.GET_SIGNATURES : PackageManager.GET_SIGNING_CERTIFICATES;
    }

    @SuppressWarnings("deprecation")
    private static long code(PackageInfo p) {
        return Build.VERSION.SDK_INT < 28 ? p.versionCode : p.getLongVersionCode();
    }

    // Below Android 8 "unknown sources" is one global switch with no per-app question: treated as allowed.
    static boolean canInstall(Context c) {
        return Build.VERSION.SDK_INT < 26 || c.getPackageManager().canRequestPackageInstalls();
    }

    private boolean canInstall() {
        return canInstall(m);
    }

    // About's value.
    String version() {
        return Update.shown(own().version());
    }

    // No UPDATE_REPO in the build: never asks, no row.
    boolean byHand() {
        return m.updateRepo.isEmpty();
    }

    // The kept release when it is newer than this build, else null (none asked yet, none usable: no row).
    Update.Release latest() {
        Update.Release r = byHand() ? null : Update.Release.of(m.settings().getString("update", ""));
        return r != null && Update.newer(r.tag(), own().version()) ? r : null;
    }

    static File apk(Context c) {
        return new File(c.getCacheDir(), "update.apk");
    }

    private File apk() {
        return apk(m);
    }

    // The app starts or the Settings tab opens: the row comes (or goes) with GitHub's answer. A failed one keeps the last.
    void check() {
        check(false);
    }

    // asked: OK on About (the owner's call, 2026-12-16) says what it found, and reads the release again even when it is the kept one.
    void check(boolean asked) {
        if (!asked) arrived();
        if (byHand()) { // a build of one's own: GitHub's releases are signed with another key and can't go over it
            if (asked) Toast.makeText(m, Lang.t("Made by hand: it isn't updated from here (README, Updating)."), Toast.LENGTH_LONG).show();
            return;
        }
        //noinspection ResultOfMethodCallIgnored: mostly not there; left when the process ended in a download
        if (!loading && !FETCHING.get()) apk().delete();
        SharedPreferences p = m.settings();
        if (!asked) tell();
        Update.Release kept = asked ? null : latest();
        String have = own().version();
        if (asked) Toast.makeText(m, Lang.t("Checking for updates…"), Toast.LENGTH_SHORT).show();
        m.load(null, "update check", () -> {
            String tag = latestTag(m.updateRepo);
            if (!Update.newer(tag, have)) return null;
            if (kept != null && kept.tag().equals(tag)) return kept;
            Net.Answer a = Net.send(Net.open(Update.api(m.updateRepo), 15000), null, null);
            if (a.code() != 200) throw new Net.Status(a.code());
            // Below Android 14 the box needs Chromium inside the APK (ChromeNet): the cronet build; below 9 the legacy one.
            return Update.parse(a.body(), Build.VERSION.SDK_INT);
        }, got -> {
            Update.Release before = latest();
            p.edit().putString("update", got == null ? "" : got.json()).apply();
            if (!Objects.equals(before, latest())) redraw();
            if (asked && !m.stopped) p.edit().putString("update_told", latest() == null ? "" : latest().tag()).apply();
            tell();
            if (asked && !m.stopped) Toast.makeText(m, latest() == null ? Lang.t("You have the latest version.")
                : Lang.f("Update {v} is out: the Update button is beside Search.", "v", latest().tag()), Toast.LENGTH_LONG).show();
        }, () -> {
            if (asked && !m.stopped) Toast.makeText(m, Lang.t("Couldn't check for updates. Try again later."), Toast.LENGTH_LONG).show();
        });
    }

    // The first start of a version put over an older one says so: Android closes the app it updates, and some boxes ask and show
    // nothing (asked for on 4PDA, the owner's call, 2026-12-29).
    private void arrived() {
        SharedPreferences p = m.settings();
        String now = own().version(), was = p.getString("version_run", "");
        if (now.equals(was)) return;
        p.edit().putString("version_run", now).apply();
        try {
            PackageInfo i = m.getPackageManager().getPackageInfo(m.getPackageName(), 0);
            if (!Update.arrived(was, now, i.lastUpdateTime > i.firstInstallTime)) return;
        } catch (PackageManager.NameNotFoundException e) {
            return; // our own package
        }
        Toast.makeText(m, Lang.f("LampaX is updated to {v}", "v", Update.shown(now)), Toast.LENGTH_LONG).show();
    }

    // The latest release's tag, from where its page leads (Update.page); LampaX Mobile asks it too.
    static String latestTag(String repo) throws IOException {
        HttpURLConnection c = Net.open(Update.page(repo), 15000);
        try {
            c.setRequestMethod("HEAD");
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            int code = c.getResponseCode();
            if (code < 300 || code >= 400) throw new Net.Status(code);
            return Update.tag(c.getHeaderField("Location"));
        } finally {
            c.disconnect();
        }
    }

    // A newer release is said once, at start, and has a button beside Search until it is installed (asked for on 4PDA, the owner's
    // call, 2026-12-28): the row at the top of Settings alone was seen by those who went there to look.
    private void tell() {
        Update.Release r = latest();
        waiting = r != null;
        show();
        if (r == null || m.stopped || r.tag().equals(m.settings().getString("update_told", ""))) return;
        m.settings().edit().putString("update_told", r.tag()).apply();
        Toast.makeText(m, Lang.f("Update {v} is out: the Update button is beside Search.", "v", r.tag()), Toast.LENGTH_LONG).show();
    }

    // The bar's button, the same as OK on the row: nothing there while there is nothing newer.
    TextView button() {
        TextView b = m.ux.tab("Update", false, v -> {
            Update.Release r = latest();
            if (r != null) install(r);
        });
        buttons.add(b);
        b.setTextColor(new ColorStateList(new int[][] {Main.FOCUSED, {}}, new int[] {0xff111111, Home.GREEN}));
        show(b);
        return b;
    }

    private void show(TextView button) {
        button.setText(Lang.t(loading ? "Downloading…" : "Update"));
        button.setVisibility(waiting ? View.VISIBLE : View.GONE);
    }

    // Every button and the row, on the screen or under another page: they say the same.
    private void show() {
        for (TextView b : buttons) show(b);
        Update.Release r = latest();
        if (rowValue != null && r != null) rowValue.setText(value(r));
    }

    // The tab's rows again, only while the focus is on them (drawing them takes it): on the tabs, or on a sheet over
    // them, it stays there, and the row comes when they are next drawn.
    private void redraw() {
        LinearLayout list = m.settingsScreen.settingsList;
        if (m.overlay == null && list != null && list.hasFocus()) m.settingsScreen.settingsAgain();
    }

    // The tab's first row, when there is something to update to.
    void row(LinearLayout list, TextView help) {
        Update.Release r = latest();
        if (r == null) return;
        SpannableStringBuilder s = new SpannableStringBuilder(Update.headline(r, own().version()));
        s.setSpan(new ForegroundColorSpan(0xffffffff), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        for (String line : Update.detail(r)) paragraph(s, line);
        String warn = Update.warn(r, !canInstall());
        if (!warn.isEmpty()) {
            int from = paragraph(s, warn);
            s.setSpan(new ForegroundColorSpan(0xfff39c12), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new AbsoluteSizeSpan(15, true), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        rowValue = (TextView) m.settingsScreen.setting(list, help, "Update", value(r), s, v -> install(r)).getChildAt(1);
    }

    // text after a 10 dp gap (a small blank line), and where it starts.
    private static int paragraph(SpannableStringBuilder s, String text) {
        int gap = s.length() + 1;
        s.append("\n\n").append(text);
        s.setSpan(new AbsoluteSizeSpan(9, true), gap, gap + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return gap + 1;
    }

    private CharSequence value(Update.Release r) {
        if (loading) return Lang.t("Downloading…");
        SpannableStringBuilder s = new SpannableStringBuilder(Update.out(r));
        s.setSpan(new Ui.Tint(Home.GREEN, 0xff0a7d3e), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    // OK on the row. Without the install permission Android's screen for it opens first (the process may end there; the
    // next OK carries on).
    private void install(Update.Release r) {
        if (loading) return;
        if (!canInstall()) {
            allow();
            return;
        }
        loading = true;
        show();
        Own o = own();
        m.load(null, "update", () -> fetch(r, o), problem -> {
            if (problem != null) done(problem);
            else m.ui.postDelayed(() -> done(null), 5000); // the installer's screen is still opening the file: no second download over it
        },
            () -> done(Lang.t("Couldn't install the update. Try again later.")));
    }

    private void done(String problem) {
        loading = false;
        if (problem != null && !m.stopped) Toast.makeText(m, problem, Toast.LENGTH_LONG).show();
        show();
    }

    // Playback's "Install DDD Player Plus": its latest release from GitHub, downloaded, checked and handed to the installer
    // the way an update of ours is (Fire TV asks to install it).
    void installPlayer() {
        if (!canInstall()) {
            allow();
            return;
        }
        Toast.makeText(m, Lang.t("Install DDD Player Plus") + "…", Toast.LENGTH_SHORT).show();
        m.load(null, "player", () -> {
            Net.Answer a = Net.send(Net.open(Update.api(Update.PLAYER_REPO), 15000), null, null);
            if (a.code() != 200) throw new Net.Status(a.code());
            Update.Release r = Update.player(a.body());
            return r == null ? Lang.t("No DDD Player Plus release to download.") : fetch(r, null);
        }, problem -> {
            if (problem != null && !m.stopped) Toast.makeText(m, problem, Toast.LENGTH_LONG).show();
        }, () -> Toast.makeText(m, Lang.t("Couldn't download DDD Player Plus. Try again later."), Toast.LENGTH_LONG).show());
    }

    // Android's screen for letting this app install apps. Fire OS may have none, or leave this app off its list: the
    // Toast says where the switch is either way.
    private void allow() {
        allow(m);
    }

    static void allow(Context c) {
        Toast.makeText(c, Lang.t(Update.ALLOW), Toast.LENGTH_LONG).show();
        if (Build.VERSION.SDK_INT < 26) return; // no per-app screen there
        try {
            c.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + c.getPackageName())));
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "no screen for installs", e);
        }
    }

    // On the pool: download, check, then the installer's session; null when Android has the APK (it asks the user next)
    // or nobody is looking any more, else why not, in plain words. The file is in cacheDir only for that long.
    private String fetch(Update.Release r, Own o) {
        return fetch(m, r, o, () -> m.stopped || m.isDestroyed());
    }

    // gone: nobody is looking any more (a film plays, or Home: Android lets no one ask from there).
    static String fetch(Context m, Update.Release r, Own o, java.util.function.BooleanSupplier gone) {
        if (!FETCHING.compareAndSet(false, true)) return Lang.t("Already downloading.");
        File apk = apk(m);
        boolean handed = false; // the installer's screen reads the file after this: check() deletes it, at the next start at the latest
        try {
            if (!Net.download(r.url(), apk, r.size(), Update::github).equals(r.sha256())) {
                return Lang.t("The download doesn't match GitHub's checksum, so it wasn't installed.");
            }
            PackageInfo p = m.getPackageManager().getPackageArchiveInfo(apk.getPath(), signFlag());
            if (p == null) return Lang.t("Couldn't read the download, so it wasn't installed.");
            // o null: DDD Player Plus (installPlayer); Android checks its signature against one installed itself
            String why = o == null ? (DddExtras.PLUS.equals(p.packageName) ? null : Lang.t("That isn't DDD Player Plus, so it wasn't installed."))
                : Update.refusal(p.packageName, code(p), certs(p), m.getPackageName(), o.code(), o.certs());
            if (why != null) return why;
            if (gone.getAsBoolean()) return null;
            handed = o != null && screen(m);
            if (!handed) commit(m, apk, r.size(), p.packageName);
            return null;
        } catch (IOException e) {
            Log.w(TAG, "update", e);
            return Lang.t("Couldn't download the update. Try again later.");
        } finally {
            //noinspection ResultOfMethodCallIgnored: gone or never there
            if (!handed) apk.delete();
            FETCHING.set(false);
        }
    }

    // Android's own installer: its question, and after it "App installed" with Open. From Android 10 on an updated app can't open
    // itself (measured on 11, 12 and 14: "Background activity launch blocked"), and this screen outlives the app it updates. Before
    // that the session is used and Status opens the app. false: no such screen here (or LampaX Mobile, which has no UpdateFile).
    private static boolean screen(Context m) {
        if (Build.VERSION.SDK_INT < 29 || m.getPackageManager().resolveContentProvider(UpdateFile.authority(m), 0) == null) return false;
        try {
            m.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(UpdateFile.uri(m), UpdateFile.TYPE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "no installer screen", e);
            return false;
        }
    }

    // The APK copied into an install session; Android answers Status below.
    private static void commit(Context m, File apk, long size, String pkg) throws IOException {
        PackageInstaller installer = m.getPackageManager().getPackageInstaller();
        // one left unanswered (Home pressed on Android's question, the process ended) keeps its copy of the APK for days
        for (PackageInstaller.SessionInfo left : installer.getMySessions()) installer.abandonSession(left.getSessionId());
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(pkg);
        params.setSize(size);
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (OutputStream out = session.openWrite("update", 0, size)) {
                Files.copy(apk.toPath(), out);
                session.fsync(out);
            }
            // explicit (our class) and mutable (the installer adds the status to it; on Android 11 all are, the bit is
            // Android 12's)
            session.commit(PendingIntent.getBroadcast(m, 0, new Intent(m, Status.class).putExtra("player", !pkg.equals(m.getPackageName())),
                (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0) | PendingIntent.FLAG_UPDATE_CURRENT).getIntentSender());
        } catch (IOException | RuntimeException e) {
            installer.abandonSession(id);
            throw e;
        }
    }

    /** The installer's answers (not exported: only the system sends them, through the PendingIntent above). */
    public static final class Status extends BroadcastReceiver {
        @Override
        @SuppressWarnings("deprecation") // getParcelableExtra(name): the typed one is Android 13
        public void onReceive(Context c, Intent i) {
            Lang.code = c.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("language", Lang.code); // a process Main hasn't started
            int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            String say;
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) { // Fire TV's "Do you want to install this update?"
                Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
                try {
                    if (ask == null) throw new ActivityNotFoundException("no EXTRA_INTENT");
                    c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                } catch (ActivityNotFoundException | SecurityException e) {
                    Log.w(TAG, "no screen to confirm", e);
                    say = Lang.t("This TV can't ask to install the update. Use adb (README, Updating).");
                }
            } else if (status == PackageInstaller.STATUS_SUCCESS) { // in the updated app: Android closed this one
                if (Build.VERSION.SDK_INT < 29 && !i.getBooleanExtra("player", false) && open(c)) return; // it says itself that it is updated (arrived)
                say = Lang.t(i.getBooleanExtra("player", false) ? "DDD Player Plus is installed." : "LampaX is updated. Open it again.");
            } else {
                say = Update.failed(status, i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            }
            if (say != null) Toast.makeText(c, say, Toast.LENGTH_LONG).show();
        }

        private static boolean open(Context c) {
            PackageManager all = c.getPackageManager();
            Intent start = all.getLeanbackLaunchIntentForPackage(c.getPackageName());
            if (start == null) start = all.getLaunchIntentForPackage(c.getPackageName());
            if (start == null) return false;
            c.startActivity(start.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        }
    }
}
