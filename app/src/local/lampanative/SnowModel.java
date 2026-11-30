package local.lampanative;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The snow's numbers and rules, from the owner's plugin/snow.js (line numbers below are its): how many flakes, their
 * sizes and speeds, how a flake settles on a card's top edge, how a pile's grains are made, how a shaken-off cap
 * falls, and when the snow runs. No android.* here: SnowModelTest runs it on the Mac. Flakes live in primitive
 * arrays; nothing is allocated per frame.
 */
final class SnowModel {
    private SnowModel() {}

    // The plugin's keys (11-21), kept as they are: one set of names for the owner's Lampa and this app.
    static final String ENABLED = "snowfx_enabled", DENSITY = "snowfx_density", SETTLE = "snowfx_settle",
        SIZE = "snowfx_flake_size", SETTLE_SPEED = "snowfx_settle_speed", PILE_SIZE = "snowfx_pile_size",
        FALL_SPEED = "snowfx_fall_speed", STYLE = "snowfx_flake_style", IN_CARD = "snowfx_in_card",
        FAST_LITE = "snowfx_fast_lite";

    // Where the values come from (SharedPreferences, or a map in the tests).
    interface Prefs {
        boolean flag(String key, boolean def);

        int number(String key, int def);
    }

    // What the settings say, clamped as computeConfig (357-433) does. defaultOn: the plugin is on by default; the app
    // keeps that only in the full (reference-look) preset.
    record Config(boolean enabled, boolean inCard, boolean fastLite, int density, int style, int size, int fall,
                  boolean settle, int settleSpeed, int pile) {
        static Config of(Prefs p, boolean defaultOn) {
            return new Config(p.flag(ENABLED, defaultOn), p.flag(IN_CARD, true), p.flag(FAST_LITE, true),
                clamp(p.number(DENSITY, 0), 0, 3), clamp(p.number(STYLE, 0), 0, 3), clamp(p.number(SIZE, 0), 0, 4),
                clamp(p.number(FALL_SPEED, 0), 0, 3), p.flag(SETTLE, true), clamp(p.number(SETTLE_SPEED, 0), 0, 3),
                p.number(PILE_SIZE, 3) < 1 || p.number(PILE_SIZE, 3) > 4 ? 3 : p.number(PILE_SIZE, 3));
        }

        int flakes() { return FLAKES[density]; }

        float sizeMult() { return SIZE_MULT[size]; }

        float fallMult() { return FALL_MULT[fall]; }

        float settleIntensity() { return SETTLE_INTENSITY[settleSpeed]; }

        float pileMult() { return PILE_MULT[pile]; }
    }

    static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    // getTargetByDensity, the 'android' branch (287-292): auto, low, medium, high. A TV box says Android in its UA.
    static final int[] FLAKES = {200, 120, 180, 240};
    // getSizeMult (320-324), getFallSpeedMult (351-354), getSettleIntensity (332-336); index 0 is auto.
    static final float[] SIZE_MULT = {1.00f, 0.75f, 1.00f, 1.30f, 1.60f};
    static final float[] FALL_MULT = {1.00f, 0.75f, 1.00f, 1.35f};
    static final float[] SETTLE_INTENSITY = {1.00f, 0.40f, 1.00f, 1.60f};
    // The grain size setting (2207): index 1..4 small, medium, large, huge.
    static final float[] PILE_MULT = {1, 1, 1.5f, 2, 2.6f};
    static final int FPS = 24; // a TV (382): the plugin steps the fall at 24 frames a second
    static final float STEP_MS = 1000f / FPS;
    static final int PILE_H = 46, PILE_MAX = 400; // 834: a cap's canvas height (CSS px at ui 1), most grains of one
    static final int STRIP_H = 12; // 458: the bottom strip where flakes pile up on the screen's edge
    static final float DOT_K = 6.2f / 8; // the dot sprite (535): a circle of radius 6.2 in 16 px

