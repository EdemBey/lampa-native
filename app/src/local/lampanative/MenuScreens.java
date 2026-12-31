package local.lampanative;

import static local.lampanative.Net.*;

import android.graphics.Color;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

// The left menu's Favorites, Persons and Filter (Lampa's), over what the app already has: the device's
// /mine, TMDB's person/popular, and Discover's grid. Their logic is MenuLists'.
final class MenuScreens extends Main.Part {
    private static final int PER_MARK = 20; // a mark's row, as a poster row of Home's size
    private static final int PEOPLE_PER_LINE = 3;
    private MenuLists.Filter filter = MenuLists.Filter.START;
    private int filterFocus;

    MenuScreens(Main m) {
        super(m);
    }

    ScrollView page(String tag, String title, LinearLayout[] column) {
        ScrollView sv = new ScrollView(m);
        sv.setSmoothScrollingEnabled(false);
        sv.setTag(tag); // backTo
        column[0] = new LinearLayout(m);
        column[0].setOrientation(LinearLayout.VERTICAL);
        int pad = m.dp(60);
        if (Theme.hero()) { // the title is the head bar's
            column[0].setPadding(pad - m.halo, m.hero.headH() + m.dp(8), pad - m.halo, pad);
            m.hero.head(sv, title);
            sv.setBackground(m.hero.ground());
        } else {
            column[0].setPadding(pad - m.halo, m.hero.headH(), pad - m.halo, pad); // the posters' halos (strip())
            m.hero.head(sv, title); // the tab pill
            TextView head = m.ux.text(title, 36, Color.WHITE);
            head.setTypeface(m.medium);
            head.setPadding(m.halo, 0, 0, 0);
            column[0].addView(head);
        }
        column[0].setClipChildren(false); // a focused card grows past its place, into the padding (Discover)
        column[0].setClipToPadding(false);
        sv.addView(column[0]);
        return sv;
    }

    // ---- More ----

    // A row's More tile (Lampa's category_full): the whole list as a grid of posters, a page at a time. Back returns to `from`.
    void more(Categories.Cat c, String title, String line, View from) {
        more(c, title, line, from, false);
    }

    void more(Categories.Cat c, String title, String line, View from, boolean plain) {
        more(c, title, line, from, plain, false);
    }

    void more(Categories.Cat c, String title, String line, View from, boolean plain, boolean noJa) {
        if (m.page == null) m.openPage(from); // from Home; over a section page it is one more level
        Discover d = new Discover(m, title, line, c::keyed, c.tv());
        d.cat = c;
        d.mixed = c.mixed();
        d.plain = plain;
        d.noJa = noJa;
        d.show();
    }

    // ---- Русское (rus.js) ----

    // rus.js menuItem hover:enter, lines 152-190, its list view (Lampa.Select): one row per collection, OK opens it as
    // category_full (Discover's grid). Its grid view's cover pictures come from the plugin author's site and are not used.
    void rus(View from) {
        LinearLayout list = m.ux.sheet(Rus.TITLE, null, null);
        View first = null;
        for (Categories.Cat c : Rus.collections()) {
            View row = m.ux.sheetRow(c.title(), null, null, r -> {
                m.closeOverlay();
                m.hero.fresh(); // opened over a page by the menu: Home is what it opens over
                m.openPage(from);
                new Discover(m, c.title(), "", c::keyed, c.tv()).show();
            });
            list.addView(row);
            if (first == null) first = row;
        }
        list.post(first::requestFocus);
    }

    // ---- Favorites ----

