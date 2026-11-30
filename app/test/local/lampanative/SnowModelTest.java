package local.lampanative;

import java.util.HashMap;
import java.util.Map;

class SnowModelTest {
    static SnowModel.Prefs prefs(Map<String, Object> m) {
        return new SnowModel.Prefs() {
            public boolean flag(String k, boolean d) {
                return (Boolean) m.getOrDefault(k, d);
            }

            public int number(String k, int d) {
                return (Integer) m.getOrDefault(k, d);
            }
        };
    }

    void testDefaultsAreThePluginsAndMasterFollowsThePreset() {
        var c = SnowModel.Config.of(prefs(new HashMap<>()), true);
        assert c.enabled() && c.inCard() && c.settle() && c.fastLite();
        assert c.flakes() == 200 && c.sizeMult() == 1f && c.fallMult() == 1f && c.settleIntensity() == 1f && c.pileMult() == 2f;
        assert !SnowModel.Config.of(prefs(new HashMap<>()), false).enabled(); // light: off unless asked
    }

    void testTablesAndClamping() {
        Map<String, Object> m = new HashMap<>();
        m.put(SnowModel.DENSITY, 9);
        m.put(SnowModel.SIZE, 4);
        m.put(SnowModel.FALL_SPEED, 3);
        m.put(SnowModel.PILE_SIZE, 7);
        var c = SnowModel.Config.of(prefs(m), true);
        assert c.flakes() == 240 && c.sizeMult() == 1.6f && c.fallMult() == 1.35f && c.pile() == 3;
        assert SnowModel.FLAKES[1] == 120 && SnowModel.FLAKES[2] == 180;
        assert SnowModel.PILE_MULT[2] == 1.5f && SnowModel.SETTLE_INTENSITY[3] == 1.6f;
    }

    void testFlakesSpawnInTheirRanges() {
        var f = new SnowModel.Flakes(new SnowModel.Rng(1));
        var c = SnowModel.Config.of(prefs(new HashMap<>()), true);
        f.fill(200, c, 1920, 1080);
        assert f.n == 200;
        for (int i = 0; i < f.n; i++) {
            assert f.r[i] >= 1.0f && f.r[i] <= 6.6f : f.r[i];
            assert f.y[i] <= 0 && f.y[i] >= -1080 && f.a[i] >= 0.35f && f.a[i] <= 0.95f;
            assert f.k[i] >= 0 && f.k[i] <= 3 && Math.abs(f.vx[i]) <= 0.3f && f.vy[i] > 0.2f && f.vy[i] < 1.6f;
        }
        f.fill(50, c, 1920, 1080);
        assert f.n == 50;
    }

    void testDotsStyleMakesOnlyDots() {
        Map<String, Object> m = new HashMap<>();
        m.put(SnowModel.STYLE, 1);
        var f = new SnowModel.Flakes(new SnowModel.Rng(2));
        f.fill(100, SnowModel.Config.of(prefs(m), true), 1920, 1080);
        for (int i = 0; i < f.n; i++) assert f.k[i] == 0 && f.r[i] <= 2.7f;
    }

    void testFlakeCrossingTheTopEdgeSettlesAtTheCrossing() {
        assert SnowModel.crossedTop(98, 101, 100);
        assert !SnowModel.crossedTop(90, 99, 100); // not there yet
        assert !SnowModel.crossedTop(110, 120, 100); // already below
        assert SnowModel.crossX(0, 10, 90, 110, 100) == 5f;
    }

    void testALandingLeavesGrainsAndTheFlakeStartsAgain() {
        var f = new SnowModel.Flakes(new SnowModel.Rng(3));
        f.fill(1, SnowModel.Config.of(prefs(new HashMap<>()), true), 1920, 1080);
        f.x[0] = 500;
        f.y[0] = 99;
        f.vy[0] = 2;
        f.vx[0] = 0;
        var s = new SnowModel.Surfaces(1);
        s.n = 1;
        s.x1[0] = 400;
        s.x2[0] = 600;
        s.y[0] = 100;
        int[] grains = {0};
        f.step(16.67f, 1920, 1080, s, 1f, 1f, new SnowModel.Sink() {
            public void grain(int j, float x, float a) {
                grains[0]++;
            }

            public void bottom(float x, float r, float a) {
                assert false;
            }
        });
        assert grains[0] == 7 || grains[0] == 8 : grains[0]; // 7.1 a landing at auto
        assert f.y[0] < 0; // recycled above the screen
    }

    void testFlakeAtTheFootGoesToTheStrip() {
        var f = new SnowModel.Flakes(new SnowModel.Rng(4));
        f.fill(1, SnowModel.Config.of(prefs(new HashMap<>()), true), 1920, 1080);
        f.y[0] = 1075;
        int[] dots = {0};
        f.step(16.67f, 1920, 1080, new SnowModel.Surfaces(1), 1f, 1f, new SnowModel.Sink() {
            public void grain(int j, float x, float a) {
                assert false;
            }

            public void bottom(float x, float r, float a) {
                dots[0]++;
            }
        });
        assert dots[0] >= 1 && f.y[0] < 0;
    }

