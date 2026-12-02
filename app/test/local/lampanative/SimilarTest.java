package local.lampanative;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;

class SimilarTest {
    private final Map<String, String> kept = new HashMap<>();

    private void store() {
        kept.clear();
        Similar.store = new Similar.Store() {
            @Override
            public String get(String slot) {
                return kept.get(slot);
            }

            @Override
            public void put(String slot, String key) {
                if (key == null) kept.remove(slot);
                else kept.put(slot, key);
            }
        };
    }

    private static Online.Candidate c(String key, String level) {
        return new Online.Candidate("T" + key, "O", "2014", "", key, level, key);
    }

    void testKeyAndMatch() {
        assert Similar.key("81482", "t", "2014").equals("81482");
        assert Similar.key("", "Title", "2014").equals("Title/2014") && Similar.key("0", "Title", "").equals("Title/");
        List<Online.Candidate> l = List.of(c("1", "src"), c("2", "src"));
        assert Similar.match(l, "2") == l.get(1) && Similar.match(l, "3") == null && Similar.match(l, null) == null && Similar.match(l, "") == null;
    }

    void testSaveForgetPerCardSourceAndLevel() {
        store();
        Similar.save("movie_1", "Filmix", c("5", "src"));
        Similar.save("movie_1", Similar.KP, c("77", "find"));
        assert Similar.saved("movie_1", "Filmix", "src").equals("5") && Similar.saved("movie_1", "Filmix", "find") == null;
        assert Similar.has("movie_1", "Filmix") && !Similar.has("movie_2", "Filmix") && !Similar.has("movie_1", "Kodik");
        Similar.forget("movie_1", "Filmix");
        assert !Similar.has("movie_1", "Filmix") && Similar.has("movie_1", Similar.KP); // the lookup's one is the sources' shared
        Similar.store = null;
        assert !Similar.has("movie_1", Similar.KP); // no storage: nothing kept, nothing thrown
    }

    void testMergeAndLines() {
        List<Online.Candidate> m = Similar.merge(List.of(c("1", "src"), c("2", "src")), List.of(c("2", "src"), c("3", "src")));
        assert m.size() == 3 && m.get(2).key().equals("3");
        assert Similar.sub(new Online.Candidate("T", "Orig", "2014", "", "k", "src", null)).equals("2014 · Orig");
        assert Similar.sub(new Online.Candidate("T", "", "", "", "k", "src", null)).isEmpty();
        assert Similar.info("Интерстеллар", "Interstellar", 2, 24).equals("Interstellar / Seasons: 2 / Episodes: 24");
        assert Similar.info("A", "A", 0, 0).isEmpty();
    }

    // A source that lists three titles and opens the one it is given (the plugin's search, then find(data[0].id)).
    private static final class Fake implements Online.Provider {
        final AtomicInteger searches = new AtomicInteger();
        final AtomicInteger opened = new AtomicInteger();
        final boolean pages;
        String opens = "";

        Fake(boolean pages) {
            this.pages = pages;
        }

        @Override
        public String name() {
            return "Fake";
        }

        @Override
        public List<Online.Row> find(String title, int season, int episode) {
            return List.of();
        }

        @Override
        public List<Online.Row> find(Film film, Home.Card card, int season, int episode) {
            return Online.replay(this, film, card, season, episode);
        }

        @Override
        public List<Online.Row> find(Film film, Home.Card card, int season, int episode, Online.Candidate pick) {
            Online.leave(name(), null);
            if (pick != null) {
                opened.incrementAndGet();
                opens = (String) pick.data();
                return List.of(new Online.Row("Fake", "x", "v", "1080p", "", "https://x/" + opens, "", Map.of()));
            }
            searches.incrementAndGet();
            Online.leave(name(), new Online.Similars(List.of(c("1", "src"), c("2", "src")),
                pages ? () -> new Online.Similars(List.of(c("2", "src"), c("3", "src")), null) : null));
            return List.of();
        }

        @Override
        public String link(Online.Row row) {
            return row.url();
        }
    }

    private static final Home.Card CARD = new Home.Card(157336, "movie", "Интерстеллар", "2014", "", 0, "", null);
    private static final Film FILM = new Film("Интерстеллар", "Interstellar", "", "", List.of(), List.of(), "", List.of(), "", List.of(), "", List.of());

    void testReplayTakesTheSavedTitleAndOtherwiseLeavesTheList() {
        store();
        Fake p = new Fake(false);
        assert p.find(FILM, CARD, 0, 0).isEmpty();
        Online.Similars left = p.similars();
        assert left != null && left.items().size() == 2 && p.opened.get() == 0 : "nothing saved: the list stays";
        Similar.save("movie_157336", "Fake", left.items().get(1)); // the user picks the second line
        List<Online.Row> rows = p.find(FILM, CARD, 0, 0);
        assert rows.size() == 1 && p.opens.equals("2") && p.similars() == null : "the next find goes straight to the saved title";
        assert p.searches.get() == 2 && p.opened.get() == 1;
        Similar.save("movie_157336", "Fake", c("9", "src")); // a saved title no longer listed: the list again
        assert p.find(FILM, CARD, 0, 0).isEmpty() && p.similars() != null && p.opened.get() == 1;
        Similar.forget("movie_157336", "Fake");
        assert p.find(FILM, CARD, 0, 0).isEmpty() && p.similars().items().size() == 2;
        Similar.save("movie_1", "Fake", c("1", "src")); // another card's choice does not apply
        assert p.find(FILM, CARD, 0, 0).isEmpty();
        Similar.store = null;
    }

