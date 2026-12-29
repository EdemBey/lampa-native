package local.lampanative;

class LayoutTest {
    // The stick: 1920×1080, cards 300 px wide with a 32 px gap, rows 1840 px wide (80 px left padding).
    static final int STRIDE = 332, CARD = 300, ROW = 1840, SW = 1920, SH = 1080;

    static int scrollFor(int scrollX, int index) {
        int left = index * STRIDE;
        return Layout.alignedScroll(scrollX, ROW, left, left + CARD, STRIDE);
    }

    // Settings → Cards in a row: n posters across the row (80 px in, a 22 px gap); the billboard gives up height to
    // a row that needs more than the screen's lower half (7 a row: 360 px posters, 600 px with title and captions)
    void testCardsInARow() {
        assert Layout.cardW(SW, 80, 22, 8) == 208 && Layout.cardW(SW, 80, 22, 7) == 240;
        assert Layout.rowsTop(SH, 450) == 529 : "the usual row: the usual place";
        assert Layout.rowsTop(SH, 360 + 240) == 480 : "a taller row starts higher";
    }

    void testVisibleCardDoesNotScroll() {
        assert scrollFor(0, 0) == 0;
        assert scrollFor(0, 4) == 0 : scrollFor(0, 4); // card 4 ends at 1628 < 1840
    }

    void testRevealingCardOnTheRightScrollsByWholeCards() {
        assert scrollFor(0, 5) == STRIDE : scrollFor(0, 5); // card 5 ends at 1960: one card is enough
        assert scrollFor(0, 9) == 5 * STRIDE : scrollFor(0, 9);
    }

    void testRevealingCardOnTheLeftPutsItFirst() {
        assert scrollFor(3 * STRIDE, 1) == STRIDE : scrollFor(3 * STRIDE, 1);
    }

    // The bug this replaced: Android's own scroll stopped mid-card and cut the first card in half.
    void testScrollAlwaysLandsOnACardEdge() {
        for (int from = 0; from <= 10 * STRIDE; from += STRIDE) {
            for (int i = 0; i < 20; i++) assert scrollFor(from, i) % STRIDE == 0 : "from " + from + " to card " + i;
        }
    }

    void testPosterNearTheScreenIsLoaded() {
        assert Layout.near(100, 100, CARD, 450, SW, SH);       // on screen
        assert Layout.near(SW + 400, 100, CARD, 450, SW, SH);  // next card off the right edge
        assert Layout.near(100, SH + 200, CARD, 450, SW, SH);  // next row below
        assert Layout.near(-CARD - 400, 100, CARD, 450, SW, SH); // just scrolled off the left
    }

    // Hero.cull: the cards a press can reach stay drawn, the far ones and far rows not.
    void testCullKeepsWhatFocusCanReach() {
        assert Layout.inReach(0, CARD, 0, SW, 3 * CARD);
        assert Layout.inReach(SW + 2 * CARD, SW + 3 * CARD, 0, SW, 3 * CARD) : "the cards just beyond the edge";
        assert !Layout.inReach(SW + 4 * CARD, SW + 5 * CARD, 0, SW, 3 * CARD);
        assert !Layout.inReach(0, CARD, 10 * CARD, SW, 3 * CARD) : "scrolled well past";
        assert Layout.rowDrawn(4, 2) && Layout.rowDrawn(0, 2) && !Layout.rowDrawn(5, 2) && !Layout.rowDrawn(0, 3);
    }

    // A Home row is ~650 px (title, poster, name, year). One DOWN brings on screen the row that was two below: its
    // poster starts at 2 rows + the title (~1390 px), so it must be loaded already, or it shows gray and pops in
    // (the "blinking" moving down). One UP brings the row above to the top: its poster at ~-560 px.
    void testTheRowsOneMovesIntoAreLoadedAlready() {
        assert Layout.near(100, 2 * 650 + 92, CARD, 450, SW, SH);
        assert Layout.near(100, -650 + 92, CARD, 450, SW, SH);
        assert !Layout.near(100, 3 * 650 + 92, CARD, 450, SW, SH) : "no further than needed";
    }

    // What a film page leaves loaded underneath: only the posters actually on the screen, so Back shows them at once.
    void testCollectWaitsOutTheScrollAndTheLastCollect() {
        assert Layout.collectDelay(false, 100_000, 0) == 1500;
        assert Layout.collectDelay(false, 100_000, 98_000) == 3000; // a collect 2 s ago: 5 s between two
        assert Layout.collectDelay(true, 100_000, 99_900) == 1000;
    }

    void testOnScreen() {
        assert Layout.onScreen(100, 100, CARD, 450, SW, SH);
        assert Layout.onScreen(SW - 10, SH - 10, CARD, 450, SW, SH) : "partly on screen counts";
        assert !Layout.onScreen(SW + 1, 100, CARD, 450, SW, SH) && !Layout.onScreen(100, SH, CARD, 450, SW, SH);
        assert !Layout.onScreen(-CARD, 100, CARD, 450, SW, SH) && !Layout.onScreen(0, 0, 0, 0, SW, SH);
    }

