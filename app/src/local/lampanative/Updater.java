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
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.Set;

/**
 * Settings' Update row: asks GitHub for the latest release when Settings opens (at most every few hours, the answer kept in
 * the settings file), and on OK downloads the APK, checks it (size, digest, package, signature, newer) and hands it to
 * Android's installer. Nothing runs between two presses and nothing is kept: the process may end when Android changes the
 * install permission or installs the update. The decisions are Update's.
 */
final class Updater extends Main.Part {
    private static final String TAG = "update";

    Updater(Main m) {
        super(m);
    }

    private record Own(String version, long code, Set<String> certs) {}

    private Own own; // read once: a version and the hashes of this build's certificates
    private boolean asking; // GitHub's answer awaited
    private CharSequence status; // "Downloading…" while OK's work runs (no second at once), else null

    private Own own() {
        if (own == null) {
            try {
                PackageInfo p = m.getPackageManager().getPackageInfo(m.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                own = new Own(p.versionName, p.getLongVersionCode(), certs(p));
            } catch (PackageManager.NameNotFoundException e) {
                throw new IllegalStateException(e); // our own package
            }
        }
        return own;
    }

    // SHA-256 of each certificate this package is signed with (hex).
    private static Set<String> certs(PackageInfo p) {
        Set<String> out = new HashSet<>();
        if (p.signingInfo == null) return out;
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            for (Signature s : p.signingInfo.getApkContentsSigners()) out.add(Update.hex(sha.digest(s.toByteArray())));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every Android has SHA-256
        }
        return out;
    }

    // About's value.
    String version() {
        return Update.shown(own().version());
    }

    // The latest release when it is newer than this build, else null (no answer yet, none usable, GitHub unreachable: the
    // row stays away). Asks GitHub again when the kept answer is old, and draws the tab's rows when the answer is newer.
    Update.Release latest() {
        SharedPreferences p = m.settings();
        Update.Release kept = Update.parse(p.getString("update", ""));
        if (!asking && Update.due(System.currentTimeMillis(), p.getLong("update_at", 0))) {
            asking = true;
            m.load(null, "update check", () -> Net.send(Net.open(Update.API, 15000), null, null), a -> {
                asking = false;
                Update.Release got = a.code() == 200 ? Update.parse(a.body()) : null;
                SharedPreferences.Editor e = m.settings().edit().putLong("update_at", System.currentTimeMillis());
                if (a.code() == 200) e.putString("update", got == null ? "" : got.json()); // an error keeps the old answer
                e.apply();
                if (got != null && !got.equals(kept)) m.settingsScreen.settingsAgain();
            }, () -> {
                asking = false;
                m.settings().edit().putLong("update_at", System.currentTimeMillis()).apply(); // not again at once
            });
        }
        return kept != null && Update.newer(kept.tag(), own().version()) ? kept : null;
    }

    // Settings' first row, when there is something to update to.
    void row(LinearLayout list, TextView help) {
        Update.Release r = latest();
        if (r == null) return;
        boolean byHand = Update.byHand(own().certs());
        boolean ask = !m.getPackageManager().canRequestPackageInstalls();
        SpannableStringBuilder s = new SpannableStringBuilder(Update.headline(r, own().version()));
        s.setSpan(new ForegroundColorSpan(0xffffffff), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        line(s, "\n\n" + Update.detail(r, byHand), 0xff9a9a9a, 18);
        line(s, "\n\n" + Update.warn(r, byHand, ask && !byHand), 0xfff39c12, 15);
        CharSequence out = status != null ? status : green(Update.out(r));
        m.settingsScreen.setting(list, help, "Update", out, s, v -> install(r, (TextView) ((LinearLayout) v).getChildAt(1)));
    }

    private static void line(SpannableStringBuilder s, String text, int color, int sp) {
        if (text.strip().isEmpty()) return;
        int from = s.length();
        s.append(text);
        s.setSpan(new ForegroundColorSpan(color), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new AbsoluteSizeSpan(sp), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static CharSequence green(String text) {
        SpannableStringBuilder s = new SpannableStringBuilder(text);
        s.setSpan(new Ui.Tint(Home.GREEN, 0xff0a7d3e), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    // OK on the row. A hand-built APK can't be updated by this one: said before the download. Without the install
    // permission Fire TV's screen for it opens first (the process may end there; the next OK carries on).
    private void install(Update.Release r, TextView value) {
        if (status != null) return;
        Own o = own();
        if (Update.byHand(o.certs())) {
            Toast.makeText(m, Update.HAND, Toast.LENGTH_LONG).show();
            return;
        }
        if (!m.getPackageManager().canRequestPackageInstalls()) {
            allow();
            return;
        }
        status = "Downloading…";
        value.setText(status);
        m.load(null, "update", () -> fetch(r, o), problem -> {
            status = null;
            if (problem != null) Toast.makeText(m, problem, Toast.LENGTH_LONG).show();
            m.settingsScreen.settingsAgain();
        }, () -> status = null);
    }

    // Settings' own screen for letting this app install apps; Fire OS may have none: say where the switch is.
    private void allow() {
        try {
            m.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + m.getPackageName())));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(m, "Switch on Install unknown apps for Lampa Native: Settings > My Fire TV > Developer "
                + "options > Install unknown apps.", Toast.LENGTH_LONG).show();
        }
    }

    // On the pool: download, check, then the installer's session; null when Android has the APK (it asks the user next),
    // else why not, in plain words. The file is in cacheDir only for that long.
    private String fetch(Update.Release r, Own o) {
        File apk = new File(m.getCacheDir(), "update.apk");
        try {
            if (!Net.download(r.url(), apk, r.size(), Update::github).equals(r.sha256())) {
                return "The download doesn't match GitHub's checksum, so it wasn't installed.";
            }
            PackageInfo p = m.getPackageManager().getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
            if (p == null) return "Couldn't read the download, so it wasn't installed.";
            String why = Update.refusal(p.packageName, p.getLongVersionCode(), certs(p), m.getPackageName(), o.code(), o.certs());
            if (why != null) return why;
            commit(apk, r.size());
            return null;
        } catch (IOException e) {
            Log.w(TAG, "update", e);
            return "Couldn't download the update. Try again later.";
        } finally {
            //noinspection ResultOfMethodCallIgnored: gone or never there
            apk.delete();
        }
    }

    // The APK copied into an install session; Android answers Status below.
    private void commit(File apk, long size) throws IOException {
        PackageInstaller installer = m.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(m.getPackageName());
        params.setSize(size);
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (OutputStream out = session.openWrite("update", 0, size)) {
                Files.copy(apk.toPath(), out);
                session.fsync(out);
            }
            // explicit (our class) and mutable: the installer adds the status to it
            session.commit(PendingIntent.getBroadcast(m, id, new Intent(m, Status.class),
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT).getIntentSender());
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
            int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) { // Fire TV's "Do you want to install this update?"
                Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (ask != null) c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED) {
                String why = status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ? Update.HAND
                    : "Couldn't install the update: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                Toast.makeText(c, why, Toast.LENGTH_LONG).show();
            }
        }
    }
}