    // A tiny generator: no allocation, the same numbers for the same seed (the tests, the pile of a card).
    static final class Rng {
        private int s;

        Rng(int seed) {
            s = seed == 0 ? 0x9e3779b9 : seed;
        }

        float next() { // [0, 1)
            s ^= s << 13;
            s ^= s >>> 17;
            s ^= s << 5;
            return (s >>> 8) / 16777216f;
        }

        float range(float lo, float hi) {
            return lo + next() * (hi - lo);
        }
    }

    // Where the snow of a card settles and what the caller does with it.
    interface Sink {
        void grain(int surface, float x, float alpha); // x in screen px

        void bottom(float x, float r, float alpha); // the strip along the screen's foot
    }

    // The card tops a flake can land on (buildSurfaces, 1172): screen x range and y, set by the caller.
    static final class Surfaces {
        final int max;
        int n;
        final float[] x1, x2, y;

        Surfaces(int max) {
            this.max = max;
            x1 = new float[max];
            x2 = new float[max];
            y = new float[max];
        }
    }

    // spawnFlake (715-763) for every flake, and drawFrame's move/recycle/settle rules (1307-1373), in arrays.
    static final class Flakes {
        static final int MAX = 240;
        int n;
        final float[] x = new float[MAX], y = new float[MAX], vx = new float[MAX], vy = new float[MAX],
            r = new float[MAX], a = new float[MAX];
        final byte[] k = new byte[MAX]; // 0 a dot, 1..3 a snowflake glyph
        private final Rng rng;

        Flakes(Rng rng) {
            this.rng = rng;
        }

        // applyFlakeCount (766): shorter when fewer, new ones on top when more; a style or size change refills all.
        void fill(int target, Config c, float w, float h) {
            target = clamp(target, 0, MAX);
            for (int i = n; i < target; i++) spawn(i, c, w, h);
            n = target;
        }

        void refill(Config c, float w, float h) {
            int t = n;
            n = 0;
            fill(t, c, w, h);
        }

        void spawn(int i, Config c, float w, float h) {
            boolean fancy;
            int kk = 0;
            switch (c.style()) {
                case 1 -> fancy = false;
                case 2 -> fancy = true;
                case 3 -> fancy = rng.next() < 0.5f;
                default -> fancy = rng.next() < 0.72f; // auto, a phone-or-TV UA (737)
            }
            if (fancy) kk = 1 + (int) (rng.next() * 3);
            float rr = (fancy ? rng.range(2.7f, 6.6f) : rng.range(1.0f, 2.7f)) * c.sizeMult();
            rr = Math.min(Math.max(rr, 0.6f), 12f);
            k[i] = (byte) kk;
            r[i] = rr;
            x[i] = rng.range(0, w);
            y[i] = rng.range(-h, 0);
            vy[i] = rng.range(fancy ? 0.22f : 0.55f, fancy ? 1.05f : 1.55f) * c.fallMult();
            vx[i] = rng.range(-0.30f, 0.30f);
            a[i] = rng.range(0.35f, 0.95f);
        }

        // One step of dt ms. surfaces: null when settling is off. The sink hears every landing.
        void step(float dt, float w, float h, Surfaces s, float intensity, float settleMul, Sink sink) {
            float k60 = dt / 16.67f;
            for (int i = 0; i < n; i++) {
                float py = y[i], px = x[i];
                y[i] += vy[i] * k60;
                x[i] += vx[i] * k60;
                x[i] += (float) Math.sin((y[i] + i) * 0.01) * 0.25f * dt / STEP_MS; // 1317: 0.25 a step of the plugin's 24 fps
                if (s != null) {
                    if (y[i] >= h - 8) { // the screen's foot: a dot or two in the strip, the flake starts again
                        if (intensity >= 0.999f || rng.next() < intensity) {
                            sink.bottom(x[i], r[i], Math.min(0.9f, a[i] + 0.1f));
                            if (rng.next() < Math.min(0.55f, 0.18f * intensity)) {
                                sink.bottom(x[i] + rng.range(-4, 4), r[i] * 0.85f, Math.min(0.85f, a[i] + 0.05f));
                            }
                        }
                        x[i] = rng.range(0, w);
                        y[i] = rng.range(-h, 0);
                        continue;
                    }
                    if (s.n > 0 && y[i] > 0) land(i, px, py, s, intensity, settleMul, sink, w, h);
                }
                if (y[i] > h + 12) {
                    y[i] = -12;
                    x[i] = rng.range(0, w);
                }
                if (x[i] < -12) x[i] = w + 12;
                else if (x[i] > w + 12) x[i] = -12;
            }
        }

