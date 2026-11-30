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

    private final String kind;
    private final List<Categories.Cat> cats;
    private final List<ImageView> pics = new ArrayList<>();
    private ScrollView sv;
    private LinearLayout column;
    private View level;
    private Billboard board;
    private int next, rows, rowFocus;
    private boolean busy;

    Section(Main m, String kind) {
        super(m);
        this.kind = kind;
        cats = Categories.rows(kind);
    }

    void show() {
        String title = Categories.title(kind);
        if (Theme.billboard()) {
            var screen = m.getResources().getDisplayMetrics();
            int w = screen.widthPixels, h = screen.heightPixels, rowsTop = Layout.rowsTop(h);
            Root root = new Root(m);
            root.setTag("section " + kind); // backTo
            root.setBackground(m.hero.ground());
            board = new Billboard(m, root, pics);
            sv = new ScrollView(m);
            sv.setSmoothScrollingEnabled(false);
            sv.setVerticalScrollBarEnabled(false);
            sv.setClipToPadding(false);
            sv.setClipChildren(false);
            column = new LinearLayout(m);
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
            level = root;
            m.pushLevel(root, "", pics, false);
            m.hero.head(root, title);
        } else {
            LinearLayout[] c = new LinearLayout[1];
            sv = m.menus.page("section " + kind, title, c);
            column = c[0];
            level = sv;
            m.pushLevel(sv, "", pics, false);
        }
        pump();
    }

    // The next row, unless one is coming or focus is far from it: only rows near focus are read.
    private void pump() {
        if (busy || next >= cats.size() || rows - 1 >= rowFocus + AHEAD) return;
        busy = true;
        Categories.Cat cat = cats.get(next++);
        record Loaded(int raw, List<Home.Card> cards) {}
        m.load(level, "section " + cat.title(), () -> {
            String body = new String(read(TmdbGuard.clean(cat.url(1) + "&api_key=" + Workerless.key())), StandardCharsets.UTF_8);
            org.json.JSONArray all = new org.json.JSONObject(body).optJSONArray("results");
            return new Loaded(all == null ? 0 : all.length(), Person.Found.parseTmdb(body, cat.tv()).cards());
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

    private void empty() {
        TextView none = m.ux.text("TMDB didn't answer. Back, and open " + Categories.title(kind) + " again.", 18, Theme.muted());
        none.setPadding(m.halo, m.dp(28), 0, 0);
        column.addView(none);
    }

    private void addRow(Categories.Cat cat, List<Home.Card> cards, boolean more) {
        int at = rows++;
        TextView title = m.ux.text(cat.title(), 22, Theme.text());
        LinearLayout line = m.ux.strip(column, title, m.cardW + m.gap, Theme.billboard());
        if (line.getParent() instanceof android.widget.HorizontalScrollView hsv) {
            hsv.setOnScrollChangeListener((v, x, y, ox, oy) -> m.hero.cull(level.findFocus(), column));
        }
        View.OnFocusChangeListener row = (v, on) -> {
            if (!on) return;
            sv.scrollTo(0, Theme.billboard() ? title.getTop() : Math.max(0, title.getTop() - m.hero.headH()));
            rowFocus = at;
            m.hero.cull(v, column);
            pump();
        };
        for (Home.Card c : cards) {
            View card = m.filmPage.filmCard(c, pics);
            card.setOnFocusChangeListener((v, on) -> {
                m.prefetch(c, on);
                if (!on) return;
                row.onFocusChange(v, true);
                if (board != null) board.focused(c);
            });
            line.addView(card);
        }
        if (more) {
            View tile = m.ux.moreTile(v -> m.menus.more(cat, cat.title(), Categories.title(kind) + ", " + cat.title(), v));
            tile.setOnFocusChangeListener(row);
            line.addView(tile);
        }
        if (at == 0) {
            if (board != null) board.showFirst(cards.get(0));
            if (sv.findFocus() == null) line.getChildAt(0).requestFocus();
        }
        m.hero.cull(level.findFocus(), column);
    }
}
