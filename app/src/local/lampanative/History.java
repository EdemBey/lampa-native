package local.lampanative;

import static local.lampanative.Net.*;

import android.animation.ObjectAnimator;
import android.graphics.Color;
import android.graphics.Rect;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import org.json.JSONArray;

/**
 * History: the tile that ends Continue browsing, the page of what you played here and in Lampa (newest first), and the sheet
 * on a row that marks it unwatched or removes it, with the worker call behind each.
 */
final class History extends Main.Part {
    History(Main m) {
        super(m);
    }

    static final String HISTORY = "history"; // the History tile's tag (Continue browsing's last)
    View historyTile;
    LinearLayout historyList; // the History page's, while open
    List<Cub.Played> historyShown = List.of(); // the cards' order: ≡ finds its place in it
    final List<ImageView> historyPics = new ArrayList<>();
    private ObjectAnimator glide;

    // Continue browsing's last tile: History.
    View historyTile(TextView rowTitle) {
        historyTile = m.ux.glyphTile("↺", 0xff9a9a9a, "History", "Played here and in Lampa", HISTORY, rowTitle, this::openHistory);
        return historyTile;
    }

    // History: what was played here and in Lampa, newest first, as posters by day, each title once (the worker's
    // /mine/history, asked each time it opens: ~16 KB). OK opens the film; ≡ marks it unwatched or removes it.
    void openHistory(View from) {
        m.openPage(from);
        historyPics.clear();
        ScrollView level = new ScrollView(m) {
            // The focused card's listener scrolls (glide): its row under the head bar, not behind it.
            @Override
            protected int computeScrollDeltaToGetChildRectOnScreen(Rect r) {
                return 0;
            }
        };
        historyList = m.pushList("History", historyPics, level);
        historyList.setClipChildren(false); // a focused card and its frame grow past their place (Discover does the same)
        historyList.setClipToPadding(false);
        level.setClipChildren(false);
        level.setClipToPadding(false);
        historyList.getChildAt(0).setVisibility(View.GONE); // the head bar says it (index kept: fillHistory)
        historyList.setPadding(m.dp(24) - m.halo, m.hero.headH() + m.dp(8), m.dp(24), m.dp(36));
        level.setBackground(m.hero.ground());
        m.hero.head(level, "History");
        historyList.addView(m.ux.text("Played here and in Lampa, newest first · ≡ marks one unwatched or removes it", 16,
            0xff9a9a9a));
        ((TextView) historyList.getChildAt(1)).setPadding(m.halo, 0, 0, 0);
        fillHistory(historyList, 0);
    }

    // History's rows (again after a change: focus on the row at that place).
    void fillHistory(LinearLayout list, int focus) {
        list.removeViews(2, list.getChildCount() - 2); // the title and its line stay
        historyPics.clear();
        Cub.Account a = m.account();
        boolean local = a == null && Home.worker.isEmpty() && !m.kids; // no worker: the device's own history
        TextView note = m.ux.text(a == null && !local ? "Sign in to CUB in Settings: History comes from your CUB account." : "Loading…",
            18, 0xffdddddd);
        note.setPadding(0, m.dp(16), 0, 0);
        list.addView(note);
        if (a == null && !local) return;
        View level = Ui.levelOf(list);
        int tz = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000;
        m.load(level, "history", () -> {
            HttpURLConnection c = open(Home.worker + "/mine/history?tz=" + tz, 20000);
            Answer r = send(a == null ? c : withCub(c, a), null, null);
            if (r.code() != 200) throw new Status(r.code());
            return Cub.history(r.body());
        }, items -> showHistory(list, note, items, focus), () -> note.setText("Can't load History. Back, then open it again."));
    }

    void showHistory(LinearLayout list, TextView note, List<Cub.Played> items, int focus) {
        if (items.isEmpty()) {
            list.removeView(note);
            list.addView(m.hero.emptyState("It's empty here", "The list is currently empty."));
            m.hero.keepFocus(Ui.levelOf(list));
            return;
        }
        list.removeView(note);
        int perRow = Math.max(5, (m.getResources().getDisplayMetrics().widthPixels - m.dp(48)) / (m.cardW + m.gap));
        List<Cub.Played> flat = new ArrayList<>();
        View first = null;
        for (Cub.Day day : Cub.days(items, ZoneId.systemDefault(), LocalDate.now())) {
            TextView name = m.ux.text(day.name(), 18, Color.WHITE);
            name.setTypeface(m.medium);
            name.setPadding(m.halo, m.dp(14), 0, 0);
            list.addView(name);
            LinearLayout line = null;
            View top = list.getChildCount() == 3 ? null : name; // the row's top on the screen; null: the page's start
            for (Cub.Played p : day.items()) {
                if (line == null || line.getChildCount() == perRow) {
                    line = m.ux.line();
                    line.setClipChildren(false);
                    line.setClipToPadding(false);
                    line.setPadding(0, m.dp(8), 0, m.dp(8));
                    list.addView(line);
                    if (day.items().get(0) != p) top = line; // the day's later lines
                }
                View card = m.filmPage.filmCard(p.card(), historyPics);
                ((TextView) ((LinearLayout) card).getChildAt(2)).setText(historyLine(p)); // the play's own line under the name
                card.setTag(p); // ≡ on it: historySheet
                View to = top;
                card.setOnFocusChangeListener((v, on) -> {
                    if (on) glide((ScrollView) list.getParent(), to == null ? 0 : to.getTop() - m.hero.headH() - m.dp(8));
                });
                line.addView(card);
                flat.add(p);
                if (flat.size() == focus + 1) first = card;
            }
        }
        historyShown = flat;
        (first != null ? first : list.getChildAt(list.getChildCount() - 1)).requestFocus();
    }

