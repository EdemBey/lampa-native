package local.lampanative;

import java.util.List;

class WhereTest {
    void testBadgeIsTheBestNumberUnderTheCap() {
        assert Where.badge(List.of("360p ~ 1080p"), 0).equals("FHD");
        assert Where.badge(List.of("720p", "2160p"), 0).equals("4K");
        // Alloha's plugin says «360p ~ 2160p / <the list's quality>» of a voice its page marks uhd: 4K before it plays
        assert Where.badge(List.of("360p ~ 2160p / 1080p"), 0).equals("4K");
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

    private static boolean same(String a, String b) {
        return Where.same(a, b);
    }

    void testVoiceKeysJoinOneVoiceNamedApart() {
        String[][] one = {{"Амедиа (Amedia)", "Amedia"}, {"Амедиа", "Amedia"}, {"лостфильм (LostFilm)", "LostFilm"}, {"Лостфильм", "Lost Film"},
            {"Дубляж", "Дублированный"}, {"HDrezka в Кубе (Kubik³)", "Кубик в Кубе"}, {"Оригинал (+субтитры)", "Оригинальный"}, {"TVShows", "TV Shows"},
            {"Кураж-Бамбей", "Kurazh Bambey"}, {"Шёпот", "Шепот"}, {"Pazl Voice", "Pazl"}, {"Студия Пифагор", "Пифагор"}};
        for (String[] p : one) assert same(p[0], p[1]) : p[0] + " / " + p[1];
        String[][] two = {{"AniDUB", "AniDUB Online"}, {"Украинский дубляж", "Дубляж"}, {"Кубик в Кубе (украинский)", "Кубик в Кубе"},
            {"Украинский", "Украинский многоголосый"}, {"Сербин", "Гоблин"}, {"Английский (+субтитры)", "Японский (+субтитры)"}, {"Jaskier (EN)", "Red Head Sound (EN)"}};
        for (String[] p : two) assert !same(p[0], p[1]) : p[0] + " / " + p[1];
        assert Where.voiceKeys("Озвучка").equals(List.of("озвучка"));
        // one studio under its old and new names, in Latin and Cyrillic letters (the owner's list, 2026-12-09)
        for (String a : new String[] {"AniLiberty", "AniLibria.TV", "Анилибрия", "Анилиберти", "L [AniLibria]", "AniLibria.top"}) assert same(a, "AniLibria") : a;
        // a voice actor by initial and by full name, Collaps's «Рус. Дублированный» (the owner's call, 2026-12-10)
        String[][] named = {{"А. Гаврилов", "Андрей Гаврилов"}, {"В. Королев", "Королев"}, {"Рус. Дублированный", "Дубляж"},
            {"Назаров Вадим", "В. Назаров"}, {"Ю. Сербин", "Юрий Сербин"},
            // a full name and the surname alone (the owner's call, 2026-12-10), either way round
            {"Андрей Гаврилов", "Гаврилов"}, {"Гаврилов", "Андрей Гаврилов"}, {"Назаров Вадим", "Назаров"}};
        for (String[] p : named) assert same(p[0], p[1]) : p[0] + " / " + p[1];
        // a source's «(RU) MVO | AniMaunt» is AniMaunt (the owner's TV, 2026-12-10); the kind of voice-over says nothing
        // every original track is one voice, whatever language tag a source gives it (the owner's call, 2026-12-10)
        for (String a : new String[] {"Eng.Original", "(PT) Original", "Original [Eng]", "Оригинальная дорожка", "Original (EN)"}) assert same(a, "Оригинал") : a;
        assert !same("Original Sound", "Оригинал");
        // every Ukrainian dub is one voice, apart from the Russian «Дубляж» (the owner's call, 2026-12-10)
        for (String a : new String[] {"Украинский дублированный", "Укр. Дубльований", "Украинский дубляж", "Укр. дубляж", "Український дубляж",
            "Дубльований", "Дубляж [Ukr]", "Украинский", "Укр.", "Українська", "Ukrainian", "(UA) Дубляж", "Ukr Dub", "Ukrainian dubbed", "Українське дублювання"}) {
            assert same(a, "Украинский дубляж") : a;
            assert !same(a, "Дубляж") : a;
        }
        assert !same("Укр. Субтитры", "Украинский") && !same("Украинский многоголосый", "Украинский");
        assert same("(RU) MVO | AniMaunt", "AniMaunt") && !same("(RU) MVO | AniMaunt", "(RU) MVO | AniLibria") && !same("MVO", "DVO");
        // one shared word of two full names is a first name: two Andreys are two voices
        String[][] apart = {{"Андрей Гаврилов", "Королев"}, {"Укр. Дубльований", "Дубляж"}, {"Андрей Гаврилов", "Андрей Ярославцев"}};
        for (String[] p : apart) assert !same(p[0], p[1]) : p[0] + " / " + p[1];
    }

    void testLabelDropsTheLanguageAndKindBeforeTheBar() {
        // «(RU) MVO | AniMaunt» shows as AniMaunt (the owner's call, 2026-12-10): the tag and the kind say nothing of whose
        // a language other than Russian stays, after the name (the owner's call, 2026-12-10)
        for (String[] p : new String[][] {{"(RU) MVO | AniMaunt", "AniMaunt"}, {"(RU) VO | AniLibria", "AniLibria"}, {"(UA) DVO | X Studio", "X Studio (UA)"},
            {"MVO | AniMaunt", "AniMaunt"}, {"(ru) | AniMaunt", "AniMaunt"}, {"[EN] AVO|Jaskier", "Jaskier (EN)"}, {"(RUS) VO | AniDUB", "AniDUB"}}) assert Where.label(p[0]).equals(p[1]) : p[0] + " -> " + Where.label(p[0]);
        // a name before the bar is kept, and so is a name with no bar
        for (String n : new String[] {"Яроцкий Михаил | Kyberpunk", "AniMaunt", "Рус. Дублированный", "(RU) MVO", ""}) assert Where.label(n).equals(n) : n;
        assert Where.voices(List.of(new Where.Found<>("Kodik", "(RU) MVO | AniMaunt", "", false, ""))).get(0).name().equals("AniMaunt");
    }

    void testNarutoBasedDubIsItsOwnVoice() {
        // Naruto Based calls its own voice-over «Dub»: it is not the dub (the owner's call, 2026-12-10)
        List<Where.Voice<String>> v = Where.voices(List.of(new Where.Found<>("Kodik", "Дубляж", "HD", false, "k"),
            new Where.Found<>("Naruto Based", "Дубляж", "FHD", false, "n"), new Where.Found<>("Naruto Based", "Subtitles", "FHD", false, "s")));
        assert v.size() == 3 : v;
        assert v.stream().anyMatch(x -> x.name().equals("Naruto Based") && x.all().size() == 1 && x.all().get(0).item().equals("n")) : v;
        assert v.stream().anyMatch(x -> x.name().equals("Дубляж") && x.all().get(0).item().equals("k")) : v;
    }

    void testVoicesJoinAFullNameAndTheSurnameEitherOrder() {
        for (List<String> order : List.of(List.of("Андрей Гаврилов", "Гаврилов", "Андрей Ярославцев"), List.of("Гаврилов", "Андрей Ярославцев", "Андрей Гаврилов"))) {
            List<Where.Found<String>> f = new java.util.ArrayList<>();
            for (int i = 0; i < order.size(); i++) f.add(new Where.Found<>("S" + i, order.get(i), "", false, ""));
            List<Where.Voice<String>> v = Where.voices(f);
            assert v.size() == 2 : v;
            assert v.stream().anyMatch(x -> x.name().equals("Гаврилов") && x.all().size() == 2) : v;
        }
    }

    void testVoicesByQualityThenHowManySources() {
        // the owner's order (2026-12-09): best quality first, among equal ones the voice more sources have
        List<Where.Found<String>> f = List.of(
            new Where.Found<>("Kodik", "A", "4K", false, ""), new Where.Found<>("Kodik", "B", "FHD", false, ""), new Where.Found<>("Kodik", "C", "4K", false, ""),
            new Where.Found<>("Filmix", "B", "FHD", false, ""), new Where.Found<>("Filmix", "C", "HD", false, ""), new Where.Found<>("Filmix", "D", "FHD", false, ""),
            new Where.Found<>("Alloha", "C", "FHD", false, ""), new Where.Found<>("Alloha", "E", "4K", false, ""), new Where.Found<>("Alloha", "B", "FHD", false, ""));
        // C: 4K in three sources; A and E: 4K in one (as found); B: FHD in three; D: FHD in one
        assert Where.voices(f).stream().map(Where.Voice::name).toList().equals(List.of("C", "A", "E", "B", "D"));
    }

    void testTagsInBracketsSayNothingOfTheVoice() {
        // quality and Russian in brackets are not the voice (Filmix «Дубляж [1080+, Rus]»: the owner's report, 2026-12-09)
        for (String a : new String[] {"Дубляж [Rus]", "Дубляж (1080+)", "Дубляж [HDR10+]", "Дубляж [1080+, Rus]", "Дубляж (4K, рус)", "DUB", "Dub", "Dubbing"})
            assert same(a, "Дубляж") : a;
        assert same("LostFilm [1080]", "LostFilm") && same("Кубик в Кубе [Rus]", "Кубик в Кубе");
        // another language keeps a voice of its own
        assert !same("Дубляж [Ukr]", "Дубляж") && same("Дубляж [Ukr]", "Дублированный (укр)") && !same("Дубляж (Eng)", "Дубляж [Ukr]");
        assert !same("Jaskier [Eng]", "Red Head Sound [Eng]") && !same("LostFilm [1080]", "Jaskier [1080]");
        // a studio's dub and a second dub are not the plain one
        assert !same("Дубляж Red Head Sound", "Дубляж") && !same("Дубляж 2", "Дубляж");
        assert same("Дубляж Red Head Sound", "Red Head Sound") && same("RedHeadSound", "Дубляж Red Head Sound") && same("Dubляж", "Дубляж")
            && same("Яроцкий Михаил | Kyberpunk", "Яроцкий") && same("Яроцкий Михаил", "Яроцкий");
    }

    void testAllohaAlwaysFirst() {
        // Alloha plays a voice at FHD or 4K, whatever its list says (the owner's call, 2026-12-09): first, then by quality
        List<Where.Found<String>> f = List.of(new Where.Found<>("Kodik", "LostFilm", "FHD", false, "k"), new Where.Found<>("HDrezka", "LostFilm", "FHD", false, "r"),
            new Where.Found<>("Alloha", "LostFilm", "", false, "a"), new Where.Found<>("Filmix", "LostFilm", "4K", false, "f"));
        assert Where.voices(f).get(0).all().stream().map(Where.Found::item).toList().equals(List.of("a", "f", "k", "r"));
        assert Where.sourceBadge("Alloha", "").equals("FHD") && Where.sourceBadge("Alloha", "HD").equals("FHD") && Where.sourceBadge("Alloha", "4K").equals("4K");
        assert Where.sourceBadge("Kodik", "").isEmpty() && Where.sourceBadge("Kodik", "HD").equals("HD");
        // Naruto Based names no quality: FHD until its player says (the owner's call, 2026-12-10); a height it says stays
        assert Where.sourceBadge("Naruto Based", "").equals("FHD") && Where.sourceBadge("Naruto Based", "HD").equals("HD");
    }

    void testRezkaCapOnlyUltraIsFullHd() {
        // HDrezka's plain 1080p is its 720p: FHD only once the account played "1080p Ultra" (Rezka's accountBest 1080)
        assert Where.rezkaCap(0) == 720 && Where.rezkaCap(720) == 720 && Where.rezkaCap(1080) == 1080 && Where.rezkaCap(2160) == 2160;
        assert Where.badge(List.of("360p ~ 1080p"), Where.rezkaCap(0)).equals("HD");
    }

    void testVoicesMergeAcrossSourcesBestFirst() {
        List<Where.Found<String>> f = List.of(
            new Where.Found<>("Alloha", "Дублированный", "FHD", true, "a1"), new Where.Found<>("Alloha", "LostFilm", "4K", false, "a2"),
            new Where.Found<>("Alloha", "Амедиа", "HD", false, "a3"), new Where.Found<>("Alloha", "Amedia", "HD", false, "a4"),
            new Where.Found<>("HDrezka", "Гоблин", "HD", false, "r0"), new Where.Found<>("HDrezka", "Дубляж", "FHD", false, "r1"),
            new Where.Found<>("HDrezka", "лостфильм (LostFilm)", "HD", false, "r2"), new Where.Found<>("Turbo", "", "FHD", false, "t1"));
        List<Where.Voice<String>> v = Where.voices(f);
        // the voice you watched first, the rest by their best quality, then by how many sources have them, then as found
        assert v.stream().map(Where.Voice::name).toList().equals(List.of("Дубляж", "LostFilm", "Turbo", "Амедиа", "Amedia", "Гоблин")) : v;
        // a merged alias shows its own Russian name, not the shortest of its sources' («Dub»)
        List<Where.Voice<String>> dub = Where.voices(List.of(new Where.Found<>("Kodik", "Dub", "", false, "k"),
            new Where.Found<>("Filmix", "Дубляж [1080, Rus]", "SD", false, "f"), new Where.Found<>("Alloha", "Original", "4K", false, "a")));
        assert dub.size() == 2 && dub.get(0).name().equals("Оригинал") && dub.get(1).name().equals("Дубляж") && dub.get(1).all().size() == 2 : dub;
        // one source's two dubs (Collaps «Дубляж» and «Рус. Дублированный») are one «Дубляж» too (the owner's call, 2026-12-10)
        List<Where.Voice<String>> two = Where.voices(List.of(new Where.Found<>("Collaps", "Дубляж", "FHD", false, "c1"),
            new Where.Found<>("Collaps", "Рус. Дублированный", "FHD", false, "c2"), new Where.Found<>("Alloha", "Eng.Original", "4K", false, "a"),
            new Where.Found<>("Alloha", "Original", "4K", false, "a2")));
        assert two.size() == 2 && two.stream().allMatch(x -> x.all().size() == 2) : two;
        // equal quality: the user's order of sources; a better one first
        assert v.get(0).mine() && v.get(0).all().stream().map(Where.Found::item).toList().equals(List.of("a1", "r1"));
        assert v.get(1).all().stream().map(Where.Found::item).toList().equals(List.of("a2", "r2"));
        // one source never lists a voice twice: its two names on one key stay two voices
        assert v.get(3).all().size() == 1 && v.get(4).all().size() == 1;
        // a source's one unnamed voice is the source itself
        assert v.get(2).all().get(0).item().equals("t1");
    }
}
