package local.lampanative;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONException;

class KpPopularTest {
    void testWhichRowsAreKinopoisks() {
        List<String> got = new ArrayList<>();
        for (String kind : Shelves.LISTS) for (Categories.Cat c : Shelves.rows(kind, LocalDate.of(2026, 12, 31))) {
            if (!KpPopular.list(c).isEmpty()) got.add(kind + " " + c.title() + " " + KpPopular.list(c));
            assert CountryRows.ask(c, "RU") == null : "Russia's are never JustWatch's";
        }
        assert got.equals(List.of("home Popular films films", "home Popular series series", "home Popular TV shows shows", "movie Popular films", "movie New newFilms",
            "tv Popular series", "tv New newSeries", "tv This week weekSeries", "shows Popular shows", "shows New newShows", "shows This week weekShows")) : got;
    }

    void testAPageOfTheMirrorsList() throws Exception {
        String json = "{\"films\":[1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20,21],\"weekShows\":[7]}";
        KpPopular.Page first = KpPopular.page(json, "films", 1);
        assert first.paths().size() == 20 && first.paths().get(0).equals("movie/1") && !first.last() : first;
        assert KpPopular.page(json, "films", 2).equals(new KpPopular.Page(List.of("movie/21"), true));
        assert KpPopular.page(json, "weekShows", 1).equals(new KpPopular.Page(List.of("tv/7"), true));
        try {
            KpPopular.page(json, "shows", 1);
            assert false : "a list the mirror doesn't have is TMDB's";
        } catch (JSONException e) {
            // as it should
        }
    }
}
