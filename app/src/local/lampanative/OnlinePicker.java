package local.lampanative;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;

/**
 * One of our own balancers' lists (Alloha, HDrezka, Turbo) for a film or an episode, drawn as Lampa's Online Mod page
 * (its sizes are the plugin's and Lampa's CSS in em, 1 em = 1920 / 84.17 = 22.8 px = 11.4 dp): the film's info at the
 * left, the Balancer and Filter pills and a card a voice at the right, side sheets for both. OK on a row asks the
 * balancer for the link and DDD plays it. The rows and the link come from Online, which TorBox's sources know nothing of.
 */
final class OnlinePicker extends Main.Part {
    OnlinePicker(Main m) {
        super(m);
    }

    private static final float EM = 11.4f; // dp

    // The balancer's own label (Online.Provider.name: "Alloha", "HDrezka"), "Online" when it gave none.
    static String label(Online.Provider p) {
        String name = p.name();
        return name == null || name.isEmpty() ? "Online" : name;
    }

    private Film film;
    private Home.Card card;
    private int season, episode;
    private Online.Provider provider;
    private List<OnlineList.Group> groups = List.of();
    private String voice = "", quality = ""; // the Filter's choices; "" all, best
    private int generation; // a list asked for before a new balancer was picked is dropped
    private boolean touched; // a key pressed: the list's arrival leaves focus where the user put it
    private View root, firstPill;
    private TextView heading;
    private LinearLayout rows;
    private TextView balancerChip, filterChip;
    private int pillId = View.generateViewId(), filterId = View.generateViewId();

    static final String TORBOX = "TorBox"; // the worker's list, a choice of the Balancer sheet beside the providers

    // The list straight from the sources button: the balancer chosen last (the plugin's online_mod_balanser, one for all
    // titles), else the first.
    void open(Film f, Home.Card c, int season, int episode) {
        List<Online.Provider> all = Online.all();
        String name = OnlineList.balancer(m.kept("online").getString("balancer", ""), all.stream().map(OnlinePicker::label).collect(Collectors.toList()));
        show(f, c, season, episode, name, all.stream().filter(x -> label(x).equals(name)).findFirst().orElse(all.get(0)));
    }

