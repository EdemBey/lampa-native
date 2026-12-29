package local.lampanative;

class LangTest {
    private static String in(String code, java.util.function.Supplier<String> s) {
        String was = Lang.code;
        Lang.code = code;
        try {
            return s.get();
        } finally {
            Lang.code = was;
        }
    }

    void testEnglishIsShownAsWritten() {
        assert in("en", () -> Lang.t("Where to watch")).equals("Where to watch");
        assert in("en", () -> Lang.f("Found in {x} of {n}", "x", "3", "n", "5")).equals("Found in 3 of 5");
    }

    void testRussianFromTheReference() {
        assert in("ru", () -> Lang.t("Where to watch")).equals("Где смотреть"); // online_mod_variants_where
        assert in("ru", () -> Lang.t("Choose player")).equals("Выбор плеера"); // online_mod_by_episodes
        assert in("ru", () -> Lang.t("voices found")).equals("озвучек найдено"); // online_mod_variants_total
        assert in("ru", () -> Lang.t("Series")).equals("Сериалы"); // menu_tv, not torrent_serial_episode
        assert in("ru", () -> Lang.t("Interface language")).equals("Язык интерфейса"); // settings_interface_lang
    }

    void testMarksAroundTheWordsStay() {
        assert in("ru", () -> Lang.t("▶  Watch")).equals("▶  Смотреть");
        assert in("ru", () -> Lang.t("Loading…")).equals("Загрузка…");
        assert in("ru", () -> Lang.t("Season ")).equals("Сезон ");
        assert in("ru", () -> Lang.t("Rating: ")).equals("Рейтинг: ");
    }

    void testNamesStayAsTheyAre() {
        assert in("ru", () -> Lang.t("Blade Runner 2049")).equals("Blade Runner 2049");
        assert in("ru", () -> Lang.t("")).isEmpty() && in("ru", () -> Lang.t(null)) == null;
        assert in("ru", () -> Lang.t("▶  ")).equals("▶  ");
    }

    void testTemplatesFillTheirPlaces() {
        assert in("ru", () -> Lang.f("Found in {x} of {n}", "x", "3", "n", "5")).equals("Нашли в 3 из 5");
        assert in("ru", () -> Lang.f("{k} still searching", "k", "2")).equals("ещё ищут 2");
        assert in("ru", () -> Lang.f("Stopped at {t} of {d}", "t", "1:02", "d", "40:00")).equals("Вы остановились на 1:02 из 40:00");
    }

    void testLanguagesAsLampaListsThem() {
        assert Lang.CODES.get("ru").equals("Русский") && Lang.CODES.get("en").equals("English");
        assert Lang.CODES.keySet().iterator().next().equals("ru"); // meta.js order
        assert Lang.title("ru").equals("Добро пожаловать") && Lang.subtitle("en").equals("Choose your language");
        assert Lang.title("xx").equals("Welcome"); // an unknown code: English
    }

    void testEveryRowHasARussianText() {
        assert Lang.RU.size() > 300;
        for (var e : Lang.RU.entrySet()) {
            assert !e.getKey().isBlank() && !e.getValue().isBlank() && !e.getKey().equals(e.getValue()) : e.getKey();
        }
    }

    void testUkrainianAndBelarusian() {
        assert in("uk", () -> Lang.t("Interface language")).equals("Мова інтерфейсу"); // lampa settings_interface_lang
        assert in("be", () -> Lang.t("▶  Watch")).equals("▶  Глядзець");
        assert in("uk", () -> Lang.f("Found in {x} of {n}", "x", "3", "n", "5")).equals("Знайшли в 3 з 5");
        assert Lang.CODES.get("uk").equals("Українська") && Lang.CODES.get("be").equals("Беларуская");
        assert in("uk", () -> Film.length(126)).equals("2 г. 6 х.") && in("ru", () -> Film.length(126)).equals("2 ч. 6 м.");
        assert in("be", () -> Film.length(58)).equals("58 х.") && in("en", () -> Film.length(126)).equals("2h 6m");
        assert in("xx", () -> Lang.t("Watch")).equals("Watch"); // an unknown code: English
    }

    // A plugin of rows brings the words for a name the app has none for, and can't put its own over the app's
    void testAPluginsWords() {
        String was = Lang.code;
        try {
            Lang.code = "uk";
            Lang.names = java.util.Map.of("uk", java.util.Map.of("Space films", "Про космос", "Account", "x"));
            assert Lang.t("Space films").equals("Про космос") && Lang.t("Account").equals(LangUk.TEXT.get("Account"));
            Lang.code = "be";
            assert Lang.t("Space films").equals("Space films");
        } finally {
            Lang.names = java.util.Map.of();
            Lang.code = was;
        }
    }

    // Every row of the Russian table is there, with the same {places}.
    void testEveryRowIsInEachLanguage() {
        for (var texts : java.util.List.of(LangUk.TEXT, LangBe.TEXT)) {
            assert texts.keySet().equals(Lang.RU.keySet()) : "missing or extra: " + difference(texts.keySet(), Lang.RU.keySet());
            for (var e : texts.entrySet()) {
                assert !e.getValue().isBlank() && places(e.getValue()).equals(places(e.getKey())) : e;
            }
        }
    }

    private static java.util.Set<String> difference(java.util.Set<String> a, java.util.Set<String> b) {
        java.util.Set<String> out = new java.util.TreeSet<>(a), both = new java.util.HashSet<>(a);
        out.addAll(b);
        both.retainAll(b);
        out.removeAll(both);
        return out;
    }

    private static java.util.Set<String> places(String s) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        var m = java.util.regex.Pattern.compile("\\{\\w+}").matcher(s);
        while (m.find()) out.add(m.group());
        return out;
    }
}
