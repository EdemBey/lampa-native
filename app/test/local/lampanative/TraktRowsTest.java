package local.lampanative;

import java.util.List;

class TraktRowsTest {
    void testTheListsAreCubsShapeOnPages() throws Exception {
        assert TraktRows.collections(2).equals("https://edembey.github.io/lampax-collections/collections/2.json");
        List<MenuLists.Collection> got = MenuLists.collections("""
            {"results":[{"id":55,"title":"best of 2026","backdrop_path":null}],"total_pages":5}""");
        assert got.equals(List.of(new MenuLists.Collection(55, "Best of 2026", ""))) : got;
        assert MenuLists.collectionPic("https://media.trakt.tv/movies/234/medium/fanart.webp").equals("https://media.trakt.tv/movies/234/medium/fanart.webp");
        assert MenuLists.collectionPic("/b.jpg").equals("https://image.tmdb.org/t/p/w500/b.jpg");
        assert MenuLists.collectionPic("") == null;
    }

    void testAListPageIsTmdbPaths() throws Exception {
        assert TraktRows.listPage(55, 3).equals("https://edembey.github.io/lampax-collections/list/55/3.json");
        String page = """
            {"items":["movie/348","tv/70523","person/5","movie/x"],"total_pages":4}""";
        assert TraktRows.items(page).equals(List.of("movie/348", "tv/70523")) : TraktRows.items(page);
        assert TraktRows.pages(page) == 4;
        assert TraktRows.pages("{}") == 1;
    }

    void testTheRouteTakesOnlyNumbers() {
        assert java.util.Arrays.equals(TraktRows.route("/trakt/collection/55", "2"), new int[] {55, 2});
        assert java.util.Arrays.equals(TraktRows.route("/trakt/collection/../x", "2"), new int[] {0, 2});
        assert java.util.Arrays.equals(TraktRows.route("/trakt/collection/55", ""), new int[] {55, 0});
    }
}
