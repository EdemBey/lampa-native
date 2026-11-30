package local.lampanative;

class GarlandMathTest {
    static GarlandMath.Look tv(float w) {
        return GarlandMath.look(GarlandMath.config(null, null, null), w);
    }

    void testStickWidthGivesSixteenBulbsPitchedLikeTheScreenshots() {
        GarlandMath.Look l = tv(960); // the reference shot: 960 css px at 2x, bulbs 128 px apart
        assert l.count() == 16 : l.count();
        assert l.t(15) == 1 && l.t(0) == 0;
        assert Math.abs(l.t(1) * 960 - 64) < 1e-3;
        assert l.wireY() == 36 && l.sagAmp() == 3 && l.size() == 7 : l; // TV, Low
        assert Math.abs(l.wireAt(0) - 36) < 1e-4 && Math.abs(l.wireAt(15) - 36) < 1e-3;
    }

    void testWidthsAndQualitiesClampTheCount() {
        assert tv(3000).count() == 28; // Low: 3000/100 = 30, at most 28
        assert GarlandMath.look(GarlandMath.config(true, 1, 3), 3000).count() == 41; // 3000/72, at most 44
        assert GarlandMath.look(GarlandMath.config(true, 2, 3), 6000).count() == 70;
        assert tv(100).count() == 16; // never fewer
    }

    void testSagPeaksInTheMiddle() {
        GarlandMath.Look l = GarlandMath.look(GarlandMath.config(true, 0, 3), 960); // High: 4, size 8
        assert l.sagAmp() == 4 && l.size() == 8 && l.glow() == 1;
        assert l.wireAt(7) > l.wireAt(2) && l.wireAt(8) > l.wireAt(14);
        assert l.bulbY(0) == 36 + 4 + 8 * 1.9f;
        assert l.socketTop(0) < l.bulbY(0);
        assert l.band(2) > l.bulbY(7) * 2;
    }

    void testDomIsTheDesktopLook() {
        GarlandMath.Look l = GarlandMath.look(GarlandMath.config(true, 2, 0), 960);
        assert l.wireY() == 72 && l.sagAmp() == 10 && l.glow() == 0.75f : l; // Auto quality on desktop: Medium
    }

    void testSettingsParseWhateverTheStoreHolds() {
        assert GarlandMath.config(null, null, null).equals(new GarlandMath.Config(true, 0, 0));
        assert !GarlandMath.config("false", "1", "2").on();
        assert !GarlandMath.config(0, 1, 2).on();
        assert GarlandMath.config(Boolean.TRUE, "2", 3).mode() == 2;
        assert GarlandMath.config(true, "junk", 9).quality() == 0;
    }

    void testBlinkFollowsThePluginsCurve() {
        assert GarlandMath.alpha(0.02f) == 0.08f && GarlandMath.glow(0.02f) == 0;
        assert GarlandMath.alpha(0.2f) == 0.95f && GarlandMath.glow(0.2f) == 1;
        assert Math.abs(GarlandMath.alpha(0.45f) - 0.45f) < 1e-4 && Math.abs(GarlandMath.glow(0.45f) - 0.15f) < 1e-4;
        assert Math.abs(GarlandMath.alpha(0.07f) - (0.08f + 0.87f * 0.5f)) < 1e-4;
        assert GarlandMath.alpha(0.8f) == 0.95f;
        assert GarlandMath.phase(0, 1) == 140f / 2820f; // bulb 1: delay 140, period 2820
        for (int i = 0; i < 40; i++) for (long t = 0; t < 9000; t += 650) {
            float p = GarlandMath.phase(t, i);
            assert p >= 0 && p < 1 && GarlandMath.alpha(p) > 0;
        }
    }

    void testLoopRunsOnlyWhenSomeoneSees() {
        assert GarlandMath.ticks(true, true, true, true, true);
        assert !GarlandMath.ticks(false, true, true, true, true); // off
        assert !GarlandMath.ticks(true, false, true, true, true);
        assert !GarlandMath.ticks(true, true, false, true, true);
        assert !GarlandMath.ticks(true, true, true, false, true); // another window: the player, a dialog
        assert !GarlandMath.ticks(true, true, true, true, false); // screen off
    }
}
