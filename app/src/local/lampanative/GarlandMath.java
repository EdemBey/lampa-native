package local.lampanative;

/**
 * The garland's numbers, ported from the owner's plugin garland.js (its canvas renderer: line refs in comments). No
 * android.* here, so they are tested on the Mac (GarlandMathTest). Lengths are dp: the plugin's CSS px, which is what its
 * reference screenshots show (a 960 px wide viewport at 2x).
 */
final class GarlandMath {
    private GarlandMath() {}

    static final int TICK_MS = 650; // garland.js:574, its poll; the bulbs are sampled at it instead of 30 times a second
    // garland.js:627
    static final int[] COLORS = {0xffff3b30, 0xffffcc00, 0xff34c759, 0xff0a84ff, 0xffbf5af2, 0xffff9f0a, 0xff64d2ff};

    /** The three settings (garland.js:20-22): mode 0 auto, 1 canvas, 2 dom; quality 0 auto, 1 low, 2 medium, 3 high. */
    record Config(boolean on, int mode, int quality) {}

    /** Everything a width needs: the wire's rows and the bulbs' size, all dp. */
    record Look(int count, float wireY, float sagAmp, float hang, float size, float offset, float glow) {
        float t(int i) {
            return count <= 1 ? 0 : i / (float) (count - 1);
        }

        float wireAt(int i) { // garland.js:530
            return wireY + (float) Math.sin(t(i) * Math.PI) * sagAmp;
        }

        float bulbY(int i) { // garland.js:856
            return wireAt(i) + hang + offset;
        }

        float socketTop(int i) { // garland.js:865
            return bulbY(i) - size * 2.15f;
        }

        // The sprite is 3.2 sizes square (garland.js:702), centred on the bulb.
        int sprite(float density) {
            return (int) Math.ceil(size * 3.2f * density);
        }

        // The band the garland needs: the lowest sprite's bottom edge.
        int band(float density) {
            return (int) Math.ceil(bulbY(count / 2) * density + sprite(density) / 2f) + 1;
        }
    }

    // garland.js:76-89, 83: the store holds true/'true', 0/1 or '1' by who wrote it.
    static boolean flag(Object v, boolean def) {
        if (v instanceof Boolean b) return b;
        if (v == null) return def;
        String s = v.toString();
        if (s.equals("true")) return true;
        if (s.equals("false")) return false;
        return num(v, def ? 1 : 0) != 0;
    }

    static int num(Object v, int def) {
        if (v instanceof Number n) return n.intValue();
        if (v == null) return def;
        try {
            return (int) Double.parseDouble(v.toString().trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    static Config config(Object on, Object mode, Object quality) {
        int m = num(mode, 0), q = num(quality, 0);
        return new Config(flag(on, true), m < 0 || m > 2 ? 0 : m, q < 0 || q > 3 ? 0 : q);
    }

    // garland.js:402-414, 192-200: this is a TV app, so Auto and Canvas are the plugin's TV branch of the canvas renderer
    // (the one the screenshots show: wire at 36, quality Low); DOM is its desktop one (wire at 72, Medium).
    static Look look(Config c, float widthDp) {
        float w = Math.max(320, widthDp);
        boolean dom = c.mode() == 2;
        int q = c.quality() != 0 ? c.quality() : dom ? 2 : 1;
        int[] div = dom ? new int[] {92, 72, 58} : new int[] {100, 92, 72}; // garland.js:744 and 748 (DOM: 512 and 513)
        int[] max = dom ? new int[] {34, 48, 70} : new int[] {28, 32, 44};
        int count = Math.max(16, Math.min(max[q - 1], (int) (w / div[q - 1])));
        if (dom) { // garland.js:458-466, 523-525: a 14 x 18 bulb hung 6 under the wire, its glow a box-shadow
            return new Look(count, 72, 10, 6, 7.8f, 9, new float[] {0, 0.75f, 1}[q - 1]);
        }
        float size = q == 3 ? 8 : 7; // garland.js:787-788
        float step = q == 1 ? 3 : 4; // garland.js:784-785
        return new Look(count, 36, step, step, size, size * 1.9f, new float[] {0.35f, 0.75f, 1}[q - 1]);
    }

    // garland.js:643-644
    static long period(int i) {
        return 2600 + (i % 7) * 220L;
    }

    static long delay(int i) {
        return (i % 9) * 140L;
    }

    static float phase(long now, int i) {
        return (now + delay(i)) % period(i) / (float) period(i);
    }

    // garland.js:667-685, the blink's two curves: alpha of the bulb and glow's strength (glow shows above 0.05).
    static float alpha(float p) {
        if (p >= 0.01f && p <= 0.04f) return 0.08f;
        if (p > 0.04f && p < 0.10f) return lerp(0.08f, 0.95f, (p - 0.04f) / 0.06f);
        if (p > 0.38f && p < 0.45f) return lerp(0.95f, 0.45f, (p - 0.38f) / 0.07f);
        if (p >= 0.45f && p < 0.60f) return lerp(0.45f, 0.85f, (p - 0.45f) / 0.15f);
        return 0.95f;
    }

    static float glow(float p) {
        if (p >= 0.01f && p <= 0.04f) return 0;
        if (p > 0.04f && p < 0.10f) return (p - 0.04f) / 0.06f;
        if (p > 0.38f && p < 0.45f) return lerp(1, 0.15f, (p - 0.38f) / 0.07f);
        if (p >= 0.45f && p < 0.60f) return lerp(0.15f, 0.85f, (p - 0.45f) / 0.15f);
        return 1;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    // Whether the message loop runs: nothing posts while the garland is off or nobody sees the window (garland.js:910, 915
    // stop drawing for a hidden page; here the loop stops too, so an idle app stays idle).
    static boolean ticks(boolean on, boolean attached, boolean shown, boolean focused, boolean screenOn) {
        return on && attached && shown && focused && screenOn;
    }
}
