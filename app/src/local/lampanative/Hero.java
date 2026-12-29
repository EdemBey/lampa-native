package local.lampanative;

import static local.lampanative.Net.*;

import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.RectShape;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.StateSet;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * Home's full-preset chrome (theme.js): full-bleed backdrop + vignette, fixed billboard (MOVIES/SERIES chip, title,
 * year/genres, coloured ratings, 3-line overview) above the scrolling rows, persistent top head bar with icons and
 * clock, and the left side menu opened by pressing Left from the first card of a row. Nothing at all in light preset.
 */
final class Hero extends Main.Part {
    private static final int ICON_HOME = 0, ICON_SEARCH = 1, ICON_BELL = 2, ICON_CALENDAR = 3, ICON_GEAR = 4,
        ICON_FILM = 5, ICON_TV = 6, ICON_CARTOON = 7, ICON_CATALOG = 8, ICON_HISTORY = 9, ICON_EXIT = 10,
        ICON_PERSONS = 11, ICON_FILTER = 12, ICON_STAR = 13, ICON_RELEASES = 14, ICON_YANI = 15, ICON_INFO = 16, ICON_RUS = 17, ICON_MENU = 18, ICON_EDIT = 19;

    FrameLayout home; // Home's root in the full and medium presets; null in the light preset
    Billboard board; // the billboard and its backdrop; null in medium and light
    private LinearLayout headActions;
    private TextView headFocus;
    private View lastCard; // the last Home card that had focus: where Back from a section or Search lands
    private final java.util.WeakHashMap<View, View> bars = new java.util.WeakHashMap<>();

    Hero(Main m) {
        super(m);
    }

