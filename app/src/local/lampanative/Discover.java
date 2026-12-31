package local.lampanative;

import static local.lampanative.Net.*;

import android.graphics.Typeface;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntFunction;

// A genre with filters: its name, the filters as pills (OK: a sheet of choices, or a
// switch), what they show in words, then the posters in lines, 20 more as focus nears the end (TMDB's
// /discover; what you watched hidden here). Surprise me opens one shown, at random.
final class Discover extends Main.Part {
    final String title;
    String genre;
    Person.Filters f = Person.Filters.START;
    boolean hide = true;
    final List<ImageView> pics = new ArrayList<>();
    final List<Home.Card> shown = new ArrayList<>();
    final LinearLayout grid = new LinearLayout(m), pills = m.ux.line(), pills2 = m.ux.line();
    final TextView words = m.ux.text("", 15, 0xff9a9a9a);
    TextView type, genrePill, years, country, score, sort, watched;
    View level;
    LinearLayout last; // the grid's line being filled
    int page, pages, asked; // pages read and how many there are; asked: an answer for older filters is dropped
    boolean loading;
    IntFunction<String> urls; // the Filter screen's page: its own TMDB request, no pills (the filter is its sheet)
    boolean urlsTv;
    MenuLists.Filter filter; // the Filter's result: Workerless.filtered reads its pages
    Categories.Cat cat; // a row's More: Workerless.list reads its pages, by the country of the row
    boolean mixed; // films and series in one answer (Releases)
    boolean noJa; // Cartoons: without Japanese titles
    boolean plain; // without animation (Settings' "Hide anime and cartoons…", from Movies and Series)

    Discover(Main m, String genre) {
        this(m, genre, genre, genre.equals("Kids") ? new Person.Filters(true, "", "", "", "best") : Person.Filters.START);
    }

    Discover(Main m, String title, String genre, Person.Filters start) {
        super(m);
        this.title = title;
        this.genre = genre;
        this.f = start;
    }

    // The Filter's result: title, what it asked in words, the page → TMDB discover URL, series or films.
    Discover(Main m, String title, String line, IntFunction<String> urls, boolean tv) {
        super(m);
        this.title = title;
        this.genre = "";
        this.urls = urls;
        this.urlsTv = tv;
        this.hide = false; // the core's Filter shows everything
        words.setText(line);
    }

    // Releases: one page of mixed TMDB cards, CUB's list.
    static Discover releases(Main m) {
        Discover d = new Discover(m, "Releases", "New digital releases", MenuLists::releasesUrl, false);
        d.mixed = true;
        return d;
    }

    void show() {
        ScrollView sv = new ScrollView(m);
        sv.setSmoothScrollingEnabled(false);
        sv.setTag("genre " + title); // backTo
        LinearLayout column = new LinearLayout(m);
        column.setOrientation(LinearLayout.VERTICAL);
        int pad = m.dp(24); // Home's rows' margin
        column.setPadding(pad - m.halo, m.hero.headH() + m.dp(8), pad - m.halo, pad); // the posters' halos (strip())
        column.setClipChildren(false); // a focused card grows past its place (Ui.strip does the same)
        column.setClipToPadding(false); // a padding clips its children even when clipChildren is off
        sv.setClipChildren(false);
        sv.setClipToPadding(false);
        grid.setClipChildren(false);
        sv.setBackground(m.hero.ground());
        m.hero.head(sv, title); // the screen's title is in the head bar
        pills.setPadding(m.halo, m.dp(6), 0, 0);
        pills2.setPadding(m.halo, m.dp(8), 0, 0);
        if (urls != null) {
            words.setPadding(m.halo + m.dp(4), m.dp(10), 0, m.dp(6));
            column.addView(words);
            grid.setOrientation(LinearLayout.VERTICAL);
            column.addView(grid);
            sv.addView(column);
            level = sv;
            m.pushLevel(sv, "", pics, false);
            reload();
            return;
        }
        type = pill("", v -> {
            // no id for this genre on the other kind (Lampa lists them apart): Any on the menu's pages, no switch on a genre's own
            if (!genre.isEmpty() && !Person.Filters.has(genre, !f.series())) {
                if (genrePill == null) return;
                genre = "";
            }
            set(new Person.Filters(!f.series(), f.years(), f.country(), f.score(), f.sort()));
        });
        if (genre.isEmpty()) { // Catalog / Movies / Series from the side menu: let the viewer pick a genre too
            genrePill = pill("", v -> choose("Genre", genres(), genre, g -> {
                genre = g;
                set(f);
            }));
        }
        years = pill("", v -> choose("Years", Person.Filters.YEARS, f.years(),
            x -> set(new Person.Filters(f.series(), x, f.country(), f.score(), f.sort()))));
        String[][] countries = new String[Person.Filters.COUNTRIES.length][];
        for (int i = 0; i < countries.length; i++) {
            String code = Person.Filters.COUNTRIES[i];
            countries[i] = new String[] {code, Person.Filters.country(code)};
        }
        country = pill("", v -> choose("Country", countries, f.country(),
            x -> set(new Person.Filters(f.series(), f.years(), x, f.score(), f.sort()))));
        score = pill("", v -> choose("Score", Person.Filters.SCORES, f.score(),
            x -> set(new Person.Filters(f.series(), f.years(), f.country(), x, f.sort()))));
        sort = pill("", v -> choose("Sort", Person.Filters.SORTS, f.sort(),
            x -> set(new Person.Filters(f.series(), f.years(), f.country(), f.score(), x))));
        watched = pill("", v -> {
            hide = !hide;
            set(f);
        });
        pill("Surprise me", v -> {
            if (!shown.isEmpty()) m.filmPage.showFilm(shown.get((int) (Math.random() * shown.size())), null);
        });
        column.addView(pills);
        column.addView(pills2); // the pills past the fifth: a second line, so none is cut at the edge
        words.setPadding(m.halo + m.dp(4), m.dp(10), 0, m.dp(6));
        column.addView(words);
        grid.setOrientation(LinearLayout.VERTICAL);
        column.addView(grid);
        sv.addView(column);
        level = sv;
        m.pushLevel(sv, "", pics, false);
        set(f);
        pills.getChildAt(0).requestFocus();
    }

