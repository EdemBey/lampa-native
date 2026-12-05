package local.lampanative;

import java.util.List;

class PersonTest {
    void testParsesThePage() throws Exception {
        Person p = Person.parse("""
            {"line": "Born 1953 (73) · Navan, Ireland", "about": "An Irish actor.",
             "rows": [["Best rated", [[20, "tv", "MobLand", "2025", "/p.jpg", 86, ""]]],
             ["Films", [[1, "movie", "GoldenEye", "1995", "/g.jpg", 69, "/b.jpg"]]]]}""");
        assert p.equals(new Person("Born 1953 (73) · Navan, Ireland", "An Irish actor.",
            List.of(new Home.Row("Best rated", List.of(new Home.Card(20, "tv", "MobLand", "2025", "/p.jpg", 86, ""))),
                new Home.Row("Films", List.of(new Home.Card(1, "movie", "GoldenEye", "1995", "/g.jpg", 69, "/b.jpg"))))))
            : p;
    }

    void testUrl() {
        assert Person.url(517).equals(Home.worker + "/person/517?v=2") : Person.url(517);
    }

    // Every genre on Search makes a slug the worker has (GENRE_PAGES')
    void testGenreSlugs() {
        for (String g : Search.GENRES) {
            assert Person.Filters.START.url(g, 1).matches(".*/discover/[a-z]+(-[a-z]+)?\\?type=.*") : g;
        }
    }

    // A genre with filters: the worker's URL and the line saying what the page shows.
    void testFilters() throws Exception {
        Person.Filters f = new Person.Filters(false, "2010", "", "70", "best");
        assert f.url("Science fiction", 2).endsWith("/discover/science-fiction?type=movie&years=2010&country=&score=70"
            + "&sort=best&page=2") : f.url("Science fiction", 2);
        assert f.line(true).equals("Films from the 2010s scored 70 and up, best first, without what you watched") : f.line(true);
        assert new Person.Filters(true, "older", "GB", "", "new").line(false)
            .equals("Series made in United Kingdom before 1980, newest first");
        assert Person.Filters.START.line(false).equals("Films, best first");
        assert Person.Filters.label(Person.Filters.YEARS, "1990").equals("1990s");
        Person.Found found = Person.Found.parse("{\"cards\":[[1,\"movie\",\"Prisoners\",\"2013\",\"/p.jpg\",81,\"\"]],\"pages\":9}");
        assert found.pages() == 9 && found.cards().get(0).name().equals("Prisoners") : found;
    }

    // Workerless Discover (Side menu Movies/Series/Cartoons/Catalog): direct TMDB discover URL and response parsing.
    void testWorkerlessDiscover() throws Exception {
        String u = new Person.Filters(false, "2020", "US", "70", "popular").tmdbUrl("Science fiction", 2);
        assert u.startsWith(Workerless.API + "discover/movie?") && u.contains("with_genres=878")
            && u.contains("with_origin_country=US") && u.contains("vote_average.gte=7.0")
            && u.contains("sort_by=popularity.desc") && u.contains("page=2") : u;
        String tvAll = new Person.Filters(true, "", "", "", "best").tmdbUrl("", 1);
        assert tvAll.startsWith(Workerless.API + "discover/tv?") && !tvAll.contains("with_genres=") : tvAll;
        Person.Found parsed = Person.Found.parseTmdb("""
            {"total_pages": 12, "results": [
              {"id": 603, "title": "The Matrix", "release_date": "1999-03-30", "poster_path": "/m.jpg",
               "vote_average": 8.2, "backdrop_path": "/mb.jpg"},
              {"id": 999, "title": "No Poster"}
            ]}""", false);
        assert parsed.pages() == 12 && parsed.cards().size() == 1 : parsed;
        assert parsed.cards().get(0).equals(new Home.Card(603, "movie", "The Matrix", "1999", "/m.jpg", 82, "/mb.jpg"));
        // CUB's anime rows mix films into a series list: each is what its own fields say, as Lampa opens it
        Person.Found mixed = Person.Found.parseTmdb("""
            {"results": [
              {"id": 13916, "name": "Death Note", "original_name": "デスノート", "first_air_date": "2006-10-04", "poster_path": "/d.jpg"},
              {"id": 51482, "title": "Death Note Relight", "original_title": "DEATH NOTE リライト", "release_date": "2007-08-31",
               "poster_path": "/r.jpg"}
            ]}""", true);
        assert mixed.cards().get(0).type().equals("tv") && mixed.cards().get(1).type().equals("movie")
            && mixed.cards().get(1).name().equals("Death Note Relight") && mixed.cards().get(1).year().equals("2007") : mixed;
    }

    void testWorkerlessPerson() throws Exception {
        assert Person.tmdbUrl(3223).contains("person/3223?") && Person.tmdbUrl(3223).contains("combined_credits");
        Person p = Person.parse("""
            {"birthday":"1965-04-04","place_of_birth":"New York, USA","biography":"American actor.",
             "combined_credits":{"cast":[
               {"id":1726,"media_type":"movie","title":"Iron Man","release_date":"2008-04-30","poster_path":"/im.jpg",
                "vote_average":7.6,"vote_count":25000,"popularity":95.0,"backdrop_path":"/imb.jpg"}
             ]}}""");
        assert p.line().equals("Born 1965 · New York, USA") && p.rows().size() == 1 : p;
        assert p.rows().get(0).title().equals("Films") && p.rows().get(0).cards().get(0).name().equals("Iron Man") : p;
    }

    // Lampa lists genres per kind: no Horror/Romance/Thriller/History/Music on series, no Kids on films, no stand-ins.
    void testGenresPerKind() {
        Person.Filters tv = new Person.Filters(true, "", "", "", "best"), film = Person.Filters.START;
        assert !Person.Filters.has("Horror", true) && Person.Filters.has("Horror", false);
        assert Person.Filters.has("Kids", true) && !Person.Filters.has("Kids", false) && Person.Filters.has("", true);
        assert film.tmdbUrl("Horror", 1).contains("with_genres=27");
        assert tv.tmdbUrl("Kids", 1).contains("with_genres=10762");
    }
}