    // One poster row per non-empty kind: My list (the rows /mine drew, held in mineShown), then each mark (Finish
    // later, Not interested, Watched it) as /mine keeps them: the titles' own cards come from TMDB, a row at a time.
    void favorites() {
        LinearLayout[] c = new LinearLayout[1];
        ScrollView sv = page("favorites", "Favorites", c);
        LinearLayout column = c[0];
        List<ImageView> pics = new ArrayList<>();
        m.pushLevel(sv, "", pics, false);
        int[] rows = {0};
        Runnable done = () -> {
            if (rows[0] == 0) {
                column.addView(m.hero.emptyState("Your favorites",
                    "Add movies and TV shows you like to favorites to quickly find them in this section."));
                m.hero.keepFocus(sv);
            }
        };
        java.util.function.Consumer<Home.Row> add = row -> {
            LinearLayout line = m.filmPage.personRow(column, row, pics, rows[0] == 0);
            if (rows[0]++ == 0 && sv.findFocus() == null && line.getChildCount() > 0) line.getChildAt(0).requestFocus();
        };
        // Lampa's bookmarks by kind, as /mine gives them (Bookmarks, Like, Later: each its first 20)
        java.util.Map<String, Home.Row> books = new java.util.HashMap<>();
        try {
            org.json.JSONObject o = new org.json.JSONObject(m.mineShown.isEmpty() ? "{}" : m.mineShown);
            org.json.JSONArray b = o.optJSONArray("bookmarks");
            for (Home.Row r : b == null ? List.<Home.Row>of() : Home.parse(new org.json.JSONObject().put("rows", b).toString())) {
                books.put(r.title(), r);
            }
        } catch (org.json.JSONException e) {
            Log.w(Main.TAG, "favorites mine", e);
        }
        java.util.Map<String, String> marks = new java.util.LinkedHashMap<>(m.cub.marks());
        // components/bookmarks.js' order (look, scheduled, book, like, wath, viewed, continued, thrown), of the
        // kinds the app has
        String[][] order = {Cub.MARKS[0], {"book", "Bookmarks"}, {"like", "Like"}, {"wath", "Later"}, Cub.MARKS[2], Cub.MARKS[1]};
        m.async(() -> {
            for (String[] kind : order) {
                Home.Row booked = books.get(kind[1]);
                if (kind[0].matches("book|like|wath")) {
                    if (booked != null) m.ui.post(() -> {
                        if (m.alive(sv)) add.accept(booked);
                    });
                    continue;
                }
                List<Home.Card> cards = new ArrayList<>();
                for (String key : MenuLists.keysOf(marks, kind[0], PER_MARK)) {
                    if (!m.alive(sv)) return; // the user left: no more reads
                    try {
                        cards.add(MenuLists.card(new String(read(MenuLists.cardUrl(key)), StandardCharsets.UTF_8),
                            key.substring(0, key.indexOf('_'))));
                    } catch (Exception e) {
                        Log.w(Main.TAG, "favorites " + key, e); // that one is left out
                    }
                }
                cards.removeIf(x -> x.poster().isEmpty());
                if (cards.isEmpty()) continue;
                m.ui.post(() -> {
                    if (m.alive(sv)) add.accept(new Home.Row(kind[1], cards));
                });
            }
            m.ui.post(() -> {
                if (m.alive(sv)) done.run();
            });
        });
    }

    // ---- Persons ----