    void testPosterFarFromTheScreenIsDropped() {
        assert !Layout.near(SW * 2, 100, CARD, 450, SW, SH);
        assert !Layout.near(100, SH * 2, CARD, 450, SW, SH);
        assert !Layout.near(-SW, 100, CARD, 450, SW, SH);
        assert !Layout.near(100, -SH, CARD, 450, SW, SH);
    }

    void testViewNotLaidOutIsNotNear() {
        assert !Layout.near(0, 0, 0, 0, SW, SH);
    }

    // Software drawing: a picture made the size it is shown, cropped like CENTER_CROP: {scale, dx, dy}.
    void testCrop() {
        float[] backdrop = Layout.crop(1280, 720, 1920, 1080);
        assert backdrop[0] == 1.5f && backdrop[1] == 0 && backdrop[2] == 0 : "same shape: scaled only";
        float[] photo = Layout.crop(185, 278, 200, 300); // the cast's w185 into its 200×300 tile
        assert photo[0] == 200f / 185 : "a touch narrower than its tile: the width decides";
        assert Math.abs(photo[1]) < 1e-4 && Math.abs(photo[2] - (300 - 278 * photo[0]) / 2) < 1e-4 : "top and bottom cut";
        float[] wide = Layout.crop(400, 100, 200, 200);
        assert wide[0] == 2 && wide[1] == -300 && wide[2] == 0;
    }

    // Billboard Home (theme.js bbSize on 1920x1080 TV): rows start at 49% height, 8 full 200 px cards + 9th peeking.
    void testBillboardHomeRowsAndCardCount() {
        int top = Layout.rowsTop(SH, 300 + 240); // a 300 px poster, its title and captions
        assert top == 529 : top; // Math.round(1080 * 0.49f)
        int card = 200, gap = 22, stride = card + gap, rowW = SW - 48; // 24 dp left indent at density 2
        assert Layout.alignedScroll(0, rowW, 7 * stride, 7 * stride + card, stride) == 0 : "8 full cards fit";
        assert Layout.alignedScroll(0, rowW, 8 * stride, 8 * stride + card, stride) == stride : "9th peeks at the edge";
        assert Layout.near(48, top + 490 + 68, card, 300, SW, SH) : "next row below billboard is preloaded";
    }

    // A grid's line runs from margin to margin: no wider hole on the right than on the left (the owner's screenshot, 2026-12-29).
    void testGridFillsTheLine() {
        int avail = SW - 96; // 24 dp either side at density 2
        for (int[] c : new int[][] {{200, 22}, {346, 22}, {284, 22}, {162, 22}, {300, 32}}) { // Auto, 5, 6 and 10 a row, the light look
            int n = Layout.perRow(avail, c[0], c[1]), gap = Layout.gridGap(avail, c[0], n), left = avail - n * c[0] - (n - 1) * gap;
            assert left >= 0 && left < n && gap >= c[1] : n + " " + gap + " " + left;
        }
        assert Layout.perRow(avail, 200, 22) == 8 && Layout.gridGap(avail, 200, 8) == 32;
        assert Layout.gridGap(avail, 400, 5) == 0; // cards too wide for five: no overlap
    }

    // A film page's rows start with every poster the screen shows, the cut one too: nothing appears only under focus.
    void testAcrossCoversTheScreen() {
        assert Layout.across(SW, 222) == 9 : Layout.across(SW, 222); // 48 + 8 x 222 = 1824: the ninth is in sight
        assert Layout.across(SW, 184) == 11 && Layout.across(SW, 332) == 6;
    }

    // Lampa sizes its page by the screen's width (app.min.js size(): innerWidth / 84.17 × interface_size), not by Android's density
    void testDensityFollowsTheScreensWidth() {
        assert Layout.density(1920, 1080, "normal") == 2f; // the stick: as Android's own 2.0
        assert Layout.density(1280, 720, "normal") == 1920f / 1440; // a 720p box: the same picture, smaller
        assert Layout.density(1080, 1920, "normal") == 2f; // portrait: the long side
        assert Layout.density(1920, 1080, "small") == 2f * 0.9f;
        assert Layout.density(1920, 1080, "bigger") == 2f * 1.05f;
        assert Layout.density(1920, 1080, "junk") == 2f;
    }

    // A picture of another host is decoded at the smallest power of two that is still as large as the view: never smaller than it is shown.
    void testSampleKeepsThePictureAsLargeAsTheView() {
        assert Layout.sample(1280, 720, 380, 214) == 2; // Trakt's fanart on a collection tile: 640 x 360, not 1280 x 720
        assert Layout.sample(1280, 720, 320, 180) == 4 && Layout.sample(1280, 720, 321, 180) == 2;
        assert Layout.sample(1280, 720, 1280, 720) == 1 && Layout.sample(300, 450, 400, 600) == 1;
        assert Layout.sample(1280, 720, 0, 0) == 1 && Layout.sample(0, 0, 200, 100) == 1; // not laid out, not a picture: as it is
        assert Layout.sample(4000, 3000, 200, 100) == 16 : Layout.sample(4000, 3000, 200, 100); // 250 x 188 is the last that holds 200 x 100; the cap is 16
    }
}
