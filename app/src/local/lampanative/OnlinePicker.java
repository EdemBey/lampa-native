package local.lampanative;

import android.content.Context;
import android.os.Build;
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
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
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
    private Online.Candidate chosen; // an episode card (no key): the next load opens it directly, as the plugin's choose() does
    private Online.Similars similars; // the titles the source left to choose from (similars), null when it settled
    private String clarified; // object.clarification: the title typed in the query pill, null when the card's own
    private TextView queryChip;
    private TextView balancerChip, filterChip;
    private int pillId = View.generateViewId(), filterId = View.generateViewId();

    static final String VIEWED = "online_view"; // the plugin's Storage 'online_view': a voice's hash → played (prefs file)
    static final String TORBOX = "TorBox"; // the torrents' list, a choice of the Balancer sheet beside the providers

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
        provider = asked = p;
        quality = m.kept("online").getString("quality", ""); // the plugin's video_quality_default: one for all titles
        voice = "";
        clarified = null;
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
        both.setPadding(m.dp(19), m.hero.headH() + m.dp(4), 0, 0); // under the head bar
        List<ImageView> pics = new ArrayList<>();
        both.addView(infoPanel(f, c, pics), new LinearLayout.LayoutParams((int) (screenW * 0.27f) - m.dp(19), -1));
        LinearLayout right = new LinearLayout(m) { // Left and Right never leave it, Up goes to the head bar (as WhereScreen's column)
            @Override
            public View focusSearch(View focused, int direction) {
                View next = super.focusSearch(focused, direction);
                boolean out = direction == View.FOCUS_UP && Theme.hero();
                return next != null && (out || Ui.inside(next, this)) ? next : focused;
            }
        };
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(m.dp(EM * 1.5f), 0, m.dp(EM * 1.5f), 0);
        LinearLayout controls = new LinearLayout(m);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        TextView[] chip = new TextView[1];
        // Lampa's first pill, the magnifier and the query: OK types a title (filter.onSearch)
        View query = pill("", f.name(), View.generateViewId(), chip, v -> askQuery());
        queryChip = chip[0];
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
        rows.addView(m.ux.text(Lang.f("Searching {name}…", "name", name), 18, 0xff9a9a9a)); // no spinner: nothing runs per frame
        long t = System.currentTimeMillis();
        similars = null;
        Online.Candidate direct = chosen;
        chosen = null;
        m.load(p, root, "online " + name, () -> {
            List<Online.Row> got;
            Film askF = asked(film);
            Home.Card askC = asked(card);
            Online.leave(Similar.KP, null); // this thread's older lookup is not this one's
            Online.kpUsed(false);
            try {
                got = direct != null ? p.find(askF, askC, season, episode, direct) : p.find(askF, askC, season, episode);
            } catch (LinkageError e) { // a platform call this Android lacks: the list says it can't be reached, not "Searching…" for good
                throw new IllegalStateException(e);
            }
            got = got == null ? List.of() : got;
            // component.similars: nothing found and candidates left: the source's own list, else the Kinopoisk lookup's
            Online.Similars own = p.similars();
            Online.Similars list = !got.isEmpty() ? null : own != null ? own : p.problem() == null ? Online.kpLeft() : null;
            return new Found(got, list);
        }, answer -> {
            if (mine != generation) return;
            similars = answer.similars();
            List<Online.Row> found = answer.rows();
            groups = OnlineList.group(found);
            if (!voice.isEmpty() && groups.stream().noneMatch(g -> g.voice().equals(voice))) voice = "";
            Log.i(Main.TAG, name + " " + groups.size() + " voices in " + (System.currentTimeMillis() - t) + " ms");
            fill(!touched);
        }, () -> {
            if (mine != generation) return;
            groups = List.of();
            empty(Lang.f("Can't reach {name}. Pick another Balancer, or press Back.", "name", name));
        });
    }

    private record Found(List<Online.Row> rows, Online.Similars similars) {}

    private void empty(String why) {
        rows.removeAllViews();
        TextView title = m.ux.text("Empty", 26, 0xffbbbbbb);
        title.setPadding(0, m.dp(EM * 3), 0, m.dp(8));
        rows.addView(title);
        rows.addView(m.ux.text(why, 17, 0xffbbbbbb));
    }

    // Set by "Where to watch" for the source it opens: once that one's check is passed, back there with its voices (the owner's ask, 2026-12-26).
    Runnable passed;
    private Online.Provider asked; // the source the page was opened for: another may be picked on it

    // A balancer that failed on a human check (Online.Provider.check): the button to pass it by hand, and the search again after.
    private void offerCheck() {
        Online.Check check = provider.check();
        if (check == null) return;
        TextView[] chip = new TextView[1];
        View b = pill("Pass the check", "", View.generateViewId(), chip, v -> TurboCheck.open(m, check, () -> {
            if (!m.alive(root)) return;
            if (passed != null && provider == asked && m.pageTop == root) passed.run();
            else load();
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
        if (similars != null && groups.isEmpty()) { // component.similars: the titles to choose from in place of the rows
            for (Online.Candidate c : similars.items()) {
                String year = c.year().isEmpty() ? "----" : c.year().substring(0, Math.min(4, c.year().length()));
                made.add(row(c.title(), year + (c.info().isEmpty() ? "" : " / " + c.info()), new Folder(m), () -> 0, () -> false, v -> pick(c), null));
            }
            if (similars.more() != null) made.add(row("Show more", "...", new Folder(m), () -> 0, () -> false, v -> more(), null));
        }
        for (OnlineList.Group g : groups) {
            if (!voice.isEmpty() && !g.voice().equals(voice)) continue;
            Online.Row r = OnlineList.pick(g, quality, Build.VERSION.SDK_INT);
            String title = g.voice().isEmpty() ? film.heading(season, episode) : Where.label(g.voice());
            String seen = OnlineViewed.key(Timeline.original(film), season, episode, g.voice());
            made.add(row(title, OnlineList.info(g, r, film.name(), name), new Play(m), this::percent, () -> m.kept(VIEWED).getBoolean(seen, false),
                v -> link(r, g.rows(), provider, film, card, season, episode, root), () -> actions(seen, r)));
        }
        if (made.isEmpty()) {
            String why = provider.problem();
            empty(why != null ? why : Lang.f("On request ({query}) nothing found on {name}.", "query", film.heading(season, episode), "name", name));
            if (why != null) Toast.makeText(m, Lang.t(why), Toast.LENGTH_LONG).show();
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

    private String cardKey() {
        return card.type() + "_" + card.id();
    }

    private Film asked(Film f) {
        return clarified == null ? f : Similar.clarified(f, clarified);
    }

    private Home.Card asked(Home.Card c) {
        return clarified == null ? c : Similar.clarified(c, clarified);
    }

    // similars' item: the pick is kept (similarTitles.save, "Kinopoisk" for the lookup's list), the source forgets what it
    // held of the title, and its search runs again, which takes the kept title. A clarified screen keeps it for the card
    // too (the next open takes it) and for the clarified search, which reads under its own card.
    private void pick(Online.Candidate c) {
        if (c.key().isEmpty()) { // similarTitles.save skips an episode card (it picks one video, not the title)
            chosen = c;
            provider.forget(asked(card));
            load();
            return;
        }
        String source = c.level().equals("find") ? Similar.KP : label(provider);
        Similar.save(cardKey(), source, c);
        if (clarified != null) Similar.save(asked(card).type() + "_" + asked(card).id(), source, c);
        provider.forget(asked(card));
        load();
    }

    // similars' "Show more": the next page joins the list (network: off the UI thread).
    private void more() {
        Online.Similars held = similars;
        int mine = generation;
        m.load(root, "similars more", () -> held.more().get(), next -> {
            if (mine != generation || similars != held) return;
            similars = next == null ? new Online.Similars(held.items(), null)
                : new Online.Similars(Similar.merge(held.items(), next.items()), next.more());
            fill(false);
            if (next != null && similars.items().size() > held.items().size()) rows.getChildAt(held.items().size()).requestFocus();
            else if (rows.getChildCount() > 0) rows.getChildAt(0).requestFocus();
        }, () -> Toast.makeText(m, Lang.f("Can't reach {name}", "name", label(provider)), Toast.LENGTH_SHORT).show());
    }

    // filter.onSearch: the typed title replaces the card's own for this screen (Activity.replace with clarification).
    private void askQuery() {
        android.widget.EditText input = new android.widget.EditText(m);
        input.setSingleLine();
        LinearLayout box = new LinearLayout(m);
        box.setPadding(m.dp(24), m.dp(8), m.dp(24), 0);
        box.addView(input, new LinearLayout.LayoutParams(-1, -2));
        new android.app.AlertDialog.Builder(m).setTitle(Lang.t("Specify title")).setView(box).setPositiveButton(Lang.t("OK"), (d, w) -> {
            String value = input.getText().toString().trim();
            if (value.isEmpty() || !m.alive(root)) return;
            clarified = value;
            voice = "";
            queryChip.setText(value);
            load();
        }).setNegativeButton(Lang.t("Cancel"), null).show();
    }

    // contextmenu's hover:long, in the plugin's order: mark, unmark, unmark all, reset the time, reset it for all, copy link.
    // Not ported: "Launch player" (this app always plays in DDD) and "Subscribe to translation" (Lampa's CUB call is not here).
    // seen: this voice's hash (OnlineViewed.key).
    private void actions(String seen, Online.Row row) {
        List<String[]> items = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        items.add(new String[] {"Flag", null});
        acts.add(() -> m.kept(VIEWED).edit().putBoolean(seen, true).apply());
        items.add(new String[] {"Uncheck", null});
        acts.add(() -> m.kept(VIEWED).edit().remove(seen).apply());
        items.add(new String[] {"Uncheck all", null});
        acts.add(() -> {
            android.content.SharedPreferences.Editor e = m.kept(VIEWED).edit();
            for (OnlineList.Group g : groups) e.remove(OnlineViewed.key(Timeline.original(film), season, episode, g.voice()));
            e.apply();
        });
        // Timeline.update(0): one point shared by every voice, taken back too (History's Mark unwatched)
        items.add(new String[] {"Reset timecode", null});
        String key = Timeline.key(film, season, episode);
        Runnable reset = () -> m.historyScreen.historyChange("/mine/unwatch", ("{\"hashes\":" + new org.json.JSONArray(List.of(key)) + "}")
            .getBytes(java.nio.charset.StandardCharsets.UTF_8), -1, List.of(key));
        acts.add(reset);
        items.add(new String[] {"Reset timecode for all", null}); // every voice here shares the one point
        acts.add(reset);
        items.add(new String[] {"Copy link", null});
        acts.add(() -> copyLink(row));
        sheet("Action", items, -1, i -> {
            acts.get(i).run();
            FilmPage.remarkView(rows);
        });
    }

    // copylink: the row's link, a choice among its qualities (selectQuality, "Links") when it has them, to the clipboard.
    private void copyLink(Online.Row row) {
        Online.Provider p = provider;
        m.async(p, () -> {
            String url = null;
            List<Online.Track> qualities = List.of();
            try {
                synchronized (p) {
                    url = p.link(row);
                    qualities = new ArrayList<>(p.qualities(row));
                }
            } catch (Throwable e) {
                Log.w(Main.TAG, "copy link " + row.name(), e);
            }
            String got = url;
            List<Online.Track> q = qualities;
            m.ui.post(() -> {
                if (got == null || got.isEmpty()) {
                    String why = p.problem();
                    Toast.makeText(m, Lang.t(why != null ? why : "Can't get the link. Try another one."), Toast.LENGTH_LONG).show();
                } else if (q.isEmpty()) {
                    copy(got);
                } else {
                    List<String[]> items = new ArrayList<>();
                    for (Online.Track t : q) items.add(new String[] {t.label(), null});
                    sheet("Links", items, -1, i -> copy(q.get(i).url()));
                }
            });
        });
    }

    private void copy(String text) {
        try {
            ((android.content.ClipboardManager) m.getSystemService(Context.CLIPBOARD_SERVICE))
                .setPrimaryClip(android.content.ClipData.newPlainText("", text));
            Toast.makeText(m, Lang.t("Link copied to clipboard"), Toast.LENGTH_SHORT).show();
        } catch (RuntimeException e) {
            Toast.makeText(m, Lang.t("Error copying link"), Toast.LENGTH_SHORT).show();
        }
    }

    // How far in the film or episode is (Lampa keeps one point for all voices), 0: not started.
    private int percent() {
        Timeline.Point at = m.marks.get(Timeline.key(film, season, episode));
        if (Timeline.state(at) == Timeline.State.NONE) return 0;
        return Math.max(1, Math.max(at.percent(), at.duration() > 0 ? at.time() * 100 / at.duration() : 0));
    }

    // .online: a dark card (30 %), the play circle, the title 1.6 em, the info line under it; the progress line along
    // the bottom edge; under focus a 2.3 dp white outline instead of a fill.
    private View row(String title, String info, View icon, IntSupplier percent, BooleanSupplier viewed, View.OnClickListener act, Runnable hold) {
        Line r = new Line(m, m.dp, percent.getAsInt());
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(m.dp(EM * 1.2f), m.dp(EM * 1.2f), m.dp(EM * 1.2f), m.dp(EM * 1.2f));
        StateListDrawable bg = new StateListDrawable();
        bg.addState(Main.FOCUSED, outline(0x4d000000, 0xffffffff, 2.3f, 3.4f));
        bg.addState(new int[0], outline(0x4d000000, 0, 0, 3.4f));
        r.setBackground(bg);
        r.setFocusable(true);
        r.setOnClickListener(act);
        if (hold != null) r.setOnLongClickListener(v -> {
            hold.run();
            return true;
        });
        TextView star = m.ux.text("★", 20, 0xffffffff); // .torrent-item__viewed: the voice was played
        r.setTag((Runnable) () -> { // remark(): DDD's point came while the list is open; a mark changed
            r.percent = percent.getAsInt();
            star.setVisibility(viewed.getAsBoolean() ? View.VISIBLE : View.GONE);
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
        r.addView(icon, new LinearLayout.LayoutParams(m.dp(EM * 2.4f), m.dp(EM * 2.4f)));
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
        r.addView(star, new LinearLayout.LayoutParams(-2, -2));
        star.setVisibility(viewed.getAsBoolean() ? View.VISIBLE : View.GONE);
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

    // online_mod_folder's icon: a white folder (its 128 x 112 SVG), the title a similars list item.
    private static final class Folder extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Folder(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float s = getWidth() / 128f, t = (getHeight() - 112 * s) / 2;
            paint.setColor(0xffffffff);
            cv.drawRoundRect(0, t + 20 * s, 128 * s, t + 112 * s, 13 * s, 13 * s, paint);
            paint.setColor(0x3bffffff);
            cv.drawRoundRect(30 * s, t, 98 * s, t + 26 * s, 8 * s, 8 * s, paint);
            paint.setColor(0x82ffffff);
            cv.drawRoundRect(11 * s, t + 8 * s, 117 * s, t + 84 * s, 13 * s, 13 * s, paint);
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
        // what the sources button opened before: its own page (no key: magnets to DDD)
        items.add(new String[] {TORBOX, TorBoxDirect.hasKey() ? "Torrents through your TorBox key" : "Torrents: a magnet to the player"});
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
            v.add(new String[] {Lang.t("Season ") + seasons.get(i).number(), Lang.f("{n} episodes", "n", String.valueOf(seasons.get(i).episodes()))});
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

    // The shown season's episodes: the Filter's Episode switches this page to another one.
    private void episodeSheet() {
        int count = film.episodes().stream().filter(x -> x.number() == season).mapToInt(Film.Season::episodes).findFirst().orElse(0);
        List<String[]> v = new ArrayList<>();
        for (int e = 1; e <= count; e++) v.add(new String[] {Lang.t("Episode") + " " + e, null});
        sheet("Episode", v, Math.max(0, episode - 1), i -> {
            if (i + 1 == episode) return;
            episode = i + 1;
            voice = "";
            heading.setText(film.heading(season, episode));
            load();
        });
    }

    // Reset filter, Balancer, Season, Episode, Translation, Default video quality, as Online Mod's: Season for a series, Translation with several voices, quality with any.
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
        // a series: Season, then its Episode (online_mod.js filter: the season filter of any serial and its episodes' list;
        // this page shows one episode, so the episode is a choice of the Filter)
        if (season > 0 && !film.episodes().isEmpty()) {
            items.add(new String[] {"Season", String.valueOf(season)});
            acts.add(this::seasonSheet);
            items.add(new String[] {"Episode", String.valueOf(episode)});
            acts.add(this::episodeSheet);
        }
        if (groups.size() > 1) {
            items.add(new String[] {"Translation", voice.isEmpty() ? "All" : voice});
            acts.add(() -> {
                List<String[]> v = new ArrayList<>();
                v.add(new String[] {"All", null});
                int now = 0;
                for (OnlineList.Group g : groups) {
                    if (g.voice().equals(voice)) now = v.size();
                    v.add(new String[] {g.voice().isEmpty() ? film.name() : Where.label(g.voice()), null});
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

    // Continue: the balancer's rows again, the voice played last (the first when it is gone), at the saved quality (getDefaultQuality).
    void replay(Film f, Home.Card c, int season, int episode, String provider, String voice, View level) {
        replay(f, c, season, episode, provider, voice, level, false);
    }

    // plugins: they are all loaded.
    private void replay(Film f, Home.Card c, int season, int episode, String provider, String voice, View level, boolean plugins) {
        Online.Provider p = Online.all().stream().filter(x -> x.name().equals(provider)).findFirst().orElse(null);
        if (m.asking) return;
        if (p == null && !plugins) { // a plugin still loading: the app restarted behind the player
            m.asking = true;
            Toast.makeText(m, Lang.t("Getting the link…"), Toast.LENGTH_SHORT).show();
            m.async(() -> {
                try {
                    PluginStore.load(m);
                } finally {
                    m.ui.post(() -> {
                        m.asking = false;
                        if (m.alive(level)) replay(f, c, season, episode, provider, voice, level, true);
                    });
                }
            });
            return;
        }
        if (p == null) { // removed (Manage sources), or a plugin this device lacks (Drive brings the record): what there is
            Toast.makeText(m, Lang.f("Nothing found on {name}.", "name", provider), Toast.LENGTH_LONG).show();
            new WhereScreen(m).show(f, c, season, episode, null);
            return;
        }
        m.asking = true;
        Toast.makeText(m, Lang.t("Getting the link…"), Toast.LENGTH_SHORT).show();
        m.async(p, () -> {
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
                    Toast.makeText(m, Lang.f("Nothing found on {name}.", "name", provider), Toast.LENGTH_LONG).show();
                    return;
                }
                OnlineList.Group g = found.stream().filter(x -> x.voice().equals(voice)).findFirst().orElse(found.get(0));
                link(OnlineList.pick(g, m.kept("online").getString("quality", ""), Build.VERSION.SDK_INT), g.rows(), p, f, c, season, episode, level);
            });
        });
    }

    // What one row's link gave, read right after p.link(row) (valid only until the next link on that provider).
    private record Resolved(String url, Map<String, String> headers, List<Online.Track> qualities, List<Online.Track> subs,
                            String key, String voiceover, String skips, String audio, String source) {}

    private static final long SKIPS_MS = 4000; // animeSkip.prepare: the skip lookups of the whole playlist wait 4 s at most
    private static final long ITEM_MS = 15000; // resolveLazyPlaylist: an item that takes longer is dropped

    // The plugin's getStream for one item, whole under the provider's lock (its reads are good only until its next link).
    // null: no link. skipMs: what the skip lookups have used of their 4 s.
    private static Resolved resolve(Online.Provider p, Online.Row row, Film f, Home.Card c, int season, int episode, long[] skipMs) {
        synchronized (p) {
            String url = p.link(row);
            if (url == null || url.isEmpty()) return null;
            // link() has signed it: what its requests need (the row's own, while the provider has none)
            Map<String, String> signed = p.headers(row);
            Map<String, String> h = signed != null && !signed.isEmpty() ? signed : row.headers();
            List<Online.Track> subs = p.subtitles(row);
            String key = p.itemKey(row), voiceover = p.voiceoverPath(row), skips = "";
            if (skipMs[0] < SKIPS_MS) {
                long t0 = System.currentTimeMillis();
                try {
                    skips = OnlineSkips.entry(f, c, season, episode, p, row, SKIPS_MS - skipMs[0]);
                    String shown = skips.replaceAll("\\?[^\"]*", ""); // queries cut: they may carry tokens
                    Log.i(Main.TAG, "skips " + p.name() + " e" + episode + ": " + shown.substring(0, Math.min(200, shown.length())));
                } catch (RuntimeException e) {
                    Log.w(Main.TAG, "skips " + row.name(), e);
                }
                skipMs[0] += System.currentTimeMillis() - t0;
            }
            return new Resolved(url, h == null ? Map.of() : h, new ArrayList<>(p.qualities(row)), subs, key == null ? "" : key,
                voiceover == null ? "" : voiceover, skips == null ? "" : skips, p.audio(row) == null ? "" : p.audio(row), p.qualitySource(row));
        }
    }

    // OK: the balancer's link, asked off the UI thread (a chain of two requests at it), then DDD through
    // Playback.startPlayer, the source list's own path. m.asking: a second OK meanwhile starts nothing.
    // A series' episode gets the season's others too, as the plugin's playWithoutPreroll: each resolved in order
    // (resolveLazyPlaylist: 120 at most, 15 s each, one that fails is dropped), the voice's row of every episode.
    void link(Online.Row r, List<Online.Row> voiceRows, Online.Provider p, Film f, Home.Card c, int season, int episode, View level) {
        if (m.asking) {
            Toast.makeText(m, Lang.t("Still getting the link…"), Toast.LENGTH_SHORT).show();
            return;
        }
        m.asking = true;
        Toast.makeText(m, Lang.t("Getting the link…"), Toast.LENGTH_SHORT).show();
        // The press writes history and the resume record, before the link is asked (Lampa.Favorite.add('history') in hover:enter)
        m.addHistory(c);
        // Continue plays it again (Playback.play routes the "online:" hash to replay)
        m.kept("last").edit().putString(Timeline.card(c), new Timeline.Last(season, episode,
            Playback.ONLINE + p.name(), -1, r.voice() == null ? "" : r.voice()).save()).apply();
        String quality = m.kept("online").getString("quality", "");
        String voice = r.voice() == null ? "" : r.voice();
        int count = 0; // the season's episodes: a film plays one item
        if (season > 0) for (Film.Season s : f.episodes()) if (s.number() == season) count = s.episodes();
        int total = count;
        TextView[] say = new TextView[1]; // the loading layer's text (resolveLazyPlaylist.update)
        View[] layer = new View[1];
        AtomicBoolean cancelled = new AtomicBoolean(); // Lampa.Loading.start(cb): Back sets it, the item in flight finishes, the rest is dropped
        String seen = OnlineViewed.key(Timeline.original(f), season, episode, voice);
        boolean own = f == film && c == card; // this screen's list: its clarified title is what the other episodes are found by
        Film askF = own ? asked(f) : f;
        Home.Card askC = own ? asked(c) : c;
        m.async(p, () -> {
            long[] skipMs = {0};
            Resolved first = null;
            try {
                first = resolve(p, r, f, c, season, episode, skipMs);
            } catch (Throwable e) { // an Error must still reach the ui.post that clears asking
                Log.w(Main.TAG, "link " + r.name(), e);
            }
            if (first != null) m.ui.post(() -> { // getStream's callback marks the voice viewed, as playWithoutPreroll starts
                m.kept(VIEWED).edit().putBoolean(seen, true).apply();
                if (rows != null && m.alive(root)) FilmPage.remarkView(rows);
            });
            List<Integer> plan = first == null || total < 2 ? List.of() : OnlineList.playlist(total, episode, m.settings().getInt("playlist_max", OnlineList.PLAYLIST_DEFAULT));
            if (plan.size() > 1) m.ui.post(() -> { // Lampa.Loading.start: a layer with the count; Back is its cancel
                FrameLayout shade = new FrameLayout(m);
                shade.setBackgroundColor(0x8c000000);
                TextView t = say[0] = m.ux.text(Lang.t("Preparing playlist: ") + "0 / " + (plan.size() - 1), 20, 0xffffffff);
                shade.addView(t, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
                m.showOverlay(shade, new FrameLayout.LayoutParams(-1, -1), () -> cancelled.set(true));
                layer[0] = shade;
            });
            List<Resolved> out = new ArrayList<>();
            List<Integer> numbers = new ArrayList<>();
            if (first != null && plan.isEmpty()) {
                out.add(first);
                numbers.add(episode);
            }
            int limit = plan.size() - 1, done = 0;
            boolean gone = false;
            for (int n : plan) {
                if (n == episode) {
                    out.add(first);
                    numbers.add(n);
                    continue;
                }
                if (gone && n > episode) break; // the voice has no later episode: the list ends there
                if (cancelled.get()) { // next(): cancelled, finish with what is resolved; the pressed one is already, so walk on to it
                    if (n > episode) break;
                    continue;
                }
                int d = done;
                m.ui.post(() -> { // update(): "Preparing playlist: 3 / 120"
                    if (say[0] != null) say[0].setText(Lang.t("Preparing playlist: ") + d + " / " + limit);
                });
                AtomicBoolean missing = new AtomicBoolean();
                FutureTask<Resolved> task = new FutureTask<>(() -> {
                    synchronized (p) {
                        for (OnlineList.Group g : OnlineList.group(p.find(askF, askC, season, n))) {
                            if (g.voice().equals(voice)) return resolve(p, OnlineList.pick(g, quality, Build.VERSION.SDK_INT), f, c, season, n, skipMs);
                        }
                    }
                    missing.set(true);
                    return null;
                });
                Main.thread("playlist", task);
                try {
                    Resolved x = task.get(ITEM_MS, TimeUnit.MILLISECONDS);
                    if (x != null) {
                        out.add(x);
                        numbers.add(n);
                    }
                } catch (TimeoutException e) {
                    task.cancel(true);
                } catch (Exception e) { // the item failed: dropped, the list goes on
                    Log.w(Main.TAG, "playlist " + n, e);
                }
                if (missing.get() && n > episode) gone = true;
                done++;
            }
            String why = p.problem();
            Resolved head = first;
            m.ui.post(() -> {
                m.asking = false; // Back or Home meanwhile: cleared anyway, the app isn't stuck on it
                if (layer[0] != null && m.overlay == layer[0]) m.closeOverlay();
                if (head == null) {
                    Toast.makeText(m, Lang.t(why != null ? why : "Can't get the link. Try another one."), Toast.LENGTH_LONG).show();
                    if (p == provider && p.check() != null && m.alive(level)) load(); // the list again says so, with the check's button
                    return;
                }
                if (m.stopped || !m.alive(level)) return;
                List<DddExtras.Item> items = new ArrayList<>();
                for (int i = 0; i < out.size(); i++) {
                    Resolved x = out.get(i);
                    Timeline.Point at = m.marks.get(Timeline.key(f, season, numbers.get(i)));
                    // prepare: a list of more than 30 sends no {url} to an external player
                    String seg = total > 30 && !x.skips().isEmpty() ? OnlineSkips.withoutUrls(x.skips()) : x.skips();
                    items.add(new DddExtras.Item(x.url(), x.qualities(), at == null ? 0 : Timeline.resumeMs(at.time(), at.percent()),
                        x.key(), seg, x.audio(), x.source()));
                }
                int at = numbers.indexOf(episode);
                Map<String, String> headers = DddExtras.headers(head.headers(), items, at, head.voiceover());
                Log.i(Main.TAG, label(p) + " link: " + head.qualities().size() + " qualities, " + head.subs().size()
                    + " subtitles, " + out.size() + " items");
                String key = Timeline.key(f, season, episode);
                String title = f.heading(season, episode);
                boolean list = out.size() > 1;
                List<Timeline.Episode> playlist = new ArrayList<>();
                List<List<Online.Track>> subs = new ArrayList<>();
                String[] titles = list ? new String[out.size()] : new String[] {title};
                for (int i = 0; list && i < out.size(); i++) {
                    int n = numbers.get(i);
                    playlist.add(new Timeline.Episode(season, n, Timeline.key(f, season, n), voice, out.get(i).url()));
                    subs.add(out.get(i).subs());
                    titles[i] = f.heading(season, n);
                }
                String[] blank = new String[titles.length];
                java.util.Arrays.fill(blank, "");
                m.playback.startPlayer(head.url(), title, Sources.audio(m.langs()),
                    new Timeline.Playing(key, Timeline.card(c), season, episode, items.get(at).positionMs(), playlist),
                    titles, blank, blank, Map.of(), headers, head.subs(),
                    c.backdrop().isEmpty() ? "" : Main.TILE + c.backdrop(), subs);
            });
        });
    }
}