    void testPileDepthAndGrains() {
        assert SnowModel.depth(0, 1) == 2f && SnowModel.depth(36, 1) == 4f && SnowModel.depth(100000, 1) == 43f;
        assert SnowModel.grainR(0, 1, 2) == 2.2f;
        assert SnowModel.grainSide(3f, 45, 1, 46) == 1; // cut to the canvas
        assert SnowModel.grainSide(3f, 0, 1, 46) == 6;
        float[] a = new float[4], b = new float[4];
        int seed = SnowModel.seedOf("tv:123");
        SnowModel.restoreGrain(seed, 5, 200, 1, 1, 2, a);
        SnowModel.restoreGrain(seed, 5, 200, 1, 1, 2, b);
        assert java.util.Arrays.equals(a, b) && a[0] >= 0 && a[0] < 200 && a[3] >= 0.5f && a[3] <= 0.9f;
        assert SnowModel.seedOf("tv:1") != SnowModel.seedOf("tv:2");
    }

    void testFallCurveReachesTheDistanceAtItsFrames() {
        float t = SnowModel.fallFrames(500, 1f);
        assert Math.abs(SnowModel.fallY(1f, t) - 500) < 6 : SnowModel.fallY(1f, t); // y = vy*t + 0.09*t*(t+1)
        assert SnowModel.fallY(1f, 0) == 0;
    }

    // The same seed, stepped in 1 x 100 ms and 4 x 25 ms: the fall is time-based, so the flakes end up in the same place.
    void testSteppingIsByElapsedTimeNotByStep() {
        var c = SnowModel.Config.of(prefs(new HashMap<>()), true);
        var a = new SnowModel.Flakes(new SnowModel.Rng(7));
        var b = new SnowModel.Flakes(new SnowModel.Rng(7));
        a.fill(50, c, 1920, 1080);
        b.fill(50, c, 1920, 1080);
        for (int i = 0; i < 50; i++) a.y[i] = b.y[i] = 100; // all on the screen, none near an edge
        var sink = new SnowModel.Sink() {
            public void grain(int surface, float x, float alpha) {}

            public void bottom(float x, float r, float alpha) {}
        };
        a.step(100, 1920, 1080, null, 1f, 1f, sink);
        for (int i = 0; i < 4; i++) b.step(25, 1920, 1080, null, 1f, 1f, sink);
        for (int i = 0; i < 50; i++) {
            assert Math.abs(a.y[i] - b.y[i]) < 1e-3f : a.y[i] + " " + b.y[i];
            assert Math.abs(a.x[i] - b.x[i]) < 0.1f : a.x[i] + " " + b.x[i]; // the sideways sway reads y: a hair apart
        }
    }

    // 1074: the shake-off lasts fallFrames(dist, vy) frames of 16.67 ms: a poster 500 px above the foot, speed 0.3..1.6
    void testShakeOffEndsInThePluginsDuration() {
        for (float vy : new float[] {0.3f, 1.6f}) {
            float t = SnowModel.fallFrames(500, vy);
            assert t > 15 && t < 80 : t; // 0.25 to 1.3 s
            assert SnowModel.fallY(vy, t) >= 499;
            assert SnowModel.fallY(vy, t / 2) < 250 : "accelerating, not linear"; // the eased fall, not a constant speed
        }
    }

    void testFastShakeOffAndLayerCount() {
        assert SnowModel.fast(1000, 800, true) && !SnowModel.fast(1000, 800, false) && !SnowModel.fast(1000, 600, true);
        assert SnowModel.layers(0, 100) == 6 && SnowModel.layers(0, 3) == 3 && SnowModel.layers(30, 100) == 1;
    }

    void testWhenItRuns() {
        assert SnowModel.shouldRun(true, true, false, false, true);
        assert !SnowModel.shouldRun(false, true, false, false, true); // off
        assert !SnowModel.shouldRun(true, false, false, false, true); // background, the player on top
        assert !SnowModel.shouldRun(true, true, true, false, true); // a sheet
        assert !SnowModel.shouldRun(true, true, false, true, false); // film page, "inside cards" off
        assert SnowModel.shouldRun(true, true, false, true, true);
    }

    void testCountsRoundTripAndDropOldest() {
        Map<String, Integer> m = SnowModel.parseCounts("tv:1=5;movie:2=999;bad;x=0;y=z;");
        assert m.size() == 2 && m.get("tv:1") == 5 && m.get("movie:2") == SnowModel.PILE_MAX : m;
        assert SnowModel.parseCounts(SnowModel.formatCounts(m)).equals(m);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 600; i++) b.append("k").append(i).append("=1;");
        Map<String, Integer> big = SnowModel.parseCounts(b.toString());
        assert big.size() == 500 && !big.containsKey("k0") && big.containsKey("k599");
    }

    // The TV: a 960 x 540 CSS-px window (1920 px at density 2) is 2/3 of the reference's 1440.
    void testPileScaleOfATvWindow() {
        float ui = SnowModel.pileUi(960);
        assert Math.abs(ui - 2 / 3f) < 1e-5 && SnowModel.pileUi(1440) == 1 && SnowModel.pileUi(300) == 0.5f;
        assert SnowModel.pileHeight(ui) == 31;
        float mul = SnowModel.settleMul(0, 200, 960, 540, ui);
        assert Math.abs(mul - 0.81f) < 0.01f : mul;
        assert SnowModel.settleMul(0, 270, 1440, 900, 1) == 1;
        assert Math.abs(SnowModel.grainsPerLanding(1, mul) - 5.75f) < 0.02f;
        assert SnowModel.grainsPerLanding(1, 1.5f) == 8.1f;
    }
}
