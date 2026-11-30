package local.lampanative;

import java.util.List;

class WhereTest {
    void testBadgeIsTheBestNumberUnderTheCap() {
        assert Where.badge(List.of("360p ~ 1080p"), 0).equals("FHD");
        assert Where.badge(List.of("720p", "2160p"), 0).equals("4K");
        assert Where.badge(List.of("4K"), 0).equals("4K") && Where.badge(List.of("480P"), 0).equals("SD");
        assert Where.badge(List.of("1080p"), 720).equals("HD");
        assert Where.badge(List.of("HD", ""), 0).isEmpty() && Where.badge(List.of(), 0).isEmpty();
    }

    void testInitialsAndHue() {
        assert Where.initials("HDrezka").equals("HD") && Where.initials("AniLibria.top").equals("AT");
        assert Where.initials("Naruto Based").equals("NB") && Where.initials("  ").isEmpty();
        assert Where.hue("Alloha") == Where.hue("Alloha") && Where.hue("") == 0;
        assert Where.hue("ab") == ('a' * 31 + 'b') % 360;
        assert Where.pluginName("HDrezka").equals("rezka2") && Where.pluginName("Alloha").equals("alloha");
    }

    void testStateFromAnswers() {
        assert Where.state(false, false, 0) == Where.State.LOADING;
        assert Where.state(true, false, 3) == Where.State.OK;
        assert Where.state(true, false, 0) == Where.State.EMPTY;
        assert Where.state(true, true, 0) == Where.State.ERROR && Where.state(true, true, 2) == Where.State.ERROR;
    }

    void testFoldedSubtitle() {
        assert Where.folded(List.of("A", "B", "C")).equals("A, B, C");
        assert Where.folded(List.of("A", "B", "C", "D", "E")).equals("A, B, C +2");
    }

    void testSummary() {
        Where.Summary s = Where.summary(List.of(new Where.Src("Alloha", Where.State.OK, "FHD", 4), new Where.Src("Kodik", Where.State.OK, "4K", 2),
            new Where.Src("Filmix", Where.State.LOADING, "", 0), new Where.Src("Turbo", Where.State.EMPTY, "", 0)));
        assert s.found().equals("Found in 2 of 4 · 1 still searching") : s;
        assert Math.abs(s.progress() - 0.75f) < 1e-6 && s.best().equals("4K") && s.bestSource().equals("Kodik") && s.voices() == 6;
        Where.Summary none = Where.summary(List.of(new Where.Src("Alloha", Where.State.ERROR, "", 0)));
        assert none.found().equals("Found in 0 of 1") && none.progress() == 1f && none.best().isEmpty() && none.bestSource().isEmpty();
        assert Where.summary(List.of()).progress() == 1f;
    }

    void testSavedOrder() {
        List<String> base = List.of("Alloha", "Kodik", "HDrezka", "Turbo");
        assert Where.order(base, "").equals(base);
        assert Where.order(base, "Turbo,Gone,Kodik").equals(List.of("Turbo", "Kodik", "Alloha", "HDrezka"));
        assert Where.csv(List.of("A", "B")).equals("A,B");
    }

    void testMove() {
        List<String> n = List.of("A", "B", "C");
        assert Where.move(n, "C", Where.TOP).equals(List.of("C", "A", "B"));
        assert Where.move(n, "C", -1).equals(List.of("A", "C", "B"));
        assert Where.move(n, "A", 1).equals(List.of("B", "A", "C"));
        assert Where.move(n, "A", -1).equals(n) && Where.move(n, "C", 1).equals(n) && Where.move(n, "Z", 1).equals(n);
    }
}