    // TMDB's popular people, three to a line as the cast row's pills; OK opens their page. Twenty a page, the next as
    // focus nears the end.
    void persons() {
        LinearLayout[] c = new LinearLayout[1];
        ScrollView sv = page("persons", "Persons", c);
        LinearLayout column = c[0];
        List<ImageView> pics = new ArrayList<>();
        m.pushLevel(sv, "", pics, false);
        LinearLayout grid = new LinearLayout(m);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(m.halo, m.dp(16), 0, 0);
        column.addView(grid);
        int[] state = {0, 1, 0}; // page read, pages allowed, loading
        LinearLayout[] last = new LinearLayout[1];
        Runnable[] more = new Runnable[1];
        more[0] = () -> {
            if (state[2] == 1 || state[0] >= state[1]) return;
            state[2] = 1;
            int n = state[0] + 1;
            m.load(sv, "persons " + n, () -> MenuLists.people(new String(read(MenuLists.peopleUrl(n)), StandardCharsets.UTF_8)), who -> {
                state[0] = n;
                state[1] = 500; // TMDB's page cap; a short page's end is the empty one
                state[2] = 0;
                if (who.isEmpty()) state[1] = n;
                int pillW = (m.getResources().getDisplayMetrics().widthPixels - m.dp(120) - m.dp(12) * PEOPLE_PER_LINE) / PEOPLE_PER_LINE;
                for (MenuLists.Who w : who) {
                    if (last[0] == null || last[0].getChildCount() == PEOPLE_PER_LINE) {
                        last[0] = m.ux.line();
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                        lp.topMargin = m.dp(10);
                        grid.addView(last[0], lp);
                    }
                    ImageView photo = m.pix.picture(TmdbGuard.has(w.photo()) ? FilmPage.PHOTO + w.photo() : null, pics, -1);
                    View pill = m.filmPage.cardUi.person(photo, w.name(), w.role(), pillW);
                    Film.Actor a = new Film.Actor(w.name(), w.role(), w.photo(), w.id());
                    pill.setOnClickListener(v -> m.filmPage.showPerson(a, photo.getDrawable()));
                    LinearLayout in = last[0];
                    pill.setOnFocusChangeListener((v, on) -> {
                        if (on && grid.indexOfChild(in) >= grid.getChildCount() - 2) more[0].run();
                    });
                    last[0].addView(pill);
                }
                if (sv.findFocus() == null && grid.getChildCount() > 0) ((LinearLayout) grid.getChildAt(0)).getChildAt(0).requestFocus();
                if (grid.getChildCount() < 3) more[0].run();
            }, () -> {
                state[2] = 0;
                TextView t = m.ux.text("TMDB didn't answer. Back, and open Persons again.", 18, 0xff9a9a9a);
                column.addView(t);
            });
        };
        more[0].run();
    }

    // ---- Collections ----

    private static final int COLLECTIONS_PER_LINE = 4;

    // CUB's collections as cards, four to a line, the next page as focus nears the end (persons()' way); OK opens the
    // collection's films and series as Discover's grid, Back returns here. Their logic is MenuLists'.
    void collections() {
        ListSource source = collectionSource();
        LinearLayout[] c = new LinearLayout[1];
        ScrollView sv = page("collections", "Collections", c);
        LinearLayout column = c[0];
        List<ImageView> pics = new ArrayList<>();
        m.pushLevel(sv, "", pics, false);
        LinearLayout grid = new LinearLayout(m);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(m.halo, m.dp(16), 0, 0);
        grid.setClipChildren(false);
        grid.setClipToPadding(false);
        column.addView(grid);
        int[] state = {0, 1, 0}; // page read, pages allowed, loading
        LinearLayout[] last = new LinearLayout[1];
        Runnable[] more = new Runnable[1];
        int gap = m.dp(12);
        // the page's side margins and the grid's halo inset; each tile is its picture plus a halo either side, and a gap
        int w = (m.getResources().getDisplayMetrics().widthPixels - m.dp(120) - m.halo
            - (gap + 2 * m.halo) * COLLECTIONS_PER_LINE) / COLLECTIONS_PER_LINE;
        int h = w * 9 / 16;
        more[0] = () -> {
            if (state[2] == 1 || state[0] >= state[1]) return;
            state[2] = 1;
            int n = state[0] + 1;
            m.load(sv, "collections " + n, () -> MenuLists.collections(new String(source == null ? read(MenuLists.collectionsUrl(n, null)) : Net.read(MenuLists.collectionsUrl(n, source), ListSource.MAX_BYTES), StandardCharsets.UTF_8)), got -> {
                state[0] = n;
                state[1] = got.isEmpty() ? n : n + 1; // CUB's list says no page count: its end is the empty page
                state[2] = 0;
                for (MenuLists.Collection k : got) {
                    if (last[0] == null || last[0].getChildCount() == COLLECTIONS_PER_LINE) {
                        last[0] = m.ux.line();
                        last[0].setClipChildren(false); // the focused tile's grown ring
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                        lp.topMargin = m.dp(10);
                        grid.addView(last[0], lp);
                    }
                    ImageView pic = m.pix.picture(MenuLists.collectionPic(k.backdrop()), pics, Theme.CARD * m.dp);
                    View tile = m.ux.tile(pic, w, h, Theme.CARD * m.dp, k.title(), "");
                    tile.setOnClickListener(v -> {
                        Discover d = new Discover(m, k.title(), "", p -> MenuLists.collectionPage(k.id(), p, source), false);
                        d.mixed = true; // films and series in one answer
                        d.show();
                    });
                    LinearLayout in = last[0];
                    tile.setOnFocusChangeListener((v, on) -> {
                        if (on && grid.indexOfChild(in) >= grid.getChildCount() - 2) more[0].run();
                    });
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                    lp.rightMargin = gap;
                    last[0].addView(tile, lp);
                }
                if (sv.findFocus() == null && grid.getChildCount() > 0) ((LinearLayout) grid.getChildAt(0)).getChildAt(0).requestFocus();
                if (grid.getChildCount() < 3) more[0].run();
            }, () -> {
                state[2] = 0;
                if (grid.getChildCount() == 0) column.addView(m.ux.text(Lang.f("{service} didn't answer. Back, and open {section} again.", "service", source == null ? "CUB" : source.name(), "section", Lang.t("Collections")), 18, Theme.muted()));
            });
        };
        more[0].run();
    }

