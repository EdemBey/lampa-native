package local.lampanative;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * "Where to watch", Online Mod's variantsScreen: an episode (or a film, season 0) asked of every source at once. At the left the episode (still,
 * title, overview, totals), at the right a row a source as its answer comes (state bar, mono, title, chips); OK unfolds a
 * source's voices as tiles, a voice plays through OnlinePicker.link, hold OK has the actions. Sources without the episode
 * fold into one row at the end. Sizes are the plugin's CSS in em (1 em = 11.4 dp), its text bigger for a sofa. The logic
 * is Where's; nothing here runs per frame (the plugin's spinner and shimmer are the words "Searching…").
 */
final class WhereScreen extends Main.Part {
    WhereScreen(Main m) {
        super(m);
    }

    private static final float EM = 11.4f; // dp
    private static final int LOADING = 0xff5b9cff, OK = 0xff3ddc84, ERROR = 0xffff5d63, EMPTY = 0xff8a93a6, CHOOSE = 0xffffb020;
    private static final int[][] ON = {Main.FOCUSED, {}};

    private final OnlinePicker op = new OnlinePicker(m);
    private Film film;
    private Home.Card card;
    private int season, episode;
    private Film.Episode detail;
    private Ova ova;
    private View root;
    private LinearLayout main, failedBox;
    private Head failedHead;
    private LinearLayout failedWrap, resume;
    private TextView resumeTitle, resumeLine, found, statBadge, statBest, statVoices, stopped;
    private View barFill, barRest, stillFill, stillRest, stillBar;
    private final List<Src> srcs = new ArrayList<>();
    private List<String> order = List.of();
    private boolean failedOpen;
    private TextView mark; // "Mark as watched / unwatched": an episode's screen only
    private LinearLayout vlist; // the voices, one row each (voiceList)
    private LinearLayout chips; // the sources as chips above the list, drawn again when the ones with voices change
    private HorizontalScrollView chipScroll; // scrolls to the picked chip: the row is one focus stop, so nothing moves it by itself
    private String chipSig = ""; // what the chips were drawn for: source and its count
    private final Map<String, TextView> chipViews = new HashMap<>(); // a chip by source ("" is "All")
    private String filter; // the source asked for: only it shows, its voices open under its row; null: as the mode says
    private boolean vAll;
    private boolean byVoice; // Settings → Where to watch: voices (voiceList) or the sources with their voices folded under them

    // episodeVariants: the 6-hour answers (voices and qualities, never links) and, for this session only, a source's list to pick from.
    private static WhereCache cache;
    private static final Map<String, Chose> LISTS = new HashMap<>();

    private record Chose(Online.Similars list, boolean kp) {}

    private WhereCache cache() {
        if (cache == null) {
            android.content.SharedPreferences p = m.kept("where");
            cache = new WhereCache(() -> p.getString("online_mod_variants_v2", "{}"), t -> p.edit().putString("online_mod_variants_v2", t).apply());
        }
        return cache;
    }

    private String key(Src s) {
        return WhereCache.key(s.name, cardKey(), season, episode);
    }

    /** A source: its answer so far, and the views of its row. */
    private final class Src {
        final Online.Provider p;
        final String name;
        boolean answered, failed, cached, kp; // cached: drawn from the kept answer, so a voice asks the source again to play; kp: the source follows the Kinopoisk lookup's title (its own list, when it has none)
        Online.Similars similars; // the titles to pick from (choose), null otherwise
        String message = "";
        List<OnlineList.Group> groups = List.of();
        boolean open;
        int gen;
        LinearLayout block, box;
        Head head;
        final List<TextView> tags = new ArrayList<>(); // a "you watched" tag a tile (shown on the voice played last)
        final List<OnlineList.Group> tagged = new ArrayList<>();

        Src(Online.Provider p) {
            this.p = p;
            name = OnlinePicker.label(p);
        }

        Where.State st() {
            return Where.state(answered, failed, similars != null, groups.size());
        }

        // Folded into "Episode not found" only where nothing went wrong: a source with an empty list. An error keeps its own
        // row with its reason — Turbo's human check, FanSerials' sign-in, a refusal or an unreachable host all read as what
        // they are, never as "the episode is not there" (the owner's call, 2026-12-11; it used to fold every error).
        boolean bad() {
            return st() == Where.State.EMPTY;
        }

        boolean asks() {
            return p.check() != null || message.equals(Online.AUTH) || message.equals(Lang.t(Online.AUTH));
        }

        String badge() {
            List<String> q = new ArrayList<>();
            for (OnlineList.Group g : groups) q.addAll(quals(g));
            return Where.sourceBadge(name, Where.badge(q, cap(name)));
        }
    }

    // A source's row: a thin bar of its state on the left edge.
    private static final class Head extends LinearLayout {
        int bar = LOADING;
        LinearLayout right;
        TextView mono, sub, chev;
        private final Paint paint = new Paint();
        private final float dp;

        Head(Context c, float dp) {
            super(c);
            this.dp = dp;
        }

        @Override
        protected void dispatchDraw(Canvas cv) {
            super.dispatchDraw(cv);
            paint.setColor(bar);
            cv.drawRect(0, EM * 0.9f * dp, 0.25f * EM * dp, getHeight() - EM * 0.9f * dp, paint);
        }
    }

