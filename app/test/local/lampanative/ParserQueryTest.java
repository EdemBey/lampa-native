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
}