    // CUB's collections are Russian only (Lampa shows them in Ukrainian and Belarusian too): in English they are Trakt's (TraktRows, the owner's ask), unless
    // Settings → Interface plugins chose one (the owner's ask: any source in either language). null: CUB.
    ListSource collectionSource() {
        return MenuLists.source(Prefs.text("collections_source"), !Lang.en(), InterfaceParts.of(PluginStore.installed(m), "lists"));
    }

    // ---- Filter ----

    // The core's Filter: a side sheet, Start search first, then Type, Rating, Genre, Language, Year, each with what is
    // chosen under it; Genre and Language are checkboxes, the others pick one. Start search: Discover's grid.
    void filter(View from) {
        filterMain(from, 0);
    }

    private void filterMain(View from, int at) {
        LinearLayout list = m.ux.sheet("Filter", null, null);
        String[][] genres = filter.kind().genres();
        View[] rows = {
            m.ux.sheetRow("Start search", null, null, r -> {
                m.closeOverlay();
                MenuLists.Filter f = filter;
                m.hero.fresh(); // opened over a page by the menu: Home is what it opens over
                m.openPage(from);
                Discover d = new Discover(m, "Filter", f.line(), f::url, f.tv());
                d.filter = f;
                d.show();
            }),
            m.ux.sheetRow("Type", filter.kind().name(), null, r -> pickOne("Type", Kinds.all().stream().map(k -> new String[] {k.id(), k.name()}).toArray(String[][]::new),
                filter.kind().id(), v -> {
                    Set<String> g = new LinkedHashSet<>(filter.genres());
                    g.removeIf(x -> java.util.Arrays.stream(Kinds.get(v).genres()).noneMatch(t -> t[0].equals(x))); // each type has its own
                    filter = filter.with(v, filter.rating(), g, filter.langs(), filter.year());
                }, from, 1)),
            m.ux.sheetRow("Rating", MenuLists.label(MenuLists.RATINGS, filter.rating()), null, r -> pickOne("Rating", MenuLists.RATINGS,
                filter.rating(), v -> filter = filter.with(filter.cat(), v, filter.genres(), filter.langs(), filter.year()), from, 2)),
            m.ux.sheetRow("Genre", none(MenuLists.names(genres, filter.genres())), null, r -> pickMany("Genre", genres, () -> filter.genres(),
                g -> filter = filter.with(filter.cat(), filter.rating(), g, filter.langs(), filter.year()), from, 3, 0)),
            m.ux.sheetRow("Original language", none(MenuLists.names(MenuLists.LANGS, filter.langs())), null,
                r -> pickMany("Original language", MenuLists.LANGS, () -> filter.langs(),
                    l -> filter = filter.with(filter.cat(), filter.rating(), filter.genres(), l, filter.year()), from, 4, 0)),
            m.ux.sheetRow("Year", filter.year().isEmpty() ? "Any" : filter.year(), null, r -> pickYear(from)),
            m.ux.sheetRow("Excluded countries", none(MenuLists.countries(filter.not())), null, r -> pickMany("Excluded countries", MenuLists.makers(), () -> filter.not(),
                c -> filter = filter.without(c), from, 6, 0)),
            m.ux.sheetRow("Sort", MenuLists.sortName(filter.sort()), null, r -> pickOne("Sort", MenuLists.SORTS, filter.popularIn().isEmpty() ? filter.sort() : MenuLists.IN, v -> {
                if (!v.equals(MenuLists.IN)) filter = filter.sorted(v);
                else m.ui.post(() -> pickOne("Popular in a country", MenuLists.countryTable(Popular.source().countries()), filter.popularIn(),
                    c -> filter = filter.sorted(MenuLists.IN + c), from, 7)); // over the Filter that pickOne goes back to
            }, from, 7)),
        };
        for (View r : rows) list.addView(r);
        list.post(rows[at]::requestFocus);
    }

