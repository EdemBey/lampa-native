package local.lampanative;

import static local.lampanative.Net.*;

import android.graphics.Color;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;

// Simkl's sign-in, online_mod.js trakt.login (23778-23835): the TV shows a code, the phone enters it at the site
// shown, and the TV asks every few seconds until it is approved. Drawn as the CUB sign-in (SignIn); the plugin's QR
// is left out as the plugin leaves it out where Lampa has no qrcode. Back stops it (each step checks its level).
final class SimklSignIn extends Main.Part {
    final Runnable done;
    final TextView site = m.ux.text("", 30, Color.WHITE), code = m.ux.text("", 64, Color.WHITE);
    View level;
    SimklRows.Code c;
    long until;
    int every;

    SimklSignIn(Main m, Runnable done) {
        super(m);
        this.done = done;
    }

    void show() {
        LinearLayout list = m.pushList("Simkl");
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
        m.load(level, "Simkl code", () -> {
            Answer a = Simkl.form(m, "/oauth2/device", SimklRows.deviceForm());
            if (a.code() != 200) throw new IOException("HTTP " + a.code());
            return SimklRows.code(a.body());
        }, got -> {
            c = got;
            until = System.currentTimeMillis() + got.expires() * 1000L;
            every = got.interval();
            site.setText(got.site());
            code.setText(got.user());
            later();
        }, () -> close("Simkl did not answer"));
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
        m.load(level, "Simkl token", () -> Simkl.form(m, "/oauth2/token", SimklRows.tokenForm(c.device())), a -> {
            SimklRows.Auth got = a.code() == 200 ? SimklRows.Auth.of(a.body()) : null;
            if (got != null) {
                Simkl.save(m, got);
                close("Simkl connected");
                done.run();
                return;
            }
            switch (a.code() == 200 ? SimklRows.Poll.WAIT : SimklRows.poll(a.code(), a.body())) {
                case WAIT -> later();
                case SLOW -> {
                    every += 5; // Simkl's rule: five seconds more, and wait them out
                    later();
                }
                case EXPIRED -> close("The code expired, try again");
                case FAILED -> close("Simkl did not answer");
            }
        }, this::later); // no answer at all: asked again, as the plugin's poll
    }

    // The plugin's stop(): the code goes away with a line saying how it ended
    void close(String said) {
        Toast.makeText(m, Lang.t(said), Toast.LENGTH_LONG).show();
        if (m.pageTop == level) m.back();
    }
}
