package local.lampanative;

import static local.lampanative.Net.*;

import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * A menu section as Lampa's category page (Movies, Series, Cartoons, Anime): a list of category rows (Categories), each
 * ending in a More tile that opens its whole list. Full: Home's billboard on top (Billboard, the same as Home's) and the
 * rows under it; medium: the rows under the head bar; light: the rows alone. A row is read when focus nears it, like the
 * reference's parts (tmdb.js partNext): three rows ahead of the one under focus at most.
 */
final class Section extends Main.Part {
    // The frame of a full page, so Posters knows its posters sit over a backdrop.
    static final class Root extends FrameLayout {
        Root(Main m) {
            super(m);
        }
    }

    private static final int AHEAD = 2; // rows read past the focused one (the screen shows about two)
    private static final int NEAR = 4; // rows kept built either side of the focused one

    private final String kind;
    private final List<Categories.Cat> cats;
    private final List<ImageView> pics = new ArrayList<>();
    private final List<Held> held = new ArrayList<>();
    private ScrollView sv;
    private LinearLayout column;
    private View level;
    private Billboard board;
    private int next, rows, rowFocus;
    private boolean busy;
    private final boolean plain; // Settings' "Hide anime and cartoons…"

    Section(Main m, String kind) {
        super(m);
        this.kind = kind;
        cats = new ArrayList<>(Categories.shared()); // Continue near the top, episode releases after it, then the categories
        cats.addAll(Categories.rows(kind));
        plain = Categories.plain(kind, Prefs.flag(Categories.PLAIN, Categories.plainByDefault));
    }

    // A full page's frame: the billboard over the backdrop, the rows' scroll under it, the head bar. Pushed as a level.
    record Frame(Root root, Billboard board, ScrollView sv, LinearLayout column) {}

