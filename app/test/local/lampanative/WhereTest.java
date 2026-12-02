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
        assert Where.state(false, false, false, 0) == Where.State.LOADING;
        assert Where.state(true, false, false, 3) == Where.State.OK;
        assert Where.state(true, false, false, 0) == Where.State.EMPTY;
        assert Where.state(true, true, false, 0) == Where.State.ERROR && Where.state(true, true, false, 2) == Where.State.ERROR;
        // several titles to pick from: its own state, not a failure (a problem text beside it does not make it one)
        assert Where.state(true, false, true, 0) == Where.State.CHOOSE && Where.state(false, false, true, 0) == Where.State.LOADING;
    }

    void testFoldedSubtitle() {
        assert Where.folded(List.of("A", "B", "C")).equals("A, B, C");
        assert Where.folded(List.of("A", "B", "C", "D", "E")).equals("A, B, C +2");
    }

    void testSummary() {
        Where.Summary s = Where.summary(List.of(new Where.Src("Alloha", Where.State.OK, "FHD", 4), new Where.Src("Kodik", Where.State.OK, "4K", 2),
            new Where.Src("Filmix", Where.State.LOADING, "", 0), new Where.Src("Turbo", Where.State.EMPTY, "", 0), new Where.Src("Rezka", Where.State.CHOOSE, "", 0)));
        assert s.found().equals("Found in 2 of 5 · 1 still searching") : s;
        assert Math.abs(s.progress() - 0.8f) < 1e-6 && s.best().equals("4K") && s.bestSource().equals("Kodik") && s.voices() == 6;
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

    // episodeVariants: kept 6 h, session answers never age, forget / forgetCard / clear, damaged or old-rules stores start again
    void testKeptAnswers() {
        String[] disk = {""};
        WhereCache c = new WhereCache(() -> disk[0], t -> disk[0] = t);
        String k = WhereCache.key("Kodik", "tv_7", 1, 2), other = WhereCache.key("Kodik", "tv_7", 1, 3), film = WhereCache.key("Alloha", "movie_9", 0, 0);
        WhereCache.Entry e = new WhereCache.Entry(1000, false, true, List.of(new WhereCache.Row("Dub", "1080p"), new WhereCache.Row("Sub", "720p"), new WhereCache.Row("Dub", "480p")));
        c.save(k, e);
        c.save(other, new WhereCache.Entry(1000, true, false, List.of()));
        c.save(film, e);
        // a new session reads the disk: the rows, the kp flag and "none" come back; 6 h and a second are too old
        WhereCache d = new WhereCache(() -> disk[0], t -> disk[0] = t);
        assert d.load(k, 1000 + WhereCache.TTL).equals(e) : d.load(k, 1000);
        assert d.load(other, 5000).none() && d.load(other, 5000).rows().isEmpty();
        assert d.load(WhereCache.key("Kodik", "tv_7", 2, 2), 5000) == null;
        WhereCache old = new WhereCache(() -> disk[0], t -> disk[0] = t);
        assert old.load(k, 1001 + WhereCache.TTL) == null;
        // what this session saved does not age; a damaged store or other rules start again
        assert c.load(k, 1001 + WhereCache.TTL * 9).equals(e);
        assert new WhereCache(() -> "{not json", t -> { }).load(k, 1) == null;
        assert WhereCache.parse(disk[0], WhereCache.RULES + 1).isEmpty() && WhereCache.parse(disk[0], WhereCache.RULES).size() == 3;
        // forget one, forgetCard drops every episode of the title, clear all
        d.forget(k);
        assert d.load(k, 5000) == null && d.load(other, 5000) != null && WhereCache.parse(disk[0], WhereCache.RULES).size() == 2;
        d.save(k, e);
        d.forgetCard("tv_7");
        assert d.load(k, 5000) == null && d.load(other, 5000) == null && d.load(film, 5000) != null;
        d.clear();
        assert d.load(film, 5000) == null && disk[0].equals("{}");
    }

    // an answer over 100 kB stays out of the store (the session still has it); past about 1 MB the oldest go first
    void testKeptAnswerLimits() {
        String[] disk = {""};
        WhereCache c = new WhereCache(() -> disk[0], t -> disk[0] = t);
        java.util.List<WhereCache.Row> big = new java.util.ArrayList<>();
        for (int i = 0; i < 3000; i++) big.add(new WhereCache.Row("Voice number " + i + " with a long enough name to count", "1080p " + i));
        c.save("big", new WhereCache.Entry(1, false, false, big));
        assert c.load("big", 2).rows().size() == 3000 && !disk[0].contains("Voice number");
        java.util.List<WhereCache.Row> mid = new java.util.ArrayList<>();
        for (int i = 0; i < 1500; i++) mid.add(new WhereCache.Row("Voice number " + i + " is long enough", "q" + i));
        for (int i = 0; i < 40; i++) c.save("k" + i, new WhereCache.Entry(100 + i, false, false, mid));
        java.util.Map<String, WhereCache.Entry> kept = WhereCache.parse(disk[0], WhereCache.RULES);
        assert disk[0].length() <= WhereCache.ALL_MAX && kept.size() < 40 && kept.containsKey("k39") && !kept.containsKey("k0") : kept.size();
    }
}
