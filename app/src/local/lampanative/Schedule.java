package local.lampanative;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Schedule as a month's calendar (the owner's ask, 2026-12-09): seven days a row, a day's cell names the episodes of
 * the series you watch that air on it, the aired ones dimmed. OK on a day lists them by name, and OK
 * on one opens its series.
 */
final class Schedule {
    private Schedule() {}

    private static final int POSTERS = 3; // places for posters in a cell; the last one counts the rest ("+3")
    private static final int PW = 32; // a poster's width, dp: three and their gaps across a cell

    static void show(Main m, View from) {
        m.openPage(from);
        LinearLayout list = m.tabPage("Coming up");
        List<Cub.Coming> coming = m.cub.coming();
        if (coming.isEmpty()) {
            list.addView(m.ux.text("Nothing new for the series you watch in the next four weeks.", 16, 0xff9a9a9a));
            return;
        }
        Map<String, List<Cub.Coming>> byDay = new HashMap<>();
        for (Cub.Coming x : coming) byDay.computeIfAbsent(x.date(), d -> new ArrayList<>()).add(x);
        LinearLayout names = new LinearLayout(m);
        for (DayOfWeek d : DayOfWeek.values()) { // Monday first, as ScheduleRows.days
            TextView t = m.ux.text(Cub.cap(d.getDisplayName(TextStyle.SHORT, Lang.locale())), 14, 0xff9a9a9a);
            t.setPadding(m.dp(10), m.dp(12), 0, m.dp(6)); // below the garland's lamps
            names.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        list.addView(names);
        LocalDate today = LocalDate.now();
        List<LocalDate> days = ScheduleRows.days(today);
        LinearLayout week = null;
        List<ImageView> pics = new ArrayList<>(); // loaded near the screen and dropped with the page, as every picture
        View before = null, ahead = null; // the focus: today's day or the first one after it, else the last before
        for (int i = 0; i < days.size(); i++) {
            LocalDate d = days.get(i);
            if (i % 7 == 0) {
                week = new LinearLayout(m);
                list.addView(week, new LinearLayout.LayoutParams(-1, m.dp(104)));
            }
            List<Cub.Coming> here = byDay.getOrDefault(d.toString(), List.of());
            // the month is named where it starts, and on the grid's first day
            String day = i == 0 || d.getDayOfMonth() == 1 ? d.format(DateTimeFormatter.ofPattern("d MMM", Lang.locale()))
                : String.valueOf(d.getDayOfMonth());
            // one episode: its number under the poster; several: their posters say which, the sheet names them
            SpannableStringBuilder line = new SpannableStringBuilder();
            if (here.size() == 1) {
                Cub.Coming x = here.get(0);
                line.append(Timeline.nextShown(x.what()));
                if (x.state().equals("out")) { // out in your voice
                    line.setSpan(new Ui.Tint(Home.GREEN, 0xff0a7d3e), 0, line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            LinearLayout cell = m.ux.row(day, line, here.isEmpty() ? null : v -> open(m, here));
            cell.setPadding(m.dp(8), m.dp(5), m.dp(4), m.dp(4));
            cell.setGravity(Gravity.TOP);
            TextView title = (TextView) cell.getChildAt(0), detail = (TextView) cell.getChildAt(1);
            title.setTextSize(14);
            if (d.isBefore(today)) title.setAlpha(0.5f);
            detail.setTextSize(11);
            detail.setPadding(0, m.dp(2), 0, 0);
            detail.setTextColor(new android.content.res.ColorStateList(new int[][] {Main.FOCUSED, {}}, new int[] {0xff111111, 0xffe0e0e0}));
            if (!here.isEmpty()) {
                // the posters, as many as the cell holds; the last place counts the rest ("+3")
                LinearLayout strip = new LinearLayout(m);
                strip.setGravity(Gravity.CENTER_VERTICAL);
                strip.setDuplicateParentStateEnabled(true);
                for (int j = 0; j < here.size() && j < POSTERS; j++) {
                    Cub.Coming x = here.get(j);
                    LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(m.dp(PW), m.dp(PW * 3 / 2));
                    at.setMarginEnd(m.dp(3));
                    if (j == POSTERS - 1 && here.size() > POSTERS) {
                        TextView more = m.ux.text("+" + (here.size() - j), 13, 0xffe0e0e0);
                        more.setGravity(Gravity.CENTER);
                        more.setTextColor(detail.getTextColors());
                        more.setDuplicateParentStateEnabled(true);
                        strip.addView(more, at);
                        break;
                    }
                    ImageView poster = m.pix.picture(TmdbGuard.has(x.card().poster()) ? Main.POSTER + x.card().poster() : null, pics, 3 * m.dp);
                    if (x.state().equals("aired")) poster.setAlpha(0.45f);
                    strip.addView(poster, at);
                }
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
                sp.topMargin = m.dp(3);
                cell.addView(strip, 1, sp);
            }
            cell.setSelected(d.equals(today)); // today's cell is lit (the row's selected shape)
            cell.setFocusable(!here.isEmpty());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            lp.setMargins(m.dp(2), m.dp(2), m.dp(2), m.dp(2));
            week.addView(cell, lp);
            if (here.isEmpty()) continue;
            if (d.isBefore(today)) before = cell;
            else if (ahead == null) ahead = cell;
        }
        m.pictures = pics;
        View focus = ahead != null ? ahead : before;
        if (focus != null) list.post(focus::requestFocus);
    }

    // A day's episodes by name, one too (its cell has room for the poster and the number only): OK opens the series
    private static void open(Main m, List<Cub.Coming> here) {
        LocalDate d = Cub.date(here.get(0).date());
        LinearLayout sheet = m.ux.sheet(d == null ? here.get(0).date() : d.format(DateTimeFormatter.ofPattern("d MMMM", Lang.locale())), null, null);
        for (Cub.Coming x : here) {
            sheet.addView(m.ux.sheetRow(x.card().name(), Timeline.nextShown(x.what()), null, v -> {
                m.closeOverlay();
                m.filmPage.showFilm(x.card(), null);
            }));
        }
    }
}
