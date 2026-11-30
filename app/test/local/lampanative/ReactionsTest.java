package local.lampanative;

import java.util.List;

class ReactionsTest {
    void testCountsInKindOrder() throws Exception {
        int[] c = Reactions.counts("{\"result\":[{\"type\":\"nice\",\"counter\":199},{\"type\":\"fire\",\"counter\":1087}]}");
        assert c[0] == 1087 && c[1] == 199 && c[2] == 0 && c.length == 5;
        assert Reactions.counts("{\"result\":[]}")[0] == 0 && Reactions.counts("{}")[4] == 0;
    }

    void testShortNumbersAndUrls() {
        assert Reactions.shortNumber(999).equals("999") && Reactions.shortNumber(1087).equals("1.1K");
        assert Reactions.shortNumber(2_000_000).equals("2M") && Reactions.shortNumber(12_345).equals("12.3K");
        Home.Card c = new Home.Card(603, "movie", "The Matrix", "1999", "", 0, "");
        assert Reactions.getUrl(c).endsWith("/api/reactions/get/movie_603");
        assert Reactions.addUrl(c, "fire", "u1").endsWith("/api/reactions/add/movie_603/fire?uid=u1");
    }

    void testGivenOncePerKind() {
        String kept = Reactions.with("", "movie_603", "fire");
        kept = Reactions.with(kept, "tv_1", "bore");
        kept = Reactions.with(kept, "movie_603", "nice");
        kept = Reactions.with(kept, "movie_603", "fire");
        assert Reactions.given(kept, "movie_603").equals(List.of("fire", "nice")) : kept;
        assert Reactions.given(kept, "tv_1").equals(List.of("bore")) && Reactions.given(kept, "movie_1").isEmpty();
    }
}
