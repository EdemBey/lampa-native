package local.lampanative;

import android.content.res.ColorStateList;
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
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;

/**
 * The film and series card's own views, in the owner's theme (theme.js .full-start-new, .full-person, the round
 * .full-start__button): icon buttons that show their label under focus, person pills, chips with a counter, the rate
 * line and the scrim that darkens the backdrop under the blocks. Drawn once per page; nothing animates.
 */
final class CardUi {
    private final Main m;

    CardUi(Main m) {
        this.m = m;
    }

    enum Icon { TRAILER, BOOK, REACT, CUBE, WIKI, DOTS, EPISODES, EDIT, ORDER, STORY }

    // An icon drawn in a 24-unit square, stroked 2 units: white at rest, dark on the white focused circle.
    private static final class Glyph extends Drawable {
        final Icon icon;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean dark, filled; // filled: the bookmark of a title in My list or marked

        Glyph(Icon icon) {
            this.icon = icon;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            c.save();
            c.translate(b.left, b.top);
            float s = b.width() / 24f;
            c.scale(s, s);
            int ink = dark ? 0xff111111 : Color.WHITE;
            p.setColor(ink);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            Path path = new Path();
            switch (icon) {
                case TRAILER -> { // YouTube's red plate and its white triangle
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xffff0000);
                    c.drawRoundRect(1.5f, 5f, 22.5f, 19f, 5f, 5f, p);
                    p.setColor(Color.WHITE);
                    path.moveTo(10f, 8.8f);
                    path.lineTo(15.5f, 12f);
                    path.lineTo(10f, 15.2f);
                    path.close();
                    c.drawPath(path, p);
                }
                case BOOK -> {
                    if (filled) p.setStyle(Paint.Style.FILL_AND_STROKE);
                    path.moveTo(6f, 3f);
                    path.lineTo(18f, 3f);
                    path.lineTo(18f, 21f);
                    path.lineTo(12f, 16.5f);
                    path.lineTo(6f, 21f);
                    path.close();
                    c.drawPath(path, p);
                }
                case REACT -> { // the reference's: a tilted note with a folded corner and a tick
                    c.save();
                    c.rotate(-12f, 12f, 12f);
                    path.moveTo(7f, 3.5f);
                    path.lineTo(17f, 3.5f);
                    path.quadTo(19.5f, 3.5f, 19.5f, 6f);
                    path.lineTo(19.5f, 13f);
                    path.lineTo(12.5f, 20.5f);
                    path.lineTo(7f, 20.5f);
                    path.quadTo(4.5f, 20.5f, 4.5f, 18f);
                    path.lineTo(4.5f, 6f);
                    path.quadTo(4.5f, 3.5f, 7f, 3.5f);
                    path.close();
                    path.moveTo(19.5f, 13f);
                    path.lineTo(13.5f, 13.5f);
                    path.lineTo(12.5f, 20.5f);
                    path.moveTo(8f, 11.5f);
                    path.lineTo(10.5f, 14f);
                    path.lineTo(15f, 8.5f);
                    c.drawPath(path, p);
                    c.restore();
                }
                case EPISODES -> { // a play triangle in a circle: the seasons and episodes
                    c.drawCircle(12f, 12f, 9.5f, p);
                    path.moveTo(10f, 7.8f);
                    path.lineTo(16f, 12f);
                    path.lineTo(10f, 16.2f);
                    path.close();
                    c.drawPath(path, p);
                }
                case CUBE -> {
                    path.moveTo(12f, 2.5f);
                    path.lineTo(20.5f, 7.2f);
                    path.lineTo(20.5f, 16.8f);
                    path.lineTo(12f, 21.5f);
                    path.lineTo(3.5f, 16.8f);
                    path.lineTo(3.5f, 7.2f);
                    path.close();
                    path.moveTo(3.5f, 7.2f);
                    path.lineTo(12f, 12f);
                    path.lineTo(20.5f, 7.2f);
                    path.moveTo(12f, 12f);
                    path.lineTo(12f, 21.5f);
                    c.drawPath(path, p);
                }
                case WIKI -> { // [ ] with the bar of an "I"
                    path.moveTo(8f, 4f);
                    path.lineTo(4f, 4f);
                    path.lineTo(4f, 20f);
                    path.lineTo(8f, 20f);
                    path.moveTo(16f, 4f);
                    path.lineTo(20f, 4f);
                    path.lineTo(20f, 20f);
                    path.lineTo(16f, 20f);
                    path.moveTo(12f, 8f);
                    path.lineTo(12f, 16f);
                    c.drawPath(path, p);
                }
                case EDIT -> { // a pencil
                    path.moveTo(4f, 20f);
                    path.lineTo(4f, 16f);
                    path.lineTo(15f, 5f);
                    path.lineTo(19f, 9f);
                    path.lineTo(8f, 20f);
                    path.close();
                    path.moveTo(12.5f, 7.5f);
                    path.lineTo(16.5f, 11.5f);
                    c.drawPath(path, p);
                }
                case ORDER -> { // a list: three dots, three lines
                    for (float y : new float[] {6f, 12f, 18f}) {
                        c.drawPoint(4.5f, y, p);
                        c.drawLine(9f, y, 20f, y, p);
                    }
                }
                case STORY -> { // « : what came before
                    path.moveTo(11f, 6f);
                    path.lineTo(5f, 12f);
                    path.lineTo(11f, 18f);
                    path.moveTo(19f, 6f);
                    path.lineTo(13f, 12f);
                    path.lineTo(19f, 18f);
                    c.drawPath(path, p);
                }
                case DOTS -> {
                    p.setStyle(Paint.Style.FILL);
                    for (float x : new float[] {5f, 12f, 19f}) c.drawCircle(x, 12f, 2.2f, p);
                }
            }
            c.restore();
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}

