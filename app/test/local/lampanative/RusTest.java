package local.lampanative;

import java.util.List;

class RusTest {
    void testTwelveCollectionsInThePluginsOrder() {
        List<Categories.Cat> c = Rus.collections("2026-12-08");
        String[] titles = {"Russian films", "Russian series", "Russian cartoons", "Start", "Premier", "KION", "IVI", "Okko",
            "KinoPoisk", "Wink", "STS", "TNT"};
        assert c.size() == titles.length : c.size();
        for (int i = 0; i < titles.length; i++) assert c.get(i).title().equals(titles[i]) : c.get(i);
    }

    void testRussianFilmsSeriesCartoonsAskWhatThePluginAsks() {
        List<Categories.Cat> c = Rus.collections("2026-12-08");
        assert c.get(0).path().equals("discover/movie") && !c.get(0).tv();
        assert c.get(0).query().equals("&sort_by=primary_release_date.desc&with_original_language=ru&vote_average.gte=5"
            + "&vote_average.lte=9.5&primary_release_date.lte=2026-12-08") : c.get(0).query();
        assert c.get(1).path().equals("discover/tv") && c.get(1).tv();
        assert c.get(1).query().equals("&sort_by=first_air_date.desc&with_original_language=ru&air_date.lte=2026-12-08");
        assert c.get(2).query().equals("&sort_by=primary_release_date.desc&vote_average.gte=5&vote_average.lte=9.5"
            + "&with_genres=16&with_original_language=ru&primary_release_date.lte=2026-12-08") : c.get(2).query();
    }

    void testNetworksAreTheirTmdbIdsNewestFirst() {
        List<Categories.Cat> c = Rus.collections("2026-12-08");
        int[] ids = {2493, 2859, 4085, 3923, 3871, 3827, 5806, 806, 1191};
        for (int i = 0; i < ids.length; i++) {
            Categories.Cat n = c.get(3 + i);
            assert n.tv() && n.path().equals("discover/tv") : n;
            assert n.query().equals("&with_networks=" + ids[i] + "&sort_by=first_air_date.desc&air_date.lte=2026-12-08") : n;
        }
    }
}
