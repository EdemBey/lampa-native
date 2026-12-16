package local.lampanative;

import static local.lampanative.Net.*;

import android.graphics.Color;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;

// Google's sign-in for TVs (DriveRows): the TV shows a code, the phone enters it at the site shown, and the TV asks
// every few seconds until it is approved. Drawn as Simkl's was, after online_mod.js trakt.login (23778-23835) and the
// CUB sign-in (SignIn). Back stops it (each step checks its level).
final class DriveSignIn extends Main.Part {
    final Runnable done;
    final TextView site = m.ux.text("", 30, Color.WHITE), code = m.ux.text("", 64, Color.WHITE);
    final ImageView qr;
    View level;
    DriveRows.Code c;
    long until;
    int every;

    DriveSignIn(Main m, Runnable done) {
        super(m);
        this.done = done;
        qr = new ImageView(m);
        qr.setVisibility(View.GONE);
    }

    void show() {
        LinearLayout list = m.pushList("Google Drive");
        level = m.pageTop;
        list.addView(m.ux.text("Open on your phone and enter the code:", 22, 0xffdddddd));
        list.addView(site);
        code.setTypeface(m.medium);
        code.setLetterSpacing(0.1f);
        code.setBackground(m.ux.shape(16 * m.dp, 0x14ffffff, 0x26ffffff));
        code.setPadding(m.dp(32), m.dp(4), m.dp(32), m.dp(4));
        LinearLayout.LayoutParams lp = Ui.wrap();
        lp.setMargins(0, m.dp(16), 0, m.dp(16));
        list.addView(code, lp);
        list.addView(qr, m.ux.qrBox()); // the same code as a link, for a phone's camera
        m.load(level, "Drive code", () -> {
            Answer a = Drive.code(m);
            if (a.code() != 200) throw new IOException("HTTP " + a.code());
            return DriveRows.code(a.body());
        }, got -> {
            c = got;
            until = System.currentTimeMillis() + got.expires() * 1000L;
            every = got.interval();
            site.setText(got.site());
            code.setText(got.user());
            m.ux.qr(qr, got.url());
            later();
        }, () -> close("Google did not answer"));
    }

    void later() {
        m.ui.postDelayed(this::ask, every * 1000L);
    }

    void ask() {
        if (!m.alive(level)) return;
        if (System.currentTimeMillis() > until) {
            close("The code expired, try again");
            return;
        }
        m.load(level, "Drive token", () -> Drive.token(m, c.device()), a -> {
            DriveRows.Auth got = a.code() == 200 ? DriveRows.Auth.of(a.body()) : null;
            if (got != null) {
                Drive.save(m, got);
                close("Google Drive connected");
                done.run();
                return;
            }
            switch (a.code() == 200 ? DriveRows.Poll.WAIT : DriveRows.poll(a.code(), a.body())) {
                case WAIT -> later();
                case SLOW -> {
                    every += 5; // slow_down: five seconds more, and wait them out
                    later();
                }
                case EXPIRED -> close("The code expired, try again");
                case FAILED -> close("Google did not answer");
            }
        }, this::later); // no answer at all: asked again, as the plugin's poll
    }

    // The plugin's stop(): the code goes away with a line saying how it ended
    void close(String said) {
        Toast.makeText(m, Lang.t(said), Toast.LENGTH_LONG).show();
        if (m.pageTop == level) m.back();
    }
}