        @Override
        @SuppressWarnings("deprecation") // Drawable's own
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    // theme.js .full-start__button as a circle: its label comes out beside the icon while it has focus (the
    // reference's first button), the circle turns white.
    // active: the state the glyph shows filled (Favorites: in My list or marked); read now and again on remark() or
    // by running the button's tag.
    LinearLayout iconButton(Icon icon, String label, View.OnClickListener action, java.util.function.BooleanSupplier active) {
        LinearLayout b = iconButton(icon, label, action);
        ImageView mark = (ImageView) b.getChildAt(0);
        Runnable set = () -> {
            ((Glyph) mark.getDrawable()).filled = active.getAsBoolean();
            mark.invalidate();
        };
        set.run();
        b.setTag(set);
        return b;
    }

    LinearLayout iconButton(Icon icon, String label, View.OnClickListener action) {
        Glyph glyph = new Glyph(icon);
        TextView name = m.ux.text(label, 14, 0xff111111);
        name.setTypeface(m.medium);
        name.setSingleLine();
        name.setVisibility(View.GONE);
        ImageView mark = new ImageView(m);
        mark.setImageDrawable(glyph);
        LinearLayout b = new LinearLayout(m) {
            @Override
            protected void drawableStateChanged() {
                super.drawableStateChanged();
                boolean on = isFocused();
                glyph.dark = on && icon != Icon.TRAILER;
                // FilmPage's editor: selected shows the name always, activated never
                name.setVisibility(!isActivated() && (on || isSelected()) ? View.VISIBLE : View.GONE);
                name.setTextColor(on ? 0xff111111 : Color.WHITE);
                mark.invalidate();
            }
        };
        b.setGravity(Gravity.CENTER);
        b.setFocusable(true);
        b.setMinimumHeight(m.dp(36)); // theme.js .full-start__button: 2.6 em of 1.2 em
        b.setMinimumWidth(m.dp(38));
        b.setBackground(m.ux.glass(m.pill, 0x22ffffff, Theme.edge()));
        b.addView(mark, m.dp(20), m.dp(20));
        LinearLayout.LayoutParams lp = Ui.wrap();
        lp.setMarginStart(m.dp(10));
        b.addView(name, lp);
        b.setPadding(m.dp(9), 0, m.dp(9), 0);
        b.setOnClickListener(action);
        return b;
    }

    // The card's text buttons (Watch, Continue, Story so far) at the round buttons' height and size.
    TextView compact(TextView b) {
        b.setTextSize(14);
        b.setMinHeight(m.dp(36));
        b.setPadding(m.dp(16), 0, m.dp(16), 0);
        return b;
    }