    // The overview: up to 4 lines (the plugin's line clamp), fewer when the column has no more room, so the hints below it stay.
    private static final class Overview extends TextView {
        Overview(Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int w, int h) {
            int room = MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE : MeasureSpec.getSize(h);
            int lines = Math.max(1, Math.min(4, (room - getPaddingTop()) / Math.max(1, getLineHeight())));
            if (getMaxLines() != lines) setMaxLines(lines);
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST));
        }
    }

    /** An OVA picked from Episodes' OVA list: its YummyAnime id and display fields. */
    record Ova(int id, String title, String poster, int year, int score, String overview, int kitsu) {} // kitsu 0: no Torrents

    // The episode, from its row on the season's page: detail is what that page knows of it (null: only the number; a film: null).
    void show(Film f, Home.Card c, int season, int episode, Film.Episode detail) {
        show(f, c, season, episode, detail, null);
    }

    // An OVA picked from Episodes' OVA list: asks Alloha and Kodik on WhereScreen.
    void show(Film f, Home.Card c, Ova ova) {
        show(f, c, 0, 0, null, ova);
    }

    private void show(Film f, Home.Card c, int season, int episode, Film.Episode detail, Ova ova) {
        film = f;
        card = c;
        this.season = season;
        this.episode = episode;
        this.detail = detail;
        this.ova = ova;
        int screenW = m.getResources().getDisplayMetrics().widthPixels;
        FrameLayout top = new FrameLayout(m);
        root = top;
        if (ova == null) top.setTag(new Level(c, season, episode)); // what FilmPage.where saves: the screen again after process death
        top.setBackgroundColor(0xe0000000); // as OnlinePicker's: a plain scrim over the dimmed backdrop
        LinearLayout both = new LinearLayout(m);
        int left = m.dp(EM * 2.5f), right = m.dp(EM * 1.5f);
        both.setPadding(left, m.hero.headH() + m.dp(4), right, 0);
        List<ImageView> pics = new ArrayList<>();
        int heroW = (int) ((screenW - left - right) * 0.30f);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(heroW, -1);
        hp.setMarginEnd(m.dp(EM * 3));
        both.addView(hero(heroW, pics), hp);
        both.addView(column(), new LinearLayout.LayoutParams(0, -1, 1));
        top.addView(both, -1, -1);
        m.pushLevel(top, c.backdrop(), pics, true);
        m.hero.head(top, "Online Mod");
        List<String> names = new ArrayList<>();
        for (Online.Provider p : Online.of(season, episode, ova != null)) {
            Src s = new Src(p);
            srcs.add(s);
            names.add(s.name);
            s.head = head(s);
            main.addView(s.block); // relist() puts them in order
        }
        order = Where.order(names, m.kept("online").getString("order", ""));
        for (Src s : srcs) fill(s);
        relist();
        buildChips();
        resume.setVisibility(rec() == null ? View.GONE : View.VISIBLE);
        summary();
        if (resume.getVisibility() == View.VISIBLE) resume.requestFocus(); // else the first voice, below
        else if (srcs.isEmpty()) top.requestFocus(); // episode 0 or an OVA with Alloha and Kodik removed: Torrents and the mark
        else if (!byVoice) byName(order.get(0)).head.requestFocus();
        // back from a playback: the mark and the voice played are new
        top.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                progress();
                markTitle();
                marks();
                summary();
            }

            @Override
            public void onViewDetachedFromWindow(View v) { }
        });
        for (Src s : srcs) ask(s);
        // opened with kept answers: the first voice; one that comes later never takes the focus (voiceList)
        if (top.findFocus() == null && vlist.getChildCount() > 0) ((LinearLayout) vlist.getChildAt(0)).getChildAt(0).requestFocus();
    }

    record Level(Home.Card c, int season, int episode) {}

    private boolean movie() {
        return season == 0; // a film: asked of the sources as season 0, episode 0
    }

    private Src byName(String n) {
        for (Src s : srcs) if (s.name.equals(n)) return s;
        return srcs.get(0);
    }

    // ---- the left column ----

    private View hero(int w, List<ImageView> pics) {
        LinearLayout col = new LinearLayout(m);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, m.dp(EM), 0, 0);
        FrameLayout still = new FrameLayout(m);
        String img = detail != null && TmdbGuard.has(detail.still()) ? detail.still() : card.backdrop();
        String pic = ova != null && !ova.poster().isEmpty() ? ova.poster() : TmdbGuard.has(img) ? Main.TILE + img : null;
        still.addView(m.pix.picture(pic, pics, EM * m.dp), -1, -1);
        if (ova != null) still.addView(badgeText("OVA"), corner(Gravity.TOP | Gravity.START));
        else if (!movie()) still.addView(badgeText(Lang.t("S") + season + " · " + Lang.t("E") + episode + tmdbNumber()), corner(Gravity.TOP | Gravity.START));
        int minutes = ova != null ? 0 : movie() ? film.runtime() : detail != null ? detail.runtime() : 0;
        if (minutes > 0) still.addView(badgeText(minutes + " " + Lang.t("min")), corner(Gravity.TOP | Gravity.END));
        stillBar = new LinearLayout(m);
        ((LinearLayout) stillBar).setBackgroundColor(0x33ffffff);
        stillFill = new View(m);
        stillFill.setBackgroundColor(Color.WHITE);
        stillRest = new View(m);
        ((LinearLayout) stillBar).addView(stillFill, new LinearLayout.LayoutParams(0, -1, 0));
        ((LinearLayout) stillBar).addView(stillRest, new LinearLayout.LayoutParams(0, -1, 100));
        still.addView(stillBar, new FrameLayout.LayoutParams(-1, Math.max(2, m.dp(EM * 0.25f)), Gravity.BOTTOM));
        col.addView(still, new LinearLayout.LayoutParams(w, w * 9 / 16));
        stopped = m.ux.text("", 13, 0x8cffffff);
        stopped.setPadding(0, m.dp(EM * 0.6f), 0, 0);
        col.addView(stopped);
        progress();
        // a film shows its name once, in the title: the line above is its original title, else its year
        String small = ova != null || !movie() ? film.name() : !film.original().isEmpty() && !film.original().equals(film.name()) ? film.original() : card.year();
        TextView series = m.ux.text(small.toUpperCase(Locale.ROOT), 12, 0x99ffffff);
        series.setLetterSpacing(0.08f);
        series.setTypeface(m.medium);
        series.setSingleLine();
        series.setEllipsize(TextUtils.TruncateAt.END);
        series.setPadding(0, m.dp(EM * 1.2f), 0, 0);
        col.addView(series);
        TextView title = m.ux.text(ova != null ? ova.title() : detail != null && !detail.name().isEmpty() ? detail.name() : film.heading(season, episode), 24, Color.WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(0, m.dp(EM * 0.3f), 0, m.dp(EM * 0.5f));
        col.addView(title);
        LinearLayout meta = new LinearLayout(m);
        String date = ova != null ? (ova.year() > 0 ? String.valueOf(ova.year()) : "")
            : movie() ? m.filmPage.extras.getOrDefault(Timeline.card(card), Film.Extra.EMPTY).released()
            : detail == null ? "" : Film.humanDate(detail.airDate());
        int vote = ova != null ? ova.score() : movie() ? card.score() : detail == null ? 0 : detail.vote();
        if (!date.isEmpty()) meta.addView(metaChip(date));
        if (vote > 0) meta.addView(metaChip("★ " + Home.voteText(vote)));
        col.addView(meta);
        String about = ova != null ? ova.overview() : movie() ? film.overview() : detail == null ? "" : detail.overview();
        if (!about.isEmpty()) {
            TextView ov = new Overview(m);
            ov.setText(about);
            ov.setTextSize(13);
            ov.setTextColor(0xaeffffff);
            ov.setLineSpacing(0, 1.2f);
            ov.setEllipsize(TextUtils.TruncateAt.END);
            ov.setPadding(0, m.dp(EM * 0.6f), 0, 0);
            col.addView(ov, new LinearLayout.LayoutParams(-1, 0, 1)); // takes what is left, the hints keep theirs
        }
        LinearLayout stats = new LinearLayout(m);
        statBadge = m.ux.text("—", 22, Color.WHITE);
        statBest = m.ux.text("best", 12, 0x99ffffff);
        stats.addView(stat(statBadge, statBest), new LinearLayout.LayoutParams(0, -2, 1));
        statVoices = m.ux.text("0", 22, Color.WHITE);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, -2, 1);
        sp.setMarginStart(m.dp(EM * 0.6f));
        stats.addView(stat(statVoices, m.ux.text("voices found", 12, 0x99ffffff)), sp);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(-1, -2);
        stp.topMargin = m.dp(EM * 1.2f);
        col.addView(stats, stp);
        col.addView(hint("OK", "open / play"), hintParams(EM * 1.5f));
        col.addView(hint("hold OK", "actions and order"), hintParams(EM * 0.5f));
        return col;
    }

    private FrameLayout.LayoutParams corner(int gravity) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, gravity);
        lp.setMargins(m.dp(EM * 0.8f), m.dp(EM * 0.8f), m.dp(EM * 0.8f), 0);
        return lp;
    }

    private TextView badgeText(String s) {
        TextView t = m.ux.text(s, 12, Color.WHITE);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setBackground(op.outline(0x99000000, 0, 0, EM * 0.4f));
        t.setPadding(m.dp(EM * 0.6f), m.dp(EM * 0.3f), m.dp(EM * 0.6f), m.dp(EM * 0.3f));
        return t;
    }

    private TextView metaChip(String s) {
        TextView t = m.ux.text(s, 13, 0xe6ffffff);
        t.setBackground(op.outline(0x14ffffff, 0, 0, EM * 0.4f));
        t.setPadding(m.dp(EM * 0.6f), m.dp(EM * 0.25f), m.dp(EM * 0.6f), m.dp(EM * 0.25f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(m.dp(EM * 0.4f));
        t.setLayoutParams(lp);
        return t;
    }

    private LinearLayout stat(TextView big, TextView small) {
        LinearLayout t = new LinearLayout(m);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setBackground(op.outline(0x0fffffff, 0, 0, EM * 0.8f));
        t.setPadding(m.dp(EM), m.dp(EM * 0.8f), m.dp(EM), m.dp(EM * 0.8f));
        big.setTypeface(Typeface.DEFAULT_BOLD);
        small.setSingleLine();
        small.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(big);
        t.addView(small);
        return t;
    }

    private LinearLayout hint(String key, String what) {
        LinearLayout h = new LinearLayout(m);
        h.setGravity(Gravity.CENTER_VERTICAL);
        TextView k = m.ux.text(key, 11, 0xd9ffffff);
        k.setTypeface(Typeface.DEFAULT_BOLD);
        k.setBackground(op.outline(0x26ffffff, 0, 0, EM * 0.35f));
        k.setPadding(m.dp(EM * 0.45f), m.dp(EM * 0.15f), m.dp(EM * 0.45f), m.dp(EM * 0.15f));
        h.addView(k);
        TextView t = m.ux.text(what, 12, 0xa6ffffff);
        t.setPadding(m.dp(EM * 0.5f), 0, 0, 0);
        h.addView(t);
        return h;
    }

    private LinearLayout.LayoutParams hintParams(float top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = m.dp(top);
        return lp;
    }

    // How far in the episode or film is (one point for all voices), 0: not started; the still's bar and "Stopped at".
    private void progress() {
        if (ova != null) {
            stillBar.setVisibility(View.GONE);
            stopped.setVisibility(View.GONE);
            return;
        }
        Timeline.Point at = m.marks.get(Timeline.key(film, season, episode));
        int pct = Timeline.state(at) == Timeline.State.NONE ? 0 : percent(at);
        stillBar.setVisibility(pct > 0 ? View.VISIBLE : View.GONE);
        ((LinearLayout.LayoutParams) stillFill.getLayoutParams()).weight = Math.min(pct, 100);
        ((LinearLayout.LayoutParams) stillRest.getLayoutParams()).weight = 100 - Math.min(pct, 100);
        stillBar.requestLayout();
        boolean on = at != null && at.time() > 0 && at.duration() > 0;
        stopped.setText(on ? Lang.f("Stopped at {t} of {d}", "t", Timeline.clock(at.time()), "d", Timeline.clock(at.duration())) : ""); // online_mod_variants_stopped
        stopped.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private static int percent(Timeline.Point at) {
        return Math.max(1, Math.max(at.percent(), at.duration() > 0 ? at.time() * 100 / at.duration() : 0));
    }

    // ---- the right column ----

    private View column() {
        // Left and Right never leave it (Ui.trapped), Up from its top line goes to the head bar (without one Main.onKeyDown
        // takes it to the tab); Up and Down go to the next line and its first item, whatever column the focus is in (the
        // owner's call, 2026-12-14: Android's pick by geometry skipped lines)
        LinearLayout col = new LinearLayout(m) {
            @Override
            public View focusSearch(View focused, int direction) {
                View next = super.focusSearch(focused, direction);
                boolean out = direction == View.FOCUS_UP && Theme.hero();
                return next != null && (out || Ui.inside(next, this)) ? next : focused;
            }

            @Override
            public boolean dispatchKeyEvent(android.view.KeyEvent e) {
                int code = e.getKeyCode();
                // an answer has just redrawn the list: its rows have no place yet, and Up went down to "Episode not found"
                if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && isLayoutRequested() && getWidth() > 0) {
                    measure(View.MeasureSpec.makeMeasureSpec(getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(getHeight(), View.MeasureSpec.EXACTLY));
                    layout(getLeft(), getTop(), getRight(), getBottom());
                }
                if (e.getAction() == android.view.KeyEvent.ACTION_DOWN
                    && (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN || code == android.view.KeyEvent.KEYCODE_DPAD_UP)) {
                    View f = findFocus();
                    View to = f == null ? null : lineStart(this, f, code == android.view.KeyEvent.KEYCODE_DPAD_DOWN);
                    if (to != null) return to.requestFocus();
                }
                return super.dispatchKeyEvent(e);
            }
        };
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(m);
        head.setGravity(Gravity.BOTTOM);
        head.setPadding(0, m.dp(EM), m.dp(EM), m.dp(EM * 0.8f));
        LinearLayout where = new LinearLayout(m);
        where.setOrientation(LinearLayout.VERTICAL);
        TextView t = m.ux.text("Where to watch", 24, Color.WHITE);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        where.addView(t);
        where.addView(m.ux.text(Lang.t("Sources:") + " " + Online.of(season, episode, ova != null).size(), 13, 0x80ffffff));
        head.addView(where, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout prog = new LinearLayout(m);
        prog.setOrientation(LinearLayout.VERTICAL);
        found = m.ux.text("", 13, 0xccffffff);
        found.setGravity(Gravity.END);
        found.setPadding(0, 0, 0, m.dp(EM * 0.4f));
        prog.addView(found);
        LinearLayout bar = new LinearLayout(m);
        bar.setBackground(op.outline(0x1affffff, 0, 0, EM));
        barFill = new View(m);
        barFill.setBackground(op.outline(LOADING, 0, 0, EM));
        barRest = new View(m);
        bar.addView(barFill, new LinearLayout.LayoutParams(0, -1, 0));
        bar.addView(barRest, new LinearLayout.LayoutParams(0, -1, 1));
        prog.addView(bar, new LinearLayout.LayoutParams(-1, Math.max(3, m.dp(EM * 0.25f))));
        head.addView(prog, new LinearLayout.LayoutParams(m.dp(EM * 16), -2));
        col.addView(head);
        HorizontalScrollView chipRow = new HorizontalScrollView(m);
        chipRow.setFocusable(false);
        chipScroll = chipRow;
        chipRow.setHorizontalScrollBarEnabled(false);
        chipRow.setClipToPadding(false);
        chipRow.setPadding(0, 0, m.dp(EM), m.dp(EM * 0.5f));
        chips = new LinearLayout(m);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        // the row is one focus stop: Left/Right walk its sources here, Android's own focus search never enters it
        chips.setFocusable(true);
        chips.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        StateListDrawable chipBg = new StateListDrawable();
        chipBg.addState(Main.FOCUSED, op.outline(0x1fffffff, 0, 0, EM * 0.9f));
        chipBg.addState(new int[0], op.outline(0x00000000, 0, 0, EM * 0.9f));
        chips.setBackground(chipBg);
        chips.setPadding(m.dp(EM * 0.2f), m.dp(EM * 0.2f), m.dp(EM * 0.2f), m.dp(EM * 0.2f));
        chips.setOnKeyListener((v, code, e) -> {
            if (e.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
            if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT) { walkChips(-1); return true; }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) { walkChips(1); return true; }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN) { focusList(); return true; }
            return false;
        });
        chipRow.addView(chips);
        col.addView(chipRow, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(m);
        sv.setSmoothScrollingEnabled(false);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        LinearLayout list = new LinearLayout(m);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(m.dp(EM * 0.3f), m.dp(EM * 0.5f), m.dp(EM), m.dp(EM * 3));
        sv.addView(list);
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        resume = resumeRow();
        list.addView(resume);

        byVoice = m.settings().getBoolean("where_by_voice", true);
        vlist = new LinearLayout(m);
        vlist.setOrientation(LinearLayout.VERTICAL);
        list.addView(vlist);
        main = new LinearLayout(m);
        main.setOrientation(LinearLayout.VERTICAL);
        list.addView(main);
        failedBox = new LinearLayout(m);
        failedBox.setOrientation(LinearLayout.VERTICAL);
        failedBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams fb = new LinearLayout.LayoutParams(-1, -2);
        fb.setMarginStart(m.dp(EM * 3.5f));
        failedHead = row(movie() ? "Film not found" : "Episode not found", "");
        failedHead.mono.setBackground(op.outline(0xff5a6275, 0, 0, EM * 0.6f));
        failedHead.bar = EMPTY;
        failedHead.setOnClickListener(v -> {
            failedOpen = !failedOpen;
            relist();
        });
        failedHead.setOnLongClickListener(v -> { // hold OK on the folded row: every source in it looks again (retry_all)
            op.sheet(movie() ? "Film not found" : "Episode not found", java.util.Collections.singletonList(new String[] {"Reload all", null}), -1, i -> {
                for (Src s : srcs) if (s.bad() && s.answered) again(s);
            });
            return true;
        });
        failedWrap = new LinearLayout(m);
        failedWrap.setOrientation(LinearLayout.VERTICAL);
        failedWrap.addView(failedHead);
        failedWrap.addView(failedBox, fb);
        list.addView(failedWrap);
        LinearLayout utils = new LinearLayout(m);
        if (ova == null || ova.kitsu() > 0) { // no key too: magnets to DDD
            TextView b = util(Lang.t("Torrents")); // the plugin's "TorBox": the owner's call (2026-12-05), Lampa's word
            b.setOnClickListener(v -> { // as the Balancer sheet's TorBox: its own page on top of this one
                m.kept("online").edit().putString("balancer", OnlinePicker.TORBOX).apply();
                // an OVA: a film of its own, asked by Kitsu's id (the owner's call, 2026-12-07)
                if (ova != null) m.sourcesScreen.showSources(film.ova(ova.title(), TorBoxRows.kitsuFilm(ova.kitsu())), card, 0, 0, null, false);
                else m.sourcesScreen.showSources(film, card, season, episode, null, false);
            });
            utils.addView(b, utilGap());
        }
        if (!movie()) { // an episode's screen only (the plugin: when it came from an episode that can emit 'mark')
            mark = util("");
            markTitle();
            mark.setOnClickListener(v -> toggleMark());
            utils.addView(mark, utilGap());
        }
        if (utils.getChildCount() > 0) { // above the sources, not under them as the plugin's: the owner's call (2026-12-05)
            LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(-1, -2);
            up.bottomMargin = m.dp(EM);
            list.addView(utils, 0, up);
        }
        return col;
    }

    private TextView util(String text) { // the plugin's .online-mod-variants__util
        TextView b = m.ux.text(text, 16, Color.WHITE);
        b.setTypeface(m.medium);
        b.setFocusable(true);
        b.setBackground(m.ux.glass(EM * 0.8f, 0x0fffffff, 0));
        b.setTextColor(new ColorStateList(ON, new int[] {0xff111111, Color.WHITE}));
        b.setPadding(m.dp(EM * 1.2f), m.dp(EM * 0.8f), m.dp(EM * 1.2f), m.dp(EM * 0.8f));
        return b;
    }

    private LinearLayout.LayoutParams utilGap() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(m.dp(EM * 0.6f));
        return lp;
    }

    private boolean watched() { // the plugin's timeline.percent: any progress at all
        Timeline.Point at = m.marks.get(Timeline.key(film, season, episode));
        return at != null && at.percent() > 0;
    }

    private void markTitle() {
        if (mark != null) mark.setText(Lang.t(watched() ? "Mark as unwatched" : "Mark as watched"));
    }

    // The mark button (episode.emit('mark')): watched puts the point at 100 %, unwatched takes it back to the start, as History's
    // Mark unwatched does; the worker is told (/timeline, /mine/unwatch), the hero's bar and «Continue from» follow at once.
    private void toggleMark() {
        String key = Timeline.key(film, season, episode);
        boolean back = watched();
        String path = back ? "/mine/unwatch" : "/timeline";
        String body;
        if (back) {
            Timeline.forget(m.marks, m.played, List.of(key));
            body = "{\"hashes\":[\"" + key + "\"]}";
        } else {
            m.marks.put(key, new Timeline.Point(0, 0, 100));
            m.played.add(key);
            body = new Timeline.Playing(key, Timeline.card(card), season, episode, 0).body(new long[] {0, 0, 100}, null);
        }
        markTitle();
        progress();
        summary();
        m.filmPage.remark();
        m.load(null, "mark", () -> m.ask(path, body.getBytes(StandardCharsets.UTF_8)).code(), code -> {
            if (code != 204) Toast.makeText(m, Lang.t("Couldn't save the mark. Try again."), Toast.LENGTH_LONG).show();
            m.loadMine();
        }, () -> Toast.makeText(m, Lang.t("Couldn't save the mark. Try again."), Toast.LENGTH_LONG).show());
    }

    // The Timeline.Last of this card when it is an online source of the list, else null.
    private Timeline.Last rec() {
        Timeline.Last l = Timeline.Last.of(m.kept("last").getString(Timeline.card(card), ""));
        if (l == null || !l.hash().startsWith(Playback.ONLINE)) return null;
        String n = l.hash().substring(Playback.ONLINE.length());
        return srcs.stream().anyMatch(s -> s.name.equals(n)) ? l : null;
    }

    private boolean mine(Src s, OnlineList.Group g, Timeline.Last l) {
        return l != null && l.hash().equals(Playback.ONLINE + s.name) && (g.voice().equals(l.name()) || l.name().isEmpty() && s.groups.size() == 1);
    }

    private LinearLayout resumeRow() {
        LinearLayout r = new LinearLayout(m);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setFocusable(true);
        r.setBackground(m.ux.glass(EM, 0x1affffff, 0));
        r.setPadding(m.dp(EM * 1.2f), m.dp(EM * 0.9f), m.dp(EM * 1.2f), m.dp(EM * 0.9f));
        TextView play = m.ux.text("▶", 14, 0xff000000);
        play.setGravity(Gravity.CENTER);
        play.setBackground(op.outline(Color.WHITE, 0, 0, EM * 1.3f));
        r.addView(play, new LinearLayout.LayoutParams(m.dp(EM * 2.6f), m.dp(EM * 2.6f)));
        LinearLayout words = new LinearLayout(m);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(m.dp(EM), 0, 0, 0);
        words.setDuplicateParentStateEnabled(true);
        resumeTitle = ink(m.ux.text("", 18, Color.WHITE), 0xff111111, Color.WHITE);
        resumeTitle.setTypeface(Typeface.DEFAULT_BOLD);
        resumeLine = ink(m.ux.text("", 13, 0xa6ffffff), 0xa6000000, 0xa6ffffff);
        resumeLine.setPadding(0, m.dp(EM * 0.2f), 0, 0);
        words.addView(resumeTitle);
        words.addView(resumeLine);
        r.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = m.dp(EM * 0.9f);
        r.setLayoutParams(lp);
        r.setOnClickListener(v -> {
            Timeline.Last l = rec();
            if (l == null) return;
            Src s = byName(l.hash().substring(Playback.ONLINE.length()));
            OnlineList.Group g = s.groups.stream().filter(x -> mine(s, x, l)).findFirst().orElse(null);
            if (g != null) play(s, g);
            else if (s.st() == Where.State.CHOOSE) choose(s);
            else if (s.st() != Where.State.LOADING) open(s);
        });
        return r;
    }

    private TextView ink(TextView t, int focused, int rest) {
        t.setTextColor(new ColorStateList(ON, new int[] {focused, rest}));
        t.setDuplicateParentStateEnabled(true);
        return t;
    }

    // «Watch in your voice»: your source and voice, once that source has answered for this episode or film.
    private void resume() {
        Timeline.Last l = rec();
        resume.setVisibility(l == null ? View.GONE : View.VISIBLE);
        if (l == null) return;
        Src s = byName(l.hash().substring(Playback.ONLINE.length()));
        OnlineList.Group g = s.groups.stream().filter(x -> mine(s, x, l)).findFirst().orElse(null);
        resume.setAlpha(g == null ? 0.7f : 1f);
        // «Continue from 12:34» when the episode's timeline has a time (the plugin's film has no timeline here), else the plain title
        Timeline.Point at = m.marks.get(Timeline.key(film, season, episode));
        String from = g != null && !movie() && at != null && at.time() > 0 ? Lang.t("Continue") + " " + Lang.t("from") + " " + Timeline.clock(at.time()) : "Watch in your voice";
        resumeTitle.setText(Lang.t(g != null ? from : s.st() == Where.State.LOADING ? "Looking for your voice…" : s.st() == Where.State.CHOOSE ? Where.PICK : "Your voice was not found"));
        List<String> line = new ArrayList<>();
        if (!l.name().isEmpty()) line.add(l.name());
        line.add(s.name);
        if (g != null) line.add(Where.sourceBadge(s.name, Where.badge(quals(g), cap(s.name))));
        line.removeIf(String::isEmpty);
        resumeLine.setText(String.join(" · ", line));
    }

    // ---- a source's row ----

    // A row (the plugin's .online-mod-variant): state bar, mono, title and subtitle, chips, chevron.
    private Head row(String title, String mono) {
        Head h = new Head(m, m.dp);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setFocusable(true);
        h.setPadding(m.dp(EM * 1.1f), m.dp(EM * 0.85f), m.dp(EM * 1.1f), m.dp(EM * 0.85f));
        StateListDrawable bg = new StateListDrawable();
        bg.addState(Main.FOCUSED, op.outline(Color.WHITE, 0, 0, EM * 0.9f));
        bg.addState(new int[0], op.outline(0x0fffffff, 0, 0, EM * 0.9f));
        h.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = m.dp(EM * 0.5f);
        h.setLayoutParams(lp);
        TextView mn = m.ux.text(mono, 14, Color.WHITE);
        mn.setTypeface(Typeface.DEFAULT_BOLD);
        mn.setGravity(Gravity.CENTER);
        mn.setBackground(op.outline(0x1fffffff, 0, 0, EM * 0.6f));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(m.dp(EM * 3), m.dp(EM * 3));
        mp.setMarginEnd(m.dp(EM));
        h.addView(mn, mp);
        LinearLayout words = new LinearLayout(m);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setDuplicateParentStateEnabled(true);
        TextView t = ink(m.ux.text(title, 18, Color.WHITE), 0xff111111, Color.WHITE);
        t.setTypeface(m.medium);
        t.setSingleLine();
        TextView sub = ink(m.ux.text("", 13, 0x99ffffff), 0x99000000, 0x99ffffff);
        sub.setSingleLine();
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setPadding(0, m.dp(EM * 0.2f), 0, 0);
        words.addView(t);
        words.addView(sub);
        h.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout right = new LinearLayout(m);
        right.setGravity(Gravity.CENTER_VERTICAL);
        right.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
        rp.setMarginStart(m.dp(EM * 0.8f));
        h.addView(right, rp);
        TextView chev = ink(m.ux.text("›", 22, 0x99ffffff), 0x99000000, 0x99ffffff);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(m.dp(EM * 1.3f), -2);
        cp.setMarginStart(m.dp(EM * 0.8f));
        chev.setGravity(Gravity.CENTER);
        h.addView(chev, cp);
        h.right = right;
        h.mono = mn;
        h.sub = sub;
        h.chev = chev;
        return h;
    }

    // The row of a source, with its (folded) voices under it.
    private Head head(Src s) {
        Head h = row(s.name, Where.initials(s.name));
        h.mono.setBackground(op.outline(Color.HSVToColor(new float[] {Where.hue(Where.pluginName(s.name)), 2f / 3f, 0.6f}), 0, 0, EM * 0.6f)); // hsl(h, 50%, 40%)
        s.box = new LinearLayout(m);
        s.box.setOrientation(LinearLayout.VERTICAL);
        s.box.setVisibility(View.GONE);
        s.box.setPadding(0, m.dp(EM * 0.6f), 0, m.dp(EM * 0.3f));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.setMarginStart(m.dp(EM * 3.5f));
        s.block = new LinearLayout(m);
        s.block.setOrientation(LinearLayout.VERTICAL);
        s.block.addView(h);
        s.block.addView(s.box, bp);
        h.setOnClickListener(v -> {
            if (s.st() == Where.State.CHOOSE) { // several matches: the list to pick the title from
                choose(s);
                return;
            }
            if (s.groups.isEmpty()) {
                open(s);
                return;
            }
            s.open = !s.open;
            fold(s);
        });
        h.setOnLongClickListener(v -> {
            actions(s);
            return true;
        });
        h.setOnFocusChangeListener((v, on) -> dim(s));
        // Down from an open source: its first voice. Android's nearest-by-geometry pick under a row this wide was the
        // middle tile, and the remote had to go back left to the first (a user's report, Android 7).
        h.setOnKeyListener((v, code, e) -> {
            if (code != android.view.KeyEvent.KEYCODE_DPAD_DOWN || e.getAction() != android.view.KeyEvent.ACTION_DOWN
                || s.box.getVisibility() != View.VISIBLE || s.box.getChildCount() == 0) return false;
            return ((android.view.ViewGroup) s.box.getChildAt(0)).getChildAt(0).requestFocus();
        });
        return h;
    }

    // A source without the episode is dimmed in its folded row, bright when it has the focus.
    private void dim(Src s) {
        s.head.setAlpha(s.bad() && !s.head.isFocused() ? 0.6f : 1f);
    }

    private void fold(Src s) {
        boolean ok = !s.groups.isEmpty();
        s.box.setVisibility(ok && s.open ? View.VISIBLE : View.GONE);
        s.head.chev.setRotation(s.open ? 90 : 0);
        if (ok) {
            s.head.sub.setText(s.open ? best(s) : Where.folded(s.groups.stream().map(g -> voice(g)).collect(Collectors.toList())));
            if (s.box.hasFocus() && !s.open) s.head.requestFocus();
        }
    }

    private String best(Src s) {
        return s.badge().isEmpty() ? "" : Lang.t("best") + " " + s.badge();
    }

    private String voice(OnlineList.Group g) {
        return g.voice().isEmpty() ? (ova != null ? ova.title() : film.heading(season, episode)) : Where.label(g.voice());
    }

    // The row for the source's answer so far, and its voices as tiles, 3 to a line.
    private void fill(Src s) {
        View on = s.box.findFocus();
        Where.State st = s.st();
        s.head.bar = switch (st) {
            case LOADING -> LOADING;
            case OK -> OK;
            case ERROR -> ERROR;
            case EMPTY -> EMPTY;
            case CHOOSE -> CHOOSE;
        };
        s.head.mono.setAlpha(st == Where.State.LOADING ? 0.5f : 1f);
        s.head.right.removeAllViews();
        s.box.removeAllViews();
        s.tags.clear();
        s.tagged.clear();
        s.head.chev.setVisibility(st == Where.State.OK ? View.VISIBLE : View.GONE);
        switch (st) {
            case LOADING -> s.head.sub.setText(Lang.t("Searching…"));
            case ERROR -> {
                s.head.sub.setText(Lang.t(s.message));
                s.head.right.addView(chip("Error", "error"));
            }
            case CHOOSE -> {
                s.head.sub.setText(Lang.t(Where.CHOOSE_SUB));
                s.head.right.addView(chip(Where.PICK, "choose"));
            }
            case EMPTY -> {
                s.head.sub.setText(Lang.t(movie() ? "The source has no such film" : "The source has no such episode"));
                s.head.right.addView(chip(movie() ? "No film" : "No episode", ""));
            }
            case OK -> {
                if (!s.badge().isEmpty()) s.head.right.addView(chip(s.badge(), s.badge()), chipGap());
                s.head.right.addView(chip(Lang.t("voices: ") + s.groups.size(), ""), chipGap());
                LinearLayout line = null;
                for (int i = 0; i < s.groups.size(); i++) {
                    if (i % 3 == 0) {
                        line = new LinearLayout(m);
                        s.box.addView(line, new LinearLayout.LayoutParams(-1, -2));
                    }
                    line.addView(tile(s, s.groups.get(i)));
                }
                while (line != null && line.getChildCount() < 3) line.addView(new View(m), new LinearLayout.LayoutParams(0, 0, 1));
            }
        }
        marks();
        fold(s);
        dim(s);
        s.head.invalidate();
        if (on != null) { // the same voice drawn again, else the source's row
            View again = s.box.findViewWithTag(on.getTag());
            (again != null && again.isShown() ? again : s.head).requestFocus();
        }
        place(s);
        summary();
    }

    private LinearLayout.LayoutParams chipGap() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(m.dp(EM * 0.4f));
        return lp;
    }

    // A voice: its name, its quality chip, "you watched" when it is the voice last played.
    private View tile(Src s, OnlineList.Group g) {
        LinearLayout t = new LinearLayout(m);
        t.setTag("voice " + g.voice()); // fill finds the focused one again
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setFocusable(true);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(Main.FOCUSED, op.outline(Color.WHITE, 0, 0, EM * 0.7f));
        bg.addState(new int[0], op.outline(0x0affffff, 0x12ffffff, 1, EM * 0.7f));
        t.setBackground(bg);
        t.setPadding(m.dp(EM * 0.8f), m.dp(EM * 0.7f), m.dp(EM * 0.8f), m.dp(EM * 0.7f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(0, 0, m.dp(EM * 0.5f), m.dp(EM * 0.5f));
        t.setLayoutParams(lp);
        TextView tag = m.ux.text("you watched", 9, 0xff03210f);
        tag.setTypeface(Typeface.DEFAULT_BOLD);
        tag.setAllCaps(true);
        tag.setBackground(op.outline(OK, 0, 0, EM * 0.3f));
        tag.setPadding(m.dp(EM * 0.4f), m.dp(1), m.dp(EM * 0.4f), m.dp(1));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.setMarginEnd(m.dp(EM * 0.5f));
        t.addView(tag, tp);
        s.tags.add(tag);
        s.tagged.add(g);
        TextView name = ink(m.ux.text(voice(g), 15, Color.WHITE), 0xff111111, Color.WHITE);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        String badge = Where.badge(quals(g), cap(s.name));
        if (!badge.isEmpty()) t.addView(chip(badge, badge), chipGap());
        t.setOnClickListener(v -> play(s, g));
        // Asked as soon as the voice is drawn, not after the remote stays on it for a second as the plugin's qWatch does
        // (the owner's call, 2026-12-10: 4K shows without waiting on each voice)
        if (probes(s) && !g.rows().isEmpty()) qWatch(s, g, t);
        return t;
    }

    // Alloha does not list a voice's resolution: it is asked for each voice drawn (variantsScreen.checked keeps the answers).
    // CDNVideoHub's and Naruto Based's lists name none either: asked the same way (the owner's call, 2026-12-10; the plugin
    // shows 1080p for CDNVideoHub, nothing for Naruto Based).
    private static final Map<String, Integer> CHECKED = new HashMap<>();
    private int qBusy; // requests running, Q_AT_ONCE at most
    // Three at a time: one by one, eight Alloha voices took 7 s on the TV before CDNVideoHub's were asked (2026-12-10)
    private static final int Q_AT_ONCE = 3;
    private final ArrayDeque<Runnable> qNext = new ArrayDeque<>();
    private final Set<String> qWaiting = new HashSet<>(); // asked or waiting: a voice drawn again isn't asked twice
    private final Map<String, LinearLayout> qTile = new HashMap<>(); // the voice's tile drawn last, where the answer goes

    private static boolean probes(Src s) {
        return s.p.bests();
    }

    // CDNVideoHub's rows share the playlist's vt as their page: the video id tells its voices apart.
    private static String page(Online.Row r) {
        return r.url() + "\n" + r.page();
    }

    private static List<String> quals(OnlineList.Group g) {
        Integer max = g.rows().isEmpty() ? null : CHECKED.get(page(g.rows().get(0)));
        return max != null && max > 0 ? List.of(max + "p") : OnlineList.qualities(g.rows());
    }

    // Q_AT_ONCE requests at a time, the rest waiting in qNext in turn (qRun); an answer of 0 changes nothing (qApply).
    // t: the source's own tile, null for a tile of the voice list (drawn again with the new badge).
    private void qWatch(Src s, OnlineList.Group g, LinearLayout t) {
        Online.Row r = g.rows().get(0);
        String url = page(r);
        if (t != null) qTile.put(url, t);
        Runnable apply = () -> {
            Integer max = CHECKED.get(url);
            if (max == null || max <= 0 || !m.alive(root)) return;
            LinearLayout tile = qTile.get(url);
            if (tile != null && tile.getChildCount() > 2) tile.removeViewAt(2);
            String badge = Where.badge(quals(g), cap(s.name));
            if (tile != null && !badge.isEmpty()) tile.addView(chip(badge, badge), chipGap());
            voiceList(); // the voice list, when it is shown, is drawn again with the new badge
            if (!s.groups.contains(g)) return;
            s.head.right.removeAllViews();
            if (!s.badge().isEmpty()) s.head.right.addView(chip(s.badge(), s.badge()), chipGap());
            s.head.right.addView(chip(Lang.t("voices: ") + s.groups.size(), ""), chipGap());
            summary();
        };
        if (CHECKED.containsKey(url)) {
            apply.run();
            return;
        }
        if (!qWaiting.add(url)) return;
        Runnable run = new Runnable() {
            @Override
            public void run() {
                qBusy++;
                Main.thread("qualities", () -> {
                    int max = s.p.best(r);
                    m.ui.post(() -> {
                        CHECKED.put(url, max);
                        apply.run();
                        qBusy--;
                        Runnable n = qNext.poll();
                        if (n != null && m.alive(root)) n.run();
                    });
                });
            }
        };
        if (qBusy >= Q_AT_ONCE) qNext.add(run);
        else run.run();
    }

    // The "you watched" tags: on the voice of the Last record, this source's.
    private void marks() {
        Timeline.Last l = rec();
        for (Src s : srcs) for (int i = 0; i < s.tags.size(); i++) s.tags.get(i).setVisibility(mine(s, s.tagged.get(i), l) ? View.VISIBLE : View.GONE);
    }

    // A chip (the plugin's .online-mod-variants__chip): its colours for the badge, "error", or plain; white row, dark ink.
    private TextView chip(String text, String kind) {
        int[] c = switch (kind) {
            case "4K" -> new int[] {0xfff5b82e, 0xff2a1a00, 0xfff5b82e, 0xff2a1a00};
            case "FHD" -> new int[] {0x405b9cff, 0xffb5d0ff, 0xff2f6fe4, Color.WHITE};
            case "error" -> new int[] {0x33ff5d63, 0xffff9a9e, 0xffff5d63, Color.WHITE};
            case "choose" -> new int[] {0xffffb020, 0xff241700, 0xffffb020, 0xff241700};
            default -> new int[] {0x1fffffff, Color.WHITE, 0x14000000, 0xff222222};
        };
        TextView t = m.ux.text(text, 11, c[1]);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setSingleLine();
        t.setTextColor(new ColorStateList(ON, new int[] {c[3], c[1]}));
        StateListDrawable bg = new StateListDrawable();
        bg.addState(Main.FOCUSED, op.outline(c[2], 0, 0, EM * 0.4f));
        bg.addState(new int[0], op.outline(c[0], 0, 0, EM * 0.4f));
        t.setBackground(bg);
        t.setPadding(m.dp(EM * 0.55f), m.dp(EM * 0.3f), m.dp(EM * 0.55f), m.dp(EM * 0.3f));
        t.setDuplicateParentStateEnabled(true);
        if (kind.equals("SD")) t.setAlpha(0.7f);
        return t;
    }

    // ---- the list ----

    // The blocks again, in the saved order: a source with the episode in the list, the others in the folded row.
    private void relist() {
        View f = root.findFocus();
        main.removeAllViews();
        failedBox.removeAllViews();
        List<String> bad = new ArrayList<>();
        for (String n : order) {
            Src s = byName(n);
            if (s.bad()) {
                failedBox.addView(s.block);
                bad.add(s.name);
            } else {
                main.addView(s.block);
            }
            shown(s);
        }
        failedWrap.setVisibility(filter != null || bad.isEmpty() ? View.GONE : View.VISIBLE);
        failedHead.mono.setText(String.valueOf(bad.size()));
        failedHead.sub.setText(String.join(" · ", bad));
        failedHead.chev.setVisibility(View.VISIBLE);
        failedHead.chev.setRotation(failedOpen ? 90 : 0);
        failedBox.setVisibility(failedOpen ? View.VISIBLE : View.GONE);
        if (f == null) return;
        if (f.isShown() && f.isFocusable()) {
            f.requestFocus();
            return;
        }
        // the focus was inside a row that is folded away now: the row that is still there
        View to = vlist.getChildCount() > 0 ? ((LinearLayout) vlist.getChildAt(0)).getChildAt(0)
            : main.getChildCount() > 0 ? ((LinearLayout) main.getChildAt(0)).getChildAt(0) : failedHead;
        to.requestFocus();
    }

    // A source that found the episode shows through its voices (voiceList); one still searching shows only in the bar.
    private void shown(Src s) {
        Where.State st = s.st();
        if (filter != null) { // a chip picked: its own source, voices open under its row (pick)
            s.block.setVisibility(filter.equals(s.name) && !s.bad() ? View.VISIBLE : View.GONE);
            return;
        }
        s.block.setVisibility(byVoice && (st == Where.State.OK || st == Where.State.LOADING) ? View.GONE : View.VISIBLE);
    }

    // A source whose answer moved it between the list and the folded row.
    private void place(Src s) {
        shown(s);
        if (s.block.getParent() != (s.bad() ? failedBox : main) || failedBox.getChildCount() + main.getChildCount() != srcs.size()) relist();
        else failedHead.sub.setText(String.join(" · ", failedNames()));
    }

    private List<String> failedNames() {
        List<String> out = new ArrayList<>();
        for (String n : order) if (byName(n).bad()) out.add(n);
        return out;
    }

    private void summary() {
        if (found == null) return;
        List<Where.Src> all = new ArrayList<>();
        for (String n : order) {
            Src s = byName(n);
            all.add(new Where.Src(s.name, s.st(), s.badge(), s.groups.size()));
        }
        Where.Summary sum = Where.summary(all);
        found.setText(sum.found());
        ((LinearLayout.LayoutParams) barFill.getLayoutParams()).weight = sum.progress() * 100;
        ((LinearLayout.LayoutParams) barRest.getLayoutParams()).weight = 100 - sum.progress() * 100;
        barFill.requestLayout();
        statBadge.setText(sum.best().isEmpty() ? "—" : sum.best());
        statBest.setText(Lang.t("best") + (sum.bestSource().isEmpty() ? "" : " · " + sum.bestSource()));
        statVoices.setText(String.valueOf(sum.voices()));
        resume();
        voiceList();
        chips();
    }

    // The sources as chips above the list, as the phone shows them: "All" and each source with what it found. The row is
    // one focus stop the remote works (Left/Right walk the sources and the list follows at once, Down goes to it).
    private void chips() {
        if (chips == null) return;
        StringBuilder sig = new StringBuilder();
        for (String n : found()) sig.append(n).append(':').append(byName(n).groups.size()).append(';');
        if (!sig.toString().equals(chipSig)) {
            chipSig = sig.toString();
            buildChips();
        } else counts();
        scrollToChip();
    }

    // the sources that found the episode, the one with the most voices first (the owner's call, 2026-12-10), the
    // user's order among equals
    private List<String> found() {
        List<String> ok = new ArrayList<>();
        for (String n : order) if (byName(n).st() == Where.State.OK) ok.add(n);
        ok.sort((a, b) -> Integer.compare(byName(b).groups.size(), byName(a).groups.size()));
        return ok;
    }

    private void scrollToChip() {
        if (chipScroll == null) return;
        View c = chipViews.get(filter == null ? "" : filter);
        if (c == null) return;
        chipScroll.post(() -> chipScroll.smoothScrollTo(Math.max(0, c.getLeft() - m.dp(EM * 0.6f)), 0));
    }

    private void buildChips() {
        if (chips == null) return;
        chips.removeAllViews();
        chipViews.clear();
        TextView all = chip("", Lang.t("All"), "");
        chipViews.put("", all);
        chips.addView(all, chipParams());
        // nothing found: no chip at all (an empty source only took room); the rest by their number of voices
        for (String n : found()) {
            TextView c = chip(n, byName(n).name, "");
            chipViews.put(n, c);
            chips.addView(c, chipParams());
        }
        counts();
    }

    private void counts() {
        if (chipViews.isEmpty()) return;
        TextView all = chipViews.get("");
        if (all != null) all.setSelected(filter == null);
        for (String n : found()) {
            TextView c = chipViews.get(n);
            if (c == null) continue;
            Src s = byName(n);
            Where.State st = s.st();
            boolean ok = st == Where.State.OK;
            c.setText(s.name + "  " + (ok ? String.valueOf(s.groups.size())
                : st == Where.State.CHOOSE ? "?" : st == Where.State.LOADING ? "\u2026" : "\u2014"));
            c.setAlpha(ok || n.equals(filter) ? 1f : 0.4f);
            c.setSelected(filter != null && filter.equals(n));
        }
    }

    private LinearLayout.LayoutParams chipParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(m.dp(EM * 0.5f));
        return lp;
    }

    private TextView chip(String src, String title, String count) {
        TextView c = m.ux.text(count.isEmpty() ? title : title + "  " + count, 14, 0xe6ffffff);
        c.setTag(src == null ? "all" : src);
        c.setFocusable(false);
        c.setGravity(Gravity.CENTER);
        c.setSingleLine();
        c.setPadding(m.dp(EM * 1.1f), m.dp(EM * 0.7f), m.dp(EM * 1.1f), m.dp(EM * 0.7f));
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[] {android.R.attr.state_selected}, op.outline(0xfff0a020, 0, 0, EM * 0.9f));
        bg.addState(new int[0], op.outline(0x0fffffff, 0, 0, EM * 0.9f));
        c.setBackground(bg);
        return c;
    }

    // Left/Right on the chips: the next source that found something ("All" first), its list drawn as you go.
    private void walkChips(int step) {
        List<String> stops = found();
        int at = filter == null ? -1 : stops.indexOf(filter);
        int next = at + step;
        if (next < -1) next = stops.size() - 1;
        if (next >= stops.size()) next = -1;
        filter = next < 0 ? null : stops.get(next);
        applyFilter();
    }

    private void applyFilter() {
        for (Src s : srcs) {
            s.open = filter != null && s.name.equals(filter);
            shown(s);
            fold(s);
        }
        relist();
        voiceList();
        summary();
    }

    // The first (leftmost) item of the nearest line below (or above) the focused view, or null when there is none.
    private View lineStart(android.view.ViewGroup in, View f, boolean down) {
        android.graphics.Rect at = new android.graphics.Rect(), r = new android.graphics.Rect();
        f.getDrawingRect(at);
        in.offsetDescendantRectToMyCoords(f, at);
        int slack = m.dp(8);
        View best = null;
        int bestTop = 0, bestLeft = 0;
        for (View v : in.getFocusables(View.FOCUS_DOWN)) {
            if (v == f || !v.isShown()) continue;
            v.getDrawingRect(r);
            in.offsetDescendantRectToMyCoords(v, r);
            if (down ? r.top < at.bottom - slack : r.top > at.top - slack) continue;
            boolean nearer = best == null || (down ? r.top < bestTop - slack : r.top > bestTop + slack);
            boolean sameLine = best != null && Math.abs(r.top - bestTop) <= slack;
            if (nearer || sameLine && r.left < bestLeft) {
                best = v;
                bestTop = r.top;
                bestLeft = r.left;
            }
        }
        return best;
    }

    private void focusList() {
        View to = main.getChildCount() > 0 ? ((LinearLayout) main.getChildAt(0)).getChildAt(0)
            : vlist.getChildCount() > 0 ? vlist.getChildAt(0) : null;
        if (to != null && to.isFocusable()) to.requestFocus();
    }

    // ---- the voices (online_mod.js variantsScreen voiceList) ----
    // The owner's call (2026-12-09): a list of voices, not of sources, on the TV too (the plugin does it on phones). A
    // source that found the episode shows only through its voices; one still searching, one to pick a title in and the
    // folded row of the others stay as rows.

    private record Pick(Src s, OnlineList.Group g) {}

    private static final int VMAX = 24, VCOLS = 3;
    private static final String MORE = "\nmore"; // the "more" button's tag beside the voices' keys

    private void voiceList() {
        if (vlist == null || !byVoice) return;
        if (filter != null) { // the chip shows its source's voices under its row instead
            vlist.setVisibility(View.GONE);
            return;
        }
        vlist.setVisibility(View.VISIBLE);
        Timeline.Last l = rec();
        List<Where.Found<Pick>> found = new ArrayList<>();
        for (String n : order) {
            Src s = byName(n);
            if (s.st() != Where.State.OK) continue;
            for (OnlineList.Group g : s.groups) found.add(new Where.Found<>(s.name, g.voice(), Where.sourceBadge(s.name, Where.badge(quals(g), cap(s.name))), mine(s, g, l), new Pick(s, g)));
        }
        List<Where.Voice<Pick>> list = Where.voices(found);
        // the focus stays on the same voice (and the same button of its row) when the list is drawn again
        View f = root == null ? null : root.findFocus();
        boolean inside = f != null && isIn(f, vlist);
        String keep = inside && f.getTag() instanceof String k ? k : null;
        vlist.removeAllViews();
        View again = null;
        for (int i = VMAX; i < list.size(); i++) vAll |= list.get(i).key().equals(keep); // pushed under "more" by a new answer: shown still
        int n = vAll || list.size() <= VMAX + 1 ? list.size() : VMAX;
        LinearLayout grid = null;
        // tiles, VCOLS a line (the owner's call, 2026-12-09: a row a voice showed five voices on the TV): the voice and
        // its best quality; hold OK lists its sources with their own names for it
        for (int i = 0; i < n; i++) {
            Where.Voice<Pick> v = list.get(i);
            Where.Found<Pick> best = v.all().get(0);
            if (i % VCOLS == 0) {
                grid = new LinearLayout(m);
                LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2);
                gp.bottomMargin = m.dp(EM * 0.5f);
                vlist.addView(grid, gp);
            }
            Head h = row(v.name(), "");
            h.setTag(v.key());
            h.mono.setVisibility(View.GONE);
            h.chev.setVisibility(View.GONE);
            h.sub.setVisibility(View.GONE);
            h.bar = v.mine() ? OK : 0; // the voice you watched: the green bar at its left
            h.setPadding(m.dp(EM * 0.9f), m.dp(EM * 0.6f), m.dp(EM * 0.7f), m.dp(EM * 0.6f));
            TextView t = (TextView) ((LinearLayout) h.sub.getParent()).getChildAt(0);
            t.setTextSize(15);
            t.setEllipsize(TextUtils.TruncateAt.END);
            if (!best.badge().isEmpty()) h.right.addView(chip(best.badge(), best.badge()), chipGap());
            if (v.all().size() > 1) h.right.addView(chip(String.valueOf(v.all().size()), ""), chipGap());
            h.setOnClickListener(x -> play(best.item().s(), best.item().g()));
            List<Where.Found<Pick>> ask = new ArrayList<>(); // its sources' voices whose height is asked (qWatch)
            for (Where.Found<Pick> x : v.all()) {
                Pick p = x.item();
                if (probes(p.s()) && !p.g().rows().isEmpty() && !CHECKED.containsKey(page(p.g().rows().get(0)))) ask.add(x);
            }
            for (Where.Found<Pick> x : ask) qWatch(x.item().s(), x.item().g(), null); // at once, as the tiles (the owner's call)
            h.setOnLongClickListener(x -> {
                voiceMenu(v);
                return true;
            });
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
            if (i % VCOLS > 0) tp.setMarginStart(m.dp(EM * 0.5f));
            grid.addView(h, tp);
            if (v.key().equals(keep)) again = h;
        }
        for (int i = n; i % VCOLS != 0; i++) grid.addView(new View(m), new LinearLayout.LayoutParams(0, 1, 1)); // the last line's tiles keep their width
        if (n < list.size()) {
            TextView all = util(Lang.f("{n} more", "n", String.valueOf(list.size() - VMAX)));
            all.setTag(MORE);
            all.setGravity(Gravity.CENTER);
            all.setOnClickListener(x -> {
                vAll = true;
                voiceList();
                ((LinearLayout) vlist.getChildAt(VMAX / VCOLS)).getChildAt(0).requestFocus();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = m.dp(EM * 0.5f);
            vlist.addView(all, lp);
            if (MORE.equals(keep)) again = all;
        }
        if (n > 0) { // Down from «Continue» lands on the first voice, not the one under the middle
            View first = ((LinearLayout) vlist.getChildAt(0)).getChildAt(0);
            first.setId(View.generateViewId());
            resume.setNextFocusDownId(first.getId());
        }
        if (again != null) again.requestFocus();
        // nothing focused in the whole window, not just here: the head bar is outside root, and an answer took the focus off it
        else if ((inside || root != null && root.getRootView().findFocus() == null) && vlist.getChildCount() > 0) ((LinearLayout) vlist.getChildAt(0)).getChildAt(0).requestFocus();
    }

    // Hold OK on a voice: its sources, each with the voice's own name there (merged here: «Дубляж», «Dub», «Полное
    // дублирование»…), and the best source's actions.
    private void voiceMenu(Where.Voice<Pick> v) {
        Src best = v.all().get(0).item().s();
        List<String[]> items = new ArrayList<>();
        items.add(new String[] {"Voice's sources", String.valueOf(v.all().size())});
        items.add(new String[] {"Source's actions", best.name});
        op.sheet(v.name(), items, -1, k -> {
            if (k == 1) {
                actions(best);
                return;
            }
            List<String[]> rows = new ArrayList<>();
            for (Where.Found<Pick> f : v.all()) rows.add(new String[] {f.source() + " · " + (f.voice().isEmpty() ? f.source() : Where.label(f.voice())), f.badge().isEmpty() ? null : f.badge()});
            op.sheet(v.name(), rows, -1, i -> play(v.all().get(i).item().s(), v.all().get(i).item().g()));
        });
    }

    // A source's badge cap: HDrezka's plain 1080p is 720p (Where.rezkaCap, from what its plugin learned of the account, kept in the
    // settings as rezka_best); the others say what they serve.
    private int cap(String source) {
        return source.equals("HDrezka") ? Where.rezkaCap(m.settings().getInt("rezka_best", 0)) : 0;
    }

    private static boolean isIn(View v, View parent) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p == parent) return true;
        return false;
    }

    // ---- asking ----

    private record Answer(List<Online.Row> rows, String problem, Online.Similars similars, boolean kp) {}

    // The source's search (off the UI thread); fresh: what the balancer kept of the title is dropped first (Reload).
    private Answer find(Src s, boolean fresh) {
        if (fresh) s.p.forget(card);
        Online.leave(Similar.KP, null); // this thread's older lookup is not this one's
        Online.kpUsed(false);
        List<Online.Row> rows;
        try {
            rows = s.p.find(film, card, season, episode);
        } catch (LinkageError e) { // a platform call this Android lacks: the row says it can't be reached
            throw new IllegalStateException(e);
        }
        rows = rows == null ? List.of() : rows;
        String problem = s.p.problem();
        // the source's own list, else (nothing found, no other reason) the Kinopoisk lookup's that the id it asks by waits for
        Online.Similars own = s.p.similars();
        boolean kp = Online.kpUsed();
        Online.Similars list = !rows.isEmpty() ? null : own != null ? own : problem == null ? Online.kpLeft() : null;
        return new Answer(rows, problem, list, kp);
    }

    // episodeVariants(): the kept answer (6 h, or this session's list to pick from) draws at once, else the source is asked.
    // A list to pick from is dropped once a title was settled (here or on the source's screen).
    private void ask(Src s) {
        ask(s, false);
    }

    private void ask(Src s, boolean fresh) {
        int mine = ++s.gen;
        s.answered = false;
        s.failed = false;
        s.cached = false;
        s.groups = List.of();
        s.similars = null;
        WhereCache.Entry hit = fresh ? null : cache().load(key(s), System.currentTimeMillis());
        Chose held = LISTS.get(key(s));
        if (held != null && (Similar.has(cardKey(), s.name) || held.kp() && Similar.has(cardKey(), Similar.KP))) held = null;
        if (held == null) LISTS.remove(key(s));
        if (!fresh && (hit != null || held != null)) {
            s.answered = true;
            s.message = "";
            if (held != null) {
                s.similars = held.list();
                s.kp = held.kp();
            } else {
                s.cached = true;
                s.kp = hit.kp();
                List<Online.Row> rows = new ArrayList<>();
                for (WhereCache.Row r : hit.rows()) rows.add(new Online.Row(s.p.name(), film.name(), r.voice(), r.quality(), "", "", "", Map.of()));
                s.groups = OnlineList.group(rows);
                // the kept answer has no links: the source is asked now, so a voice pressed later plays without asking it again
                m.async(s.p, () -> {
                    Answer live;
                    try {
                        synchronized (s.p) {
                            live = find(s, false);
                        }
                    } catch (RuntimeException e) {
                        return; // the press asks again
                    }
                    List<OnlineList.Group> gs = OnlineList.group(live.rows());
                    boolean closed = gs.isEmpty() && live.problem() != null && Lang.t(live.problem()).equals(Lang.t(Online.BLOCKED));
                    m.ui.post(() -> {
                        if (mine != s.gen) return;
                        if (closed) { // in the user's region: the kept voices play nothing. Asked anew, it says so from what it holds
                            cache().forget(key(s));
                            ask(s, false);
                            return;
                        }
                        if (gs.isEmpty()) return;
                        s.groups = gs;
                        s.cached = false;
                        fill(s);
                    });
                });
            }
            fill(s);
            return;
        }
        fill(s);
        m.load(s.p, root, "where " + s.name, () -> find(s, fresh), a -> {
            if (mine != s.gen) return;
            s.answered = true;
            s.groups = OnlineList.group(a.rows());
            s.similars = a.similars();
            s.kp = a.kp();
            s.failed = s.groups.isEmpty() && a.problem() != null && s.similars == null;
            s.message = s.failed ? a.problem() : "";
            // kept: an answer (voices found, or none); not kept: a failure, and a list to pick from outside this session
            if (s.similars != null) LISTS.put(key(s), new Chose(s.similars, s.kp));
            else if (!s.failed) {
                List<WhereCache.Row> kept = new ArrayList<>();
                for (Online.Row r : a.rows()) kept.add(new WhereCache.Row(r.voice() == null ? "" : r.voice(), r.quality() == null ? "" : r.quality()));
                // an empty answer is not kept: a source that refused or broke would read as "no such episode" forever after
                if (!kept.isEmpty()) cache().save(key(s), new WhereCache.Entry(System.currentTimeMillis(), false, s.kp, kept));
            }
            fill(s);
        }, () -> {
            if (mine != s.gen) return;
            s.answered = true;
            s.failed = true;
            s.message = Lang.f("Can't reach {name}", "name", s.name);
            fill(s);
        });
    }

    // again(): forget what this source found (and the balancer's own memory of the title), then look again.
    private void again(Src s) {
        cache().forget(key(s));
        LISTS.remove(key(s));
        ask(s, true);
    }

    // TMDB's own number beside ours, as the episode list shows it (One Piece S2E3 (64)); "" when they are the same
    private String tmdbNumber() {
        Integer on = Episodes.runOn(card, film, season);
        return on == null ? "" : " (" + (episode + on) + ")";
    }

    // ---- doing ----

    private void open(Src s) {
        OnlinePicker page = new OnlinePicker(m);
        page.passed = () -> {
            m.popLevel(true);
            again(s);
        };
        page.show(film, card, season, episode, s.name, s.p);
    }

    // The voice's row at the quality saved by the page's Filter, as OnlinePicker.fill picks it.
    // A kept answer has no links: the source is asked again for the episode and the voice is found in that (playVariant).
    private void play(Src s, OnlineList.Group g) {
        String quality = m.kept("online").getString("quality", "");
        if (!s.cached) {
            op.link(OnlineList.pick(g, quality, Build.VERSION.SDK_INT), g.rows(), s.p, film, card, season, episode, root);
            return;
        }
        if (m.asking) {
            Toast.makeText(m, Lang.t("Still getting the link…"), Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(m, Lang.t("Looking for the voice…"), Toast.LENGTH_SHORT).show();
        m.load(s.p, root, "where play " + s.name, () -> {
            synchronized (s.p) {
                Answer a = find(s, false);
                for (OnlineList.Group x : OnlineList.group(a.rows())) if (x.voice().equals(g.voice())) return x;
                return null;
            }
        }, got -> {
            if (got != null) op.link(OnlineList.pick(got, quality, Build.VERSION.SDK_INT), got.rows(), s.p, film, card, season, episode, root);
            else { // the source no longer lists it: what was kept is old
                Toast.makeText(m, Lang.t("The voice is gone. Searching again…"), Toast.LENGTH_LONG).show();
                again(s);
            }
        }, () -> Toast.makeText(m, Lang.f("Can't reach {name}", "name", s.name), Toast.LENGTH_LONG).show());
    }

    // Hold OK: the source's own page, its place in the order, a new search.
    private void actions(Src s) {
        List<String[]> items = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        items.add(new String[] {"Open the source", null});
        acts.add(() -> open(s));
        items.add(new String[] {"Move to the top", null});
        acts.add(() -> move(s, Where.TOP));
        items.add(new String[] {"Move up", null});
        acts.add(() -> move(s, -1));
        items.add(new String[] {"Move down", null});
        acts.add(() -> move(s, 1));
        if (s.answered) { // while it searches, a reset would be overwritten by that search's answer
            if (Similar.has(cardKey(), s.name) || s.kp && Similar.has(cardKey(), Similar.KP)) {
                items.add(new String[] {Where.FORGET, null});
                acts.add(() -> forget(s));
            }
            items.add(new String[] {"Reload", null});
            acts.add(() -> again(s));
        }
        op.sheet(s.name, items, -1, i -> acts.get(i).run());
    }

    private String cardKey() {
        return ova != null ? "yani_" + ova.id() : card.type() + "_" + card.id();
    }

    // variantsScreen.choose: the candidates, a line each (title, then "year · original"); the pick is kept (similarTitles.save)
    // and the source asked again, which takes the kept title. The Kinopoisk lookup's pick is shared by the sources that
    // follow it: the ones waiting on it are asked again.
    private void choose(Src s) {
        List<Online.Candidate> list = s.similars.items();
        List<String[]> items = new ArrayList<>();
        for (Online.Candidate c : list) items.add(new String[] {c.title(), Similar.sub(c)});
        op.sheet(s.name, items, -1, i -> {
            boolean kpList = s.similars.items().get(0).level().equals("find");
            Similar.save(cardKey(), kpList ? Similar.KP : s.name, list.get(i));
            for (Src x : srcs) if (x == s || kpList && x.kp && x.st() == Where.State.CHOOSE) again(x);
        });
    }

    // again(b, true): the picked title forgotten (both levels), then the source looks again.
    private void forget(Src s) {
        Similar.forget(cardKey(), s.name);
        if (s.kp && Similar.has(cardKey(), Similar.KP)) {
            Similar.forget(cardKey(), Similar.KP);
            KpId.forget(ova != null ? "yani" : card.type(), ova != null ? ova.id() : card.id());
        }
        again(s);
    }

    // The new order for every screen (OnlinePicker's Balancer list is the same sources); this one is laid out again from
    // the answers it has.
    private void move(Src s, int delta) {
        order = Where.move(order, s.name, delta);
        m.kept("online").edit().putString("order", Where.csv(order)).apply();
        relist();
        s.head.requestFocus();
    }
}
