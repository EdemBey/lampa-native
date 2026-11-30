package local.lampanative;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

class YaniTest {
    private static final String LIST = """
        {"response":[
        {"title":"Фрирен","anime_url":"frieren","anime_id":1,"year":2023,"type":{"alias":"tv"},
         "remote_ids":{"myanimelist_id":52991,"shikimori_id":52991,"kp_id":5},"other_titles":["Frieren","Sousou no Frieren","Frieren"],
         "rating":{"average":9.04}},
        {"title":"Фильм","anime_url":"film","anime_id":2,"year":2001,"type":{"alias":"movie"},"remote_ids":null,"other_titles":null,"rating":8.5},
        {"title":"Без адреса","anime_id":3}]}""";

    // answers by url; a url not in it is a network error
    private static Yani.Fetch fake(Map<String, String> answers, List<String> asked) {
        return url -> {
            asked.add(url);
            String a = answers.get(url);
            if (a == null) throw new IOException("no " + url);
            return a;
        };
    }

    void testRequestsAreThePlugins() {
        assert Yani.categoryUrl("sort=top&sort_forward=true").equals("https://api.yani.tv/anime?limit=20&sort=top&sort_forward=true");
        assert Yani.pageUrl("sort=top", 3).equals("https://api.yani.tv/anime?limit=20&offset=40&sort=top");
        assert Yani.pageUrl("sort=top", 1).contains("offset=0");
        assert Yani.feedUrl().equals("https://api.yani.tv/feed");
        assert Yani.recordUrl("frieren").equals("https://api.yani.tv/anime/frieren?need_videos=false");
        assert Yani.armUrl(5).equals("https://arm.haglund.dev/api/v2/ids?source=myanimelist&id=5");
        assert Yani.SECTIONS.size() == 6 && Yani.SECTIONS.get(3).max() == 100;
        assert Yani.pages("sort=top&sort_forward=true") == 5 && Yani.pages("status=ongoing&sort=views&sort_forward=false") > 99999;
        assert Yani.lastPage(19, 1, "x") && Yani.lastPage(20, 5, "sort=top&sort_forward=true") && !Yani.lastPage(20, 4, "sort=top&sort_forward=true");
        assert Yani.random("sort=random") && !Yani.random("sort=top");
    }

    void testListMapsCards() throws Exception {
        List<Yani.Item> l = Yani.list(LIST);
        assert l.size() == 2 : l; // an anime with no address is left out
        Yani.Item a = l.get(0);
        assert a.titles().equals(List.of("Фрирен", "Frieren", "Sousou no Frieren")) : a.titles();
        assert a.mal() == 52991 && a.year() == 2023 && a.tv() && a.score() == 90 && a.type().equals("tv");
        Yani.Item b = l.get(1);
        assert !b.tv() && b.mal() == 0 && b.score() == 85 && b.titles().equals(List.of("Фильм"));
    }

    void testFeedMakesTheSeasonQuery() throws Exception {
        Yani.Feed f = Yani.feed("{\"response\":{\"top_carousel\":{\"season\":4,\"year\":26,\"items\":"
            + "[{\"title\":\"Клевер\",\"anime_url\":\"clover\",\"anime_id\":9,\"year\":null,\"type\":null,\"remote_ids\":null}]}}}");
        assert f.q().equals("season=4&from_year=2026&to_year=2026&sort=views&sort_forward=false") : f.q();
        assert f.items().size() == 1 && f.items().get(0).tv() && f.items().get(0).year() == 0 && f.items().get(0).mal() == 0;
        assert Yani.feed("{\"response\":{\"top_carousel\":{\"season\":4,\"year\":26,\"items\":[]}}}") == null;
    }

    void testFindByMalThroughArm() throws Exception {
        Yani.Item a = Yani.list(LIST).get(0);
        Map<String, String> ans = new LinkedHashMap<>();
        ans.put(Yani.armUrl(52991), "{\"themoviedb\":209867,\"themoviedb-season\":1,\"media\":\"TV\"}");
        ans.put(Yani.tmdbUrl("tv", 209867), "{\"id\":209867,\"poster_path\":\"/p.jpg\",\"backdrop_path\":null,\"genres\":[{\"id\":16},{\"id\":18}]}");
        List<String> asked = new java.util.ArrayList<>();
        Yani.Hit h = Yani.find(a, fake(ans, asked));
        assert h.equals(new Yani.Hit(209867, "tv", "/p.jpg", "", false)) : h;
        assert asked.size() == 2; // arm, then TMDB: no title search
        Home.Card c = Yani.card(a, h);
        assert c.equals(new Home.Card(209867, "tv", "Фрирен", "2023", "/p.jpg", 90, "")) : c;
    }