    // theme.js .full-person: a round photo and the name over the role on a 5 % pill; white under focus.
    View person(ImageView photo, String name, String role, int width) {
        LinearLayout pill = new LinearLayout(m);
        pill.setFocusable(true);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(m.dp(7), m.dp(7), m.dp(18), m.dp(7));
        pill.setBackground(m.ux.glass(18 * m.dp, 0x0dffffff, 0x0fffffff));
        int size = m.dp(68);
        if (photo instanceof Posters.Pic pic) pic.shaded = true; // over the backdrop: no dark corners
        pill.addView(photo, size, size);
        LinearLayout text = new LinearLayout(m);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(m.dp(14), 0, 0, 0);
        text.setDuplicateParentStateEnabled(true); // its texts follow the pill's focus through it
        TextView n = m.ux.text(name, 15, Color.WHITE), r = m.ux.text(role, 12, 0x8cffffff);
        n.setTypeface(m.medium);
        for (TextView t : new TextView[] {n, r}) {
            t.setSingleLine();
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setDuplicateParentStateEnabled(true);
        }
        n.setTextColor(new ColorStateList(new int[][] {Main.FOCUSED, {}}, new int[] {0xff111111, Color.WHITE}));
        r.setTextColor(new ColorStateList(new int[][] {Main.FOCUSED, {}}, new int[] {0x99111111, 0x8cffffff}));
        r.setPadding(0, m.dp(3), 0, 0);
        text.addView(n);
        text.addView(r);
        pill.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, -2);
        lp.setMarginEnd(m.dp(12));
        pill.setLayoutParams(lp);
        return pill;
    }

    // "Genre 3": a pill with its counter in a white badge (the reference's chips under In detail).
    View chip(String label, int count, View.OnClickListener action) {
        LinearLayout c = new LinearLayout(m);
        c.setFocusable(true);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setBackground(m.ux.glass(m.pill, 0x14ffffff, 0x14ffffff));
        c.setPadding(m.dp(16), m.dp(8), m.dp(10), m.dp(8));
        TextView t = m.ux.text(label, 15, Color.WHITE);
        t.setTextColor(new ColorStateList(new int[][] {Main.FOCUSED, {}}, new int[] {0xff111111, Color.WHITE}));
        t.setDuplicateParentStateEnabled(true);
        TextView n = m.ux.text(String.valueOf(count), 14, 0xff111111);
        n.setTypeface(m.medium);
        StateListDrawable badge = new StateListDrawable();
        badge.addState(Main.FOCUSED, m.ux.shape(6 * m.dp, 0xff111111, 0));
        badge.addState(new int[0], m.ux.shape(6 * m.dp, Color.WHITE, 0));
        n.setBackground(badge);
        n.setTextColor(new ColorStateList(new int[][] {Main.FOCUSED, {}}, new int[] {Color.WHITE, 0xff111111}));
        n.setDuplicateParentStateEnabled(true);
        n.setPadding(m.dp(8), m.dp(1), m.dp(8), m.dp(1));
        c.addView(t);
        LinearLayout.LayoutParams lp = Ui.wrap();
        lp.setMarginStart(m.dp(10));
        c.addView(n, lp);
        c.setOnClickListener(action);
        LinearLayout.LayoutParams own = Ui.wrap();
        own.setMarginEnd(m.dp(10));
        c.setLayoutParams(own);
        return c;
    }

    // A block's title: theme.js .items-line__title, 20 sp bold after the amber mark. A strip restyles it the same way.
    TextView title(String text) {
        TextView t = m.ux.text(text, Theme.hero() ? 20 : 22, Color.WHITE);
        t.setTypeface(Theme.hero() ? Typeface.DEFAULT_BOLD : m.medium);
        t.setPadding(m.halo, m.dp(18), 0, m.dp(10));
        if (Theme.hero()) {
            t.setShadowLayer(m.dp(4), 0, m.dp(1), 0x99000000);
            GradientDrawable mark = new GradientDrawable();
            mark.setColor(Theme.accent());
            mark.setCornerRadius(m.dp(2));
            mark.setBounds(0, 0, m.dp(4), m.dp(18));
            t.setCompoundDrawablesRelative(mark, null, null, null);
            t.setCompoundDrawablePadding(m.dp(8));
        }
        return t;
    }

    // theme.js .full-descr__text: the text on a dark glass panel, a white ring under focus.
    TextView panel(String text) {
        TextView t = m.ux.text(text, 16, 0xebffffff);
        t.setLineSpacing(0, 1.4f);
        t.setPadding(m.dp(17), m.dp(14), m.dp(17), m.dp(14));
        t.setFocusable(true);
        t.setBackground(ringed(14 * m.dp, 0x9e0a0c12, 0xc70a0c12));
        return t;
    }

    // A panel that shows a white ring (theme.js inset 0.28em) under focus: fill at rest, focusFill with the ring.
    StateListDrawable ringed(float radius, int fill, int focusFill) {
        StateListDrawable states = new StateListDrawable();
        GradientDrawable on = new GradientDrawable();
        on.setColor(focusFill);
        on.setCornerRadius(radius);
        on.setStroke(m.dp(3), Color.WHITE);
        states.addState(Main.FOCUSED, on);
        states.addState(new int[0], m.ux.shape(radius, fill, fill == 0 ? 0 : 0x0fffffff));
        return states;
    }

    // The card's thumbnail: its poster, rounded, a red "TV" tag on a series' corner (the reference's).
    View thumb(ImageView poster, boolean series) {
        FrameLayout f = new FrameLayout(m);
        if (poster instanceof Posters.Pic pic) pic.shaded = true;
        f.addView(poster, -1, -1);
        if (series) {
            TextView tv = m.ux.text("TV", 11, Color.WHITE);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setBackground(m.ux.shape(m.dp(4), 0xffe53935, 0));
            tv.setPadding(m.dp(7), m.dp(2), m.dp(7), m.dp(2));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
            lp.setMargins(m.dp(8), m.dp(8), 0, 0);
            f.addView(tv, lp);
        }
        return f;
    }

    // A small outlined tag (the age rating, the status): theme.js .full-start__pg, 75 % of the rate line's size.
    TextView tag(String text) {
        TextView t = m.ux.text(text, 11, 0xccffffff);
        t.setBackground(m.ux.shape(m.dp(3), 0, 0x66ffffff));
        t.setPadding(m.dp(7), m.dp(1), m.dp(7), m.dp(1));
        return t;
    }

    private static int labelColor(String label) {
        return switch (label.toUpperCase(java.util.Locale.ROOT)) {
            case "TMDB" -> 0xff3ecbf5;
            case "IMDB" -> 0xfff5c518;
            case "KP", "КП" -> 0xffff9a3c;
            case "SHIKI" -> 0xff7fa8ff;
            default -> 0xffb0b0b0;
        };
    }

    // The rate line: "★ 7.7 TMDB" and the other sources, each score in its colour, then the age and status tags.
    LinearLayout rateLine(List<Film.Score> scores, String cert, String status) {
        LinearLayout row = new LinearLayout(m);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int between = m.dp(18);
        for (Film.Score s : scores) {
            LinearLayout one = new LinearLayout(m);
            one.setGravity(Gravity.CENTER_VERTICAL);
            if (row.getChildCount() == 0) {
                TextView star = m.ux.text("★", 15, Theme.accent());
                star.setPadding(0, 0, m.dp(5), 0);
                one.addView(star);
            }
            TextView v = m.ux.text(s.text(), 17, Home.scoreColor(s.score()));
            v.setTypeface(Typeface.DEFAULT_BOLD);
            one.addView(v);
            TextView l = m.ux.text(s.label(), 11, labelColor(s.label()));
            l.setPadding(m.dp(5), m.dp(2), 0, 0);
            one.addView(l);
            LinearLayout.LayoutParams lp = Ui.wrap();
            lp.setMarginEnd(between);
            row.addView(one, lp);
        }
        for (String t : new String[] {cert, status}) {
            if (t.isEmpty()) continue;
            LinearLayout.LayoutParams lp = Ui.wrap();
            lp.setMarginEnd(m.dp(10));
            row.addView(tag(t), lp);
        }
        return row;
    }

    // Under the hero: the backdrop fades out (the page's ground, 80 %) as the blocks come, and a left shade holds the
    // text. A few rects per frame, no bitmap. Light: one flat shade.
    static final class Scrim extends Drawable {
        private final int height;
        private final Paint p = new Paint();
        private Shader down, across;

        Scrim(int height) {
            this.height = height;
        }

        @Override
        protected void onBoundsChange(Rect b) {
            down = new LinearGradient(0, height * 0.42f, 0, height, 0x0007080c, 0xcc07080c, Shader.TileMode.CLAMP);
            across = new LinearGradient(0, 0, b.width() * 0.55f, 0, 0xd907080c, 0x0007080c, Shader.TileMode.CLAMP);
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            if (!Theme.shadows()) {
                p.setShader(null);
                p.setColor(0x9907080c);
                c.drawRect(b, p);
                return;
            }
            p.setShader(across);
            c.drawRect(b.left, b.top, b.right, Math.min(b.bottom, height), p);
            p.setShader(down);
            c.drawRect(b.left, height * 0.42f, b.right, Math.min(b.bottom, height), p);
            p.setShader(null);
            p.setColor(0xcc07080c);
            if (b.bottom > height) c.drawRect(b.left, height, b.right, b.bottom, p);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}

        @Override
        @SuppressWarnings("deprecation") // Drawable's own
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
