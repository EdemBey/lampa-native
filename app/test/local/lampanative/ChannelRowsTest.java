package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.json.JSONObject;

class ChannelRowsTest {
    private static Home.Card card(int id, String type) {
        return new Home.Card(id, type, "T" + id, "2024", "/p.jpg", 74, "/b.jpg");
    }

    private static LocalMine mine() {
        LocalMine m = new LocalMine();
        long t = 1000;
        for (Home.Card c : List.of(card(1, "movie"), card(2, "tv"))) {
            m.handle(true, "/mine/history/" + c.type() + "/" + c.id(), "", new byte[0], c, t++);
        }
        m.handle(true, "/mine/book/movie/3", "", new byte[0], card(3, "movie"), t++);
        m.handle(true, "/mine/viewed/movie/1", "", new byte[0], null, t++);
        m.handle(true, "/mine/viewed/tv/9", "", new byte[0], null, t);
        return m;
    }

    void testEachChannelHasItsList() {
        LocalMine m = mine();
        assert ChannelRows.cards(m, "history").equals(List.of(card(2, "tv"), card(1, "movie"))); // newest first
        assert ChannelRows.cards(m, "book").equals(List.of(card(3, "movie")));
        assert ChannelRows.cards(m, "like").isEmpty() && ChannelRows.cards(m, "wath").isEmpty();
    }

    // A mark holds only "tv_9": the card a list has, else one with no name, which TMDB is asked for
    void testMarksTakeTheCardAListHas() {
        List<Home.Card> v = ChannelRows.cards(mine(), "viewed");
        assert v.size() == 2 && v.get(0).id() == 9 && v.get(0).type().equals("tv") && v.get(0).name().isEmpty() : v;
        assert v.get(1).equals(card(1, "movie"));
        assert ChannelRows.cards(mine(), "thrown").isEmpty();
    }

    void testAMarkOfAnotherSourceIsLeftOut() throws Exception {
        JSONObject dump = new JSONObject("{\"bookmarks\":[{\"type\":\"look\",\"card_type\":\"tv\",\"card_id\":\"kp12\",\"time\":1},"
            + "{\"type\":\"look\",\"card_type\":\"tv\",\"card_id\":\"5\",\"time\":2}]}");
        List<Home.Card> look = ChannelRows.cards(new LocalMine().view(LocalMine.cloud(dump)), "look");
        assert look.size() == 1 && look.get(0).id() == 5 : look;
    }

    void testAChannelIsCapped() {
        LocalMine m = new LocalMine();
        for (int i = 1; i <= 60; i++) m.handle(true, "/mine/book/movie/" + i, "", new byte[0], card(i, "movie"), i);
        assert ChannelRows.cards(m, "book").size() == ChannelRows.MAX && ChannelRows.cards(m, "book").get(0).id() == 60;
    }

    private static String rec(int id, String date, double vote, double popularity) {
        return "{\"id\":" + id + ",\"title\":\"R" + id + "\",\"media_type\":\"movie\",\"release_date\":\"" + date
            + "\",\"poster_path\":\"/p.jpg\",\"vote_average\":" + vote + ",\"popularity\":" + popularity + "}";
    }

    // Recs.kt's filters (rating > 6, popularity > 4), recomends.js's (20 years), nothing watched, a title once
    void testRecommendations() throws Exception {
        JSONObject a = new JSONObject("{\"results\":[" + String.join(",", rec(10, "2024-01-01", 7, 9), rec(11, "2024-01-01", 5.9, 9),
            rec(12, "2024-01-01", 7, 3), rec(13, "1999-01-01", 8, 9), rec(1, "2024-01-01", 8, 9), rec(14, "", 8, 9)) + "]}");
        JSONObject b = new JSONObject("{\"results\":[" + rec(10, "2024-01-01", 7, 9) + "," + rec(15, "2020-01-01", 7, 9) + "]}");
        List<Home.Card> got = new ArrayList<>(ChannelRows.recs(List.of(a, b), Set.of("movie_1"), 2026, new Random(1)));
        assert got.equals(ChannelRows.recs(List.of(a, b), Set.of("movie_1"), 2026, new Random(1))); // the same all day
        got.sort(java.util.Comparator.comparingInt(Home.Card::id));
        assert got.stream().map(Home.Card::id).toList().equals(List.of(10, 15)) : got;
    }

    void testWhatRemovingOnTheLauncherDoes() {
        Map<String, String> want = Map.of("history", "unhistory", "book", "unbook", "like", "unlike", "wath", "unwath",
            "viewed", "none", "thrown", "none", "recs", "");
        want.forEach((kind, list) -> {
            assert ChannelRows.removal(kind).equals(list) : kind;
        });
    }

    void testATitleTakenOffTheLauncherStaysOff() {
        List<Home.Card> list = List.of(card(1, "movie"), card(2, "movie"), card(3, "movie"), card(4, "movie"));
        // 1 is there, 2 was just taken off, 3 before that, 4 is new in the list; 9 left the list
        assert ChannelRows.hidden(Set.of("movie_1", "movie_2"), Set.of("movie_1"), Set.of("movie_3", "movie_9"), list)
            .equals(Set.of("movie_2", "movie_3"));
        assert ChannelRows.hidden(Set.of(), Set.of(), Set.of(), list).isEmpty(); // a first write
    }

    void testInfoLine() {
        assert ChannelRows.info(card(1, "movie"), "TV Series").equals("7.4");
        assert ChannelRows.info(card(1, "tv"), "TV Series").equals("7.4 · TV Series");
        assert ChannelRows.info(new Home.Card(1, "movie", "A", "", "", 0, ""), "TV Series").isEmpty();
    }
}