    // source: the label its button showed. The list is a level of its own (Back goes back to the sources).
    void show(Film f, Home.Card c, int season, int episode, String source, Online.Provider p) {
        film = f;
        card = c;
        this.season = season;
        this.episode = episode;
        provider = p;
        quality = m.kept("online").getString("quality", ""); // the plugin's video_quality_default: one for all titles
        voice = "";
        int screenW = m.getResources().getDisplayMetrics().widthPixels;
        FrameLayout top = new FrameLayout(m) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent e) {
                touched = true;
                return super.dispatchKeyEvent(e);
            }
        };
        root = top;
        top.setBackgroundColor(0xe0000000); // a plain scrim over the dimmed backdrop (Lampa's page is darker still, no blur pass): the rows read the same on a bright backdrop
        LinearLayout both = new LinearLayout(m);
        both.setPadding(m.dp(19), Theme.hero() ? m.hero.headH() + m.dp(4) : m.dp(40), 0, 0); // under the head bar
        List<ImageView> pics = new ArrayList<>();
        both.addView(infoPanel(f, c, pics), new LinearLayout.LayoutParams((int) (screenW * 0.27f) - m.dp(19), -1));
        LinearLayout right = Ui.trapped(m); // Left and Right never leave it
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(m.dp(EM * 1.5f), 0, m.dp(EM * 1.5f), 0);
        LinearLayout controls = new LinearLayout(m);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        TextView[] chip = new TextView[1];
        // Lampa's first pill, the magnifier and the query: not a button here (the search is the film's), so no focus
        View query = pill("", f.name(), View.generateViewId(), chip, null);
        query.setFocusable(false);
        LinearLayout q = (LinearLayout) query;
        q.removeViewAt(0);
        q.addView(new Magnifier(m), 0, new LinearLayout.LayoutParams(m.dp(20), m.dp(20)));
        controls.addView(query);
        firstPill = pill("Balancer", label(p), pillId, chip, v -> balancerSheet());
        balancerChip = chip[0];
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(-2, -2);
        first.setMarginStart(m.dp(EM));
        controls.addView(firstPill, first);
        View filter = pill("Filter", OnlineList.summary("", quality), filterId, chip, v -> filterSheet());
        filterChip = chip[0];
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
        gap.setMarginStart(m.dp(EM));
        controls.addView(filter, gap);
        right.addView(controls, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(m);
        sv.setSmoothScrollingEnabled(false);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        rows = new LinearLayout(m);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipToPadding(false); // the focused card draws into the padding
        rows.setPadding(m.dp(EM), m.dp(EM * 1.5f), m.dp(EM), m.dp(36)); // room for the focused card's widening
        sv.addView(rows);
        LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(-1, 0, 1);
        right.addView(sv, under);
        both.addView(right, new LinearLayout.LayoutParams(0, -1, 1));
        top.addView(both, -1, -1);
        // The film's backdrop (FilmPage's loader: dimmed, faded to the ground at the left and bottom) is the page's ground
        m.pushLevel(top, c.backdrop(), pics, true);
        m.hero.head(top, "Online Mod"); // theme: the reference's bar over the list
        firstPill.requestFocus();
        load();
    }

    // The film as Lampa's explorer card: poster, year line, score, rating; title, the line, the overview.
    private LinearLayout infoPanel(Film f, Home.Card c, List<ImageView> pics) {
        LinearLayout left = new LinearLayout(m);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(m);
        head.addView(m.pix.picture(TmdbGuard.has(c.poster()) ? Main.POSTER + c.poster() : null, pics, 3.4f * m.dp), new LinearLayout.LayoutParams(m.dp(80), m.dp(120)));
        LinearLayout body = new LinearLayout(m);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(m.dp(EM * 1.5f), m.dp(8), 0, 0);
        body.addView(m.ux.text(c.year(), 13, 0xffdddddd));
        if (c.score() > 0) {
            TextView star = m.ux.text("★ " + c.score() / 10 + "." + c.score() % 10, 17, 0xffffffff);
            star.setTypeface(m.medium);
            star.setPadding(0, m.dp(EM), 0, 0);
            body.addView(star);
        }
        if (!f.cert().isEmpty()) {
            TextView age = m.ux.text(f.cert(), 10, 0xffffffff);
            age.setBackground(outline(0, 0xffffffff, 2.3f, 2.3f));
            age.setPadding(m.dp(3), m.dp(2), m.dp(3), m.dp(2));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = m.dp(EM * 1.4f);
            body.addView(age, lp);
        }
        head.addView(body);
        left.addView(head);
        TextView name = heading = m.ux.text(film.heading(season, episode), 26, 0xffffffff);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setPadding(0, m.dp(EM * 3.3f), 0, m.dp(4));
        left.addView(name);
        left.addView(m.ux.text(f.line(), 12, 0xffdddddd));
        TextView descr = m.ux.text(f.overview(), 13, 0xffcccccc);
        descr.setPadding(0, m.dp(EM * 1.5f), 0, 0);
        descr.setMaxLines(6);
        descr.setEllipsize(TextUtils.TruncateAt.END);
        left.addView(descr);
        return left;
    }

    // .simple-button--filter: a glass pill (white under focus), its label and a small gray chip of the choice.
    private View pill(String label, String value, int id, TextView[] chipOut, View.OnClickListener act) {
        LinearLayout b = new LinearLayout(m);
        b.setId(id);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(m.dp(EM * 1.4f), 0, m.dp(EM * 1.2f), 0);
        b.setMinimumHeight(m.dp(40));
        b.setBackground(m.ux.glass(m.pill, 0x1affffff, Theme.edge()));
        b.setFocusable(true);
        b.setOnClickListener(act);
        ColorStateList ink = new ColorStateList(new int[][] {Main.FOCUSED, {}}, new int[] {0xff111111, 0xffffffff});
        TextView t = m.ux.text(label, 15, 0xffffffff);
        t.setTextColor(ink);
        t.setDuplicateParentStateEnabled(true);
        b.addView(t);
        TextView chip = m.ux.text(value, 11, 0xffffffff);
        chip.setTextColor(ink);
        chip.setBackground(outline(0x59808080, 0, 0, 3.4f));
        chip.setPadding(m.dp(5), m.dp(2), m.dp(5), m.dp(2));
        chip.setSingleLine();
        chip.setMaxWidth(m.dp(220));
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(m.dp(EM * 0.7f));
        b.addView(chip, lp);
        chipOut[0] = chip;
        return b;
    }

    // A rounded shape: fill, and a stroke (dp) when it has a width.
    GradientDrawable outline(int fill, int stroke, float width, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusDp * m.dp);
        if (width > 0) d.setStroke(Math.max(1, Math.round(width * m.dp)), stroke);
        return d;
    }

    // The balancer's search (~1-3 s), off the UI thread; a pick of another balancer asks again.
    private void load() {
        int mine = ++generation;
        Online.Provider p = provider;
        String name = label(p);
        rows.removeAllViews();
        rows.addView(m.ux.text("Searching " + name + "…", 18, 0xff9a9a9a)); // no spinner: nothing runs per frame
        long t = System.currentTimeMillis();
        m.load(root, "online " + name, () -> {
            try {
                return p.find(film, card, season, episode);
            } catch (LinkageError e) { // a platform call this Android lacks: the list says it can't be reached, not "Searching…" for good
                throw new IllegalStateException(e);
            }
        }, found -> {
            if (mine != generation) return;
            groups = OnlineList.group(found == null ? List.of() : found);
            if (!voice.isEmpty() && groups.stream().noneMatch(g -> g.voice().equals(voice))) voice = "";
            Log.i(Main.TAG, name + " " + groups.size() + " voices in " + (System.currentTimeMillis() - t) + " ms");
            fill(!touched);
        }, () -> {
            if (mine != generation) return;
            groups = List.of();
            empty("Can't reach " + name + ". Pick another Balancer, or press Back.");
        });
    }

    private void empty(String why) {
        rows.removeAllViews();
        TextView title = m.ux.text("Empty", 26, 0xffbbbbbb);
        title.setPadding(0, m.dp(EM * 3), 0, m.dp(8));
        rows.addView(title);
        rows.addView(m.ux.text(why, 17, 0xffbbbbbb));
    }

    // A balancer that failed on a human check (Online.Provider.check): the button to pass it by hand, and the search again after.
    private void offerCheck() {
        Online.Check check = provider.check();
        if (check == null) return;
        TextView[] chip = new TextView[1];
        View b = pill("Pass the check", "", View.generateViewId(), chip, v -> TurboCheck.open(m, check, () -> {
            if (m.alive(root)) load();
        }));
        chip[0].setVisibility(View.GONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = m.dp(EM * 1.5f);
        rows.addView(b, lp);
        b.requestFocus();
    }

    // The rows for the groups and the Filter now: a card a voice, at the quality chosen.
    private void fill(boolean focusFirst) {
        filterChip.setText(OnlineList.summary(voice, quality));
        balancerChip.setText(label(provider));
        rows.removeAllViews();
        String name = label(provider);
        List<View> made = new ArrayList<>();
        int mark = percent();
        for (OnlineList.Group g : groups) {
            if (!voice.isEmpty() && !g.voice().equals(voice)) continue;
            Online.Row r = OnlineList.pick(g, quality);
            String title = g.voice().isEmpty() ? film.heading(season, episode) : g.voice();
            made.add(row(title, OnlineList.info(g, r, film.name(), name), mark, v -> link(r, g.rows(), provider, film, card, season, episode, root)));
        }
        if (made.isEmpty()) {
            String why = provider.problem();
            empty(why != null ? why : "On request (" + film.heading(season, episode) + ") nothing found on " + name + ".");
            if (why != null) Toast.makeText(m, why, Toast.LENGTH_LONG).show();
            offerCheck();
            return;
        }
        for (View v : made) rows.addView(v);
        // Down from the pills lands on the first card, Up from it on the Balancer pill
        made.get(0).setId(View.generateViewId());
        made.get(0).setNextFocusUpId(pillId);
        firstPill.setNextFocusDownId(made.get(0).getId());
        root.findViewById(filterId).setNextFocusDownId(made.get(0).getId());
        if (focusFirst) made.get(0).requestFocus();
    }

    // How far in the film or episode is (Lampa keeps one point for all voices), 0: not started.
    private int percent() {
        Timeline.Point at = m.marks.get(Timeline.key(film, season, episode));
        if (Timeline.state(at) == Timeline.State.NONE) return 0;
        return Math.max(1, Math.max(at.percent(), at.duration() > 0 ? at.time() * 100 / at.duration() : 0));
    }

    // .online: a dark card (30 %), the play circle, the title 1.6 em, the info line under it; the progress line along
    // the bottom edge; under focus a 2.3 dp white outline instead of a fill.
    private View row(String title, String info, int percent, View.OnClickListener act) {
        Line r = new Line(m, m.dp, percent);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(m.dp(EM * 1.2f), m.dp(EM * 1.2f), m.dp(EM * 1.2f), m.dp(EM * 1.2f));
        StateListDrawable bg = new StateListDrawable();
        bg.addState(Main.FOCUSED, outline(0x4d000000, 0xffffffff, 2.3f, 3.4f));
        bg.addState(new int[0], outline(0x4d000000, 0, 0, 3.4f));
        r.setBackground(bg);
        r.setFocusable(true);
        r.setOnClickListener(act);
        r.setTag((Runnable) () -> { // remark(): DDD's or the worker's point came while the list is open
            r.percent = percent();
            r.invalidate();
        });
        // .online.focus: the card widens 0.8 em each side (margin -0.8 em) and its text keeps its place (padding 1.8 em)
        r.setOnFocusChangeListener((v, on) -> {
            LinearLayout.LayoutParams l = (LinearLayout.LayoutParams) v.getLayoutParams();
            int side = on ? -m.dp(EM * 0.8f) : 0;
            l.setMarginStart(side);
            l.setMarginEnd(side);
            int pad = m.dp(EM * (on ? 1.8f : 1.2f));
            v.setPadding(pad, m.dp(EM * 1.2f), pad, m.dp(EM * 1.2f));
            v.setLayoutParams(l);
        });
        r.addView(new Play(m), new LinearLayout.LayoutParams(m.dp(EM * 2.4f), m.dp(EM * 2.4f)));
        LinearLayout words = new LinearLayout(m);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(m.dp(EM * 0.8f), 0, 0, 0);
        TextView t = m.ux.text(title, 20, 0xffffffff);
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(t);
        TextView i = m.ux.text(info, 14, 0xffdddddd); // Lampa's 1 em is 11 dp: read from a sofa, 14 sp
        i.setSingleLine();
        i.setEllipsize(TextUtils.TruncateAt.END);
        i.setPadding(0, m.dp(4), 0, 0);
        words.addView(i);
        r.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = m.dp(EM);
        r.setLayoutParams(lp);
        return r;
    }

    // A card with Lampa's .time-line along its bottom edge: the track over the whole width, the part watched in gold.
    private static final class Line extends LinearLayout {
        int percent;
        private final float bar;
        private final Paint paint = new Paint();

        Line(Context c, float dp, int percent) {
            super(c);
            this.percent = percent;
            bar = 3.4f * dp;
        }

        @Override
        protected void dispatchDraw(Canvas cv) {
            super.dispatchDraw(cv);
            if (percent <= 0) return;
            float w = getWidth(), b = getHeight();
            paint.setColor(0x2effffff);
            cv.drawRect(0, b - bar, w, b, paint);
            paint.setColor(Theme.accent());
            cv.drawRect(0, b - bar, w * Math.min(percent, 100) / 100f, b, paint);
        }
    }

    // The search pill's magnifier: a ring and a handle.
    private static final class Magnifier extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Magnifier(Context c) {
            super(c);
            paint.setColor(0xffffffff);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float s = getWidth() / 24f;
            paint.setStrokeWidth(2.4f * s);
            cv.drawCircle(10 * s, 10 * s, 7 * s, paint);
            cv.drawLine(15.5f * s, 15.5f * s, 21 * s, 21 * s, paint);
        }
    }

    // The plugin's play icon: a white ring and triangle (its 128-unit SVG).
    private static final class Play extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path tri = new Path();

        Play(Context c) {
            super(c);
            paint.setColor(0xffffffff);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float s = getWidth() / 128f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(16 * s);
            cv.drawCircle(64 * s, 64 * s, 56 * s, paint);
            tri.rewind();
            tri.moveTo(90.5f * s, 64.4f * s);
            tri.lineTo(50 * s, 87.8f * s);
            tri.lineTo(50 * s, 41 * s);
            tri.close();
            paint.setStyle(Paint.Style.FILL);
            cv.drawPath(tri, paint);
        }
    }

    private void balancerSheet() {
        List<Online.Provider> all = Online.all();
        List<String[]> items = new ArrayList<>();
        int now = 0;
        for (int i = 0; i < all.size(); i++) {
            items.add(new String[] {label(all.get(i)), null});
            if (all.get(i) == provider || all.get(i).name().equals(provider.name())) now = i;
        }
        boolean torbox = !Home.worker.isEmpty() && !m.kids; // what the sources button opened before: its own page
        if (torbox) items.add(new String[] {TORBOX, "Torrents through the worker"});
        sheet("Balancer", items, now, i -> {
            if (i == all.size()) {
                m.kept("online").edit().putString("balancer", TORBOX).apply();
                m.popLevel(false); // no backdrop: the TorBox list goes straight on top
                m.sourcesScreen.showSources(film, card, season, episode, null, false);
                return;
            }
            if (all.get(i) == provider) return;
            provider = all.get(i);
            m.kept("online").edit().putString("balancer", label(provider)).apply();
            voice = "";
            balancerChip.setText(label(provider));
            filterChip.setText(OnlineList.summary("", quality));
            load();
        });
    }

    // The film's seasons (a series only): what the Filter's Season switches between.
    private void seasonSheet() {
        List<Film.Season> seasons = film.episodes();
        List<String[]> v = new ArrayList<>();
        int now = 0;
        for (int i = 0; i < seasons.size(); i++) {
            if (seasons.get(i).number() == season) now = i;
            v.add(new String[] {"Season " + seasons.get(i).number(), seasons.get(i).episodes() + " episodes"});
        }
        sheet("Season", v, now, i -> {
            Film.Season s = seasons.get(i);
            if (s.number() == season) return;
            episode = OnlineList.episodeIn(episode, s.episodes());
            season = s.number();
            voice = "";
            heading.setText(film.heading(season, episode));
            load();
        });
    }

    // Reset filter, Balancer, Season, Translation, Default video quality, as Online Mod's: Season for a series, Translation with several voices, quality with any.
    private Runnable subBack; // set while a Filter row opens its list: that list's Back

    private void filterSheet() {
        List<String[]> items = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        items.add(new String[] {"Reset filter", null});
        acts.add(() -> {
            voice = "";
            quality = "";
            m.kept("online").edit().remove("quality").apply();
            fill(false);
        });
        items.add(new String[] {"Balancer", label(provider)});
        acts.add(this::balancerSheet);
        if (season > 0 && film.episodes().size() > 1) {
            items.add(new String[] {"Season", String.valueOf(season)});
            acts.add(this::seasonSheet);
        }
        if (groups.size() > 1) {
            items.add(new String[] {"Translation", voice.isEmpty() ? "All" : voice});
            acts.add(() -> {
                List<String[]> v = new ArrayList<>();
                v.add(new String[] {"All", null});
                int now = 0;
                for (OnlineList.Group g : groups) {
                    if (g.voice().equals(voice)) now = v.size();
                    v.add(new String[] {g.voice().isEmpty() ? film.name() : g.voice(), null});
                }
                int at = now;
                sheet("Translation", v, at, i -> {
                    voice = i == 0 ? "" : groups.get(i - 1).voice();
                    fill(false);
                });
            });
        }
        List<String> q = new ArrayList<>();
        for (OnlineList.Group g : groups) for (String s : OnlineList.qualities(g.rows())) if (!q.contains(s)) q.add(s);
        q.sort((a, b) -> Integer.compare(OnlineList.number(b), OnlineList.number(a)));
        if (!q.isEmpty()) {
            items.add(new String[] {"Default video quality", quality.isEmpty() ? "Best" : quality});
            acts.add(() -> {
                List<String[]> v = new ArrayList<>();
                v.add(new String[] {"Best", null});
                for (String s : q) v.add(new String[] {s, null});
                sheet("Default video quality", v, quality.isEmpty() ? 0 : q.indexOf(quality) + 1, i -> {
                    quality = i == 0 ? "" : q.get(i - 1);
                    m.kept("online").edit().putString("quality", quality).apply();
                    fill(false);
                });
            });
        }
        sheet("Filter", items, -1, i -> {
            subBack = this::filterSheet; // Back in the second list returns here, not out of every sheet
            acts.get(i).run();
            subBack = null;
        });
    }

    // .selectbox: a dark sheet on the right (35 % of the width, the page behind it at 55 % black), its title 2.2 em, items
    // of a title and a gray value, the current one marked, the focused one a white pill. A pick closes it (focus goes back
    // to the pill) and then runs.
    void sheet(String title, List<String[]> items, int checked, IntConsumer pick) {
        int screenW = m.getResources().getDisplayMetrics().widthPixels;
        FrameLayout scrim = new FrameLayout(m);
        scrim.setBackgroundColor(0x8c000000);
        LinearLayout panel = Ui.trapped(m);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(0xfc101218);
        TextView head = m.ux.text(title, 25, 0xffffffff);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setPadding(m.dp(EM * 2), m.dp(EM * 2), m.dp(EM * 2), m.dp(EM * 2.5f));
        panel.addView(head);
        ScrollView sv = new ScrollView(m);
        sv.setSmoothScrollingEnabled(false);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(m);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, m.dp(36));
        sv.addView(list);
        panel.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        View[] views = new View[items.size()];
        for (int i = 0; i < items.size(); i++) {
            int at = i;
            views[i] = sheetItem(items.get(i)[0], items.get(i)[1], i == checked, v -> {
                m.closeOverlay();
                pick.accept(at);
            });
            list.addView(views[i]);
        }
        scrim.addView(panel, new FrameLayout.LayoutParams((int) (screenW * 0.35f), -1, Gravity.END));
        Runnable back = subBack;
        m.showOverlay(scrim, new FrameLayout.LayoutParams(-1, -1), null);
        m.overlayBack = back;
        views[Math.max(0, checked)].requestFocus();
    }

    private View sheetItem(String title, String value, boolean checked, View.OnClickListener act) {
        LinearLayout it = new LinearLayout(m);
        it.setGravity(Gravity.CENTER_VERTICAL);
        it.setFocusable(true);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(Main.FOCUSED, outline(0xffffffff, 0, 0, EM));
        it.setBackground(bg);
        it.setPadding(m.dp(EM * 1.5f), m.dp(EM * 1.4f), m.dp(EM * 1.5f), m.dp(EM * 1.4f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(m.dp(EM), 0, m.dp(EM), m.dp(3.4f));
        it.setLayoutParams(lp);
        it.setOnClickListener(act);
        LinearLayout words = new LinearLayout(m);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setDuplicateParentStateEnabled(true); // its texts follow the item's focus through it
        TextView t = m.ux.text(title, 16, 0xffffffff);
        t.setTextColor(new ColorStateList(new int[][] {Main.FOCUSED, {}}, new int[] {0xff111111, 0xffffffff}));
        t.setDuplicateParentStateEnabled(true);
        words.addView(t);
        if (value != null) {
            TextView v = m.ux.text(value, 13, 0xffb4b4b4);
            v.setTextColor(new ColorStateList(new int[][] {Main.FOCUSED, {}}, new int[] {0xff4a4a4a, 0xffb4b4b4}));
            v.setDuplicateParentStateEnabled(true);
            v.setPadding(0, m.dp(4), 0, 0);
            words.addView(v);
        }
        it.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        if (checked) {
            TextView ok = m.ux.text("✓", 20, 0xffffffff);
            ok.setTextColor(new ColorStateList(new int[][] {Main.FOCUSED, {}}, new int[] {0xff111111, 0xffffffff}));
            ok.setDuplicateParentStateEnabled(true);
            it.addView(ok);
        }
        return it;
    }

    // Continue: the balancer's rows again, the voice played last (the first when it is gone), at the best quality.
    void replay(Film f, Home.Card c, int season, int episode, String provider, String voice, View level) {
        Online.Provider p = Online.all().stream().filter(x -> x.name().equals(provider)).findFirst().orElse(null);
        if (p == null || m.asking) return;
        m.asking = true;
        Toast.makeText(m, "Getting the link…", Toast.LENGTH_SHORT).show();
        m.async(() -> {
            List<OnlineList.Group> gs = List.of();
            try {
                gs = OnlineList.group(p.find(f, c, season, episode));
            } catch (Throwable e) { // an Error must still reach the ui.post that clears asking
                Log.w(Main.TAG, "replay " + provider, e);
            }
            List<OnlineList.Group> found = gs;
            m.ui.post(() -> {
                m.asking = false;
                if (found.isEmpty()) {
                    Toast.makeText(m, "Nothing found on " + provider + ".", Toast.LENGTH_LONG).show();
                    return;
                }
                OnlineList.Group g = found.stream().filter(x -> x.voice().equals(voice)).findFirst().orElse(found.get(0));
                link(OnlineList.pick(g, ""), g.rows(), p, f, c, season, episode, level);
            });
        });
    }

    // OK: the balancer's link, asked off the UI thread (a chain of two requests at it), then DDD through
    // Playback.startPlayer, the source list's own path. m.asking: a second OK meanwhile starts nothing.
    void link(Online.Row r, List<Online.Row> voiceRows, Online.Provider p, Film f, Home.Card c, int season, int episode, View level) {
        if (m.asking) {
            Toast.makeText(m, "Still getting the link…", Toast.LENGTH_SHORT).show();
            return;
        }
        m.asking = true;
        Toast.makeText(m, "Getting the link…", Toast.LENGTH_SHORT).show();
        m.async(() -> {
            String url;
            Map<String, String> h = Map.of();
            List<Online.Track> subs = List.of();
            try {
                url = p.link(r);
                if (url != null && !url.isEmpty()) {
                    // link() has signed it: what its requests need (the row's own, while the provider has none)
                    Map<String, String> signed = p.headers(r);
                    h = signed != null && !signed.isEmpty() ? signed : r.headers();
                    if (h == null) h = Map.of();
                    // The player's quality menu (the plugin's X-DDD-Quality): the provider's list, else the voice's other
                    // rows' links (a row a quality). Not through the proxy: its rows share one signed session, one link each.
                    List<Online.Track> qs = new ArrayList<>(p.qualities(r));
                    if (qs.isEmpty() && !PlayProxy.owns(url) && voiceRows.size() > 1) {
                        qs.add(new Online.Track(r.quality(), url));
                        for (Online.Row o : voiceRows.subList(0, Math.min(voiceRows.size(), 8))) {
                            if (o == r || qs.stream().anyMatch(t -> t.label().equals(o.quality()))) continue;
                            String u = p.link(o);
                            if (u != null && !u.isEmpty()) qs.add(new Online.Track(o.quality(), u));
                        }
                        qs.sort((a, b) -> Integer.compare(OnlineList.number(b.label()), OnlineList.number(a.label())));
                    }
                    String menu = DddExtras.qualityJson(qs, url);
                    h = DddExtras.withQuality(h, menu);
                    subs = p.subtitles(r);
                    Log.i(Main.TAG, label(p) + " link: " + qs.size() + " qualities" + (menu == null ? " (no menu)" : "") + ", "
                        + subs.size() + " subtitles");
                }
            } catch (Throwable e) { // an Error must still reach the ui.post that clears asking
                Log.w(Main.TAG, "link " + r.name(), e);
                url = null;
            }
            String got = url;
            String why = p.problem();
            Map<String, String> headers = h;
            List<Online.Track> subtitles = subs;
            m.ui.post(() -> {
                m.asking = false; // Back or Home meanwhile: cleared anyway, the app isn't stuck on it
                if (got == null || got.isEmpty()) {
                    Toast.makeText(m, why != null ? why : "Can't get the link. Try another one.", Toast.LENGTH_LONG).show();
                    if (p == provider && p.check() != null && m.alive(level)) load(); // the list again says so, with the check's button
                    return;
                }
                if (m.stopped || !m.alive(level)) return;
                m.addHistory(c);
                // Continue plays it again (Playback.play routes the "online:" hash to replay)
                m.kept("last").edit().putString(Timeline.card(c), new Timeline.Last(season, episode,
                    Playback.ONLINE + p.name(), -1, r.voice() == null ? "" : r.voice()).save()).apply();
                // The film's or episode's mark, as a list's: DDD starts from where it stopped
                String key = Timeline.key(f, season, episode);
                Timeline.Point at = m.marks.get(key);
                String title = f.heading(season, episode);
                m.playback.startPlayer(got, title, Sources.audio(m.langs()),
                    new Timeline.Playing(key, Timeline.card(c), season, episode,
                        at == null ? 0 : Timeline.startMs(at.time(), at.percent())),
                    new String[] {title}, new String[0], new String[0], Map.of(), null, headers, subtitles,
                    c.backdrop().isEmpty() ? "" : Main.TILE + c.backdrop());
            });
        });
    }
}
