package local.lampanative;

import java.util.List;

class ParserQueryTest {
    static List<String> queries(String imdb, int kp, String name, String original, String year) {
        return ParserQuery.offered(imdb, kp, name, original, year).stream().map(ParserQuery.Option::query).toList();
    }

    void testEveryRowThatExists() {
        assert queries("tt15239678", 4540126, "Дюна: Часть вторая", "Dune: Part Two", "2024")
            .equals(List.of("tt15239678", "kp4540126", "Дюна: Часть вторая 2024", "Dune: Part Two 2024"));
    }

    void testNoRowWithoutItsId() {
        assert queries("", 0, "Одесса", "", "2026").equals(List.of("Одесса 2026"));
        assert queries("kitsu:1:1", 0, "OVA", "", "").equals(List.of("OVA")) : "an OVA's Kitsu id is no IMDb id";
        assert queries("tt1", 0, "", "", "").equals(List.of("tt1"));
    }

    void testOriginalOnlyWhenItDiffers() {
        assert queries("", 0, "Dune", "dune", "2021").equals(List.of("Dune 2021"));
        assert queries("", 0, "Dune", "Dune", "").equals(List.of("Dune"));
        assert queries(null, 0, null, null, null).isEmpty();
    }

    void testAutoOrder() {
        assert ParserQuery.autoOrder("tt1", 4540126, ParserQuery.cis(List.of("RU"), "ru")).equals(List.of("kp", "imdb", "names")) : "RU series with kp";
        assert ParserQuery.autoOrder("tt1", 301, ParserQuery.cis(List.of("US"), "en")).equals(List.of("imdb", "names")) : "US film";
        assert ParserQuery.autoOrder("tt1", 0, true).equals(List.of("imdb", "names")) : "RU without kp";
        assert ParserQuery.autoOrder("", 5, true).equals(List.of("kp", "names"));
        assert ParserQuery.autoOrder("", 5, false).equals(List.of("kp", "names")) : "no IMDb id: Kinopoisk first, whatever the country";
        assert ParserQuery.autoOrder("", 0, false).equals(List.of("names"));
        assert ParserQuery.cis(List.of(), "uk") && !ParserQuery.cis(List.of(), "en") && !ParserQuery.cis(null, null);
        assert !ParserQuery.cis(List.of("US", "FR"), "ru") : "countries win over the language";
        assert ParserQuery.cis(List.of("US", "kz"), "en");
    }
}
