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

    void testWhatTheReferenceDoesNotHaveStaysEnglish() {
        assert in("ru", () -> Lang.t("Claude is writing it…")).equals("Claude is writing it…");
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
}
