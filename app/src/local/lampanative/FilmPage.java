package local.lampanative;

import static local.lampanative.Net.*;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The film page and the pages like it: a film over its backdrop with its info, cast and collection, an actor's or a genre's
 * page, the Watch, Continue, mark and grade buttons, and the marks (/mine's points, DDD's answers) and grades they show and
 * send. The marks themselves, and the levels and the overlay they are drawn into, stay in Main: every screen reads them.
 */
final class FilmPage extends Main.Part {
    final CardUi cardUi = new CardUi(m);
    final Map<String, Film.Extra> extras = new HashMap<>(); // the card's TMDB extras by film, for the seasons screen
    final YaniFilm yani = new YaniFilm(m);
    final Map<String, YaniOrder.Data> yanis = new HashMap<>(); // an anime's YummyAnime rows and order, by film (fill reads it)

    FilmPage(Main m) {
        super(m);
    }

    static final String PHOTO = "https://image.tmdb.org/t/p/w185"; // the cast's 185×278 px photos, cut to a circle

    // The film page; sources: after process death, the source list {season, episode} to open again over it.
    void openFilm(Home.Card c, View card, int[] sources) {
        m.openPage(card);
        m.prefetched = Film.url(c); // in the disk cache now: resting on this card again after Back reads nothing
        showFilm(c, sources);
    }

    // A film over its backdrop (no poster, the backdrop shows through on the right), the
    // info, and under it (the page scrolls) the cast and the film's collection. Drawn at once from the card, again
    // from the worker's /card. A film of the collection goes on top as one more level; Back comes back here.
    void showFilm(Home.Card c, int[] sources) {
        long t = System.currentTimeMillis();
        Kodik.openOn(null); // a page of its own: Kodik and Alloha open as usual until an order/OVA pick says otherwise
        Alloha.openOn(null);
        ScrollView sv = new ScrollView(m);
        sv.setSmoothScrollingEnabled(false);
        sv.setTag(c); // the film level of this film (backTo, where())
        LinearLayout column = new LinearLayout(m);
        column.setOrientation(LinearLayout.VERTICAL);
        int pad = m.dp(24), screen = m.getResources().getDisplayMetrics().heightPixels;
        column.setPadding(m.dp(18) - m.halo, 0, pad, pad); // the info takes the halo back (strip()); the reference's thumbnail starts at 18 dp
        column.setBackground(new CardUi.Scrim(screen));
        sv.addView(column);
        m.hero.head(sv, null); // logo and icons over the backdrop
        List<ImageView> pics = new ArrayList<>();
        // The hero: a screen high, the thumbnail, then the info, at the bottom left over the open backdrop
        LinearLayout hero = new LinearLayout(m);
        hero.setGravity(Gravity.BOTTOM);
        hero.setPadding(m.halo, 0, 0, m.dp(28)); // theme.js .full-start-new padding-bottom 2.5 em
        hero.setMinimumHeight(screen);
        LinearLayout info = new LinearLayout(m);
        info.setOrientation(LinearLayout.VERTICAL);
        if (c.poster().isEmpty()) {
            hero.addView(info);
        } else {
            View thumb = cardUi.thumb(m.pix.picture(TmdbGuard.has(c.poster()) ? Main.POSTER + c.poster() : null, pics, 10 * m.dp), c.type().equals("tv"));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(m.dp(137), m.dp(205));
            tp.setMarginEnd(m.dp(23));
            tp.bottomMargin = m.dp(9); // the reference's thumbnail ends above the buttons' bottom
            hero.addView(thumb, tp);
            hero.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        }
        column.addView(hero);
        fill(column, info, Film.of(c), Film.Extra.EMPTY, c, pics, false);
        m.pushLevel(sv, c.backdrop(), pics, sources == null);
        m.restoring = sources != null;

        m.load(null, "film " + c.id(), () -> {
            String no = m.kids ? m.kidsScreen.refusal(c) : null; // every way to a title in Kids mode comes through here
            if (no != null) return new Shown(null, Film.Extra.EMPTY, no, null);
            Film f = Film.parse(new String(read(Film.url(c)), StandardCharsets.UTF_8));
            Film.Extra x = Film.Extra.EMPTY; // the top's tagline and tags: the page is drawn without them when TMDB is out
            if (!m.kids) {
                try {
                    x = Film.parseExtra(new String(read(Film.extraUrl(c)), StandardCharsets.UTF_8), c.type());
                } catch (IOException | org.json.JSONException e) {
                    Log.w(Main.TAG, "card extra", e);
                }
            }
            // plugin wrapFull (l.404): an anime waits for YummyAnime's rows and order, 3 s at most
            return new Shown(m.kids ? Kids.page(f) : f, x, null, m.kids ? null : yani.load(c, f, x));
        }, shown -> {
            m.restoring = false;
            if (!m.alive(sv)) return;
            if (shown.no() != null) {
                info.removeAllViews();
                info.addView(m.ux.text(shown.no(), 22, Color.WHITE));
                return;
            }
            Film f = shown.f();
            if (m.kids) m.kidsScreen.allowed.add(Timeline.card(c));
            // A film's first sources into the disk cache while the page is read, so Watch shows them at
            // once (a series waits for its episode). Before the page's photos and posters on the pool.
            if (c.type().equals("movie") && !f.imdb().isEmpty() && m.pageTop == sv
                && !Sources.refusedLately(m.refusedAt, System.currentTimeMillis())) { // else a 502 for nothing
                String url = Sources.url(f.imdb(), 0, 0, m.langs(), 0);
                m.preload = m.pool.submit(() -> {
                    cache(url);
                    Log.i(Main.TAG, "sources preloaded " + (System.currentTimeMillis() - t) + " ms after OK");
                    return null;
                });
            }
            extras.put(Timeline.card(c), shown.x());
            if (shown.yani() != null) yanis.put(Timeline.card(c), shown.yani());
            else yanis.remove(Timeline.card(c));
            YaniOrder.Data yo = shown.yani(); // Kodik opens the franchise by its order and places it by YummyAnime's parts
            Kodik.order(Timeline.card(c), yo == null ? List.of() : yo.urls(), yo == null ? List.of() : yo.shikimori(), YaniScreen::read);
            fill(column, info, f, shown.x(), c, pics, true);
            loadMarks(f);
            Log.i(Main.TAG, "film details " + (System.currentTimeMillis() - t) + " ms after OK");
            if (sources != null && m.pageTop == sv) reopen(f, c, sources[0], sources[1], null, false, sources.length > 2);
            else if (m.pageTop == sv) m.playback.nextAfterReopen(f, c); // restored behind DDD after Continue
        }, () -> m.restoring = false); // the page keeps what the card gave it
        // ponytail: a restore whose /card fails stays without its backdrop; Back and in again shows it
    }

    record Shown(Film f, Film.Extra x, String no, YaniOrder.Data yani) {} // a page's film, or why it isn't shown (Kids mode)

    // The top level's backdrop: from the network the first time, from the disk cache when Back returns to it.
    void showBackdrop(long t) {
        View top = m.pageTop;
        String path = m.pageBackdropPath;
        if (path.isEmpty()) return;
        int sw = m.getResources().getDisplayMetrics().widthPixels, sh = m.getResources().getDisplayMetrics().heightPixels;
        m.load(null, "backdrop " + path, () -> {
            // Dimmed, and faded to the ground on the left and at the bottom, in one pass when it loads (a few
            // ms on the pool; per frame: nothing). Software: at the screen's size; GPU: at its own (the GPU
            // scales it for free), then into the GPU only.
            Bitmap raw = Posters.decode(read(Main.BACKDROP + path), false, 1);
            if (raw == null) throw new IOException("not a picture");
            // Theme full: the backdrop is bright (the card's Scrim darkens it under the blocks); light: dimmed as before
            Bitmap b = Posters.fit(raw, m.soft ? sw : raw.getWidth(), m.soft ? sh : raw.getHeight(), !Theme.hero());
            if (!m.soft && Build.VERSION.SDK_INT >= 26) {
                Bitmap g = b.copy(Bitmap.Config.HARDWARE, false);
                b.recycle();
                if (g == null) throw new IOException("no GPU copy"); // out of graphics memory: logged by load()
                b = g;
            }
            return b;
        }, done -> {
            if (m.stopped || m.pageTop != top) { // left meanwhile
                done.recycle(); // 4 MB of pixels (native) that no one will see
                return;
            }
            m.pageBackdrop.setImageBitmap(done);
            Log.i(Main.TAG, "film backdrop " + (System.currentTimeMillis() - t) + " ms after OK " + path);
        }, () -> { });
    }

