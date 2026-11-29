package local.lampanative;

import static local.lampanative.Net.*;

import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A series' episode ratings (⋯ on its page): one grid, a season a row, every episode's score in its band; the focused
 * one's name, score, runtime and watch mark at the foot, OK opens its sources. IMDb's scores come in one answer (/ratings);
 * a series without them gets TMDB's from the /season of each row on the screen. The grid is one View (RatingsView).
 */
final class RatingsScreen extends Main.Part {
    final Film f;
    final Home.Card c;
    final Map<Integer, List<Film.Episode>> about = new HashMap<>(); // seasons read (/season), by number
    final Set<Integer> asked = new HashSet<>();
    boolean reading; // a /season is out: one at a time, however fast Down is held
    List<Ratings.Row> rows = List.of();
    String source = "IMDb";
    View level;
    RatingsView grid;
    final TextView[] chips = new TextView[4]; // the colours' key, by band
    TextView series; // "This series:" before it, when the bands are its own
    final TextView sub = m.ux.text("Loading…", 16, 0xff9a9a9a), title = m.ux.text("", 22, Color.WHITE),
        line = m.ux.text("", 16, 0xffdddddd);

    RatingsScreen(Main m, Film f, Home.Card c) {
        super(m);
        this.f = f;
        this.c = c;
    }

    void show() {
        LinearLayout screen = new LinearLayout(m);
        level = screen;
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setPadding(m.dp(60), m.dp(36), m.dp(60), 0);
        LinearLayout head = new LinearLayout(m);
        head.setGravity(Gravity.BOTTOM);
        LinearLayout words = new LinearLayout(m);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView name = line(m.ux.text(f.name(), 24, Color.WHITE));
        name.setTypeface(m.medium);
        words.addView(name);
        sub.setPadding(0, m.dp(2), 0, 0);
        words.addView(sub);
        head.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        series = m.ux.text("This series:", 15, 0xff9a9a9a);
        series.setVisibility(View.GONE);
        head.addView(series);
        String[] bands = Ratings.legend(Ratings.FIXED);
        for (int b = 3; b >= 0; b--) { // best first
            TextView chip = chips[b] = m.ux.text(bands[3 - b], 15, RatingsView.INK[b]);
            chip.setBackground(m.ux.shape(6 * m.dp, RatingsView.FILL[b], b == 0 ? 0x26ffffff : 0));
            chip.setPadding(m.dp(8), m.dp(2), m.dp(8), m.dp(2));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginStart(m.dp(8));
            head.addView(chip, lp);
        }
        screen.addView(head);
        grid = new RatingsView(m, m.medium, m.dp(128), this::foot); // 128: the rule and the foot under it
        grid.setOnClickListener(v -> {
            int[] at = grid.cell();
            if (at != null) m.sourcesScreen.showSources(f, c, at[0], at[1], null, false);
        });
        grid.setTag((Runnable) this::foot); // remark(): the marks came, or DDD's answer
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2);
        gp.topMargin = m.dp(22);
        screen.addView(grid, gp);
        View rule = new View(m);
        rule.setBackgroundColor(0x1affffff);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, Math.max(1, (int) m.dp));
        rp.topMargin = m.dp(28);
        screen.addView(rule, rp);
        title.setTypeface(m.medium);
        title.setPadding(0, m.dp(16), 0, 0);
        line.setPadding(0, m.dp(4), 0, 0);
        screen.addView(line(title), -1, -2); // full width: a new text redraws itself, no layout pass
        screen.addView(line(line), -1, -2);
        m.pushLevel(screen, "", List.of(), false);
        grid.requestFocus();
        m.load(level, "ratings " + f.imdb(), () -> {
            try {
                return Ratings.imdb(f.episodes(), new String(read(Ratings.url(f.imdb())), StandardCharsets.UTF_8));
            } catch (Status e) { // none of IMDb's (404), or the worker can't say
                return null;
            }
        }, got -> {
            if (got == null) tmdb();
            else fill(got, "IMDb");
        }, this::tmdb);
    }

    // None of IMDb's: TMDB's scores, read season by season (next())
    void tmdb() {
        fill(Ratings.blank(f.episodes(), -1), "TMDB");
    }

    private static TextView line(TextView t) {
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    // The grid with its rows, the foot on its first episode.
    void fill(List<Ratings.Row> got, String from) {
        rows = got;
        source = from;
        sub.setText(from + " rating of every episode · OK opens its sources");
        grid.set(rows);
        colours();
        foot();
    }

    // The bands by the scores read so far (Ratings.steps), and their key.
    void colours() {
        grid.steps = Ratings.steps(rows);
        String[] key = Ratings.legend(grid.steps);
        series.setVisibility(grid.steps == Ratings.FIXED ? View.GONE : View.VISIBLE);
        for (int b = 0; b < 4; b++) {
            chips[b].setText(key[3 - b]);
            chips[b].setVisibility(key[3 - b].isEmpty() ? View.GONE : View.VISIBLE);
        }
        grid.invalidate();
    }

    // The focused episode: "S5 E14 · Ozymandias", then its score, runtime and watch mark.
    void foot() {
        int[] at = grid.cell();
        if (at == null) return;
        Film.Episode e = Ratings.about(about.getOrDefault(at[0], List.of()), at[1], Ratings.before(rows, at[0]));
        int score = grid.score();
        title.setText(Ratings.title(at[0], at[1], e));
        line.setText(Ratings.line(source, score, score == Ratings.best(rows), e == null ? 0 : e.runtime(),
            Timeline.episodeMark(m.marks.get(Timeline.key(f, at[0], at[1])))));
        next();
    }

    // The next season to read (Ratings.next), while this page is the one shown: not behind its sources or DDD.
    void next() {
        if (reading || m.stopped || m.pageTop != level) return;
        boolean tmdb = source.equals("TMDB");
        int i = Ratings.next(rows, asked, grid.row, grid.firstRow, grid.lines(), tmdb);
        if (i < 0) return;
        Ratings.Row r = rows.get(i);
        reading = true;
        asked.add(r.season());
        m.load(level, "season " + c.id() + "/" + r.season(),
            () -> Film.season(new String(read(Film.seasonUrl(c, r.season())), StandardCharsets.UTF_8)), got -> {
                reading = false;
                // without overviews and stills: kept while the page is open, behind DDD too
                List<Film.Episode> kept = new ArrayList<>(got.size());
                for (Film.Episode e : got) kept.add(new Film.Episode(e.number(), e.name(), e.runtime(), "", "", "", e.vote()));
                about.put(r.season(), kept);
                if (tmdb) {
                    Ratings.fill(r, got, Ratings.before(rows, r.season()));
                    colours();
                }
                foot();
            }, () -> {
                reading = false;
                if (tmdb) sub.setText("TMDB didn't answer for every season. Back, then open it again.");
                next();
            });
    }
}
