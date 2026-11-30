package local.lampanative;

import java.util.List;

class WikiTest {
    static final String HITS = """
        {"query":{"search":[
         {"title":"Iron Man (soundtrack)","snippet":"the soundtrack album"},
         {"title":"Iron Man (2008 film)","snippet":"a 2008 American <span>superhero film</span>"},
         {"title":"Iron Man","snippet":"Iron Man may refer to:"},
         {"title":"Iron Man 2","snippet":"a 2010 film"}]}}""";

    void testRankingPutsTheFilmFirstAndDropsTheRest() throws Exception {
        List<Wiki.Hit> hits = Wiki.rank(HITS, "Iron Man", "2008", "film");
        assert !hits.isEmpty() && hits.get(0).title().equals("Iron Man (2008 film)") : hits;
        assert hits.stream().noneMatch(h -> h.title().equals("Iron Man")) : hits; // the disambiguation page
        assert hits.get(hits.size() - 1).title().contains("soundtrack") : hits; // kept, as the plugin does, but last
    }

    void testANumberInTheTitleIsNotAWrongYear() throws Exception {
        String hits = "{\"query\":{\"search\":[{\"title\":\"Blade Runner 2049\",\"snippet\":\"a 2017 American <span>science fiction film</span>\"}]}}";
        assert !Wiki.rank(hits, "Blade Runner 2049", "2017", "film").isEmpty();
    }

    void testUrlsAndTitles() {
        assert Wiki.searchUrl("Iron Man", "2008", "film").contains("srsearch=Iron+Man+2008+film");
        assert Wiki.titles("Iron Man", "Iron-Man!").equals(List.of("Iron-Man", "Iron Man")) : Wiki.titles("Iron Man", "Iron-Man!");
        assert Wiki.clean("  Spider-Man: Brand  New Day ").equals("Spider-Man Brand New Day");
        assert Wiki.suffix(true, false).equals("series") && Wiki.suffix(false, true).equals("animation");
    }

    void testExtractAndMerge() throws Exception {
        assert Wiki.extract("{\"query\":{\"pages\":{\"123\":{\"extract\":\"Iron Man is a film.\\n\"}}}}").equals("Iron Man is a film.");
        assert Wiki.merge(List.of(List.of(new Wiki.Hit("A", 5), new Wiki.Hit("B", 9)), List.of(new Wiki.Hit("A", 7))))
            .equals(List.of("B", "A"));
    }

    void testPartsMakeHeadingsAndDropEmptyAndTail() {
        String x = "Intro text.\n\n\n== Plot ==\nThe plot.\n\n== Empty ==\n\n== Cast ==\n=== Leads ===\nA, B.\n\n"
            + "== See also ==\nOther.\n=== Lists ===\nL.\n== References ==\n";
        List<Wiki.Part> p = Wiki.parts(x);
        assert p.toString().equals("[Part[text=Intro text., level=0], Part[text=Plot, level=2], Part[text=The plot., level=0],"
            + " Part[text=Cast, level=2], Part[text=Leads, level=3], Part[text=A, B., level=0]]") : p;
    }
}