    // The film's top (the info beside the thumbnail) and under it, as the reference's blocks: In detail, the chips,
    // Producer, Actors, Collection, Recommendations, Similar; their pictures into pics.
    // loaded: f is the worker's /card, not the card's name and year alone. x: TMDB's extras (none: EMPTY).
    void fill(LinearLayout column, LinearLayout info, Film f, Film.Extra x, Home.Card c, List<ImageView> pics,
              boolean loaded) {
        boolean series = c.type().equals("tv");
        info.removeAllViews();
        int textW = m.dp(560);
        // "2008, USA", the title (the year alone before /card), the tagline
        TextView head = m.ux.text(x.head().isEmpty() ? c.year() : x.head(), 13, 0x8cffffff);
        info.addView(head, Ui.wrap());
        TextView name = m.ux.text(f.name(), 48, Color.WHITE);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setMaxWidth(textW);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setShadowLayer(m.dp(6), 0, m.dp(2), 0x99000000);
        LinearLayout.LayoutParams nlp = Ui.wrap();
        nlp.topMargin = -m.dp(9); // theme.js: line-height 1.05, the year sits close over it
        info.addView(name, nlp); // a max width holds only for a wrapped one
        String tagline = !x.tagline().isEmpty() ? x.tagline() : f.original();
        if (!tagline.isEmpty()) {
            TextView t = m.ux.text(tagline, 20, 0xa6ffffff);
            if (!x.tagline().isEmpty()) t.setTypeface(Typeface.defaultFromStyle(Typeface.ITALIC));
            t.setMaxWidth(textW);
            t.setMaxLines(2);
            LinearLayout.LayoutParams tlp = Ui.wrap();
            tlp.topMargin = -m.dp(6);
            info.addView(t, tlp);
        }
        if (!f.scores().isEmpty() || !x.cert().isEmpty() || !x.status().isEmpty()) {
            LinearLayout.LayoutParams lp = Ui.wrap();
            lp.topMargin = m.dp(16);
            View rates = cardUi.rateLine(f.scores(), x.cert(), x.status());
            info.addView(rates, lp);
            if (loaded) { // КП / IMDb / Shiki: only this line is painted again, if the page is still this one
                View[] line = {rates};
                m.extra.want(c.type(), c.id(), f.name(), f.original(), Shikimori.yearOf(c.year()), f.imdb(), x.anime(), more -> {
                    int i = info.indexOfChild(line[0]);
                    if (i < 0) return;
                    info.removeViewAt(i);
                    line[0] = cardUi.rateLine(Shikimori.merge(f.scores(), more), x.cert(), x.status());
                    info.addView(line[0], i, lp);
                });
            }
        }
        String details = Film.heroDetails(f, series);
        if (!details.isEmpty()) {
            TextView line = m.ux.text(details, 15, 0xc7ffffff);
            line.setPadding(0, m.dp(5), 0, 0); // theme.js .rate-line margin-bottom .9 em
            line.setMaxWidth(m.dp(640));
            info.addView(line, Ui.wrap());
        }
        if (!f.where().isEmpty()) {
            TextView where = m.ux.text(f.where(), 15, 0xc7ffffff);
            where.setPadding(0, m.dp(4), 0, 0);
            where.setMaxWidth(textW);
            where.setMaxLines(1);
            where.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(where, Ui.wrap());
        }
        // how comfortably you'd watch it in English (the learn extension's estimate; Learn fills it in)
        TextView english = m.ux.text("", 15, 0xc7ffffff);
        english.setPadding(0, m.dp(4), 0, 0);
        english.setVisibility(View.GONE);
        info.addView(english, Ui.wrap());
        if (f.family()) m.filmNotes.parents(info, c, f, Ui.levelOf(column));
        LinearLayout buttons = m.ux.line();
        buttons.setGravity(Gravity.CENTER_VERTICAL); // Watch, the round ones and ★ differ in height: one middle line
        boolean watchable = f.watchable(series); // a series with no episodes yet: none
        // Settings → Play picks: Best cached: a film's ▶ Play starts the release picked
        // for it (pickSource, under the buttons), Sources lists them all
        boolean picks = !series && m.picks() && !m.kids; // Kids mode finds it at OK (showSources)
        TextView plays = m.ux.text("", 15, 0xffdddddd);
        Runnable sources = () -> { // the film's chooser, as an episode's (Episodes.episodeRow)
            Kodik.openOn(null);
            Alloha.openOn(null);
            if (!series && !m.kids && !Online.all().isEmpty()) new WhereScreen(m).show(f, c, 0, 0, null);
            else m.sourcesScreen.showSources(f, c, 0, 0, null, false);
        };
        if (watchable) {
            Sources.Source[] best = new Sources.Source[1]; // ▶ Play's release, once the first sources are read
            Runnable episodes = () -> {
                Kodik.openOn(null);
                Alloha.openOn(null);
                new Episodes(m, f, c, Timeline.resume(f.episodes(), (s, e) -> m.marks.get(Timeline.key(f, s, e)), last(c))).show();
            };
            TextView watch = cardUi.compact(m.ux.button(picks || m.kids && !series ? "▶  Play" : "▶  Watch", v -> {
                if (series) episodes.run();
                else if (best[0] != null) m.playback.play(f, c, 0, 0, best[0].hash(), best[0].fileIdx(), best[0].title(), Ui.levelOf(column));
                else sources.run(); // none cached, or not read yet
            }));
            watch.setTag(watch.getText().toString()); // the editor's small size leaves the ▶ alone (place)
            watch.setContentDescription(WATCH);
            watch.setOnFocusChangeListener((v, focused) -> { // up from the rows: the whole top again
                if (focused) ((ScrollView) column.getParent()).scrollTo(0, 0);
                watchLabel((TextView) v, focused);
            });
            View cont = cardUi.compact((TextView) continueButton(f, c, watch, column, picks));
            LinearLayout.LayoutParams before = new LinearLayout.LayoutParams(-2, -2);
            before.setMarginEnd(m.dp(8)); // its own gap: hidden, Watch starts the row
            buttons.addView(cont, before); // first, as the design: the one to press
            buttons.addView(watch);
            orderButton(buttons, f, c);
            (cont.getVisibility() == View.VISIBLE ? cont : watch).requestFocus(); // marks known: Continue
            if (picks && loaded) pickSource(f, best, plays, Ui.levelOf(column));
            // the reference's round play-in-circle: the seasons and episodes, whatever Continue plays
            if (series && !m.kids) button(buttons, cardUi.iconButton(CardUi.Icon.EPISODES, "Seasons", v -> episodes.run()));
        }
        if (!watchable) orderButton(buttons, f, c);
        // The reference's round buttons, its order: Trailers, Favorites, Reactions, sources, (Story so far, ★), Wiki, More
        // each film's trailer on its page, not a row of trailers
        if (!f.trailer().isEmpty()) button(buttons, cardUi.iconButton(CardUi.Icon.TRAILER, "Trailer", v -> m.playTrailer(f.trailer())));
        boolean web = loaded && !m.kids; // Kids mode: no accounts, no reactions, no Wikipedia
        if (web) {
            button(buttons, cardUi.iconButton(CardUi.Icon.BOOK, "Favorites", v -> {
                if (m.account() == null && !Home.worker.isEmpty()) Toast.makeText(m, "Sign in to CUB in Settings to use Favorites.", Toast.LENGTH_LONG).show();
                else favoritesSheet(c, f);
            }, () -> m.cub.list().contains(Timeline.card(c)) || m.cub.marks().containsKey(Timeline.card(c))));
            button(buttons, cardUi.iconButton(CardUi.Icon.REACT, "Reactions", v -> reactionsSheet(c)));
        }
        if (picks) button(buttons, cardUi.iconButton(CardUi.Icon.CUBE, "Sources", v -> sources.run()));
        // the page's top (alive() knows it), not column: given column, the status's answer was always dropped
        if (loaded && m.cub.learnBound() && !series && !f.imdb().isEmpty()) {
            learnButton(f, c, buttons, Ui.levelOf(column), english);
        }
        // Story so far: a series with episodes watched before the one Continue goes on with. Its tag shows it
        // once the marks are known (remark), as Continue's
        if (series && loaded && watchable && !m.kids) {
            Supplier<List<int[]>> last = () -> Film.before(f.episodes(),
                Timeline.continueTo(true, f, m.marks::get, last(c)), 3);
            View story = cardUi.iconButton(CardUi.Icon.STORY, "Story so far", v -> {
                List<int[]> now = last.get();
                if (!now.isEmpty()) m.storySoFar(c, now);
            });
            Runnable mark = () -> story.setVisibility(last.get().isEmpty() ? View.GONE : View.VISIBLE);
            story.setTag(mark);
            mark.run();
            button(buttons, story);
        }
        // ★ and ⋯ need only the sign-in: a film with nothing to watch is still marked and graded (e.g.
        // The Miniaturist's "TV Movie" entry on TMDB has no IMDb id, so no sources, and had no ★ either). A series' ⋯
        // has its episodes' ratings, signed in or not
        if (loaded && m.account() != null) {
            TextView grade = gradeButton(c, f);
            grade.setTextSize(18); // the round buttons' size, not a sheet's 48 dp
            grade.setMinHeight(m.dp(36));
            grade.setMinWidth(m.dp(38));
            grade.setIncludeFontPadding(false); // the ★ in the circle's middle, not under it
            grade.setContentDescription("Rating"); // its name in the editor: the ★ itself changes with the grade
            button(buttons, grade);
        }
        if (web) button(buttons, cardUi.iconButton(CardUi.Icon.WIKI, "Wiki", v -> wikiSheet(c, f)));
        if (loaded) {
            Runnable recs = () -> { // More's "Recommendations": the block's title to the top
                for (int i = 0; i < column.getChildCount(); i++) {
                    if ("recs".equals(column.getChildAt(i).getTag())) ((ScrollView) column.getParent()).scrollTo(0, column.getChildAt(i).getTop());
                }
            };
            button(buttons, cardUi.iconButton(CardUi.Icon.DOTS, "More", v -> marksSheet(c, f, m.kids ? null : recs)));
        }
        int fixed = watchable ? 2 : 0; // Continue and Watch stay first; the rest is the viewer's to arrange
        List<View> items = new ArrayList<>();
        while (buttons.getChildCount() > fixed) {
            items.add(buttons.getChildAt(fixed));
            buttons.removeViewAt(fixed);
        }
        List<String> names = new ArrayList<>();
        for (View v : items) names.add(nameOf(v));
        List<View> sorted = new ArrayList<>();
        for (int i : ButtonEdit.order(names, kept(BTN_SORT))) sorted.add(items.get(i));
        View[] edit = new View[1];
        edit[0] = cardUi.iconButton(CardUi.Icon.EDIT, "Edit", v -> editButtons(buttons, fixed, sorted, edit[0], 0, 0));
        place(buttons, fixed, sorted, edit[0]);
        if (!watchable) buttons.getChildAt(0).requestFocus();
        if (buttons.getChildCount() > 0) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = m.dp(18);
            // The row scrolls with the focus (a focused round button grows by its name) and fades at the edges it is cut at.
            HorizontalScrollView strip = new HorizontalScrollView(m);
            strip.setHorizontalScrollBarEnabled(false);
            strip.setHorizontalFadingEdgeEnabled(true);
            strip.setFadingEdgeLength(m.dp(32));
            strip.setPadding(0, m.dp(4), 0, m.dp(4)); // room for the focused button's edge
            strip.addView(buttons);
            info.addView(strip, lp);
        }
        if (picks && watchable && loaded) {
            plays.setPadding(m.dp(4), m.dp(12), 0, 0);
            plays.setVisibility(View.GONE); // no height until pickSource has a line: the block stays where the reference has it
            info.addView(plays);
        }
        if (loaded && !watchable) {
            TextView none = m.ux.text(f.imdb().isEmpty() ? "Nothing to watch: TMDB gives this one no IMDb id, so no sources."
                + (!series ? " Look for it as a series too." : "") : "No episodes out yet.", 16, 0xffbbbbbb);
            none.setPadding(0, m.dp(10), 0, 0);
            info.addView(none);
        }
        if (loaded) blocks(column, f, x, c, pics);
    }

    // A button after another in the row, 8 dp between (the first Watch or Continue has its own gap).
    // --- the buttons' editor: Lampa's menu editor (move up, move down, show) on this row, and the round buttons' size ---

    // BTN_SIZE: each button's name shown always, under the focus or never (ButtonEdit.size)
    static final String BTN_SORT = "full_btn_sort", BTN_HIDE = "full_btn_hide", BTN_SIZE = "full_btn_size";
    private static final String WATCH = "Watch";
    private static final List<String> LARGE = List.of(WATCH, YaniOrder.BUTTON, "Story so far");

    // Its own size: the name always for the three that were text buttons, under the focus for the round ones.
    private int size(String name) {
        return ButtonEdit.size(m.settings().getString(BTN_SIZE, ""), name, LARGE.contains(name) ? ButtonEdit.FULL : ButtonEdit.FOCUS);
    }

    // Watch at its size: its whole label, or the ▶ alone.
    private void watchLabel(TextView watch, boolean focused) {
        if (!(watch.getTag() instanceof String label)) return;
        int size = size(WATCH);
        boolean full = size == ButtonEdit.FULL || size == ButtonEdit.FOCUS && focused;
        watch.setText(full ? label : "▶");
        watch.setPadding(m.dp(full ? 16 : 0), 0, m.dp(full ? 16 : 0), 0);
        watch.setMinWidth(full ? 0 : m.dp(38));
    }

    private List<String> kept(String key) {
        return ButtonEdit.list(m.settings().getString(key, ""));
    }

    private static String nameOf(View b) {
        if (b.getContentDescription() != null) return b.getContentDescription().toString();
        return (b instanceof LinearLayout l ? (TextView) l.getChildAt(1) : (TextView) b).getText().toString();
    }

    // The row again: the fixed buttons, the arranged ones that are shown (a round one large: its name beside it), Edit.
    private void place(LinearLayout row, int fixed, List<View> items, View edit) {
        row.removeViews(fixed, row.getChildCount() - fixed);
        List<String> hide = kept(BTN_HIDE);
        if (fixed == 2 && row.getChildAt(1) instanceof TextView watch) watchLabel(watch, watch.isFocused());
        for (View v : items) {
            v.setSelected(size(nameOf(v)) == ButtonEdit.FULL);
            v.setActivated(size(nameOf(v)) == ButtonEdit.SMALL);
            if (!hide.contains(nameOf(v))) button(row, v);
        }
        button(row, edit);
    }

    // The editor's sheet: a line a button, with ↑ ↓, ✓ (shown) and, for a round one, its size. Each press is kept
    // and shows on the page at once. at, control: where the focus goes (the control just pressed, on its moved line).
    private void editButtons(LinearLayout row, int fixed, List<View> items, View edit, int at, int control) {
        LinearLayout list = m.ux.sheet("Edit", null, null);
        List<String> hide = kept(BTN_HIDE);
        m.ux.footer(list).setText("A: the name always · aA: under the focus · a: never");
        int lead = fixed == 2 ? 1 : 0; // Watch's line: it stays where it is and is always shown, its size is the viewer's
        for (int i = 0; i < items.size() + lead; i++) {
            int n = i - lead;
            View item = n < 0 ? row.getChildAt(1) : items.get(n);
            String name = nameOf(item);
            LinearLayout line = m.ux.line();
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(m.dp(12), m.dp(4), 0, m.dp(4));
            TextView title = m.ux.text(name, 16, hide.contains(name) ? Theme.muted() : Theme.text());
            title.setSingleLine();
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            line.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            java.util.function.BiConsumer<String, Runnable> control2 = (label, act) -> {
                int mine = line.getChildCount() - 1;
                TextView b = m.ux.round(m.ux.button(label, v -> {
                    act.run();
                    List<String> order = new ArrayList<>();
                    for (View v2 : items) order.add(nameOf(v2));
                    m.settings().edit().putString(BTN_SORT, ButtonEdit.json(ButtonEdit.merge(kept(BTN_SORT), order))).apply();
                    place(row, fixed, items, edit);
                    editButtons(row, fixed, items, edit, items.indexOf(item) + lead, mine);
                }));
                b.setTextSize(16);
                b.setMinHeight(m.dp(36));
                b.setMinWidth(m.dp(36));
                LinearLayout.LayoutParams lp = Ui.wrap();
                lp.setMarginStart(m.dp(6));
                line.addView(b, lp);
            };
            if (n < 0) {
                line.addView(new View(m), m.dp(126), 1);
            } else {
                control2.accept("↑", () -> {
                    if (n > 0) java.util.Collections.swap(items, n, n - 1);
                });
                control2.accept("↓", () -> {
                    if (n < items.size() - 1) java.util.Collections.swap(items, n, n + 1);
                });
                control2.accept(hide.contains(name) ? " " : "✓", () -> flip(BTN_HIDE, name));
            }
            if (n < 0 || item instanceof LinearLayout) control2.accept(new String[] {"a", "aA", "A"}[size(name)], () -> m.settings().edit().putString(BTN_SIZE,
                ButtonEdit.resized(m.settings().getString(BTN_SIZE, ""), name, LARGE.contains(name) ? ButtonEdit.FULL : ButtonEdit.FOCUS)).apply());
            else line.addView(new View(m), m.dp(42), 1); // a text button has no size: the columns stay in line
            list.addView(line);
            if (i == at) { // the control pressed, on its line; Watch's line has the size only
                View to = line.getChildAt(Math.min(1 + control, line.getChildCount() - 1));
                (to.isFocusable() ? to : line.getChildAt(line.getChildCount() - 1)).requestFocus();
            }
        }
    }

    private void flip(String key, String name) {
        List<String> now = kept(key);
        if (!now.remove(name)) now.add(name);
        m.settings().edit().putString(key, ButtonEdit.json(now)).apply();
    }

    void button(LinearLayout row, View b) {
        LinearLayout.LayoutParams lp = Ui.wrap();
        if (row.getChildCount() > 0) lp.setMarginStart(m.dp(8));
        row.addView(b, lp);
    }

    // The blocks under the hero, each with the accent bar and its title.
    void blocks(LinearLayout column, Film f, Film.Extra x, Home.Card c, List<ImageView> pics) {
        // In detail: the description on a panel, then date, budget and countries
        if (!f.overview().isEmpty()) {
            column.addView(cardUi.title("In detail"), Ui.wrap());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(m.halo, 0, 0, 0);
            column.addView(cardUi.panel(f.overview()), lp);
        }
        String[][] facts = {{"date of release", x.released()}, {"Budget", x.budget()}, {"Countries", x.countries()}};
        LinearLayout row = new LinearLayout(m);
        row.setPadding(m.halo, m.dp(16), 0, 0);
        for (String[] fact : facts) {
            if (fact[1].isEmpty()) continue;
            LinearLayout one = new LinearLayout(m);
            one.setOrientation(LinearLayout.VERTICAL);
            one.addView(m.ux.text(fact[0], 13, 0x8cffffff));
            TextView v = m.ux.text(fact[1], 17, 0xd9ffffff);
            v.setPadding(0, m.dp(6), 0, 0);
            one.addView(v);
            LinearLayout.LayoutParams lp = Ui.wrap();
            lp.setMarginEnd(m.dp(48));
            row.addView(one, lp);
        }
        if (row.getChildCount() > 0) column.addView(row);
        // Genre, Production, Tags with their counters; OK lists them (a genre opens its page)
        List<String> genres = List.of(Film.pipeGenres(f.line()).split(" \\| "));
        if (genres.size() == 1 && genres.get(0).isEmpty()) genres = List.of();
        LinearLayout chips = new LinearLayout(m) { // Right from the last chip stays: it never jumps to a pill beside the row
            @Override
            public View focusSearch(View focused, int direction) {
                View next = super.focusSearch(focused, direction);
                boolean sideways = direction == FOCUS_LEFT || direction == FOCUS_RIGHT;
                return sideways && (next == null || !Ui.inside(next, this)) ? focused : next;
            }
        };
        chips.setPadding(m.halo, m.dp(18), 0, 0);
        List<String> g = genres;
        if (!g.isEmpty()) {
            chips.addView(cardUi.chip("Genre", g.size(), v -> listSheet("Genre", g, this::showGenreFromSheet)));
        }
        if (!x.companies().isEmpty()) chips.addView(cardUi.chip("Production", x.companies().size(), v -> listSheet("Production", x.companies(), null)));
        if (!x.tags().isEmpty()) chips.addView(cardUi.chip("Tags", x.tags().size(), v -> listSheet("Tags", x.tags(), null)));
        if (chips.getChildCount() > 0) column.addView(chips);
        // Producer (the director) and Actors: round photo, name, role
        int pillW = m.dp(260);
        for (List<Film.Actor> who : List.of(Film.directors(f.cast()), Film.actorsOnly(f.cast()))) {
            if (who.isEmpty()) continue;
            Iterator<Film.Actor> members = who.iterator();
            // OK: their page (showPerson). A /card from before person ids (0) only scrolls the row.
            m.ux.addRows(m.ux.strip(column, cardUi.title(who.get(0).character().equals("Director") ? "Producer" : "Actors"),
                pillW + m.dp(12)), () -> {
                    if (!members.hasNext()) return null;
                    Film.Actor p = members.next();
                    ImageView photo = m.pix.picture(TmdbGuard.has(p.photo()) ? PHOTO + p.photo() : null, pics, -1);
                    View pill = cardUi.person(photo, p.name(), p.character(), pillW);
                    if (p.id() > 0) pill.setOnClickListener(v -> showPerson(p, photo.getDrawable()));
                    return pill;
                }, 6);
        }
        // Collection: all of it, this film too
        List<Home.Card> parts = Film.collectionCards(c, f.parts());
        Iterator<Home.Card> inCollection = parts.iterator();
        if (inCollection.hasNext()) {
            m.ux.addRows(m.ux.strip(column, cardUi.title(f.collection()), m.cardW + m.gap),
                () -> inCollection.hasNext() ? filmCard(inCollection.next(), pics) : null, 7); // 5.5 fit; Bond has 27
        }
        // YummyAnime's two rows take the place of both TMDB's (l.416-421); none to show: TMDB's stay
        YaniOrder.Data y = yanis.get(Timeline.card(c));
        Iterator<YaniOrder.Entry> ai = (y == null ? List.<YaniOrder.Entry>of() : YaniFilm.shown(y.ai())).iterator();
        Iterator<YaniOrder.Entry> users = (y == null ? List.<YaniOrder.Entry>of() : YaniFilm.shown(y.users())).iterator();
        boolean yaniRows = ai.hasNext() || users.hasNext();
        if (ai.hasNext()) {
            TextView title = cardUi.title(YaniOrder.AI_TITLE);
            title.setTag("recs");
            m.ux.addRows(m.ux.strip(column, title, m.cardW + m.gap), () -> ai.hasNext() ? yaniCard(ai.next(), pics) : null, 7);
        }
        if (users.hasNext()) {
            m.ux.addRows(m.ux.strip(column, cardUi.title(YaniOrder.USERS_TITLE), m.cardW + m.gap), () -> users.hasNext() ? yaniCard(users.next(), pics) : null, 7);
        }
        // Recommendations: TMDB's, without what was graded or watched already
        Iterator<Home.Card> similar = f.similar().stream().filter(s -> !m.cub.grades().containsKey(Timeline.card(s))
            && !m.cub.seen().contains(Timeline.card(s))).iterator();
        if (!yaniRows && similar.hasNext()) {
            TextView title = cardUi.title("Recommendations");
            title.setTag("recs");
            m.ux.addRows(m.ux.strip(column, title, m.cardW + m.gap),
                () -> similar.hasNext() ? filmCard(similar.next(), pics) : null, 7);
        }
        // Similar: TMDB's /similar, what the recommendations did not have
        Set<Integer> had = new HashSet<>();
        for (Home.Card s : f.similar()) had.add(s.id());
        Iterator<Home.Card> alike = x.similar().stream().filter(s -> s.id() != c.id() && !had.contains(s.id())).iterator();
        if (!yaniRows && alike.hasNext()) {
            m.ux.addRows(m.ux.strip(column, cardUi.title("Similar"), m.cardW + m.gap),
                () -> alike.hasNext() ? filmCard(alike.next(), pics) : null, 7);
        }
    }

    // A film's card on a page's row (a collection, an actor's): OK opens it on top, or goes back to it when it is
    // open below.
    View filmCard(Home.Card c, List<ImageView> pics) {
        return filmCard(c, pics, null, null);
    }

    // from, hit: the card is YummyAnime's anime and its TMDB title (the plugin's source 'yani' card, l.584)
    View filmCard(Home.Card c, List<ImageView> pics, Yani.Item from, Yani.Hit hit) {
        View card = m.cardView(c, m.pix.picture(TmdbGuard.has(c.poster()) ? Main.POSTER + c.poster() : null, pics, 10 * m.dp));
        m.extra.track(card, c);
        card.setOnClickListener(v -> {
            if (!backTo(l -> isFilm(l, c))) {
                if (from != null) openYani(c, from, hit);
                else showFilm(c, null);
            }
        });
        return card;
    }

    // An anime of YummyAnime opens as its TMDB card; its yani_url keeps the exact match (l.584), and a special that lives inside
    // its show says where (l.579)
    void openYani(Home.Card c, Yani.Item from, Yani.Hit hit) {
        YaniFilm.OPENED.put(Timeline.card(c), from.url());
        YaniOrder.Entry e = new YaniOrder.Entry(from, 0, 0, "", "");
        e.tmdb = hit;
        if (YaniOrder.insideShow(e, null)) yani.note(from, hit);
        showFilm(c, null);
    }

    // "Порядок просмотра", right after Play (l.463): an anime that has an order on YummyAnime
    private void orderButton(LinearLayout buttons, Film f, Home.Card c) {
        YaniOrder.Data y = yanis.get(Timeline.card(c));
        if (y == null || y.order().isEmpty()) return;
        button(buttons, cardUi.iconButton(CardUi.Icon.ORDER, YaniOrder.BUTTON, v -> yani.order(f, c, y)));
    }

    private View yaniCard(YaniOrder.Entry e, List<ImageView> pics) {
        return filmCard(Yani.card(e.item, e.tmdb), pics, e.item, e.tmdb);
    }

    // Back to the level already open below (a film: A → B → A; an actor) instead of one more, so the stack is never
    // deeper than the collection. False when it isn't open.
    boolean backTo(Predicate<View> level) {
        if (m.levels.stream().noneMatch(l -> level.test(l.view()))) return false;
        while (!level.test(m.pageTop)) m.popLevel(false);
        showBackdrop(System.currentTimeMillis()); // none for an actor (its backdrop is "")
        return true;
    }

    // An actor's page, one more level (OK on a cast photo): the photo, the name, born and where, what TMDB says of
    // them, then the worker's rows (Best rated, Films, Series) as Home cards. OK on one opens it on top, or goes back
    // to it when it is open below; an actor open below is gone back to the same way (backTo). Drawn at once from
    // the cast photo; the rest when /person answers. Sized so the first row fits under the top: focus on its first
    // card scrolls nothing (36 dp + the ~160 dp info + the row's title and cards ≈ 515 of the stick's 540 dp). The
    // photo is the cast row's w185 at the cast row's size: drawn 1:1, no scaling each frame in software drawing.
    // ponytail: film → actor → film → actor… stacks levels without bound (views only: a level under another keeps
    // no pictures); cap it if a deep chain shows in the heap
    void showPerson(Film.Actor a, Drawable photo) {
        if (backTo(l -> l.getTag() instanceof Film.Actor o && o.id() == a.id())) return;
        rowsPage(a, a.name(), TmdbGuard.has(a.photo()) ? PHOTO + a.photo() : null, photo, Home.worker.isEmpty() ? Person.tmdbUrl(a.id()) : Person.url(a.id()),
            "OK on the photo"); // no worker: TMDB's own person
    }

    // A genre's page (Search before typing: OK on a genre): its name, then the worker's rows (New, Popular, Best
    // rated films, then series) as an actor's.
    void showGenre(String genre) {
        if (backTo(l -> ("genre " + genre).equals(l.getTag()))) return;
        new Discover(m, genre).show();
    }

    // An actor's or a genre's page: tag (backTo finds it by it), the name, a photo (null: none), the worker's rows.
    void rowsPage(Object tag, String title, String photoUrl, Drawable photo, String url, String again) {
        ScrollView sv = new ScrollView(m);
        sv.setSmoothScrollingEnabled(false);
        sv.setTag(tag);
        LinearLayout column = new LinearLayout(m);
        column.setOrientation(LinearLayout.VERTICAL);
        int pad = m.dp(60);
        column.setPadding(pad - m.halo, m.hero.headH(), pad, pad); // the photo and name take the halo back (strip())
        sv.addView(column);
        m.hero.head(sv, null);
        if (Theme.hero()) sv.setBackground(m.hero.ground());
        List<ImageView> pics = new ArrayList<>();
        LinearLayout content = new LinearLayout(m);
        content.setPadding(m.halo, 0, 0, 0);
        if (photoUrl != null) {
            Posters.Pic cover = (Posters.Pic) m.pix.picture(photoUrl, pics, -1);
            cover.shaded = true; // the cast photo's bitmap, from over the film's backdrop: its corners aren't painted
            if (photo != null && photo != m.empty) cover.setImageDrawable(photo.getConstantState().newDrawable(m.getResources()));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(m.dp(92), m.dp(92));
            lp.setMarginEnd(m.dp(40));
            content.addView(cover, lp);
        }
        LinearLayout info = new LinearLayout(m);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView name = m.ux.text(title, 36, Color.WHITE);
        name.setTypeface(m.medium);
        name.setSingleLine(); // one line, the born line one, the biography 3: the info stays ~160 dp
        name.setEllipsize(TextUtils.TruncateAt.END);
        if (tag instanceof Film.Actor a && m.account() != null) { // Follow beside the name: the info stays as high
            LinearLayout top = m.ux.line();
            top.setGravity(Gravity.CENTER_VERTICAL);
            name.setMaxWidth(m.getResources().getDisplayMetrics().widthPixels * 2 / 3 - m.dp(220));
            top.addView(name, Ui.wrap());
            top.addView(followButton(a), m.ux.spaced());
            info.addView(top);
        } else {
            info.addView(name);
        }
        content.addView(info, m.getResources().getDisplayMetrics().widthPixels * 2 / 3, -2);
        column.addView(content);
        m.pushLevel(sv, "", pics, false);
        m.load(sv, "rows " + url, () -> Person.parse(new String(read(url), StandardCharsets.UTF_8)),
            p -> fillPerson(column, info, p, pics),
            () -> info.addView(m.ux.text("TMDB didn't answer. Back, and " + again + " again.", 18, 0xff9a9a9a)));
    }

    // Follow on a person's page: their coming films (directed, or a lead) go to Coming up.
    // The worker keeps it per CUB account and profile (Lampa's own Subscribe is CUB Premium).
    TextView followButton(Film.Actor a) {
        TextView b = m.ux.button("", null);
        b.setMinHeight(m.dp(44));
        b.setTextSize(18);
        Runnable label = () -> b.setText(m.cub.follows().contains(a.id()) ? "✓  Following" : "Follow");
        label.run();
        b.setOnClickListener(v -> {
            boolean on = !m.cub.follows().contains(a.id());
            Cub.Account acc = m.account();
            b.setText(on ? "Following…" : "Unfollowing…");
            m.load(null, "follow", () -> post("/mine/" + (on ? "follow/" : "unfollow/") + a.id(), acc, new byte[0], "text/plain"), done -> {
                if (done == 204) {
                    Set<Integer> f = new HashSet<>(m.cub.follows());
                    if (on) f.add(a.id());
                    else f.remove(a.id());
                    m.cub = m.cub.withFollows(f);
                    m.loadMine(); // Coming up: their films
                } else {
                    Toast.makeText(m, "Didn't save. Try again.", Toast.LENGTH_LONG).show();
                }
                label.run();
            }, () -> { });
        });
        return b;
    }

    // The actor's line and biography (3 lines: more push the first row under the screen), then the rows. A genre
    // has neither.
    void fillPerson(LinearLayout column, LinearLayout info, Person p, List<ImageView> pics) {
        if (!p.line().isEmpty() || !p.about().isEmpty()) {
            TextView line = m.ux.text(p.line(), 18, 0xffdddddd);
            line.setPadding(0, m.dp(8), 0, m.dp(8));
            line.setSingleLine();
            line.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(line);
            TextView about = m.ux.text(p.about(), 18, 0xffbbbbbb);
            about.setMaxLines(3);
            about.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(about);
        }
        fillRows(column, p.rows(), pics, true);
    }

    // A genre's rows without the films you watched (Cub.watched; the worker sends 100 a row, 20 are shown, so a row
    // stays full), or with them: the switch under the name, remembered (hidden by default).
    // An actor's or a genre's rows under the name; focus: its first card (not when the genre's switch has it).
    void fillRows(LinearLayout column, List<Home.Row> rows, List<ImageView> pics, boolean focus) {
        if (rows.isEmpty()) return;
        LinearLayout first = personRow(column, rows.get(0), pics, true);
        if (focus && first.getChildCount() > 0) first.getChildAt(0).requestFocus();
        // the rows under the screen a frame later: 21 cards in one frame would hold it ~35 ms (review); not when the
        // genre's switch drew them again meanwhile
        m.ui.post(() -> {
            if (first.isAttachedToWindow()) for (Home.Row r : rows.subList(1, rows.size())) personRow(column, r, pics, false);
        });
    }

    // Focus on a card puts its row at the top with its title, as Home's; the first row: the page's top, the name too
    // (back up, the row's title and the name stayed above the screen).
    LinearLayout personRow(LinearLayout column, Home.Row row, List<ImageView> pics, boolean first) {
        Iterator<Home.Card> cards = row.cards().iterator();
        TextView title = m.ux.text(row.title(), 22, Color.WHITE);
        LinearLayout line = m.ux.strip(column, title, m.cardW + m.gap);
        m.ux.addRows(line, () -> {
            if (!cards.hasNext()) return null;
            View card = filmCard(cards.next(), pics);
            card.setOnFocusChangeListener((v, on) -> {
                if (on) ((ScrollView) column.getParent()).scrollTo(0, first ? 0 : title.getTop());
            });
            return card;
        }, 7); // 5.5 fit
        return line;
    }

    // ▶ Play's release: the biggest TorBox has cached in your languages (Sources.best), from the first sources the
    // page preloaded (read from the disk: no second ask). None: ▶ Play opens the list. level: the film's.
    void pickSource(Film f, Sources.Source[] best, TextView plays, View level) {
        String url = Sources.url(f.imdb(), 0, 0, m.langs(), 0);
        Future<?> before = m.preload;
        m.load(level, "pick " + f.imdb(), () -> {
            try {
                if (before != null) before.get();
            } catch (Exception e) {
                // read below, from the network
            }
            return Sources.best(Sources.parse(new String(read(url), StandardCharsets.UTF_8)).streams());
        }, got -> {
            best[0] = got;
            plays.setVisibility(View.VISIBLE);
            plays.setText(got != null ? playsLine(got) : "Nothing cached in " + m.shownLangs() + ": ▶ Play lists the sources");
        }, () -> { // ▶ Play opens the list
            best[0] = null;
            plays.setText("");
        });
    }

    // Hidden for now (user 2026-11-29); true brings the button back. The estimate's line shows either way.
    static final boolean LEARN_BUTTON = false;
    volatile boolean noEstimateRoute; // the extension answered 404/405 to /learn/estimate: ask the status only

    // Learn: asks the worker's /ext/learn extension (a service the user runs beside it) for the film's status once when
    // the page opens, and shows the button only when it answers. OK asks for it, or looks again while it is waiting.
    // english: the line under the film's info line for the estimate ("English: Good · 175 words to Comfortable"),
    // as the button's row has no room for it beside a long Continue
    void learnButton(Film f, Home.Card c, LinearLayout buttons, View level, TextView english) {
        Learn.State[] state = {null};
        boolean[] busy = {false}; // a request is out (disabling the button would drop its focus)
        TextView b = m.ux.button("Learn", null);
        b.setVisibility(View.GONE);
        Runnable draw = () -> {
            b.setText(Learn.label(state[0]));
            Learn.Estimate e = state[0] == null ? null : state[0].estimate();
            if (e != null) english.setText("English: " + Learn.estimateText(e));
            english.setVisibility(e == null ? View.GONE : View.VISIBLE);
        };
        b.setOnClickListener(v -> {
            boolean start = state[0] == null || state[0].askable();
            if (busy[0]) return;
            busy[0] = true;
            b.setText("Learn · …");
            m.pool.execute(() -> {
                Learn.State got = null;
                try {
                    Answer a = start ? m.ask("/ext/learn/queue", Learn.queueBody(f.imdb(), c.id(), f.name())
                        .getBytes(StandardCharsets.UTF_8)) : m.ask("/ext/learn/status?imdb=" + f.imdb(), null);
                    if (a.code() == 200) got = Learn.parse(a.body());
                } catch (IOException e) {
                    Log.w(Main.TAG, "learn", e);
                }
                Learn.State now = got;
                m.ui.post(() -> {
                    busy[0] = false;
                    if (!m.alive(level)) return;
                    if (now != null) state[0] = now.keeping(state[0]);
                    draw.run();
                });
            });
        });
        if (LEARN_BUTTON) buttons.addView(b, buttons.getChildCount() > 0 ? m.ux.spaced() : new LinearLayout.LayoutParams(-2, -2));
        m.pool.execute(() -> {
            Learn.State got = null;
            try {
                // the page asks for the film's estimate (once for this page, no polling; OK looks again); it answers
                // like the status. Any other answer (an extension without the route, an error, a timeout): the plain
                // status, so the button never depends on the estimate. The extension never 404s a film, so a 404 or
                // 405 means the route is missing: later pages go straight to the status.
                Answer a = null;
                if (!noEstimateRoute) {
                    try {
                        a = m.ask("/ext/learn/estimate", Learn.queueBody(f.imdb(), c.id(), f.name())
                            .getBytes(StandardCharsets.UTF_8));
                    } catch (IOException e) {
                        Log.w(Main.TAG, "learn estimate", e);
                    }
                }
                if (a != null && (a.code() == 404 || a.code() == 405)) noEstimateRoute = true;
                if (a == null || a.code() != 200) a = m.ask("/ext/learn/status?imdb=" + f.imdb(), null);
                if (a.code() == 200) got = Learn.parse(a.body());
            } catch (IOException e) {
                Log.w(Main.TAG, "learn status", e);
            }
            Learn.State now = got;
            if (now == null) return; // no extension, or it is down: no button
            m.ui.post(() -> {
                if (!m.alive(level)) return;
                state[0] = now.keeping(state[0]);
                draw.run();
                b.setVisibility(View.VISIBLE);
            });
        });
    }

    // "Plays [4K] [DV] [REMUX] · RU · 74.3 GB · ⚡ Cached": the picture's badges as the source rows' chips.
    CharSequence playsLine(Sources.Source s) {
        SpannableStringBuilder line = new SpannableStringBuilder("Plays  ");
        for (String b : Sources.picture(s)) m.ux.chip(line, b);
        line.append(Sources.tracks(s.languages(), m.langs())).append(" · ").append(s.size()).append(" · ");
        int start = line.length();
        line.append(Sources.BOLT + " Cached");
        line.setSpan(new Ui.Tint(Home.GREEN, Home.GREEN), start, line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return line;
    }

    // Continue, beside Watch while there is somewhere to go on (marks: the worker's points, DDD's): a series to the
    // episode being watched or the next one, a film being watched. Its source last played again when it is that
    // episode (or the film); else that episode's list, and the same release (a season's torrent) plays from it
    // at once when it has that episode, else it is only focused.
    // hides: watch is ▶ Play, which Continue stands in for while it shows (both resume; a shorter row).
    View continueButton(Film f, Home.Card c, View watch, View column, boolean hides) {
        boolean series = c.type().equals("tv");
        TextView b = m.ux.button("", v -> {
            Timeline.Last last = last(c);
            int[] to = Timeline.continueTo(series, f, m.marks::get, last);
            if (to == null) return; // hidden meanwhile
            // an online source goes on in the same source and voice on the next episode too (the plugin's «Продолжить»);
            // a TorBox release is found again in that episode's list
            boolean online = last != null && last.hash() != null && last.hash().startsWith(Playback.ONLINE);
            if (Timeline.replays(last, to) || online) {
                m.playback.play(f, c, to[0], to[1], last.hash(), last.fileIdx(), last.name(), Ui.levelOf(column));
            } else {
                reopen(f, c, to[0], to[1], last != null ? last.hash() : null, true);
            }
        });
        Runnable mark = () -> {
            int[] to = Timeline.continueTo(series, f, m.marks::get, last(c));
            boolean was = b.getVisibility() == View.VISIBLE;
            b.setVisibility(to == null ? View.GONE : View.VISIBLE);
            if (hides && to == null) watch.setVisibility(View.VISIBLE);
            if (to == null) return;
            String left = series ? null : Timeline.posterLeft(m.cub.left().get(Timeline.card(c)));
            b.setText(Lang.t("▶  Continue") + (series ? " · " + Lang.t("S") + to[0] + " " + Lang.t("E") + to[1] : left == null ? "" : " · " + left));
            if (!was && watch.hasFocus()) b.requestFocus(); // shown now: the one to press
            else if (!was) refocusBelow(Ui.levelOf(column), watch, b); // the page is under the episodes: Back lands on it
            if (hides) watch.setVisibility(View.GONE);
        };
        b.setVisibility(View.GONE);
        b.setTag(mark);
        mark.run();
        return b;
    }

    // The film page under another level (the episodes) remembers the focus it had; when that was `old` (Watch) and
    // `now` (Continue) has just appeared, Back lands on `now`. Focus the user moved elsewhere is left alone.
    void refocusBelow(View page, View old, View now) {
        List<Main.Level> all = new ArrayList<>(m.levels);
        if (all.stream().noneMatch(l -> l.view() == page && l.focus() == old)) return;
        m.levels.clear();
        for (int i = all.size() - 1; i >= 0; i--) {
            Main.Level l = all.get(i);
            m.levels.push(l.view() == page && l.focus() == old ? new Main.Level(l.view(), now, l.backdrop(), l.pictures()) : l);
        }
    }

    // ⋯ beside Watch, a side sheet: a series' episode ratings (signed in or not), then, signed in, Claude's notes and Add
    // to (Remove from) My list (f: from the film page; null: ≡ on a poster, which has its own row for My list) and marks
    // for leaving Continue browsing (finish later, or not at all): Finish later, Not interested, Watched it, or none; the
    // film's own ✓. One character: a worded button has no room in the row beside "Continue S1 E9". Home's rows follow.
    void marksSheet(Home.Card c, Film f) {
        marksSheet(c, f, null);
    }

    // recs: the film page's "Recommendations" row, first in the sheet (More); null: none (Home's ≡).
    void marksSheet(Home.Card c, Film f, Runnable recs) {
        String now = m.cub.marks().get(Timeline.card(c)), name = Cub.markName(now);
        LinearLayout list = m.ux.sheet(c.name(), name == null ? null : "Marked: " + name, this::remark);
        if (recs != null && f != null && !f.similar().isEmpty()) {
            list.addView(m.ux.sheetRow("Recommendations", "TMDB's, under the cast", null, r -> {
                m.closeOverlay();
                recs.run();
            }));
        }
        if (f != null && c.type().equals("tv") && f.watchable(true)) {
            list.addView(m.ux.sheetRow("Episode ratings", "Every episode's score, season by season", null, r -> {
                m.closeOverlay();
                new RatingsScreen(m, f, c).show();
            }));
            if (m.account() == null) return;
            list.addView(m.ux.divider());
        }
        if (f != null) {
            m.filmNotes.rows(list, c, f);
            boolean listed = m.cub.list().contains(Timeline.card(c));
            list.addView(m.ux.sheetRow(listed ? "Remove from My list" : "Add to My list", "Lampa's Bookmarks, its Later too",
                null, r -> toggleList(c)));
            list.addView(m.ux.divider());
        }
        for (String[] mark : Cub.MARKS) list.addView(m.ux.sheetRow(mark[1], mark[2], Ui.check(mark[0].equals(now)), r -> setMark(c, mark[0])));
        if (now != null) list.addView(m.ux.sheetRow("No mark", "Back in Continue browsing while it's being watched",
            null, r -> setMark(c, "none")));
    }

    // The bookmark button, signed in: My list (Lampa's Bookmarks) and the marks the app's CUB client can set, as the
    // ⋯ sheet lists them. Their posts go through the worker (Net.post): without one they say CUB didn't take it.
    void favoritesSheet(Home.Card c, Film f) {
        String now = m.cub.marks().get(Timeline.card(c)), name = Cub.markName(now);
        LinearLayout list = m.ux.sheet("Favorites", name == null ? null : "Marked: " + name, this::remark); // the bookmark's fill
        boolean listed = m.cub.list().contains(Timeline.card(c));
        list.addView(m.ux.sheetRow(listed ? "Remove from My list" : "Add to My list", "Lampa's Bookmarks, its Later too",
            Ui.check(listed), r -> toggleList(c)));
        list.addView(m.ux.divider());
        for (String[] mark : Cub.MARKS) list.addView(m.ux.sheetRow(mark[1], mark[2], Ui.check(mark[0].equals(now)), r -> setMark(c, mark[0])));
        if (now != null) list.addView(m.ux.sheetRow("No mark", "Back in Continue browsing while it's being watched",
            null, r -> setMark(c, "none")));
    }

    // Reactions, a side sheet: CUB's five with their counters (read without an account, GET reactions/get/<type>_<id>);
    // OK adds one (GET reactions/add/<type>_<id>/<kind>?uid=<this device's>), once a kind a title as the core does.
    void reactionsSheet(Home.Card c) {
        LinearLayout list = m.ux.sheet("Reactions", c.name(), null);
        android.content.SharedPreferences kept = m.kept("reactions");
        String key = Reactions.key(c);
        TextView[] counters = new TextView[Reactions.KINDS.size()];
        int[] count = new int[counters.length];
        Runnable draw = () -> {
            List<String> given = Reactions.given(kept.getString("given", ""), key);
            for (int i = 0; i < counters.length; i++) {
                counters[i].setText((given.contains(Reactions.KINDS.get(i).type()) ? "✓ " : "") + Reactions.shortNumber(count[i]));
            }
        };
        for (int i = 0; i < counters.length; i++) {
            Reactions.Kind k = Reactions.KINDS.get(i);
            int at = i;
            LinearLayout row = m.ux.sheetRow(k.emoji() + "  " + k.label(), null, "…", r -> {
                if (Reactions.given(kept.getString("given", ""), key).contains(k.type())) {
                    Toast.makeText(m, "You have already left a reaction", Toast.LENGTH_SHORT).show();
                    return;
                }
                String uid = kept.getString("uid", null);
                if (uid == null) {
                    uid = java.util.UUID.randomUUID().toString().replace("-", "");
                    kept.edit().putString("uid", uid).apply();
                }
                String url = Reactions.addUrl(c, k.type(), uid);
                m.load(null, "reaction", () -> {
                    Answer a = send(open(url, 20000), null, "text/plain");
                    if (a.code() != 200) throw new IOException("HTTP " + a.code());
                    return a.code();
                }, done -> {
                    kept.edit().putString("given", Reactions.with(kept.getString("given", ""), key, k.type())).apply();
                    count[at]++;
                    draw.run();
                }, () -> Toast.makeText(m, "You have already left a reaction", Toast.LENGTH_SHORT).show());
            });
            counters[i] = (TextView) row.getChildAt(1);
            list.addView(row);
        }
        m.load(null, "reactions " + key, () -> Reactions.counts(new String(read(Reactions.getUrl(c)), StandardCharsets.UTF_8)), got -> {
            System.arraycopy(got, 0, count, 0, count.length);
            draw.run();
        }, () -> {
            for (TextView t : counters) t.setText("");
        });
    }

    // Wiki, a side sheet: Wikipedia's articles for this title, best first (Wiki's ranking, the WikiFind plugin's);
    // OK reads one as plain text.
    void wikiSheet(Home.Card c, Film f) {
        LinearLayout list = m.ux.sheet("Wikipedia: " + f.name(), null, null);
        TextView state = m.ux.text("Searching…", 16, 0xff9a9a9a);
        state.setPadding(m.dp(12), m.dp(8), m.dp(12), 0);
        list.addView(state);
        boolean tv = c.type().equals("tv");
        String year = c.year(), suffix = Wiki.suffix(tv, (f.line().contains("Animation") || f.line().contains("мультфильм")));
        m.load(null, "wiki " + c.id(), () -> {
            List<List<Wiki.Hit>> all = new ArrayList<>();
            for (String t : Wiki.titles(f.name(), f.original())) {
                all.add(Wiki.rank(new String(read(Wiki.searchUrl(t, year, suffix)), StandardCharsets.UTF_8), t, year, suffix));
            }
            return Wiki.merge(all);
        }, found -> {
            if (m.overlay == null || !state.isAttachedToWindow()) return; // closed meanwhile
            if (found.isEmpty()) {
                state.setText("Nothing found.");
                return;
            }
            list.removeView(state);
            for (String title : found) {
                list.addView(m.ux.sheetRow(title, null, null, r -> {
                    wikiArticle(title, () -> wikiSheet(c, f));
                }));
            }
            list.getChildAt(0).requestFocus();
        }, () -> state.setText("Wikipedia didn't answer. Back, and try again."));
    }

    // One article as plain text (Wikipedia's extract), a wide panel; Back returns to the list.
    void wikiArticle(String title, Runnable back) {
        LinearLayout panel = Ui.trapped(m);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(m.ux.shape(Theme.PANEL * m.dp, 0xfc101218, Theme.edge())); // near-opaque, as the sheets
        panel.setPadding(m.dp(28), m.dp(24), m.dp(28), m.dp(16));
        TextView head = m.ux.text(title, 24, Color.WHITE);
        head.setTypeface(m.medium);
        head.setPadding(0, 0, 0, m.dp(12));
        panel.addView(head);
        ScrollView sv = new ScrollView(m);
        sv.setSmoothScrollingEnabled(false);
        sv.setVerticalScrollBarEnabled(false);
        TextView body = m.ux.text("Loading…", 17, 0xffdddddd);
        body.setLineSpacing(0, 1.35f);
        body.setFocusable(true); // a focused text taller than the screen: Up and Down scroll it
        sv.addView(body);
        panel.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(m.dp(720), -1, Gravity.CENTER_HORIZONTAL);
        lp.setMargins(0, m.dp(24), 0, m.dp(24));
        m.showOverlay(panel, lp, null);
        m.overlayBack = back;
        m.load(null, "wiki " + title, () -> Wiki.extract(new String(read(Wiki.extractUrl(title)), StandardCharsets.UTF_8)),
            text -> body.setText(text.isEmpty() ? "No text in this article." : article(text)),
            () -> body.setText("Wikipedia didn't answer. Back, and try again."));
    }

    // The article's text with its section titles as headings: bold, larger, spaced.
    private CharSequence article(String text) {
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        for (Wiki.Part p : Wiki.parts(text)) {
            if (sb.length() > 0) sb.append(p.level() == 0 ? "\n\n" : "\n\n\n");
            int at = sb.length();
            sb.append(p.text());
            if (p.level() > 0) {
                sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), at, sb.length(), 0);
                sb.setSpan(new android.text.style.RelativeSizeSpan(p.level() == 2 ? 1.25f : 1.1f), at, sb.length(), 0);
                sb.setSpan(new android.text.style.ForegroundColorSpan(Color.WHITE), at, sb.length(), 0);
            }
        }
        return sb;
    }

    // A chip's list (Genre, Production, Tags): one row each; open: what OK does (null: nothing).
    void listSheet(String title, List<String> items, Consumer<String> open) {
        LinearLayout list = m.ux.sheet(title, null, null);
        for (String item : items) list.addView(m.ux.sheetRow(item, null, null, open == null ? null : r -> open.accept(item)));
    }

    void showGenreFromSheet(String genre) {
        m.closeOverlay();
        showGenre(genre);
    }

    // Add to (Remove from) My list: Lampa's Bookmarks (its Later too when removing).
    void toggleList(Home.Card c) {
        String key = Timeline.card(c);
        boolean listed = m.cub.list().contains(key);
        postMine(c, listed ? "unbook" : "book", () -> {
            Set<String> l = new HashSet<>(m.cub.list());
            if (listed) l.remove(key);
            else l.add(key);
            m.cub = m.cub.withList(l);
        });
    }

    // ★ beside ⋯: the film's grade, Lampa's (shared through the worker's /grades), the star in its color; OK: the
    // grade bar under the buttons. A graded film leaves Home's Rate what you watched.
    TextView gradeButton(Home.Card c, Film f) {
        TextView b = m.ux.button("★", null);
        paintGrade(b, m.cub.grades().get(Timeline.card(c)));
        Consumer<String> under = asked -> {
            View buttons = (View) b.getParent();
            int[] p = new int[2];
            buttons.getLocationInWindow(p); // the window is the screen (fullscreen), and the sheets' parent fills it
            int in = m.dp(16); // the bar's padding: its pills line up with the buttons
            gradeBar(c, f.original(), p[0] - in, p[1] + buttons.getHeight() + in, g -> paintGrade(b, g), null, asked);
        };
        b.setOnClickListener(v -> under.accept(null));
        askGradeKey = Timeline.card(c);
        askGradeRun = () -> {
            if (b.isAttachedToWindow()) under.accept(c.name());
        };
        m.ui.post(this::askGrade); // a page built after DDD answered (the app was killed while it played)
        return m.ux.round(b);
    }

    // How was it?: back from DDD with a film watched to the end and not graded, its page's
    // grade bar opens by itself with Later. The film's ★ sets what to run (its page may be built after DDD answers).
    String askGradeFor; // the film ("movie_603") whose grade to ask, until its page shows
    String askGradeKey; // the film whose ★ is on the page, and what opens its bar
    Runnable askGradeRun;

    void askGrade() {
        if (askGradeFor == null || !askGradeFor.equals(askGradeKey) || askGradeRun == null) return;
        askGradeFor = null;
        m.ui.postDelayed(askGradeRun, 400); // laid out again after DDD
    }

    // OK on a Rate what you watched card: the grade bar under it, without opening the film (no /card, no backdrop).
    // Graded, the film leaves the row: focus goes on to the card after it first, so it stays in the row.
    // rate: from Rate what you watched (else ≡ on a poster: No grade instead of Open film, focus stays).
    void rateBar(Home.Card c, View card, boolean rate) {
        View strip = (View) card.getParent().getParent(); // under the row: a card beside may take two lines
        int[] p = new int[2];
        strip.getLocationInWindow(p);
        gradeBar(c, "", p[0], p[1] + strip.getHeight() + m.dp(12), g -> {
            if (!rate) return;
            ViewGroup line = (ViewGroup) card.getParent();
            int i = line.indexOfChild(card);
            View next = line.getChildAt(i + 1 < line.getChildCount() ? i + 1 : i - 1);
            if (next != null) next.requestFocus();
        }, rate ? () -> openFilm(c, card, null) : null, null);
    }

    // The grade bar: the grades as pills on an opaque bar at x, y, and what the focused
    // one does under them. saved: after a grade is saved (the page's ★ repainted). open: Home's "Open film" (null on
    // the film page, which offers No grade instead). asked: the film's name when it opened by itself after the film
    //: "How was it?" over the pills and Later after them.
    void gradeBar(Home.Card c, String original, int x, int y, Consumer<String> saved, Runnable open,
                          String asked) {
        String now = m.cub.grades().get(Timeline.card(c));
        LinearLayout pills = m.ux.trapped();
        TextView hint = m.ux.text("", 15, 0xffdddddd);
        String after = open != null ? ". Graded, " + c.name() + " leaves this row." : "";
        for (String[] g : Cub.GRADES) {
            SpannableStringBuilder label = new SpannableStringBuilder("★  " + g[1] + (g[0].equals(now) ? "  ✓" : ""));
            label.setSpan(new Ui.Tint(Color.parseColor(g[2]), 0xff111111), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            gradePill(pills, label, g[3] + after, hint, v -> setGrade(c, original, g[0], saved));
        }
        if (open == null && now != null) {
            gradePill(pills, "No grade", "Back in Rate what you watched", hint, v -> setGrade(c, original, null, saved));
        }
        if (open != null) {
            gradePill(pills, "Open film  →", "Its page: watch it, mark it", hint, v -> {
                m.closeOverlay();
                open.run();
            }).setBackground(m.ux.glass(m.pill, 0, 0x26ffffff));
        }
        if (asked != null) {
            gradePill(pills, "Later", "Grade it from ★ on its page any time", hint, v -> m.closeOverlay())
                .setBackground(m.ux.glass(m.pill, 0, 0x26ffffff));
        }
        LinearLayout bar = new LinearLayout(m);
        bar.setOrientation(LinearLayout.VERTICAL);
        int in = m.dp(16);
        bar.setPadding(in, in, in, in);
        bar.setBackground(m.ux.shape(24 * m.dp, Theme.panel(), Theme.edge()));
        if (asked != null) {
            TextView title = m.ux.text("How was " + asked + "?", 22, Color.WHITE);
            title.setPadding(m.dp(4), 0, 0, m.dp(12));
            bar.addView(title);
        }
        bar.addView(pills);
        hint.setPadding(m.dp(4), m.dp(12), 0, 0);
        bar.addView(hint);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2);
        lp.leftMargin = x;
        lp.topMargin = y;
        m.showOverlay(bar, lp, null);
    }

    TextView gradePill(LinearLayout pills, CharSequence label, String does, TextView hint,
                               View.OnClickListener action) {
        TextView p = m.ux.button("", action);
        p.setText(label);
        p.setTextSize(17);
        p.setPadding(m.dp(16), 0, m.dp(16), 0);
        p.setMinHeight(m.dp(44));
        p.setBackground(m.ux.glass(m.pill, 0x22ffffff, 0));
        p.setOnFocusChangeListener((v, focused) -> {
            if (focused) hint.setText(does);
        });
        LinearLayout.LayoutParams lp = Ui.wrap();
        if (pills.getChildCount() > 0) lp.setMarginStart(m.dp(8));
        pills.addView(p, lp);
        return p;
    }

    static void paintGrade(TextView b, String g) {
        String[] x = Cub.grade(g);
        b.setTextColor(new ColorStateList(new int[][] {{android.R.attr.state_focused}, {}},
            new int[] {0xff111111, x == null ? Color.WHITE : Color.parseColor(x[2])}));
    }

    void setGrade(Home.Card c, String original, String g, Consumer<String> saved) {
        Cub.Account a = m.account();
        View panel = m.overlay;
        Toast.makeText(m, "Saving…", Toast.LENGTH_SHORT).show();
        byte[] body = Cub.gradeBody(c, original, g, System.currentTimeMillis()).getBytes(StandardCharsets.UTF_8);
        m.load(null, "grade", () -> post("/grades", a, body, "application/json"), done -> {
            if (done != 200) {
                Toast.makeText(m, "The grade wasn't saved. Try again.", Toast.LENGTH_LONG).show();
                return;
            }
            Map<String, String> graded = new HashMap<>(m.cub.grades());
            if (g == null) graded.remove(Timeline.card(c));
            else graded.put(Timeline.card(c), g);
            m.cub = m.cub.withGrades(graded);
            if (m.overlay == panel) m.closeOverlay(); // not Back meanwhile
            saved.accept(g);
            m.loadMine(); // Home's Rate what you watched
        }, () -> { });
    }

    void setMark(Home.Card c, String mark) {
        postMine(c, mark, () -> {
            Map<String, String> marked = new HashMap<>(m.cub.marks());
            if (mark.equals("none")) marked.remove(Timeline.card(c));
            else marked.put(Timeline.card(c), mark);
            m.cub = m.cub.withMarks(marked);
        });
    }

    // POST /mine/<list>/<type>/<id> (a mark, My list); saved: what the app keeps once CUB took it. Home's rows follow.
    void postMine(Home.Card c, String list, Runnable saved) {
        Cub.Account a = m.account();
        View panel = m.overlay;
        Toast.makeText(m, "Saving…", Toast.LENGTH_SHORT).show();
        m.load(null, "mine post", () -> post("/mine/" + list + "/" + c.type() + "/" + c.id(), a, new byte[0], "text/plain"), done -> {
            if (done != 204) {
                Toast.makeText(m, "CUB didn't take it. Try again.", Toast.LENGTH_LONG).show();
                return;
            }
            saved.run();
            if (m.overlay == panel) m.closeOverlay();
            m.loadMine(); // Home's rows: out of Continue browsing, into Finish later or My list
        }, () -> { });
    }

    // The source last played of this film or series (play() keeps it), or null.
    Timeline.Last last(Home.Card c) {
        return Timeline.Last.of(m.kept("last").getString(Timeline.card(c), null));
    }

    // The worker's points for a film or a series' episodes (one D1 read, ~0.2 s, Lampa's too): the marks.
    // ponytail: each remark() hashes every episode's key again (~3000 on a 1000-episode series, a few ms, only when
    // marks come); keep the keys per film if that shows up
    void loadMarks(Film f) {
        if (m.kids) {
            m.kidsScreen.loadMarks();
            return;
        }
        m.load(null, "marks", () -> {
            Answer a = m.ask("/timeline?hash=" + Timeline.keys(f), null); // up to 1000 keys: off the UI thread
            if (a.code() != 200) throw new IOException("HTTP " + a.code());
            return Timeline.marks(a.body());
        }, got -> {
            Timeline.merge(m.marks, got, m.played);
            remark();
        }, () -> { }); // no marks
    }

    // A row whose line (its child) shows watch marks: set now, and again by remark().
    static void marked(LinearLayout r, int child, Supplier<CharSequence> text) {
        Runnable set = () -> ((TextView) r.getChildAt(child)).setText(text.get());
        set.run();
        r.setTag(set);
    }

    // The marks again (seasons' and episodes' rows, Continue), on top or under it: the worker's points came, or DDD's.
    void remark() {
        if (m.pageTop != null) remarkView(m.pageTop);
        for (Main.Level l : m.levels) remarkView(l.view());
    }

    static void remarkView(View v) {
        if (v.getTag() instanceof Runnable mark) mark.run();
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) remarkView(g.getChildAt(i));
    }

    // A film level or a source list saves its film (and the list's season, episode); other lists save nothing.
    static boolean where(View level, Bundle out) {
        if (level.getTag() instanceof SourcesScreen.SourceList s) {
            out.putStringArray("film", s.c().save());
            out.putIntArray("sources", new int[] {s.season(), s.episode()});
            return true;
        }
        if (level.getTag() instanceof WhereScreen.Level w) { // a third number: "Where to watch", not the source list
            out.putStringArray("film", w.c().save());
            out.putIntArray("sources", new int[] {w.season(), w.episode(), 1});
            return true;
        }
        if (level.getTag() instanceof Home.Card c) {
            out.putStringArray("film", c.save());
            return true;
        }
        return false;
    }

    // TMDB's films and series number apart (movie 1399 isn't series 1399): an actor's rows hold both.
    static boolean isFilm(View level, Home.Card film) {
        return level.getTag() instanceof Home.Card c && c.id() == film.id() && c.type().equals(film.type());
    }

    // The source list open before process death, over its film read again: Back goes the same way as before.
    // prefer: Continue's release to focus in the source list; autoplay: Continue's, it plays at once when there.
    void reopen(Film f, Home.Card c, int season, int episode, String prefer, boolean autoplay) {
        reopen(f, c, season, episode, prefer, autoplay, false);
    }

    // where: "Where to watch" was open, not the source list (the episode comes back by its number only).
    private void reopen(Film f, Home.Card c, int season, int episode, String prefer, boolean autoplay, boolean where) {
        if (season > 0) {
            if (f.episodes().stream().noneMatch(x -> x.number() == season)) { // the series changed meanwhile: the
                showBackdrop(System.currentTimeMillis()); // film page, with its backdrop
                return;
            }
            new Episodes(m, f, c, new int[] {season, episode}).show();
        }
        if (where && !Online.all().isEmpty()) new WhereScreen(m).show(f, c, season, episode, null);
        else m.sourcesScreen.showSources(f, c, season, episode, prefer, autoplay);
        m.playback.nextAfterReopen(f, c); // a torrent episode ended behind DDD while the app restarted
    }
}