    private TextView pill(String label, View.OnClickListener action) {
        TextView p = m.ux.button(label, action);
        p.setTextSize(16);
        p.setTypeface(Typeface.DEFAULT);
        p.setSingleLine(true);
        p.setMinHeight(m.dp(40));
        p.setPadding(m.dp(16), 0, m.dp(16), 0);
        LinearLayout.LayoutParams lp = Ui.wrap();
        LinearLayout line = pills.getChildCount() < 5 ? pills : pills2;
        if (line.getChildCount() > 0) lp.setMarginStart(m.dp(8));
        line.addView(p, lp);
        return p;
    }

    // A filter's choices in a sheet, the one set ✓.
    private void choose(String title, String[][] choices, String now, Consumer<String> picked) {
        LinearLayout list = m.ux.sheet(title, null, null);
        for (String[] c : choices) {
            list.addView(m.ux.sheetRow(c[1], null, Ui.check(c[0].equals(now)), v -> {
                m.closeOverlay();
                picked.accept(c[0]);
            }));
        }
    }

    // The genre sheet's choices: only the ones the current kind has.
    private String[][] genres() {
        List<String[]> all = new ArrayList<>();
        all.add(new String[] {"", "Any"});
        for (String g : Search.GENRES) if (Person.Filters.has(g, f.series())) all.add(new String[] {g, g});
        return all.toArray(new String[0][]);
    }

    // New filters: the pills say them, the posters again from page 1.
    void set(Person.Filters to) {
        f = to;
        type.setText(Lang.t(f.series() ? "Series" : "Films"));
        if (genrePill != null) genrePill.setText(Lang.t("Genre: ") + Lang.t(genre.isEmpty() ? "Any" : genre));
        years.setText(Lang.f("Years: {value}", "value", Person.Filters.label(Person.Filters.YEARS, f.years())));
        country.setText(Lang.t("Country: ") + Person.Filters.country(f.country()));
        score.setText(Lang.f("Score: {value}", "value", Person.Filters.label(Person.Filters.SCORES, f.score())));
        sort.setText(Lang.t("Sort: ") + Person.Filters.label(Person.Filters.SORTS, f.sort()));
        watched.setText(Lang.f("Watched: {state}", "state", Lang.t(hide ? "Hidden" : "Shown")));
        words.setText(f.line(hide));
        reload();
    }

    private void reload() {
        asked++;
        page = 0;
        pages = 1;
        loading = false;
        shown.clear();
        grid.removeAllViews();
        pics.clear();
        last = null;
        win = -1;
        m.pix.collectSoon();
        more();
    }

