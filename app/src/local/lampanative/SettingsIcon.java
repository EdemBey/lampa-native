package local.lampanative;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.util.StateSet;

/** Settings' folder icons: line drawings in code, light at rest and dark under the focused row's white (Hero's icon style). */
final class SettingsIcon extends Drawable {
    static final int INTERFACE = 0, PLAYER = 1, SOURCES = 2, ACCOUNT = 3, OTHER = 4;
    private final int kind;
    private final float dp;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    SettingsIcon(int kind, float dp) {
        this.kind = kind;
        this.dp = dp;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(dp * 1.6f);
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
    public void draw(Canvas c) {
        Rect b = getBounds();
        float l = b.left, t = b.top, w = b.width(), h = b.height(), cx = l + w / 2, cy = t + h / 2, r = dp * 2.5f;
        p.setColor(StateSet.stateSetMatches(Main.FOCUSED, getState()) ? 0xff111111 : 0xe6ffffff);
        switch (kind) {
            case INTERFACE -> { // a tall panel beside two stacked ones
                c.drawRoundRect(l + w * .1f, t + h * .1f, l + w * .46f, t + h * .55f, r, r, p);
                c.drawRoundRect(l + w * .1f, t + h * .66f, l + w * .46f, t + h * .9f, r, r, p);
                c.drawRoundRect(l + w * .56f, t + h * .1f, l + w * .9f, t + h * .9f, r, r, p);
            }
            case PLAYER -> { // a circle round a play triangle
                c.drawCircle(cx, cy, w * .4f, p);
                c.drawLine(cx - w * .08f, cy - h * .16f, cx - w * .08f, cy + h * .16f, p);
                c.drawLine(cx - w * .08f, cy - h * .16f, cx + w * .18f, cy, p);
                c.drawLine(cx - w * .08f, cy + h * .16f, cx + w * .18f, cy, p);
            }
            case SOURCES -> { // a server: two boxes with a dot each
                c.drawRoundRect(l + w * .1f, t + h * .12f, l + w * .9f, t + h * .44f, r, r, p);
                c.drawRoundRect(l + w * .1f, t + h * .56f, l + w * .9f, t + h * .88f, r, r, p);
                c.drawPoint(l + w * .28f, t + h * .28f, p);
                c.drawPoint(l + w * .28f, t + h * .72f, p);
            }
            case ACCOUNT -> { // a card with a head and shoulders
                c.drawRoundRect(l + w * .1f, t + h * .1f, l + w * .9f, t + h * .9f, r, r, p);
                c.drawCircle(cx, t + h * .38f, w * .12f, p);
                c.drawLine(l + w * .28f, t + h * .72f, l + w * .72f, t + h * .72f, p);
            }
            default -> { // a card with three dots
                c.drawRoundRect(l + w * .1f, t + h * .2f, l + w * .9f, t + h * .8f, r, r, p);
                for (int i = -1; i <= 1; i++) c.drawPoint(cx + i * w * .2f, cy, p);
            }
        }
    }

    @Override public int getIntrinsicWidth() { return (int) (dp * 23); }
    @Override public int getIntrinsicHeight() { return (int) (dp * 23); }
    @Override public void setAlpha(int a) {}
    @Override public void setColorFilter(android.graphics.ColorFilter cf) {}

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
}