    static Frame frame(Main m, String tag, String title, List<ImageView> pics) {
        var screen = m.getResources().getDisplayMetrics();
        int w = screen.widthPixels, h = screen.heightPixels, rowsTop = Layout.rowsTop(h, m.rowH());
        Root root = new Root(m);
        root.setTag(tag); // backTo
        root.setBackground(m.hero.ground());
        Billboard board = new Billboard(m, root, pics);
        ScrollView sv = new ScrollView(m);
        sv.setSmoothScrollingEnabled(false);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        sv.setClipChildren(false);
        LinearLayout column = new LinearLayout(m);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setClipChildren(false);
        column.setClipToPadding(false);
        column.setPadding(m.dp(24) - m.halo, 0, 0, m.dp(40)); // Home's rows
        sv.addView(column);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, h - rowsTop);
        lp.topMargin = rowsTop;
        root.addView(sv, lp);
        board.addBox(root, w, rowsTop);
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                m.pix.updateWindow();
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                board.detached();
            }
        });
        m.pushLevel(root, "", pics, false);
        m.hero.head(root, title);
        return new Frame(root, board, sv, column);
    }

    void show() {
        String title = Categories.title(kind);
        if (Theme.billboard()) {
            Frame f = frame(m, "section " + kind, title, pics);
            board = f.board();
            sv = f.sv();
            column = f.column();
            level = f.root();
        } else {
            LinearLayout[] c = new LinearLayout[1];
            sv = m.menus.page("section " + kind, title, c);
            column = c[0];
            level = sv;
            m.pushLevel(sv, "", pics, false);
        }
        sv.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            window();
            m.hero.cull(near(), column);
        });
        pump();
    }

    // The next row, unless one is coming or focus is far from it: only rows near focus are read.
    private void pump() {
        if (busy || next >= cats.size() || rows - 1 >= rowFocus + AHEAD) return;
        busy = true;
        Categories.Cat cat = cats.get(next++);
        record Loaded(int raw, List<Home.Card> cards) {}
        if (Categories.isShared(cat)) {
            shared(cat);
            return;
        }
        m.load(level, "section " + cat.title(), () -> {
            String body = Workerless.list(cat, 1);
            org.json.JSONObject answer = new org.json.JSONObject(body);
            org.json.JSONArray all = answer.optJSONArray("results"); // counted before the animation goes: More stays
            if (plain) body = Categories.noAnimation(body);
            if (kind.equals("cartoons")) body = Categories.noJapanese(body);
            return new Loaded(answer.optInt("total_pages", 1) > 1 ? Categories.PAGE : all == null ? 0 : all.length(), Person.Found.parseTmdb(body, cat.tv()).cards());
        }, got -> {
            busy = false;
            if (!got.cards().isEmpty()) addRow(cat, got.cards(), Categories.hasMore(got.raw()));
            else if (next >= cats.size() && rows == 0) empty();
            pump();
        }, () -> {
            busy = false;
            if (next >= cats.size() && rows == 0) empty();
            pump();
        });
    }

    // Continue browsing and What's new (the episodes of the followed series out lately), as /mine holds them, kept to
    // what this section shows; a card without its genres is asked of TMDB once (a show's own card judges its episode).
    private static final java.util.Map<String, Categories.Facts> FACTS = new java.util.concurrent.ConcurrentHashMap<>();

    private void shared(Categories.Cat cat) {
        List<Home.Card> all = new ArrayList<>();
        try {
            if (cat.path().equals(Categories.CONTINUE)) {
                for (Home.Row r : m.mineShown.isEmpty() ? List.<Home.Row>of() : Home.parse(m.mineShown)) {
                    if (r.title().equals("Continue browsing")) all.addAll(r.cards());
                }
            } else {
                for (Cub.News n : m.cub.news()) {
                    if (n.card().type().equals("tv")) all.add(n.card()); // a person's or a new film's news is no episode
                }
            }
        } catch (org.json.JSONException e) {
            all.clear();
        }
        boolean ask = Categories.needsFacts(kind, plain);
        m.load(level, "section " + cat.title(), () -> {
            List<Home.Card> out = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (Home.Card c : all) {
                String key = c.type() + c.id();
                if (!seen.add(key)) continue;
                Categories.Facts f = Categories.known(c);
                if (f == null && ask) f = FACTS.get(key);
                if (f == null && ask) {
                    try {
                        f = Categories.facts(new String(read(TmdbGuard.clean(Workerless.API + c.type() + "/" + c.id() + "?language="
                            + Workerless.LANG + "&api_key=" + Workerless.key())), StandardCharsets.UTF_8));
                        FACTS.put(key, f);
                    } catch (java.io.IOException | org.json.JSONException e) {
                        android.util.Log.w("Section", "facts of " + key, e); // unknown: kept in Movies and Series, not in the others
                    }
                }
                if (Categories.keeps(kind, plain, c.type(), f)) out.add(c);
            }
            return out;
        }, got -> {
            busy = false;
            if (!got.isEmpty()) addRow(cat, got, false);
            else if (next >= cats.size() && rows == 0) empty();
            pump();
        }, () -> {
            busy = false;
            pump();
        });
    }

    private void empty() {
        TextView none = m.ux.text(Lang.f("{service} didn't answer. Back, and open {section} again.", "service", "TMDB", "section", Lang.t(Categories.title(kind))), 18, Theme.muted());
        none.setPadding(m.halo, m.dp(28), 0, 0);
        column.addView(none);
    }

    // A row: what it holds, so its cards can leave the screen's views when focus is far (window) and come back.
    private static final class Held {
        final Categories.Cat cat;
        final List<Home.Card> cards;
        final boolean more;
        final TextView title;
        LinearLayout line;
        boolean built;

        Held(Categories.Cat cat, List<Home.Card> cards, boolean more, TextView title) {
            this.cat = cat;
            this.cards = cards;
            this.more = more;
            this.title = title;
        }
    }

    private void addRow(Categories.Cat cat, List<Home.Card> cards, boolean more) {
        int at = rows++;
        TextView title = m.ux.text(cat.title(), 22, Theme.text());
        Held h = new Held(cat, cards, more, title);
        h.line = m.ux.strip(column, title, m.cardW + m.gap, Theme.billboard());
        if (h.line.getParent() instanceof android.widget.HorizontalScrollView hsv) {
            hsv.setOnScrollChangeListener((v, x, y, ox, oy) -> m.hero.cull(near(), column));
        }
        held.add(h);
        fill(h, at);
        if (at == 0) {
            if (board != null) board.showFirst(cards.get(0));
            if (sv.findFocus() == null) h.line.getChildAt(0).requestFocus();
        }
        m.hero.cull(near(), column);
    }

    // The view cull measures rows from: the focused one, or (focus on the toolbar) the row at the top of the screen.
    private View near() {
        View f = level.findFocus();
        if (f != null && f != level) for (View p = f; p != null; p = p.getParent() instanceof View v ? v : null) if (p == column) return f;
        for (int i = held.size() - 1; i >= 0; i--) if (held.get(i).title.getTop() <= sv.getScrollY() + 1) return held.get(i).line;
        return null;
    }

    private void fill(Held h, int at) {
        View.OnFocusChangeListener row = (v, on) -> {
            if (!on) return;
            sv.scrollTo(0, Theme.billboard() ? h.title.getTop() : Math.max(0, h.title.getTop() - m.hero.headH()));
            rowFocus = at;
            window();
            m.hero.cull(v, column);
            pump();
        };
        for (Home.Card c : h.cards) {
            View card = m.filmPage.filmCard(c, pics);
            card.setOnFocusChangeListener((v, on) -> {
                m.prefetch(c, on);
                if (!on) return;
                row.onFocusChange(v, true);
                if (board != null) board.focused(c);
            });
            h.line.addView(card);
        }
        if (h.more) {
            View tile = m.ux.moreTile(v -> m.menus.more(h.cat, h.cat.title(), Categories.title(kind) + ", " + h.cat.title(), v, plain, kind.equals("cartoons")));
            tile.setOnFocusChangeListener(row);
            h.line.addView(tile);
        }
        h.built = true;
    }

    // Every row that was read kept its ~20 cards as views (a whole page ~4000 views, Home's ~650): rows far from focus
    // give theirs up and keep their height (so the scroll position and Back do not move); they come back when focus does.
    private void window() {
        int seen = 0; // the row at the top of the screen: a burst of keys can scroll past rows that focus never reached
        for (int i = 0; i < held.size(); i++) if (held.get(i).title.getTop() <= sv.getScrollY() + 1) seen = i;
        for (int i = 0; i < held.size(); i++) {
            Held h = held.get(i);
            boolean near = Math.abs(i - rowFocus) <= NEAR || Math.abs(i - seen) <= NEAR;
            if (near && !h.built) {
                fill(h, i);
            } else if (!near && h.built && h.line.getHeight() > 0 && h.line.findFocus() == null) {
                h.line.setMinimumHeight(h.line.getHeight());
                for (int k = 0; k < h.line.getChildCount(); k++) Discover.drop(pics, h.line.getChildAt(k));
                h.line.removeAllViews();
                h.built = false;
            }
        }
    }
}