    void testArmFilmAndSeasonZero() throws Exception {
        Yani.Item a = new Yani.Item("x", List.of("X"), "ova", 2020, 7, "X", 0);
        Map<String, String> ans = new LinkedHashMap<>();
        ans.put(Yani.armUrl(7), "{\"themoviedb\":5,\"media\":\"MOVIE\"}");
        ans.put(Yani.tmdbUrl("movie", 5), "{\"id\":5,\"poster_path\":\"/m.jpg\",\"genres\":[{\"id\":16}]}");
        assert Yani.find(a, fake(ans, new java.util.ArrayList<>())).method().equals("movie");
        ans.put(Yani.armUrl(7), "{\"themoviedb\":5,\"media\":\"MOVIE\",\"themoviedb-season\":0}");
        ans.put(Yani.tmdbUrl("tv", 5), "{\"id\":5,\"poster_path\":\"/t.jpg\",\"genres\":[{\"id\":16}]}");
        Yani.Hit h = Yani.find(a, fake(ans, new java.util.ArrayList<>()));
        assert h.method().equals("tv") && h.loose() : h; // a special inside the show
    }

    void testNotAnimationFallsToTitleSearch() throws Exception {
        Yani.Item a = new Yani.Item("x", List.of("Ёж"), "tv", 2020, 7, "Ёж", 0);
        Map<String, String> ans = new LinkedHashMap<>();
        ans.put(Yani.armUrl(7), "{\"themoviedb\":5,\"media\":\"TV\",\"themoviedb-season\":1}");
        ans.put(Yani.tmdbUrl("tv", 5), "{\"id\":5,\"poster_path\":\"/t.jpg\",\"genres\":[{\"id\":35}]}");
        ans.put(Yani.searchUrl("Ёж"), "{\"results\":[{\"id\":9,\"media_type\":\"tv\",\"genre_ids\":[16],\"first_air_date\":\"2020-04-01\",\"poster_path\":\"/e.jpg\"}]}");
        Yani.Hit h = Yani.find(a, fake(ans, new java.util.ArrayList<>()));
        assert h.id() == 9 && !h.loose() : h;
    }

    void testTmdb404FallsToTitleSearchOtherErrorsDoNot() throws Exception {
        Yani.Item a = new Yani.Item("x", List.of("Ёж"), "tv", 2020, 7, "Ёж", 0);
        Map<String, String> ans = new LinkedHashMap<>();
        ans.put(Yani.armUrl(7), "{\"themoviedb\":5,\"media\":\"TV\",\"themoviedb-season\":1}");
        ans.put(Yani.searchUrl("Ёж"), "{\"results\":[{\"id\":9,\"media_type\":\"tv\",\"genre_ids\":[16],\"first_air_date\":\"2020-04-01\",\"poster_path\":\"/e.jpg\"}]}");
        Yani.Fetch gone = url -> {
            if (url.equals(Yani.tmdbUrl("tv", 5))) throw new Net.Status(404);
            return fake(ans, new java.util.ArrayList<>()).get(url);
        };
        assert Yani.find(a, gone).id() == 9;
        try {
            Yani.find(a, url -> {
                if (url.equals(Yani.tmdbUrl("tv", 5))) throw new Net.Status(503);
                return ans.get(url);
            });
            assert false;
        } catch (IOException e) {
            // not known now: nothing is kept
        }
    }

    void testFeedItemAsksItsRecordFirst() throws Exception {
        Yani.Item a = new Yani.Item("clover", List.of("Клевер"), "", 0, 0, "Клевер", 0);
        Map<String, String> ans = new LinkedHashMap<>();
        ans.put(Yani.recordUrl("clover"), "{\"response\":{\"remote_ids\":{\"myanimelist_id\":0,\"shikimori_id\":34}}}");
        ans.put(Yani.armUrl(34), "{\"themoviedb\":7,\"media\":\"TV\",\"themoviedb-season\":1}");
        ans.put(Yani.tmdbUrl("tv", 7), "{\"id\":7,\"poster_path\":\"/c.jpg\",\"genres\":[{\"id\":16}]}");
        List<String> asked = new java.util.ArrayList<>();
        assert Yani.find(a, fake(ans, asked)).id() == 7;
        assert asked.get(0).equals(Yani.recordUrl("clover")) : asked;
    }

