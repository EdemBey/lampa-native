package local.lampanative;

import java.util.List;

class SearchTitlesTest {
    private static final SearchTitles.Titles OWN = new SearchTitles.Titles("Name", List.of("Orig"));

    void testMovieShape() throws Exception {
        SearchTitles.Titles t = SearchTitles.parse("""
            {"title":"Вымысел","original_title":"Made Up","alternative_titles":{"titles":[{"iso_3166_1":"US","title":"Fiction","type":""},{"title":"Made Up"}]}}""", OWN);
        assert t.shown().equals("Вымысел");
        assert t.originals().equals(List.of("Fiction", "Made Up")) : t.originals(); // alternatives first, duplicates dropped
    }

    void testSeriesShape() throws Exception {
        SearchTitles.Titles t = SearchTitles.parse("""
            {"name":"Сериал","original_name":"The Show","alternative_titles":{"results":[{"title":"Show A"},{"title":""},{"title":"Show B"}]}}""", OWN);
        assert t.shown().equals("Сериал");
        assert t.originals().equals(List.of("Show A", "Show B", "The Show")) : t.originals();
    }

    void testMissingFieldsKeepTheFallback() throws Exception {
        SearchTitles.Titles t = SearchTitles.parse("{\"title\":null,\"alternative_titles\":null}", OWN);
        assert t.shown().equals("Name") && t.originals().equals(List.of("Orig"));
        assert SearchTitles.parse("{\"name\":\"Сериал\"}", OWN).originals().equals(List.of("Orig"));
    }

    void testAnimeFields() throws Exception {
        SearchTitles.Titles t = SearchTitles.parse("{\"original_language\":\"zh\",\"genres\":[{\"id\":10759},{\"id\":16}],"
            + "\"seasons\":[{\"season_number\":0,\"episode_count\":3},{\"season_number\":1,\"episode_count\":12},{\"season_number\":2,\"episode_count\":10}]}", OWN);
        assert t.anime() && t.language().equals("zh") && t.seasons().equals(java.util.Map.of(1, 12, 2, 10)) : t;
        assert !SearchTitles.parse("{\"original_language\":\"ja\",\"genres\":[{\"id\":18}]}", OWN).anime() : "not animated";
        assert !SearchTitles.parse("{\"original_language\":\"en\",\"genres\":[{\"id\":16}]}", OWN).anime() : "not ja/zh/ko";
        assert !OWN.anime() && OWN.seasons().isEmpty();
    }

    void testFailureNeverThrows() {
        SearchTitles.fetch = null;
        SearchTitles.Titles t = SearchTitles.of("movie", 1, "Name", "Orig");
        assert t.shown().equals("Name") && t.originals().equals(List.of("Orig"));
        assert SearchTitles.of("movie", 2, "Name", "").originals().isEmpty();
    }

    void testNonTmdbTypeSkipsFetch() {
        SearchTitles.fetch = u -> { throw new AssertionError("should not fetch " + u); };
        try {
            SearchTitles.Titles t = SearchTitles.of("yani", 42, "OVA", "Orig OVA");
            assert t.shown().equals("OVA") && t.originals().equals(List.of("Orig OVA"));
        } finally {
            SearchTitles.fetch = null;
        }
    }
}
