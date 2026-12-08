package local.lampanative;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.view.KeyEvent;
import android.view.View;
import java.util.List;

/**
 * The episode ratings grid (Ratings): one View that draws a season a row and an episode a cell, only the rows and columns
 * on the screen, and takes the D-pad itself, so a season of a thousand episodes is as light as one of ten (no view
 * a cell, nothing to recycle). Left and Right stay in their row, Up and Down change season.
 */
final class RatingsView extends View {
    static final int[] FILL = {0, 0x22ffffff, 0xff2e7d32, 0xff21d07a}; // by Ratings.band: the lowest is an outline
    static final int[] INK = {0xffb0b0b0, 0xffffffff, 0xffffffff, 0xff111111};
    private static final int LABEL = 100, CELL = 42, GAP = 4, HIGH = 36, ROW = 42, HEAD = 24, RING = 6; // dp
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Rect bounds = new Rect();
    private final float dp;
    private final Typeface medium;
    private final int under;
    private final Runnable moved;
    private List<Ratings.Row> rows = List.of();
    int[] steps = Ratings.FIXED; // the bands' (Ratings.steps)
    int row, firstRow;
    private int col, firstCol, longest;

    // under: the pixels it leaves to what is under it; moved: another cell has the focus (or the grid has it again)
    RatingsView(Context context, Typeface medium, int under, Runnable moved) {
        super(context);
        dp = context.getResources().getDisplayMetrics().density;
        this.medium = medium;
        this.under = under;
        this.moved = moved;
        setFocusable(true);
        if (Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false); // it draws its own
    }

    void set(List<Ratings.Row> rows) {
        this.rows = rows;
        longest = 0;
        for (Ratings.Row r : rows) longest = Math.max(longest, r.score().length);
        requestLayout();
        invalidate();
    }

    // The focused cell: {season, episode}, null when there is no grid yet.
    int[] cell() {
        return rows.isEmpty() ? null : new int[] {rows.get(row).season(), col + 1};
    }

    int score() {
        return rows.get(row).score()[col];
    }

    private int columns() {
        return Math.max(1, (int) ((getWidth() - (LABEL + RING - GAP) * dp) / ((CELL + GAP) * dp)));
    }

    int lines() {
        return Math.max(1, (int) ((getHeight() - HEAD * dp) / (ROW * dp)));
    }

    // As high as its rows (the foot right under them), at most what the foot leaves.
    @Override
    protected void onMeasure(int width, int height) {
        int want = (int) Math.ceil((HEAD + ROW * Math.max(1, rows.size())) * dp);
        setMeasuredDimension(MeasureSpec.getSize(width), Math.max(0, Math.min(want, MeasureSpec.getSize(height) - under)));
    }

    @Override
    protected void onFocusChanged(boolean gained, int direction, Rect previous) {
        super.onFocusChanged(gained, direction, previous);
        invalidate();
        if (gained) moved.run();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        int dr = keyCode == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : keyCode == KeyEvent.KEYCODE_DPAD_UP ? -1 : 0;
        int dc = keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 0;
        if (dr == 0 && dc == 0) return super.onKeyDown(keyCode, event);
        if (rows.isEmpty()) return true;
        int[] to = Ratings.move(rows, row, col, dr, dc * Ratings.step(event.getRepeatCount()));
        if (to[0] != row || to[1] != col) {
            row = to[0];
            col = to[1];
            window();
            invalidate();
            moved.run();
        }
        return true; // an end stops
    }

    private void window() {
        firstRow = Ratings.first(rows.size(), lines(), row, firstRow);
        firstCol = Ratings.first(longest, columns(), col, firstCol);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        window();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (rows.isEmpty()) return;
        float pitch = (CELL + GAP) * dp, high = HIGH * dp, label = LABEL * dp;
        int cols = columns(), lines = lines();
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(13 * dp);
        paint.setColor(0xff9a9a9a);
        paint.setTextAlign(Paint.Align.LEFT);
        float base = baseline((HEAD - RING) * dp);
        c.drawText("Episode", 0, base, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < cols && firstCol + i < longest; i++) {
            c.drawText(String.valueOf(firstCol + i + 1), label + i * pitch + CELL * dp / 2, base, paint);
        }
        paint.setTextSize(17 * dp);
        float seasonBase = baseline(high);
        paint.setTextSize(15 * dp);
        float cellBase = baseline(high);
        for (int r = 0; r < lines && firstRow + r < rows.size(); r++) {
            Ratings.Row line = rows.get(firstRow + r);
            float y = (HEAD + r * ROW) * dp;
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTextSize(17 * dp);
            paint.setColor(0xffffffff);
            c.drawText("Season " + line.season(), 0, y + seasonBase, paint);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(15 * dp);
            for (int i = 0; i < cols && firstCol + i < line.score().length; i++) {
                cell(c, label + i * pitch, y, y + cellBase, line.score()[firstCol + i], hasFocus() && firstRow + r == row && firstCol + i == col);
            }
        }
    }

    // Where a text of the paint's size stands in the middle of that height.
    private float baseline(float high) {
        paint.getTextBounds("0", 0, 1, bounds);
        return (high + bounds.height()) / 2;
    }

    private void cell(Canvas c, float x, float y, float base, int score, boolean focused) {
        int band = Ratings.band(score, steps);
        float high = HIGH * dp, wide = CELL * dp, radius = 8 * dp;
        box.set(x, y, x + wide, y + high);
        if (focused || band > 0) {
            paint.setColor(focused ? 0xffffffff : FILL[band]);
            c.drawRoundRect(box, radius, radius, paint);
        } else { // the lowest, and unrated: an outline
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp);
            paint.setColor(0x26ffffff);
            box.inset(dp / 2, dp / 2);
            c.drawRoundRect(box, radius, radius, paint);
        }
        if (focused) { // a ring 3 dp wide, 3 dp out
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3 * dp);
            box.inset(-4.5f * dp, -4.5f * dp);
            c.drawRoundRect(box, radius + 4.5f * dp, radius + 4.5f * dp, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(focused ? medium : Typeface.DEFAULT);
        paint.setColor(focused ? 0xff111111 : INK[band]);
        c.drawText(Ratings.text(score), x + wide / 2, base, paint);
    }
}