        private void land(int i, float px, float py, Surfaces s, float si, float settleMul, Sink sink, float w, float h) {
            for (int j = 0; j < s.n; j++) {
                if (!crossedTop(py, y[i], s.y[j])) continue; // the cheap edge test first
                float cx = crossX(px, x[i], py, y[i], s.y[j]);
                if (cx < s.x1[j] || cx > s.x2[j]) continue;
                float ne = grainsPerLanding(si, settleMul);
                int nn = (int) ne;
                if (rng.next() < ne - nn) nn++;
                for (int g = 0; g < nn; g++) {
                    if (g == 0) sink.grain(j, cx, Math.min(0.9f, a[i] + 0.15f));
                    else sink.grain(j, x[i] + rng.range(-6, 6), Math.min(0.75f, a[i]));
                }
                x[i] = rng.range(0, w);
                y[i] = rng.range(-h, 0);
                return;
            }
        }
    }

    // 1299-1304: a flake lands when it crosses the top edge between two frames, at the x of the crossing.
    static boolean crossedTop(float py, float y, float top) {
        return y >= top && py < top + 3;
    }

    static float crossX(float px, float x, float py, float y, float top) {
        if (!(y > py) || py >= top) return x;
        float t = (top - py) / (y - py);
        return px + (x - px) * (t > 1 ? 1 : t);
    }

    // 1346: grains a landing leaves; settle speed 1 / auto / 3 is 0.4 / 1 / 1.6 of 7.1. On a small interface (mul > 1)
    // more grains keep the fill time, mul < 1 thins them out.
    static float grainsPerLanding(float intensity, float mul) {
        return 7.1f * intensity * Math.min(1, mul) + (mul > 1 ? 2 * (mul - 1) * intensity : 0);
    }

    // refreshPileScale (840-854), on the window's size in CSS px (dp here): the pile follows the interface scale
    // (the plugin is written for a 1440 px window, body font 17.1 px) ...
    static float pileUi(float cssW) {
        float u = Math.max(0.5f, Math.min(2, cssW / 1440));
        return Math.abs(u - 1) < 0.03f ? 1 : u;
    }

    // ... and landings per card follow the flake density and the window's area: this keeps the reference's fill time.
    static final int[] DESKTOP = {270, 170, 240, 310}; // getTargetByDensity's desktop branch, the reference window
    static float settleMul(int density, int flakes, float w, float h, float ui) {
        if (ui == 1) return 1;
        float m = (DESKTOP[density] / (1440f * 900)) / (flakes / (w * h)) / ui;
        return Math.abs(m - 1) < 0.03f ? 1 : Math.max(0.25f, Math.min(2, m));
    }

    // --- a card's pile (905-1030) ---

    // 1014: the pile gets deeper as it fills, never past the canvas (ui: the interface scale, pileUi).
    static float depth(int count, float ui) {
        return Math.min(PILE_H - 3, 2 + count / 18f) * ui;
    }

    // 976: the canvas's height in whole CSS px.
    static int pileHeight(float ui) {
        return Math.max(4, Math.round(PILE_H * ui));
    }

    // 910: the radius of a grain, u in 0..1.
    static float grainR(float u, float sizeMult, float pileMult) {
        return (1.1f + u * 2.0f) * sizeMult * pileMult;
    }