    void testReplayFollowsShowMore() {
        store();
        Fake p = new Fake(true);
        p.find(FILM, CARD, 0, 0);
        assert p.similars().items().size() == 3 : "one more page joins the list held, a repeat left out";
        Similar.save("movie_157336", "Fake", c("3", "src")); // on the second page only
        assert p.find(FILM, CARD, 0, 0).size() == 1 && p.opens.equals("3");
        Similar.store = null;
    }

    void testKpDecisionListsTheCandidatesTheImdbNarrowingLeft() {
        JSONArray two = new JSONArray("[{\"filmId\":1,\"nameRu\":\"Фильм\",\"nameEn\":\"Film\",\"year\":\"2014\"},{\"filmId\":2,\"nameRu\":\"Фильм\",\"nameEn\":\"Film\",\"year\":\"2015\"}]");
        KpRatings.Decision d = KpRatings.decide(two, "", List.of("Film"), "Фильм", 2014);
        assert d.id() == 1 : d; // the exact year narrows it to one
        KpRatings.Decision tie = KpRatings.decide(two, "", List.of("Film"), "Фильм", 2017);
        assert tie.id() == 0 && tie.left().size() == 2 && tie.left().get(1).key().equals("2") && tie.left().get(1).data().equals(2)
            && tie.left().get(0).level().equals("find") && tie.left().get(0).title().equals("Фильм") && tie.left().get(0).original().equals("Film") : tie;
        // the imdb id narrows first: the list is what it left
        JSONArray imdb = new JSONArray("[{\"kinopoiskId\":7,\"imdbId\":\"tt1\",\"nameRu\":\"А\",\"year\":2000},{\"kinopoiskId\":8,\"imdbId\":\"tt1\",\"nameRu\":\"Б\",\"year\":2001},{\"kinopoiskId\":9,\"imdbId\":\"tt2\",\"nameRu\":\"В\"}]");
        KpRatings.Decision byImdb = KpRatings.decide(imdb, "tt1", List.of("zzz"), "яяя", 0);
        assert byImdb.id() == 0 && byImdb.left().size() == 2 && byImdb.left().get(0).key().equals("7") : byImdb;
        assert KpRatings.decide(new JSONArray(), "", List.of(), "x", 0).left().isEmpty();
    }

    void testKodikAndAniLibriaCandidates() {
        JSONObject k = new JSONObject("{\"title\":\"Охотник\",\"title_orig\":\"Hunter\",\"year\":2011,\"kinopoisk_id\":\"647602\",\"episodes_count\":148}");
        Online.Candidate kc = KodikRows.candidates(List.of(k)).get(0);
        assert kc.key().equals("647602") && kc.original().equals("Hunter") && kc.year().equals("2011") && kc.info().equals("Hunter / Episodes: 148") && kc.data() == k : kc;
        JSONObject noIds = new JSONObject("{\"title\":\"Охотник\",\"year\":2011,\"imdb_id\":\"tt0\"}");
        assert KodikRows.candidates(List.of(noIds)).get(0).key().equals("tt0");
        JSONArray ani = new JSONArray("[{\"id\":9,\"year\":2020,\"name\":{\"main\":\"Тетрадь\",\"english\":\"Note\"},\"type\":{\"value\":\"TV\"},\"episodes_total\":37},"
            + "{\"id\":10,\"year\":2021,\"name\":{\"main\":\"Фильм\",\"english\":\"Movie\"},\"type\":{\"value\":\"MOVIE\"},\"episodes_total\":1}]");
        List<Online.Candidate> ac = AniLibriaRows.candidates(ani);
        assert ac.size() == 2 && ac.get(0).key().equals("9") && ac.get(0).title().equals("Тетрадь") && ac.get(0).original().equals("Note")
            && ac.get(0).info().equals("Note / Episodes: 37") && ac.get(1).info().equals("Movie") && ac.get(1).data().equals(10) : ac;
    }

    void testClarifiedSearch() {
        Home.Card c = new Home.Card(603, "movie", "Матрица", "1999", "", 0, "");
        Film f = new Film("Матрица", "The Matrix", "1999", "", List.of(), List.of(), "tt0133093", List.of(), "", List.of(), "", List.of());
        Home.Card a = Similar.clarified(c, "Neo");
        Film af = Similar.clarified(f, "Neo");
        assert a.name().equals("Neo") && a.year().isEmpty() && a.id() < 0 && a.id() != Similar.clarified(c, "Trinity").id() : a;
        assert a.id() == Similar.clarified(c, "Neo").id();
        assert af.name().equals("Neo") && af.original().isEmpty() && af.imdb().isEmpty() : af;
    }
}