    void testTitleSearchPicksYearThenType() throws Exception {
        Yani.Item a = new Yani.Item("", List.of("Фильм", "Film"), "movie", 2001, 0, "Фильм", 0);
        assert Yani.queries(a).equals(List.of("Film", "Фильм")); // the others first, the first last
        Map<String, String> ans = new LinkedHashMap<>();
        // a series of another year, a film of the year: the film is the one
        ans.put(Yani.searchUrl("Film"), "{\"results\":[{\"id\":1,\"media_type\":\"movie\",\"genre_ids\":[16],\"release_date\":\"1999-01-01\",\"poster_path\":\"/a\"},"
            + "{\"id\":2,\"media_type\":\"movie\",\"genre_ids\":[16],\"release_date\":\"2001-07-20\",\"poster_path\":\"/b\"},"
            + "{\"id\":3,\"media_type\":\"movie\",\"genre_ids\":[28],\"release_date\":\"2001-07-20\"}]}");
        Yani.Hit h = Yani.byTitle(a, fake(ans, new java.util.ArrayList<>()));
        assert h.id() == 2 && h.method().equals("movie") && !h.loose() : h;
    }

    void testLooseWhenNoYearAndNoneAtAll() throws Exception {
        Yani.Item a = new Yani.Item("", List.of("Нарут", "Naruto"), "tv", 2002, 0, "Нарут", 0);
        Map<String, String> ans = new LinkedHashMap<>();
        ans.put(Yani.searchUrl("Naruto"), "{\"results\":[{\"id\":5,\"media_type\":\"tv\",\"genre_ids\":[16],\"first_air_date\":\"2017-04-01\",\"poster_path\":\"/b\"}]}");
        ans.put(Yani.searchUrl("Нарут"), "{\"results\":[]}");
        Yani.Hit h = Yani.byTitle(a, fake(ans, new java.util.ArrayList<>()));
        assert h.id() == 5 && h.loose() : h; // a same-type guess, marked
        assert Yani.byTitle(new Yani.Item("", List.of("Zzz"), "tv", 2002, 0, "Zzz", 0), fake(Map.of(Yani.searchUrl("Zzz"), "{\"results\":[]}"), new java.util.ArrayList<>())) == null;
    }

    void testSeriesTriesItsBaseName() {
        Yani.Item a = new Yani.Item("", List.of("Фрирен 2", "Магия: Смертельная миграция"), "tv", 2024, 0, "x", 0);
        assert Yani.queries(a).equals(List.of("Магия: Смертельная миграция", "Фрирен 2", "Магия", "Фрирен")) : Yani.queries(a);
        Yani.Item movie = new Yani.Item("", List.of("Фрирен 2"), "movie", 2024, 0, "x", 0);
        assert Yani.queries(movie).equals(List.of("Фрирен 2"));
    }

    void testAFailedTmdbCallIsNotKnown() {
        Yani.Item a = new Yani.Item("", List.of("Q"), "tv", 2020, 0, "Q", 0);
        try {
            Yani.byTitle(a, fake(Map.of(), new java.util.ArrayList<>()));
            assert false;
        } catch (IOException e) {
            // nothing is kept for it
        }
    }

    void testCacheRoundTripAndCap() throws Exception {
        Map<String, Yani.Hit> m = new LinkedHashMap<>();
        m.put("a", new Yani.Hit(1, "tv", "/p", "/b", true));
        m.put("b", null);
        Map<String, Yani.Hit> back = Yani.decode(Yani.encode(m));
        assert back.equals(m) && back.containsKey("b") && back.get("b") == null : back;
        assert Yani.encode(m).contains("\"b\":0");
        assert Yani.decode("not json").isEmpty();
        Map<String, Yani.Hit> big = new LinkedHashMap<>();
        for (int i = 0; i <= Yani.CAP; i++) big.put("k" + i, null);
        Yani.remember(big, java.util.Collections.singletonMap("new", new Yani.Hit(2, "movie", "", "", false)));
        assert big.size() == Yani.CAP && big.containsKey("new") && !big.containsKey("k0") && big.containsKey("k2") : big.size(); // the oldest go
        Yani.remember(m, java.util.Collections.singletonMap("c", null));
        assert m.size() == 3;
    }

    void testNoPosterNoCard() {
        Yani.Item a = new Yani.Item("x", List.of("X"), "tv", 2020, 0, "X", 70);
        assert Yani.card(a, new Yani.Hit(1, "tv", "", "", false)) == null && Yani.card(a, null) == null;
    }
}