    // The next page of posters, unless one is coming.
    void more() {
        if (loading || page >= pages) return;
        loading = true;
        int ask = asked, n = page + 1;
        String url = TmdbGuard.clean(urls != null ? urls.apply(n) : f.tmdbUrl(genre, n));
        boolean tv = urls != null ? urlsTv : f.series();
        m.async(() -> {
            try {
                Person.Found read;
                if (filter != null) {
                    read = Workerless.filtered(filter, n);
                } else {
                    String body = cat != null ? Workerless.list(cat, n) : new String(read(url), StandardCharsets.UTF_8);
                    if (plain) body = Categories.noAnimation(body);
                    if (noJa) body = Categories.noJapanese(body);
                    read = mixed ? MenuLists.releases(body) : Person.Found.parseTmdb(body, tv);
                }
                Person.Found found = mixed ? new Person.Found(Workerless.inLanguage(read.cards()), read.pages()) : read; // CUB's are Russian
                m.ui.post(() -> {
                    if (ask != asked || !m.alive(level)) return;
                    loading = false;
                    page = n;
                    pages = found.pages();
                    add(found.cards());
                    if (urls != null && (level.findFocus() == null || level.findFocus() == level) && last != null && last.getChildCount() > 0) { // the scroll view itself takes focus when it joins a page that has none (over a section)
                        ((LinearLayout) grid.getChildAt(0)).getChildAt(0).requestFocus(); // no pills to take it
                    }
                    if (grid.getChildCount() < 3) more(); // what you watched hid most: a screenful more
                    if (shown.isEmpty() && page >= pages) words.setText(words.getText() + (urls != null ? " · " : ". ") + Lang.t("Nothing found") + (Lang.en() ? "." : ""));
                });
            } catch (Exception e) {
                Log.w(Main.TAG, "discover " + url, e);
                boolean none = e instanceof Status st && st.code == 404; // no such genre for films
                m.ui.post(() -> {
                    if (ask != asked || !m.alive(level)) return;
                    loading = false;
                    if (shown.isEmpty()) words.setText(none ? Lang.f(f.series() ? "TMDB has no series in {genre}." : "TMDB has no films in {genre}.", "genre", Lang.t(genre))
                        : filter == null ? Lang.t("TMDB didn't answer. Change a filter to try again.")
                        : Lang.f("{service} didn't answer. Back, and open {section} again.", "service", filter.popularIn().isEmpty() ? "TMDB" : "JustWatch", "section", Lang.t("Filter")));
                });
            }
        });
    }

    // A grid line's cards: kept on the line, and on its stub while the line's views are gone.
    private record Cards(List<Home.Card> list) {}

    private int win = -1; // the grid line the live window was last centred on
    private static final int NEAR = 6, STEP = 3; // lines kept built either side of focus; how far focus goes before the window moves

    void add(List<Home.Card> cards) {
        int perRow = m.ux.perRow(m.dp(48));
        for (Home.Card c : cards) {
            if (!TmdbGuard.has(c.poster())) continue; // no poster: no card, no request for ".../w300null"
            if (hide && m.cub.watched(Timeline.card(c))) continue;
            if (last == null || last.getChildCount() == perRow) {
                last = line(new Cards(new ArrayList<>()));
                grid.addView(last, new LinearLayout.LayoutParams(-2, -2));
            }
            ((Cards) last.getTag()).list().add(c);
            m.ux.toGrid(last, card(last, c), m.dp(48));
            shown.add(c);
        }
    }

    private LinearLayout line(Cards held) {
        LinearLayout line = m.ux.line();
        line.setClipChildren(false);
        line.setClipToPadding(false); // the focused card's grown ring reaches into the padding
        line.setPadding(0, m.dp(8), 0, m.dp(8));
        line.setTag(held);
        return line;
    }

    private View card(LinearLayout in, Home.Card c) {
        View card = m.filmPage.filmCard(c, pics);
        card.setOnFocusChangeListener((v, focused) -> {
            if (!focused) return;
            int at = grid.indexOfChild(in);
            if (at >= grid.getChildCount() - 2) more(); // near the end: the next page
            window(at);
        });
        return card;
    }

    // Long grids never recycled: 3000 views and 6 MB more heap after 40 rows. Lines far from focus become an empty
    // view of the same height (the scroll position and Back do not move) and are built again from their cards when
    // focus comes back; focus is never inside a line that goes.
    private void window(int at) {
        if (win >= 0 && Math.abs(at - win) < STEP) return;
        win = at;
        for (int i = 0; i < grid.getChildCount(); i++) {
            View v = grid.getChildAt(i);
            boolean near = Math.abs(i - at) <= NEAR;
            if (near && !(v instanceof LinearLayout) && v.getTag() instanceof Cards held) {
                LinearLayout line = line(held);
                for (Home.Card c : held.list()) m.ux.toGrid(line, card(line, c), m.dp(48));
                grid.removeViewAt(i);
                grid.addView(line, i, new LinearLayout.LayoutParams(-2, -2));
            } else if (!near && v instanceof LinearLayout line && line != last && line.getHeight() > 0 && line.findFocus() == null
                && line.getTag() instanceof Cards held) {
                for (int k = 0; k < line.getChildCount(); k++) drop(pics, line.getChildAt(k));
                View stub = new View(m);
                stub.setTag(held);
                grid.removeViewAt(i);
                grid.addView(stub, i, new LinearLayout.LayoutParams(1, line.getHeight()));
            }
        }
    }

    // A card going: its pictures leave the poster window's list.
    static void drop(List<ImageView> pics, View v) {
        if (v instanceof ImageView p) pics.remove(p);
        else if (v instanceof ViewGroup g) {
            for (int i = 0; i < g.getChildCount(); i++) drop(pics, g.getChildAt(i));
        }
    }
}
