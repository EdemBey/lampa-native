package local.lampanative;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import java.util.HashMap;
import java.util.Map;

/**
 * The app's one look: the palette, the corner radii and what a preset keeps. Shapes and screens ask here instead of
 * spelling a hex, so a preset changes the whole app in one place.
 *
 * full (the default) draws everything; medium is full without Home's billboard and backdrop. light is the same palette with nothing painted twice: no 1 dp edge on a
 * filled shape, no shadows, no gradients, no billboard, which is the cheapest frame on the stick.
 */
final class Theme {
    private Theme() {}

    private static final String KEY = "files/theme"; // settings: the preset kept on the stick

    // The preset the views are built with (load, set): chrome is everything but light; billboard is full only.
    static String preset = ThemePreset.FULL;
    static boolean full = true;

    // The palette: a near-black ground, an amber mark, white and gray text, the panel a sheet sits on.
    static int bg() { return 0xff07080c; }
    static int accent() { return 0xffffb020; }
    static int text() { return 0xffffffff; }
    static int muted() { return 0xff9a9a9a; }
    static int panel() { return 0xff2a2d30; }
    static int edge() { return 0x26ffffff; } // a panel's or a button's 1 dp edge

    // Corner radii in dp: a picture on a card, a badge, a list row, a sheet.
    static final float CARD = 11, CHIP = 6, ROW = 14, PANEL = 24;

    // A card's shadow, in dp of elevation (the theme's .card__view box-shadow, as close as the platform gets).
    static final float SHADOW = 7;

    // What full and medium draw: a shadow under a card, the head bar, the side menu (hero(): the name is older than medium).
    static boolean shadows() { return full; }
    static boolean hero() { return full; }
    // What only full draws: Home's billboard over the rows, and the backdrop behind them.
    static boolean billboard() { return ThemePreset.billboard(preset); }

    // The preset on the stick; when it isn't set, light on Android 6 to 8, else full.
    static void load(Context c) {
        apply(prefs(c).getString(KEY, ThemePreset.unset(android.os.Build.VERSION.SDK_INT)));
    }

    private static void apply(String stored) {
        preset = ThemePreset.of(stored);
        full = ThemePreset.chrome(preset);
    }

    // Saved now, not later: the switch restarts the app (Settings), as Drawing's and Country's do.
    static void set(Context c, String preset) {
        apply(preset);
        //noinspection ApplySharedPref: on disk now, this process ends below
        prefs(c).edit().putString(KEY, Theme.preset).commit();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    // A rounded shape: fill, corners, and a 1 dp edge when edge isn't 0. Light drops the edge of a filled shape (it is
    // decoration); a shape with no fill is nothing but its edge (a badge's outline) and keeps it.
    static final class Skin extends GradientDrawable {
        private Skin() {}

        static Skin of(float dp, float radius, int fill, int edge) {
            Skin s = new Skin();
            s.setCornerRadius(radius);
            s.setColor(fill);
            if (edge != 0 && (full || fill == 0)) s.setStroke(Math.max(1, (int) dp), edge);
            return s;
        }
    }

    // A card's shadow, baked once per size into a bitmap and drawn as the picture's background: software drawing paints no
    // elevation shadow, and a blur on every frame is out (theme.js bakes the same sprite). inset: the room between the
    // view's edge and the picture's; the picture covers the sprite's middle.
    static Drawable shadow(float radius, int inset, int focusAlpha) {
        return new Shadow(radius, inset, focusAlpha);
    }

    static final class Shadow extends Drawable {
        private static final Map<String, Bitmap> BAKED = new HashMap<>();
        private final float radius;
        private final int inset;
        private final int focusAlpha; // 0: at rest
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);

        Shadow(float radius, int inset, int focusAlpha) {
            this.radius = radius;
            this.inset = inset;
            this.focusAlpha = focusAlpha;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            String key = b.width() + "x" + b.height() + (focusAlpha > 0 ? "f" : "r");
            if (!BAKED.containsKey(key)) BAKED.put(key, bake(b.width(), b.height()));
            Bitmap sprite = BAKED.get(key);
            if (sprite != null) c.drawBitmap(sprite, null, b, paint);
        }

        private Bitmap bake(int w, int h) {
            if (w <= 0 || h <= 0) return null;
            try {
                Bitmap sprite = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(sprite);
                boolean focus = focusAlpha > 0;
                float pad = Math.max(1, inset * 0.9f), dy = pad * (focus ? 0.5f : 0.3f);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(focusAlpha == 0 ? 0x99000000 : focusAlpha << 24);
                p.setMaskFilter(new BlurMaskFilter(pad, BlurMaskFilter.Blur.NORMAL));
                c.drawRoundRect(inset, inset + dy, w - inset, h - inset + dy, radius, radius, p);
                p.setMaskFilter(null);
                p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR)); // the picture covers this
                c.drawRoundRect(inset, inset, w - inset, h - inset, radius, radius, p);
                return sprite;
            } catch (OutOfMemoryError e) {
                return null; // no shadow, the card still draws
            }
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            paint.setColorFilter(filter);
        }

        @Override
        @SuppressWarnings("deprecation") // Drawable's own: nothing draws through it
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