    // 913: the side of the sprite a grain is drawn with, cut so it doesn't leave the canvas.
    static float grainSide(float r, float y, float ui, int ph) {
        float sz = ((int) (r * 2)) * ui;
        if (sz > ph - y) sz = Math.max(ui, (int) ((ph - y) / ui) * ui);
        return sz;
    }

    // 890-903: FNV-1a of the key, then numbers that depend only on (seed, grain, which): a pile redrawn from its
    // remembered count is the same pixels (997-998 does it with a sequence; this needs no state).
    static int seedOf(String key) {
        int h = 0x811c9dc5;
        for (int i = 0; i < key.length(); i++) h = (h ^ key.charAt(i)) * 16777619;
        return h;
    }

    static float unit(int seed, int i, int which) {
        long z = (seed & 0xffffffffL) * 0x9e3779b97f4a7c15L + i * 0xbf58476d1ce4e5b9L + which * 0x94d049bb133111ebL;
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        z ^= z >>> 31;
        return (z >>> 40) / 16777216f;
    }

    // The i-th grain of a remembered pile into out[x, y, r, a] (988-997).
    static void restoreGrain(int seed, int i, float w, float ui, float sizeMult, float pileMult, float[] out) {
        out[0] = unit(seed, i, 0) * w;
        out[1] = unit(seed, i, 1) * depth(i, ui);
        out[2] = grainR(unit(seed, i, 2), sizeMult, pileMult);
        out[3] = 0.5f + unit(seed, i, 3) * 0.4f;
    }

    // --- the shaken-off cap (1033-1104) ---

    // 1035: frames (of 1/60 s) a grain takes to fall dist px; 1090: y after t frames.
    static float fallFrames(float dist, float vy) {
        float b = vy + 0.09f;
        return ((float) Math.sqrt(b * b + 0.36f * dist) - b) / 0.18f;
    }

    static float fallY(float vy, float t) {
        return vy * t + 0.09f * t * (t + 1);
    }

    static final float FRAME_MS = 16.67f;
    static final int FAST_MS = 350, MAX_LAYERS = 60, MANY_LAYERS = 24, LAYERS = 6; // 1047, 1056, 1060

    // 1058: a shake-off this soon after the last, with the setting on, drops the cap as one piece.
    static boolean fast(long now, long lastDrop, boolean fastLite) {
        return now - lastDrop < FAST_MS && fastLite;
    }

    // 1060: how many layers a cap breaks into.
    static int layers(int active, int grains) {
        return active > MANY_LAYERS ? 1 : Math.min(LAYERS, grains);
    }

    // --- when it runs (shouldRunNow 435-451, and the activity/player/overlay events 2113-2178) ---

    // visible: the window is shown, has focus and the screen is on (background, the external player on top, a
    // sheet's or the Home key's window all say no); sheet: a side sheet or the Settings tab is open (overlay_open);
    // details: a film's page (in_details_activity), which the "inside cards" setting decides.
    static boolean shouldRun(boolean enabled, boolean visible, boolean sheet, boolean details, boolean inCard) {
        return enabled && visible && !sheet && (!details || inCard);
    }

    // A card's piles as "key=count;..." (the plugin's snowfx_piles_v1), at most 500, oldest first dropped.
    static final int KEYS_MAX = 500;

    static Map<String, Integer> parseCounts(String s) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (String part : s.split(";")) {
            int eq = part.lastIndexOf('=');
            if (eq <= 0) continue;
            try {
                int n = Integer.parseInt(part.substring(eq + 1));
                if (n > 0) m.put(part.substring(0, eq), Math.min(n, PILE_MAX));
            } catch (NumberFormatException e) {
                // a damaged entry: the pile starts empty
            }
        }
        while (m.size() > KEYS_MAX) m.remove(m.keySet().iterator().next());
        return m;
    }

    static String formatCounts(Map<String, Integer> m) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Integer> e : m.entrySet()) b.append(e.getKey()).append('=').append(e.getValue()).append(';');
        return b.toString();
    }
}