    // Wraps m.scroll inside Home's full-screen frame: backdrop, rows in the lower 49 %, billboard above them, head bar.
    void add() {
        if (home != null || !Theme.hero()) return;
        var screen = m.getResources().getDisplayMetrics();
        int w = screen.widthPixels, h = screen.heightPixels, rowsTop = Layout.rowsTop(h, m.rowH()), headH = m.dp(48);

        home = new FrameLayout(m) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                // ScrollView.executeKeyEvent runs FocusFinder directly and keeps the column index; route UP/DOWN
                // through StripLine.focusSearch so row changes on Home always land on card 0 or the head bar.
                if (event.getAction() == KeyEvent.ACTION_DOWN && m.overlay == null && m.page == null) {
                    int code = event.getKeyCode();
                    int dir = code == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP
                        : code == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN : 0;
                    View f = dir != 0 ? findFocus() : null;
                    if (f != null && Ui.inside(f, m.scroll) && f.getParent() instanceof ViewGroup line) {
                        View next = line.focusSearch(f, dir);
                        if (next != null && next != f) {
                            next.requestFocus();
                            return true;
                        }
                        if (dir == View.FOCUS_DOWN) return true; // the last row: ScrollView would scroll its title under the billboard
                    }
                }
                return super.dispatchKeyEvent(event);
            }
        };
        if (m.soft) home.setBackgroundColor(Theme.bg());
        home.getViewTreeObserver().addOnGlobalFocusChangeListener((was, now) -> {
            if (now != null && Ui.inside(now, m.scroll)) {
                lastCard = now;
                cull();
            }
        });

        boolean withBoard = Theme.billboard(); // medium: no backdrop, no billboard, nothing of it built or fetched
        if (withBoard) board = new Billboard(m, home, m.posters);
        // Rows sit in the lower half so scrolling between rows keeps the active row under the fixed billboard.
        m.scroll.setBackground(null);
        m.scroll.setVerticalScrollBarEnabled(false);
        m.scroll.setClipToPadding(false);
        m.scroll.setClipChildren(false);
        m.rows.setClipToPadding(false);
        m.rows.setClipChildren(false);
        m.rows.setPadding(m.dp(24) - m.halo, withBoard ? 0 : m.dp(8), 0, m.dp(40));
        if (!withBoard) rowsTop = headH; // medium: the rows start right under the head bar
        FrameLayout.LayoutParams rowsLp = new FrameLayout.LayoutParams(-1, h - rowsTop);
        rowsLp.topMargin = rowsTop;
        home.addView(m.scroll, rowsLp);
        if (!withBoard) {
            home.addView(buildHead("Home - TMDB", true), new FrameLayout.LayoutParams(-1, headH));
            home.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                    m.pix.updateWindow();
                }

                @Override
                public void onViewDetachedFromWindow(View v) {}
            });
            m.rows.addOnLayoutChangeListener((v, l, t, r, b, wl, wt, wr, wb) -> {
                if (m.page == null) cull();
            });
            return;
        }

        board.addBox(home, w, rowsTop);

        home.addView(buildHead("Home - TMDB", true), new FrameLayout.LayoutParams(-1, headH));

        // Drop the full-screen backdrop while a film page covers Home; reload from disk cache when Home reattaches.
        home.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                m.pix.updateWindow();
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                board.detached();
            }
        });
        home.getViewTreeObserver().addOnGlobalFocusChangeListener((was, now) -> {
            if (now == null || m.page != null || !Ui.inside(now, m.rows)) return;
            Home.Card c = Billboard.cardOf(now);
            if (c != null) board.focused(c);
        });
        // Focus that was set before this listener saw it (Home's start, /mine drawn again) still sets the billboard.
        m.rows.addOnLayoutChangeListener((v, l, t, r, b, wl, wt, wr, wb) -> {
            if (m.page != null) return;
            cull();
            View f = home.findFocus();
            Home.Card c = f != null && Ui.inside(f, m.rows) ? Billboard.cardOf(f) : null;
            if (c != null) {
                if (!board.showing(c)) board.focused(c);
            } else {
                board.showFirst(Home.hero(m.homeRows));
            }
        });
    }

    // Home keeps every card of every row attached (~650 views) and the RenderThread replayed them all: rows more than 2
    // from the focused one, and cards more than 3 widths off their row's viewport, are INVISIBLE (no relayout, not drawn).
    // Posters.updateWindow goes by position, so pictures load as before; Snow skips what isn't shown.
    void cull() {
        if (home == null || m.page != null) return;
        cull(lastCard, m.mine, m.rows);
    }

    // The same for any page of rows (a section page): last is the view that has focus, groups the columns holding the strips.
    void cull(View last, LinearLayout... groups) {
        java.util.ArrayList<HorizontalScrollView> strips = new java.util.ArrayList<>();
        for (LinearLayout g : groups) {
            for (int i = 0; i < g.getChildCount(); i++) if (g.getChildAt(i) instanceof HorizontalScrollView s) strips.add(s);
        }
        int at = 0;
        for (View p = last; p != null; p = p.getParent() instanceof View v ? v : null) {
            int i = strips.indexOf(p);
            if (i >= 0) {
                at = i;
                break;
            }
        }
        for (int i = 0; i < strips.size(); i++) {
            HorizontalScrollView s = strips.get(i);
            int vis = Layout.rowDrawn(i, at) ? View.VISIBLE : View.INVISIBLE;
            if (s.getVisibility() != vis) s.setVisibility(vis);
            if (vis != View.VISIBLE || s.getWidth() == 0 || !(s.getChildAt(0) instanceof LinearLayout line)) continue;
            for (int k = 0; k < line.getChildCount(); k++) {
                View c = line.getChildAt(k);
                if (c.getVisibility() == View.GONE || c.getWidth() == 0) continue; // not laid out yet (a refilled row): its bounds say nothing
                int on = Layout.inReach(c.getLeft(), c.getRight(), s.getScrollX(), s.getWidth(), 3 * c.getWidth())
                    ? View.VISIBLE : View.INVISIBLE;
                if (c.getVisibility() != on) c.setVisibility(on);
            }
        }
    }

    int headH() {
        return Theme.hero() ? m.dp(48) : m.dp(80); // light: the tab pill's band (lightBar), Home's 24 dp above it
    }

    // theme.js .head:after: the bar's own 3.2 em fade below it, so scrolled content dims out under the bar.
    private int fadeH() {
        return Theme.hero() ? m.dp(36) : 0;
    }

    // The page ground of Home's look for a list level (the film card keeps its backdrop instead).
    Drawable ground() {
        return m.ground();
    }

    // The head bar for a level on m.page (film card, lists, Favorites...): level is the view given to m.pushLevel (before
    // or after it); title null or "" = mark and icons only (the film card). The bar sits over the level (leave headH() at
    // its top), follows it when another level covers it or Back brings it back, and goes with it. Light preset: Home's
    // tab pill instead (lightBar).
    View head(View level, String title) {
        View bar = Theme.hero() ? buildHead(title == null ? "" : title, false) : lightBar(title);
        View.OnAttachStateChangeListener follow = new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                if (bar.getParent() == null && v.getParent() instanceof FrameLayout page) {
                    page.addView(bar, new FrameLayout.LayoutParams(-1, headH() + fadeH()));
                }
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                v.post(() -> { // not inside the parent's own removal
                    if (!v.isAttachedToWindow() && bar.getParent() instanceof ViewGroup g) g.removeView(bar);
                });
            }
        };
        level.addOnAttachStateChangeListener(follow);
        bars.put(level, bar);
        level.postDelayed(() -> keepFocus(level), 1500); // a screen that stays empty still has a target
        if (level.getParent() != null) follow.onViewAttachedToWindow(level); // already on the page
        return bar;
    }

    // Light preset (the owner's call, 2026-12-08: Android 6 to 8 boxes default to it): Home's tab pill on every page, on a
    // band of the page's ground so what scrolls under it doesn't read through; the tab of the page lit, if it is one.
    private View lightBar(String title) {
        FrameLayout band = m.tabBar("Search".equals(title) || "Settings".equals(title) ? title : "");
        band.setBackgroundColor(Theme.bg());
        band.setPadding(m.dp(40), m.dp(24), m.dp(40), 0); // where Home's sits
        return band;
    }

    // The bar head() put over a level, null when none.
    View bar(View level) {
        return bars.get(level);
    }

    // Lampa's empty screen (.empty): a title over a line, centred in the upper middle.
    View emptyState(String title, String text) {
        LinearLayout box = new LinearLayout(m);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(0, m.dp(90), 0, 0);
        TextView t = m.ux.text(title, 28, Color.WHITE);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        TextView d = m.ux.text(text, 17, 0xb3ffffff);
        d.setGravity(Gravity.CENTER);
        d.setPadding(0, m.dp(10), 0, 0);
        box.addView(t);
        box.addView(d, new LinearLayout.LayoutParams(m.dp(520), -2));
        return box;
    }

    // Nothing on the level can take focus (an empty Favorites, History...): the bar's first icon, so Left (the menu) and
    // the icons stay reachable; a screen that fills later takes the focus back itself.
    void keepFocus(View level) {
        View bar = bars.get(level);
        if (bar == null || !level.isAttachedToWindow() || m.overlay != null || level.findFocus() != null) return;
        if (m.page == null || m.page.findFocus() != null) return;
        bar.requestFocus();
    }

    // Persistent top head bar (theme.js .head): Lampa mark + screen title left, icons + clock pill right. On Home it also
    // registers the icons for goTab and sends Down to the first card; elsewhere the focus search is the platform's.
    private View buildHead(String label, boolean onHome) {
        LinearLayout head = new LinearLayout(m) {
            @Override
            public View focusSearch(View focused, int direction) {
                if (direction == FOCUS_DOWN && onHome) {
                    View down = firstRowCard();
                    return down != null ? down : focused;
                }
                View next = super.focusSearch(focused, direction);
                boolean sideways = direction == FOCUS_LEFT || direction == FOCUS_RIGHT;
                if (sideways && (next == null || !Ui.inside(next, this))) {
                    if (onHome && direction == FOCUS_LEFT && m.page == null) openMenu(); // like Left at the first card
                    return focused;
                }
                return next;
            }
        };
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(m.dp(24), 0, m.dp(24), 0);
        Drawable grad = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {0xd905060a, 0x0005060a});
        if (!onHome) { // theme.js .head: rgba(5,6,10,.85 -> .7) over the bar, then .7 -> 0 over the fade; firmer here (.95 -> .88): captions must not read through the title
            float bar = headH() / (float) (headH() + fadeH());
            // a shader, not GradientDrawable.setColors(colors, offsets): that one is API 29, and Android 9 boxes are 28
            ShapeDrawable fade = new ShapeDrawable(new RectShape());
            fade.setShaderFactory(new ShapeDrawable.ShaderFactory() {
                @Override
                public Shader resize(int w, int h) {
                    return new LinearGradient(0, 0, 0, h, new int[] {0xf205060a, 0xe005060a, 0x0005060a},
                        new float[] {0, bar, 1}, Shader.TileMode.CLAMP);
                }
            });
            grad = fade;
            head.setPadding(m.dp(24), 0, m.dp(24), fadeH());
        }
        head.setBackground(grad);

        View menuIcon = menuIcon();
        if (menuIcon != null) {
            head.addView(menuIcon);
            ((LinearLayout.LayoutParams) menuIcon.getLayoutParams()).setMarginEnd(m.dp(10));
        }
        View logo = new View(m);
        logo.setBackground(new MarkDrawable());
        onPress(logo); // app.min.js head: '.head__logo-icon, .head__menu-icon' mousedown → Menu.toggle()
        head.addView(logo, m.dp(24), m.dp(24));

        TextView title = m.ux.text(label, 17, Color.WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setShadowLayer(m.dp(4), 0, m.dp(1), 0x99000000);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1);
        tlp.setMarginStart(m.dp(10));
        head.addView(title, tlp);

        headActions = new LinearLayout(m);
        headActions.setGravity(Gravity.CENTER_VERTICAL);

        TextView searchBtn = headIcon(ICON_SEARCH, v -> tab("Search", v));
        if (onHome) {
            headFocus = searchBtn;
            m.homeTabs.put("Home", searchBtn);
            m.homeTabs.put("Search", searchBtn);
        }
        TextView update = m.updater.button();
        update.setTextSize(13);
        update.setPadding(m.dp(12), 0, m.dp(12), 0);
        update.setMinHeight(m.dp(34));
        LinearLayout.LayoutParams ulp = Ui.wrap();
        ulp.setMarginStart(m.dp(6));
        headActions.addView(searchBtn); // before it: the bar's first focus stays on Search
        headActions.addView(update, ulp);

        TextView bellBtn = headIcon(ICON_BELL, v -> {
            if (m.cub.news().isEmpty()) {
                LinearLayout none = m.ux.sheet("Notifications", "No new episodes or announcements since you last looked.", null);
                LinearLayout close = m.ux.sheetRow("Close", null, null, x -> m.closeOverlay());
                none.addView(close); // something to hold the focus, so Back and OK work
                none.post(close::requestFocus);
            } else {
                m.bellSheet(null);
                v.invalidate();
            }
        });
        LinearLayout.LayoutParams blp = Ui.wrap();
        blp.setMarginStart(m.dp(6));
        headActions.addView(bellBtn, blp);

        TextView calBtn = headIcon(ICON_CALENDAR, v -> tab("Coming up", v));
        if (onHome) m.homeTabs.put("Coming up", calBtn);
        LinearLayout.LayoutParams clp = Ui.wrap();
        clp.setMarginStart(m.dp(6));
        headActions.addView(calBtn, clp);

        TextView gearBtn = headIcon(ICON_GEAR, v -> m.settingsScreen.showSettings());
        if (onHome) m.homeTabs.put("Settings", gearBtn);
        LinearLayout.LayoutParams glp = Ui.wrap();
        glp.setMarginStart(m.dp(6));
        headActions.addView(gearBtn, glp);

        headActions.addView(clockPill());
        head.addView(headActions);
        GarlandView.follow(m, head); // garland.js: the bulbs under the bar, one per page
        return head;
    }

    // Lampa's head__menu-icon (sprite-menu, three bars): a touch screen has no Left to open the side menu, so a finger
    // opens it here (app.min.js head, Menu.toggle()). Only where there is a touch screen; the remote never lands on it.
    View menuIcon() {
        if (!m.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN)) return null;
        TextView b = headIcon(ICON_MENU, null);
        b.setFocusable(false);
        onPress(b);
        return b;
    }

    // On the finger's press, as Lampa's mousedown: a click would wait for the lift, and the first touch after the
    // remote (leaving key mode moves the focus off the cards) loses it.
    private void onPress(View v) {
        v.setOnClickListener(x -> toggleMenu());
        v.setOnTouchListener((x, e) -> {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) x.performClick();
            return true;
        });
    }

    void toggleMenu() {
        if (m.overlay != null) m.closeOverlay();
        else openMenu();
    }

    private TextView headIcon(int kind, View.OnClickListener click) {
        TextView b = new TextView(m);
        int size = m.dp(34);
        b.setBackground(m.ux.glass(m.pill, 0, 0));
        IconDrawable icon = new IconDrawable(kind, m.dp(18));
        icon.setBounds(0, 0, m.dp(18), m.dp(18));
        int pad = (size - m.dp(18)) / 2;
        b.setPadding(pad, pad, pad, pad);
        b.setCompoundDrawablesRelative(icon, null, null, null);
        b.setFocusable(true);
        b.setOnFocusChangeListener((v, on) -> {
            if (on && home != null && Ui.inside(b, home)) headFocus = b; // Home's bar only
        });
        b.setOnClickListener(click);
        b.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return b;
    }

    // Platform TextClock: updates only on system minute broadcasts (0% idle CPU, no timers).
    private View clockPill() {
        TextClock clock = new TextClock(m) {
            // EEEE is named in the system's language: the day as the interface names it (Cub's days, lampa week_*)
            @Override
            public void setText(CharSequence text, BufferType type) {
                java.time.DayOfWeek d = java.time.LocalDate.now().getDayOfWeek();
                String sys = d.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault());
                int at = text.toString().indexOf(sys);
                if (at >= 0) {
                    SpannableStringBuilder b = new SpannableStringBuilder(text);
                    b.replace(at, at + sys.length(), Cub.cap(d.getDisplayName(java.time.format.TextStyle.FULL, Lang.locale())));
                    text = b;
                }
                super.setText(text, type);
            }
        };
        SpannableStringBuilder fmt = new SpannableStringBuilder("HH:mm  EEEE");
        fmt.setSpan(new StyleSpan(Typeface.BOLD), 0, 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        fmt.setSpan(new RelativeSizeSpan(0.86f), 5, fmt.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        fmt.setSpan(new ForegroundColorSpan(0xb3ffffff), 5, fmt.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        clock.setFormat24Hour(fmt);
        clock.setFormat12Hour(fmt);
        clock.setTextSize(13);
        clock.setTextColor(Color.WHITE);
        clock.setSingleLine();
        clock.setPadding(m.dp(12), m.dp(5), m.dp(12), m.dp(5));
        clock.setBackground(m.ux.shape(m.pill, 0x1affffff, 0x14ffffff));
        LinearLayout.LayoutParams lp = Ui.wrap();
        lp.setMarginStart(m.dp(10));
        clock.setLayoutParams(lp);
        return clock;
    }

    // Where Back from a section lands: the card the user came from, not the head icon that opened it. Null: the caller's own.
    View returnTarget() {
        View f = m.page != null ? m.from : m.homeView().findFocus(); // light: no frame, Home is the scroll
        boolean card = f != null && Ui.inside(f, m.scroll);
        return card || lastCard == null || !lastCard.isAttachedToWindow() ? f : lastCard;
    }

    // A head icon that leaves the page for Home's tab (Search, Schedule): its Back returns to the card, as from the menu.
    private void tab(String name, View icon) {
        View was = returnTarget();
        m.goTab(name, icon);
        if (was != null && was != icon && m.page != null && was.isAttachedToWindow()) m.from = was;
    }

    View headTarget() {
        return headFocus;
    }

    private View firstRowCard() {
        View c = firstCardIn(m.mine);
        return c != null ? c : firstCardIn(m.rows);
    }

    private static View firstCardIn(LinearLayout group) {
        if (group == null) return null;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (group.getChildAt(i) instanceof ViewGroup strip && strip.getChildCount() > 0
                && strip.getChildAt(0) instanceof LinearLayout line && line.getChildCount() > 0) {
                return line.getChildAt(0);
            }
        }
        return null;
    }

    // Left from the first card of a Home row: opens the reference's left side menu (theme.js .wrap__left).
    void openMenu() {
        if (m.overlay != null) return;
        View from = returnTarget(); // Back from the entry opened lands there
        int w = m.dp(186), headH = Theme.hero() ? headH() : 0; // light: no head bar, the menu from the top
        LinearLayout panel = new LinearLayout(m) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    m.closeOverlay();
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }

            @Override
            public View focusSearch(View focused, int direction) {
                View next = super.focusSearch(focused, direction);
                return next != null && Ui.inside(next, this) ? next : focused;
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xfc0e1016); // near-opaque: page text must not bleed through
        panel.setBackground(bg);

        // 1 dp subtle right border (theme.js .wrap__left:before border-right)
        FrameLayout shell = new FrameLayout(m);
        ScrollView sv = new ScrollView(m);
        sv.setVerticalScrollBarEnabled(false);
        sv.setSmoothScrollingEnabled(false);
        LinearLayout list = new LinearLayout(m);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = m.dp(10);
        list.setPadding(pad, m.dp(8), pad, m.dp(16));

        // Lampa's menu has two lists: the first is the viewer's to arrange (interaction/menu/editor.js), the rest not
        LinearLayout first = new LinearLayout(m);
        first.setOrientation(LinearLayout.VERTICAL);
        list.addView(first);
        LinearLayout all = list;
        list = first;
        addMenuItem(list, ICON_HOME, "Home", () -> {
            View back = m.page != null ? m.from : null; // over a page: Home again, on the card the page was opened from
            m.closeOverlay();
            fresh();
            if (back != null) back.requestFocus();
        });
        addMenuItem(list, ICON_FILM, "Movies", () -> openIn(from, () -> new Section(m, "movie").show()));
        addMenuItem(list, ICON_CARTOON, "Cartoons", () -> openIn(from, () -> new Section(m, "cartoons").show()));
        addMenuItem(list, ICON_TV, "Series", () -> openIn(from, () -> new Section(m, "tv").show()));
        addMenuItem(list, ICON_TV, "TV shows", () -> openIn(from, () -> new Section(m, "shows").show())); // the owner's call, 2026-12-14
        addMenuItem(list, ICON_PERSONS, "Persons", () -> openIn(from, m.menus::persons));
        addMenuItem(list, ICON_CATALOG, "Catalog", () -> openCatalog("Catalog", "", Person.Filters.START, from));
        addMenuItem(list, ICON_FILTER, "Filter", () -> m.menus.filter(from != null ? from : headFocus));
        addMenuItem(list, ICON_STAR, "Favorites", () -> openIn(from, m.menus::favorites));
        addMenuItem(list, ICON_HISTORY, "History", () -> {
            m.closeOverlay();
            fresh();
            m.historyScreen.openHistory(from != null ? from : headFocus);
        });
        addMenuItem(list, ICON_CALENDAR, "Schedule", () -> {
            m.closeOverlay();
            fresh();
            m.openComing(from != null ? from : headFocus);
        });
        addMenuItem(list, ICON_CARTOON, "Anime", () -> openIn(from, () -> new Section(m, "anime").show()));
        addMenuItem(list, ICON_YANI, "YummyAnime", () -> openIn(from, () -> new YaniScreen(m).show()));
        addMenuItem(list, ICON_RELEASES, "Releases", () -> openIn(from, () -> Discover.releases(m).show()));
        addMenuItem(list, ICON_CATALOG, "Collections", () -> openIn(from, m.menus::collections)); // the owner's ask: CUB's, in English Trakt's
        // rus.js appends «Русское» to the menu's first list (line 192): after the core's entries, before Settings
        addMenuItem(list, ICON_RUS, Rus.TITLE, () -> m.menus.rus(from != null ? from : headFocus));
        arrange(first);
        list = all;
        list.addView(m.ux.divider());
        View settings = addMenuItem(list, ICON_GEAR, "Settings", () -> m.settingsScreen.showSettings());
        addMenuItem(list, ICON_INFO, "Information", () -> m.settingsScreen.showSettings("About")); // Settings' About row
        addMenuItem(list, ICON_EXIT, "Exit", () -> exitSheet(false));
        // app.min.js menu template: a third list, after a split, with the editor's item alone (action "edit")
        list.addView(m.ux.divider());
        View edit = addMenuItem(list, ICON_EDIT, "Edit", () -> editMenu(first, 0, 0));

        sv.addView(list);
        shell.addView(sv, -1, -1);
        View edge = new View(m);
        edge.setBackgroundColor(0x1affffff);
        shell.addView(edge, new FrameLayout.LayoutParams(Math.max(1, (int) m.dp), -1, Gravity.END));
        panel.addView(shell, -1, -1);

        shiftContent(w);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -1, Gravity.START);
        lp.topMargin = headH;
        m.showOverlay(panel, lp, () -> shiftContent(0));
        View focus = editing ? edit : settings; // the first item shown; all hidden: Settings
        for (int i = first.getChildCount() - 1; i >= 0 && !editing; i--) if (first.getChildAt(i).getVisibility() == View.VISIBLE) focus = first.getChildAt(i);
        editing = false;
        View focused = focus;
        panel.post(focused::requestFocus);
    }

    // --- the menu editor (app.min.js Editor: order(), hide$4(), save$4(), start$f()), kept as Lampa keeps it: the
    // items' names, as the menu shows them, under menu_sort and menu_hide ---
    static final String MENU_SORT = "menu_sort", MENU_HIDE = "menu_hide";
    private boolean editing; // the editor's Back: the menu again, on its Edit item (Controller.toggle('menu'))

    private List<String> kept(String key) {
        return ButtonEdit.list(m.settings().getString(key, ""));
    }

    // order() and hide$4(): the remembered names first, in their order, new ones after them; the hidden ones gone.
    private void arrange(LinearLayout first) {
        List<View> items = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < first.getChildCount(); i++) {
            items.add(first.getChildAt(i));
            names.add(((TextView) first.getChildAt(i)).getText().toString().trim());
        }
        List<String> hide = kept(MENU_HIDE);
        first.removeAllViews();
        for (int i : ButtonEdit.order(names, kept(MENU_SORT))) {
            items.get(i).setVisibility(hide.contains(names.get(i)) ? View.GONE : View.VISIBLE);
            first.addView(items.get(i));
        }
    }

    // start$f(): a line an item, with its icon and name, ↑ ↓ and the checkbox (shown). Each press moves or hides the
    // item in the menu and is kept (save$4()); at, control: where the focus goes (the control pressed, on its line).
    private void editMenu(LinearLayout first, int at, int control) {
        LinearLayout list = m.ux.sheet("Edit", null, null);
        m.overlayBack = () -> {
            editing = true;
            openMenu();
        };
        List<String> hide = kept(MENU_HIDE);
        for (int i = 0; i < first.getChildCount(); i++) {
            int n = i;
            TextView item = (TextView) first.getChildAt(i);
            String name = item.getText().toString().trim();
            LinearLayout line = m.ux.line();
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(m.dp(12), m.dp(4), 0, m.dp(4));
            TextView title = m.ux.text(name, 16, Theme.text());
            title.setSingleLine();
            title.setEllipsize(TextUtils.TruncateAt.END);
            IconDrawable icon = new IconDrawable(((IconDrawable) item.getCompoundDrawablesRelative()[0]).kind, m.dp(17));
            icon.setBounds(0, 0, m.dp(17), m.dp(17));
            title.setCompoundDrawablesRelative(icon, null, null, null);
            title.setCompoundDrawablePadding(m.dp(12));
            line.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            for (String label : new String[] {"↑", "↓", hide.contains(name) ? " " : "✓"}) {
                int mine = line.getChildCount() - 1;
                TextView b = m.ux.round(m.ux.button(label, v -> {
                    int to = n;
                    if (mine == 0 && n > 0) to = n - 1;
                    else if (mine == 1 && n < first.getChildCount() - 1) to = n + 1;
                    else if (mine == 2) item.setVisibility(item.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                    first.removeViewAt(n);
                    first.addView(item, to);
                    List<String> sort = new ArrayList<>(), hidden = new ArrayList<>();
                    for (int k = 0; k < first.getChildCount(); k++) {
                        String s = ((TextView) first.getChildAt(k)).getText().toString().trim();
                        sort.add(s);
                        if (first.getChildAt(k).getVisibility() != View.VISIBLE) hidden.add(s);
                    }
                    m.settings().edit().putString(MENU_SORT, ButtonEdit.json(sort)).putString(MENU_HIDE, ButtonEdit.json(hidden)).apply();
                    editMenu(first, to, mine);
                }));
                b.setTextSize(16);
                b.setMinHeight(m.dp(36));
                b.setMinWidth(m.dp(36));
                LinearLayout.LayoutParams lp = Ui.wrap();
                lp.setMarginStart(m.dp(6));
                line.addView(b, lp);
            }
            list.addView(line);
            if (i == at) line.getChildAt(1 + control).requestFocus();
        }
    }

    private void shiftContent(int dx) {
        if (board != null && board.box != null) board.box.setTranslationX(dx);
        m.scroll.setTranslationX(dx);
    }

    // The menu opened over a page (Left at its left edge, Main.onKeyDown): the page goes, so the entry opens over Home.
    void fresh() {
        if (m.page == null) return;
        boolean restored = m.from == null; // restored after process death: no Home under it yet
        m.closePage();
        m.setContentView(m.homeView());
        if (restored) m.loadHome();
    }

    // Left cannot move focus any further left on the page: the reference opens the menu there.
    boolean leftEdge(View f) {
        if (f == null) return false;
        View next = f.focusSearch(View.FOCUS_LEFT);
        return next == null || next == f;
    }

    private void openIn(View from, Runnable show) {
        m.closeOverlay();
        fresh();
        m.openPage(from != null ? from : headFocus);
        show.run();
    }

    private void openCatalog(String title, String genre, Person.Filters start, View from) {
        m.closeOverlay();
        fresh();
        m.openPage(from != null ? from : headFocus);
        new Discover(m, title, genre, start).show();
    }

    // Back at Home (or Exit in the side menu): Lampa's Exit confirmation side-sheet.
    // byBack: Back on Home opened it, and with the setting on Back once more leaves (asked for on 4PDA; off by default, the owner's call,
    // 2026-12-29); else, and from the menu, it is Cancel.
    static final String BACK_TWICE = "back_twice";

    void exitSheet(boolean byBack) {
        LinearLayout list = m.ux.sheet("Exit", "Do you really want to exit the application?", null); // Lang.t in sheet()
        list.addView(m.ux.sheetRow("Yes, get out", null, null, v -> m.finish()));
        LinearLayout cancel = m.ux.sheetRow("Cancel", null, null, v -> m.closeOverlay());
        list.addView(cancel);
        list.post(cancel::requestFocus);
        if (byBack && m.settings().getBoolean(BACK_TWICE, false)) m.overlayBack = m::finish;
    }

    private View addMenuItem(LinearLayout list, int kind, String label, Runnable action) {
        TextView row = m.ux.text(label, 14, 0xb8ffffff);
        row.setTypeface(m.medium);
        row.setSingleLine();
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(m.dp(14), m.dp(9), m.dp(14), m.dp(9));
        row.setBackground(m.ux.glass(m.pill, 0, 0));
        row.setTextColor(new ColorStateList(new int[][] {Main.FOCUSED, {}}, new int[] {0xff000000, 0xb8ffffff}));
        IconDrawable icon = new IconDrawable(kind, m.dp(17));
        icon.setBounds(0, 0, m.dp(17), m.dp(17));
        row.setCompoundDrawablesRelative(icon, null, null, null);
        row.setCompoundDrawablePadding(m.dp(12));
        row.setFocusable(true);
        row.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = m.dp(3);
        list.addView(row, lp);
        return row;
    }

    // Bakes theme.js's .lampa-bb-shade vignette directly into the RGB_565 backdrop once on load (software mode).
    static void bakeShade(Bitmap b) {
        drawShade(new Canvas(b), b.getWidth(), b.getHeight(), new Paint(Paint.DITHER_FLAG));
    }

    // GPU drawing: the same vignette baked in too (it was two full-screen gradient quads drawn over the picture on every
    // frame: ~5 layers of overdraw on the box's Mali-G31), then uploaded as HARDWARE. Pool thread only.
    static Bitmap bakedForGpu(byte[] data) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565; // opaque, dithered bake: half the CPU copy and half the GPU one
        o.inMutable = true;
        Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (b == null) return null;
        bakeShade(b);
        Bitmap hw = Build.VERSION.SDK_INT < 26 ? null : b.copy(Bitmap.Config.HARDWARE, false); // below Android 8: the mutable one draws
        if (hw == null) return b; // no GPU copy: the mutable one still draws
        b.recycle();
        return hw;
    }

    private static void drawShade(Canvas c, int w, int h, Paint p) {
        if (w <= 0 || h <= 0) return;
        p.setShader(new LinearGradient(0, 0, w * 0.78f, 0,
            new int[] {0xeb080a10, 0xb3080a10, 0x00080a10},
            new float[] {0f, 0.487f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w * 0.78f, h, p);
        p.setShader(new LinearGradient(0, 0, 0, h,
            new int[] {0x8c080a10, 0x00080a10, 0x00080a10, 0xe0080a10, 0xf2080a10},
            new float[] {0f, 0.25f, 0.38f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
    }

    // Lampa's concentric ring mark in the top-left corner of .head.
    private final class MarkDrawable extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            float cx = b.exactCenterX(), cy = b.exactCenterY(), r = b.width() * 0.44f;
            p.setColor(Color.WHITE);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(m.dp * 1.8f);
            c.drawCircle(cx, cy, r, p);
            p.setStrokeWidth(m.dp * 1.4f);
            c.drawCircle(cx, cy + r * 0.14f, r * 0.58f, p);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(cx, cy + r * 0.24f, r * 0.26f, p);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}

        @Override
        @SuppressWarnings("deprecation")
        public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // Lightweight vector stroke icons for head bar and side menu (tints dark when focused, light at rest).
    private final class IconDrawable extends Drawable {
        private final int kind, size;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        IconDrawable(int kind, int size) {
            this.kind = kind;
            this.size = size;
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        protected boolean onStateChange(int[] state) {
            invalidateSelf();
            return true;
        }

        @Override
        public int getIntrinsicWidth() { return size; }

        @Override
        public int getIntrinsicHeight() { return size; }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            boolean on = StateSet.stateSetMatches(Main.FOCUSED, getState());
            p.setColor(on ? 0xff111111 : 0xd9ffffff);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(m.dp * 1.6f);
            float l = b.left, t = b.top, w = b.width(), h = b.height(), cx = l + w / 2f, cy = t + h / 2f;
            path.reset();
            switch (kind) {
                case ICON_MENU -> { // sprite-menu: three bars, 39 x 29
                    for (float y : new float[] {0.22f, 0.5f, 0.78f}) c.drawLine(l + w * 0.1f, t + h * y, l + w * 0.9f, t + h * y, p);
                }
                case ICON_SEARCH -> {
                    c.drawCircle(l + w * 0.44f, t + h * 0.44f, w * 0.28f, p);
                    c.drawLine(l + w * 0.65f, t + h * 0.65f, l + w * 0.86f, t + h * 0.86f, p);
                }
                case ICON_BELL -> {
                    path.moveTo(l + w * 0.24f, t + h * 0.72f);
                    path.lineTo(l + w * 0.76f, t + h * 0.72f);
                    path.lineTo(l + w * 0.70f, t + h * 0.44f);
                    path.quadTo(cx, t + h * 0.14f, l + w * 0.30f, t + h * 0.44f);
                    path.close();
                    c.drawPath(path, p);
                    c.drawLine(l + w * 0.42f, t + h * 0.84f, l + w * 0.58f, t + h * 0.84f, p);
                    long seen = m.settings().getLong("bell_seen", 0);
                    if (m.cub.news().stream().anyMatch(n -> n.t() > seen)) {
                        p.setStyle(Paint.Style.FILL);
                        p.setColor(0xffff4d4f);
                        c.drawCircle(l + w * 0.76f, t + h * 0.24f, m.dp * 2.8f, p);
                    }
                }
                case ICON_CALENDAR -> {
                    c.drawRoundRect(l + w * 0.16f, t + h * 0.24f, l + w * 0.84f, t + h * 0.86f, m.dp * 2, m.dp * 2, p);
                    c.drawLine(l + w * 0.16f, t + h * 0.44f, l + w * 0.84f, t + h * 0.44f, p);
                    c.drawLine(l + w * 0.34f, t + h * 0.14f, l + w * 0.34f, t + h * 0.30f, p);
                    c.drawLine(l + w * 0.66f, t + h * 0.14f, l + w * 0.66f, t + h * 0.30f, p);
                }
                case ICON_GEAR -> {
                    c.drawCircle(cx, cy, w * 0.17f, p);
                    c.drawCircle(cx, cy, w * 0.34f, p);
                    for (int i = 0; i < 6; i++) {
                        double a = i * Math.PI / 3;
                        c.drawLine(cx + (float) Math.cos(a) * w * 0.32f, cy + (float) Math.sin(a) * h * 0.32f,
                            cx + (float) Math.cos(a) * w * 0.43f, cy + (float) Math.sin(a) * h * 0.43f, p);
                    }
                }
                case ICON_HOME -> {
                    path.moveTo(l + w * 0.15f, t + h * 0.48f);
                    path.lineTo(cx, t + h * 0.16f);
                    path.lineTo(l + w * 0.85f, t + h * 0.48f);
                    c.drawPath(path, p);
                    c.drawRect(l + w * 0.26f, t + h * 0.46f, l + w * 0.74f, t + h * 0.84f, p);
                }
                case ICON_FILM -> {
                    c.drawRoundRect(l + w * 0.16f, t + h * 0.20f, l + w * 0.84f, t + h * 0.82f, m.dp * 2, m.dp * 2, p);
                    c.drawLine(l + w * 0.16f, t + h * 0.42f, l + w * 0.84f, t + h * 0.42f, p);
                }
                case ICON_TV -> {
                    c.drawRoundRect(l + w * 0.14f, t + h * 0.22f, l + w * 0.86f, t + h * 0.74f, m.dp * 2, m.dp * 2, p);
                    c.drawLine(l + w * 0.34f, t + h * 0.86f, l + w * 0.66f, t + h * 0.86f, p);
                }
                case ICON_CARTOON -> {
                    c.drawCircle(cx, cy, w * 0.36f, p);
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(l + w * 0.38f, t + h * 0.42f, m.dp * 1.3f, p);
                    c.drawCircle(l + w * 0.62f, t + h * 0.42f, m.dp * 1.3f, p);
                }
                case ICON_CATALOG -> {
                    c.drawLine(l + w * 0.18f, t + h * 0.28f, l + w * 0.82f, t + h * 0.28f, p);
                    c.drawLine(l + w * 0.18f, t + h * 0.50f, l + w * 0.82f, t + h * 0.50f, p);
                    c.drawLine(l + w * 0.18f, t + h * 0.72f, l + w * 0.82f, t + h * 0.72f, p);
                }
                case ICON_HISTORY -> {
                    c.drawCircle(cx, cy, w * 0.36f, p);
                    c.drawLine(cx, t + h * 0.32f, cx, cy, p);
                    c.drawLine(cx, cy, l + w * 0.66f, t + h * 0.58f, p);
                }
                case ICON_PERSONS -> {
                    c.drawCircle(cx, t + h * 0.34f, w * 0.17f, p);
                    c.drawArc(l + w * 0.2f, t + h * 0.58f, l + w * 0.8f, t + h * 1.1f, 180, 180, false, p);
                }
                case ICON_FILTER -> {
                    path.moveTo(l + w * 0.14f, t + h * 0.22f);
                    path.lineTo(l + w * 0.86f, t + h * 0.22f);
                    path.lineTo(cx + w * 0.08f, t + h * 0.54f);
                    path.lineTo(cx + w * 0.08f, t + h * 0.82f);
                    path.lineTo(cx - w * 0.08f, t + h * 0.74f);
                    path.lineTo(cx - w * 0.08f, t + h * 0.54f);
                    path.close();
                    c.drawPath(path, p);
                }
                case ICON_RELEASES -> { // a disc with a play triangle
                    c.drawCircle(cx, cy, w * 0.36f, p);
                    path.moveTo(l + w * 0.42f, t + h * 0.34f);
                    path.lineTo(l + w * 0.66f, cy);
                    path.lineTo(l + w * 0.42f, t + h * 0.66f);
                    path.close();
                    c.drawPath(path, p);
                }
                case ICON_STAR -> {
                    for (int i = 0; i < 5; i++) {
                        double a = -Math.PI / 2 + i * 2 * Math.PI / 5 * 2; // every second point: the five-pointed star in one stroke
                        float x = cx + (float) Math.cos(a) * w * 0.42f, y = cy + 0.03f * h + (float) Math.sin(a) * h * 0.42f;
                        if (i == 0) path.moveTo(x, y);
                        else path.lineTo(x, y);
                    }
                    path.close();
                    c.drawPath(path, p);
                }
                case ICON_YANI -> { // the plugin's mark in lines: a round face with an A in it
                    c.drawCircle(cx, cy, w * 0.4f, p);
                    path.moveTo(l + w * 0.32f, t + h * 0.7f);
                    path.lineTo(cx, t + h * 0.28f);
                    path.lineTo(l + w * 0.68f, t + h * 0.7f);
                    path.moveTo(l + w * 0.4f, t + h * 0.56f);
                    path.lineTo(l + w * 0.6f, t + h * 0.56f);
                    c.drawPath(path, p);
                }
                case ICON_INFO -> { // a circle with an i
                    c.drawCircle(cx, cy, w * 0.4f, p);
                    c.drawLine(cx, t + h * 0.46f, cx, t + h * 0.72f, p);
                    c.drawPoint(cx, t + h * 0.3f, p);
                }
                case ICON_RUS -> { // rus.js rusSvg: "Ru" in a rounded square
                    c.drawRoundRect(l + w * 0.11f, t + h * 0.11f, l + w * 0.89f, t + h * 0.89f, m.dp * 2, m.dp * 2, p);
                    path.moveTo(l + w * 0.25f, t + h * 0.69f);
                    path.lineTo(l + w * 0.25f, t + h * 0.31f);
                    path.lineTo(l + w * 0.37f, t + h * 0.31f);
                    path.quadTo(l + w * 0.5f, t + h * 0.31f, l + w * 0.5f, t + h * 0.44f);
                    path.quadTo(l + w * 0.5f, t + h * 0.56f, l + w * 0.37f, t + h * 0.56f);
                    path.lineTo(l + w * 0.25f, t + h * 0.56f);
                    path.moveTo(l + w * 0.37f, t + h * 0.56f);
                    path.lineTo(l + w * 0.49f, t + h * 0.69f);
                    path.moveTo(l + w * 0.56f, t + h * 0.44f);
                    path.lineTo(l + w * 0.56f, t + h * 0.59f);
                    path.quadTo(l + w * 0.56f, t + h * 0.69f, l + w * 0.655f, t + h * 0.69f);
                    path.quadTo(l + w * 0.75f, t + h * 0.69f, l + w * 0.75f, t + h * 0.59f);
                    path.moveTo(l + w * 0.75f, t + h * 0.44f);
                    path.lineTo(l + w * 0.75f, t + h * 0.69f);
                    c.drawPath(path, p);
                }
                case ICON_EDIT -> { // a pencil (sprite-edit)
                    path.moveTo(l + w * 0.17f, t + h * 0.83f);
                    path.lineTo(l + w * 0.17f, t + h * 0.67f);
                    path.lineTo(l + w * 0.62f, t + h * 0.21f);
                    path.lineTo(l + w * 0.79f, t + h * 0.38f);
                    path.lineTo(l + w * 0.33f, t + h * 0.83f);
                    path.close();
                    path.moveTo(l + w * 0.52f, t + h * 0.31f);
                    path.lineTo(l + w * 0.69f, t + h * 0.48f);
                    c.drawPath(path, p);
                }
                case ICON_EXIT -> {
                    c.drawCircle(cx, cy, w * 0.36f, p);
                    c.drawLine(l + w * 0.36f, t + h * 0.36f, l + w * 0.64f, t + h * 0.64f, p);
                    c.drawLine(l + w * 0.64f, t + h * 0.36f, l + w * 0.36f, t + h * 0.64f, p);
                }
            }
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}

        @Override
        @SuppressWarnings("deprecation")
        public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
