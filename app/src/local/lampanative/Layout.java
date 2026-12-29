package local.lampanative;

/** Scroll and visibility math for the rows. No android.* here, so it is tested on the Mac (LayoutTest). */
final class Layout {
    private Layout() {}

    // Lampa sizes its page by the screen's width, whatever the box's density (app.min.js size(): body font-size =
    // innerWidth / 84.17 × interface_size: small 0.9, normal 1, bigger 1.05). Here: the stick's 2.0 at 1920 px, scaled
    // by the long side, so a box that calls itself 1.0 or 1.5 at 1080p draws what the stick draws.
    static float density(int w, int h, String size) {
        float fs = switch (size) {
            case "small" -> 0.9f;
            case "bigger" -> 1.05f;
            default -> 1f;
        };
        return Math.max(w, h) / 960f * fs;
    }

    // Pictures dropped without a recycle wait for a GC: how long from now (ms), the last one `since` ms ago. Always 1.5 s
    // after the last drop (never during a scroll: each drop moves it), and 5 s after the previous collect (GPU drawing).
    static long collectDelay(boolean soft, long now, long collectedAt) {
        return soft ? 1000 : Math.max(1500, collectedAt + 5_000 - now);
    }

    // Where a row scrolls to show the card [left, right): only when it is cut off, and then to a card edge, so no
    // card shows cut in half (Lampa does the same).
    static int alignedScroll(int scrollX, int width, int left, int right, int stride) {
        if (left < scrollX) return left / stride * stride;
        if (right > scrollX + width) return (right - width + stride - 1) / stride * stride;
        return scrollX;
    }

    // Whether a poster at screen position (x, y) is near enough the viewport to hold its bitmap: a quarter screen
    // sideways (the next cards) and up, half a screen down. A row is ~650 px: one DOWN brings in the row that was
    // two below (from ~1390 px), one UP the row above (LayoutTest). Each poster held costs ~270 KB of pixels, and
    // its GPU texture once drawn, until the bitmap is collected. A view not laid out yet (w == 0) is not near.
    static boolean near(int x, int y, int w, int h, int screenW, int screenH) {
        return w > 0 && x > -screenW / 4 - w && x < screenW * 5 / 4 && y > -screenH / 4 - h && y < screenH * 3 / 2;
    }

    // Whether a card [left, right) of a row scrolled to scrollX is within `margin` of the row's viewport: the others are
    // not drawn (Hero.cull). Focus only ever moves to a card inside the margin, which holds a few presses of scroll.
    static boolean inReach(int left, int right, int scrollX, int viewW, int margin) {
        return right > scrollX - margin && left < scrollX + viewW + margin;
    }

    // Whether a Home row `row` is drawn when the focus is in row `focused`: the viewport shows ~2, one DOWN or UP needs
    // the next to be there (an INVISIBLE view takes no focus).
    static boolean rowDrawn(int row, int focused) {
        return Math.abs(row - focused) <= 2;
    }

    // Whether any of it is on the screen: what a film page leaves loaded on Home underneath.
    static boolean onScreen(int x, int y, int w, int h, int screenW, int screenH) {
        return w > 0 && x > -w && x < screenW && y > -h && y < screenH;
    }

    // Where Home's rows start under the billboard on a TV screen (~49% of height, leaving room for 2-line captions);
    // higher when a row (below: its title, poster and captions) needs more, so bigger cards (Cards in a row) still fit.
    static int rowsTop(int screenH, int below) {
        return Math.min(Math.round(screenH * 0.49f), screenH - below);
    }

    // Settings → Cards in a row: a poster's width for n across a row from `left`, each with its gap.
    static int cardW(int screenW, int left, int gap, int n) {
        return (screenW - left) / n - gap;
    }

    // How many posters a grid's line holds between the page's margins (the last one needs no gap after it), at least 5.
    static int perRow(int avail, int cardW, int gap) {
        return Math.max(5, (avail + gap) / (cardW + gap));
    }

    // The gap that puts a full line's last poster at the right margin: the room n posters leave, shared between them.
    static int gridGap(int avail, int cardW, int n) {
        return Math.max(0, (avail - n * cardW) / (n - 1));
    }

    // Cards a row is built with: the ones a screen shows from its left edge, the one cut at the right included.
    static int across(int screenW, int stride) {
        return screenW / stride + 1;
    }

    // inSampleSize for a picture (pw × ph) shown w × h: the largest power of two that leaves it as large as the view, never smaller.
    // 1 when the view isn't laid out (0 × 0) or the picture has no size.
    static int sample(int pw, int ph, int w, int h) {
        int s = 1;
        if (w <= 0 || h <= 0) return s;
        while (pw / (s * 2) >= w && ph / (s * 2) >= h) s *= 2;
        return s;
    }

    // A picture (pw × ph) made the size it is shown (w × h), cropped like CENTER_CROP: {scale, dx, dy}.
    static float[] crop(int pw, int ph, int w, int h) {
        float scale = Math.max((float) w / pw, (float) h / ph);
        return new float[] {scale, (w - pw * scale) / 2, (h - ph * scale) / 2};
    }
}