    // The page scrolls to y in 180 ms (the full look; a jump in the lighter ones, which animate nothing).
    private void glide(ScrollView sv, int y) {
        if (glide != null) glide.cancel();
        if (!Theme.hero() || !sv.isLaidOut()) {
            sv.post(() -> sv.scrollTo(0, y));
            return;
        }
        glide = ObjectAnimator.ofInt(sv, "scrollY", y).setDuration(180);
        glide.start();
    }

    // A History row's gray line: "S1 E6 and E7 · Watched · ★ Good · in Lampa", "Film · 1h 5m left".
    CharSequence historyLine(Cub.Played p) {
        SpannableStringBuilder s = new SpannableStringBuilder(!p.what().isEmpty() ? p.what()
            : p.card().type().equals("tv") ? "Series" : "Film");
        String left = Timeline.posterLeft(String.valueOf(p.left()));
        if (p.left() == 0) {
            s.append(" · ");
            int from = s.length();
            s.append("Watched");
            s.setSpan(new Ui.Tint(Home.GREEN, 0xff0a7d3e), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } else if (left != null) {
            s.append(" · ").append(left);
        }
        String[] g = Cub.posterGrade(m.cub.grades().get(Timeline.card(p.card())));
        if (g != null) {
            s.append(" · ");
            int from = s.length();
            s.append("★ ").append(g[1]);
            s.setSpan(new Ui.Tint(Color.parseColor(g[2]), 0xff111111), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (p.lampa()) s.append(" · in Lampa");
        return s;
    }

    // ≡ on a History row: its page, Mark unwatched (its points back to the start; Lampa takes them too), Remove (out
    // of CUB's history, so Lampa's too). Both are CUB's: the worker writes them.
    void historySheet(Cub.Played p) {
        boolean series = p.card().type().equals("tv");
        LinearLayout list = m.ux.sheet(p.card().name(), historyLine(p).toString(), null);
        list.addView(m.ux.sheetRow(series ? "Series page" : "Film page", null, null, v -> {
            m.closeOverlay();
            m.filmPage.showFilm(p.card(), null);
        }));
        list.addView(m.ux.divider());
        int at = historyShown.indexOf(p);
        if (!p.hashes().isEmpty()) {
            String body = new JSONArray(p.hashes()).toString();
            list.addView(m.ux.sheetRow("Mark unwatched", (p.what().isEmpty() ? "Back to the start" : p.what() + " back to the "
                + "start") + ", here and in Lampa", null, v -> historyChange("/mine/unwatch",
                ("{\"hashes\":" + body + "}").getBytes(StandardCharsets.UTF_8), at, p.hashes())));
        }
        list.addView(m.ux.sheetRow("Remove from history", "Lampa's history loses it too", null,
            v -> historyChange("/mine/unhistory/" + p.card().type() + "/" + p.card().id(), new byte[0], at, List.of())));
    }

    // A History change sent (204: CUB or the timeline took it), then the page and Home's rows again.
    // unwatched: the keys of the points taken back to the start: the marks kept here (and DDD's answers of this
    // session, which the worker's answers never overwrite) forget them, or the episodes would show Watched until the
    // app is closed.
    void historyChange(String path, byte[] body, int at, List<String> unwatched) {
        Cub.Account a = m.account();
        LinearLayout list = historyList;
        Toast.makeText(m, "Saving…", Toast.LENGTH_SHORT).show();
        m.load(null, "history change", () -> a == null && Home.worker.isEmpty() ? Workerless.post(path, body)
            : post(path, a, body, "application/json"), done -> {
            if (done != 204) {
                Toast.makeText(m, "CUB didn't take it. Try again.", Toast.LENGTH_LONG).show();
                return;
            }
            m.closeOverlay();
            Timeline.forget(m.marks, m.played, unwatched);
            m.filmPage.remark();
            if (list != null && m.alive(Ui.levelOf(list))) fillHistory(list, Math.max(0, at));
            m.loadMine(); // Continue browsing, the posters' badges
        }, () -> { });
    }
}