    private static String none(String s) {
        return s.isEmpty() ? "Nothing chosen" : s;
    }

    private void pickOne(String title, String[][] table, String now, java.util.function.Consumer<String> set, View from, int back) {
        LinearLayout list = m.ux.sheet(title, null, () -> { });
        for (String[] t : table) {
            View row = m.ux.sheetRow(t[1], null, Ui.check(t[0].equals(now)), r -> {
                set.accept(t[0]);
                filterMain(from, back);
            });
            list.addView(row);
            if (t[0].equals(now)) list.post(row::requestFocus); // the countries are 138
        }
        m.overlayBack = () -> filterMain(from, back);
    }

    // Checkboxes: OK toggles one and the sheet stays; Back returns to the Filter.
    private void pickMany(String title, String[][] table, java.util.function.Supplier<Set<String>> now, java.util.function.Consumer<Set<String>> set, View from, int back, int at) {
        LinearLayout list = m.ux.sheet(title, null, () -> { });
        for (int i = 0; i < table.length; i++) {
            String[] t = table[i];
            int me = i;
            View row = m.ux.sheetRow(t[1], null, Ui.check(now.get().contains(t[0])), r -> {
                Set<String> to = new LinkedHashSet<>(now.get());
                if (!to.remove(t[0])) to.add(t[0]);
                set.accept(to);
                pickMany(title, table, now, set, from, back, me);
            });
            list.addView(row);
            if (i == at) list.post(row::requestFocus); // by the row: without the hero look the title is in the list too
        }
        m.overlayBack = () -> filterMain(from, back);
    }

    private void pickYear(View from) {
        LinearLayout list = m.ux.sheet("Year", null, () -> { });
        for (String y : MenuLists.years(LocalDate.now().getYear())) {
            String v = y.equals("Any") ? "" : y;
            list.addView(m.ux.sheetRow(y, null, Ui.check(v.equals(filter.year())), r -> {
                filter = filter.with(filter.cat(), filter.rating(), filter.genres(), filter.langs(), v);
                filterMain(from, 5);
            }));
        }
        m.overlayBack = () -> filterMain(from, 5);
    }
}
