package local.lampanative;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What the left menu's Persons, Favorites and Filter screens ask TMDB and read back, with no android.* (MenuListsTest).
 * The Filter's options and its request are the core's (app.min.js data$3 and queryForTMDB, ~line 10190-10810).
 */
final class MenuLists {
    private MenuLists() {}

    /** A popular person: the cast row's shape (photo path, name, role) plus the TMDB id. */
    record Who(int id, String name, String role, String photo) {}

    static String peopleUrl(int page) {
        return Workerless.API + "person/popular?language=" + Workerless.LANG + "&page=" + page + "&api_key=" + Workerless.key();
    }

    // TMDB's person/popular: the ones with a photo (a card with no picture is a gray square).
    static List<Who> people(String json) throws JSONException {
        JSONArray a = new JSONObject(json).optJSONArray("results");
        List<Who> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject p = a.optJSONObject(i);
            if (p == null || Home.path(p, "profile_path").isEmpty() || p.optInt("id") <= 0) continue;
            out.add(new Who(p.optInt("id"), p.optString("name"), p.optString("known_for_department"), Home.path(p, "profile_path")));
        }
        return out;
    }

    // A saved title's own card (a mark holds only "movie_603").
    static String cardUrl(String key) {
        int u = key.indexOf('_');
        return Workerless.API + key.substring(0, u) + "/" + key.substring(u + 1) + "?language=" + Workerless.LANG
            + "&api_key=" + Workerless.key();
    }

    static Home.Card card(String json, String type) throws JSONException {
        JSONObject m = new JSONObject(json);
        m.getInt("id"); // a card without one is an error, not id 0
        return Home.Card.tmdb(m, type);
    }

    // The keys of a mark ("movie_603" → "viewed"), newest last as LocalMine keeps them, at most max, newest first.
    static List<String> keysOf(java.util.Map<String, String> marks, String mark, int max) {
        List<String> all = new ArrayList<>();
        for (java.util.Map.Entry<String, String> e : marks.entrySet()) if (e.getValue().equals(mark)) all.add(e.getKey());
        java.util.Collections.reverse(all);
        return all.subList(0, Math.min(max, all.size()));
    }

    // Releases (the core's relise(), app.min.js ~43998): CUB's public TMDB mirror, 20 a page, films and series mixed
    // (a series has a name / first_air_date); its titles are CUB's own (Russian), the card opened is TMDB's.
    static String releasesUrl(int page) {
        return Hosts.CUB_TMDB.url() + "?sort=releases&results=20&page=" + page;
    }

    static Person.Found releases(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        JSONArray a = o.optJSONArray("results");
        List<Home.Card> cards = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject m = a.optJSONObject(i);
            if (m == null || Home.path(m, "poster_path").isEmpty() || m.optInt("id") <= 0) continue;
            boolean tv = !m.isNull("first_air_date") || !m.isNull("name"); // CUB's collections send a film's "name": null
            cards.add(Home.Card.tmdb(m, tv ? "tv" : "movie"));
        }
        return new Person.Found(cards, Math.min(500, Math.max(1, o.optInt("total_pages", 1))));
    }

    // ---- Collections (the owner's ask, 2026-12-08) ----

    // Lampa has no Collections page today; its CUB source's main() (app.min.js ~44159-44183) asks this list and shows
    // each one's films ('collections/' + id through CUB's TMDB mirror) titled capitalizeFirstLetter(title). Here the
    // list is a grid of Lampa's collection cards (card--collection: the backdrop at w500, the title, no year), 20 a page.
    record Collection(int id, String title, String backdrop) {}

    // Collections' source: Settings → Interface plugins ("cub", "trakt", "list:<id>" of an installed plugin that is data); never chosen
    // or gone, CUB in Russian and Trakt's popular lists (English) otherwise. null: CUB, else the files of a ListSource.
    static ListSource source(String chosen, boolean ru, List<PluginIndex.Entry> lists) {
        if (chosen.equals("cub")) return null;
        if (chosen.equals("trakt")) return ListSource.TRAKT;
        if (chosen.startsWith("list:")) {
            for (PluginIndex.Entry e : lists) {
                ListSource s = e.id().equals(chosen.substring(5)) && e.part().equals("lists") ? ListSource.of(e.id(), e.name(), e.data()) : null;
                if (s != null) return s;
            }
        }
        return ru ? null : ListSource.TRAKT;
    }

    static String collectionsUrl(int page, ListSource source) {
        return source != null ? source.collections(page) : Hosts.CUB.url() + "collections/list?category=new&page=" + page;
    }

    static List<Collection> collections(String json) throws JSONException {
        JSONArray a = new JSONObject(json).optJSONArray("results");
        List<Collection> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length() && out.size() < ListSource.MAX_COLLECTIONS; i++) {
            JSONObject c = a.optJSONObject(i);
            String t = c == null ? "" : c.optString("title").trim();
            if (c == null || c.optInt("id") <= 0 || t.isEmpty()) continue;
            String pic = Home.path(c, "backdrop_path");
            out.add(new Collection(c.optInt("id"), Character.toUpperCase(t.charAt(0)) + (t.length() > 100 ? t.substring(1, 100) : t.substring(1)), pic.length() > 300 ? "" : pic));
        }
        return out;
    }

    // A card's picture: CUB's TMDB backdrop at w500 (card--collection's getPosterPath), or Trakt's full fanart URL.
    static String collectionPic(String backdrop) {
        return backdrop.isEmpty() ? null : backdrop.startsWith("https://") ? backdrop : "https://image.tmdb.org/t/p/w500" + backdrop;
    }

    // One page of a collection's films and series (MenuLists.releases reads it).
    // Another source than Trakt's carries its base: Workerless reads that source's list page, and only from an address that passes ListSource.at.
    static String collectionPage(int id, int page, ListSource source) {
        if (source == null) return Categories.cub() + "collections/" + id + "?page=" + page;
        return "/trakt/collection/" + id + "?page=" + page + (source == ListSource.TRAKT ? "" : "&base=" + Url.enc(source.base()));
    }

    // ---- Filter (the core's) ----

    // [query, label]: "8" is vote_average.gte=8, "6-8" gte 6 and lte 8; "" any
    static final String[][] RATINGS = {{"", "Any"}, {"8", "Rating from 8"}, {"6", "Rating from 6"}, {"4", "Rating from 4"},
        {"2", "Rating from 2"}, {"1-3", "Rating from 1 to 3"}, {"3-6", "Rating from 3 to 6"}, {"6-8", "Rating from 6 to 8"},
        {"8-9", "Rating from 8 to 9"}};
    static final String[][] GENRES_MOVIE = {{"28", "Action"}, {"12", "Adventures"}, {"16", "Cartoon"}, {"35", "Comedy"},
        {"80", "Crime"}, {"99", "Documentary"}, {"18", "Drama"}, {"10751", "Family"}, {"14", "Fantasy"}, {"36", "Story"},
        {"27", "Horror"}, {"10402", "Music"}, {"9648", "Detective"}, {"10749", "Melodrama"}, {"878", "Fiction"},
        {"10770", "TV film"}, {"53", "Thriller"}, {"10752", "Military"}, {"37", "Western"}};
    static final String[][] GENRES_TV = {{"10759", "Action & Adventure"}, {"16", "Cartoon"}, {"35", "Comedy"}, {"80", "Crime"},
        {"99", "Documentary"}, {"18", "Drama"}, {"10751", "Family"}, {"10762", "Children"}, {"9648", "Detective"},
        {"10763", "News"}, {"10764", "Reality show"}, {"10765", "Sci-Fi and Fantasy"}, {"10766", "Soap opera"},
        {"10767", "Talk show"}, {"10768", "War and Politics"}, {"37", "Western"}};
    static final String[][] LANGS = {{"ru", "Russian"}, {"uk", "Ukrainian"}, {"en", "English"}, {"be", "Belarusian"},
        {"zh|cn", "Chinese"}, {"ja", "Japanese"}, {"ko", "Korean"}, {"af", "Afrikaans"}, {"sq", "Albanian"}, {"ar", "Arabic"},
        {"az", "Azerbaijani"}, {"hy", "Armenian"}, {"ba", "Bashkir"}, {"bg", "Bulgarian"}, {"bn", "Bengali"}, {"bs", "Bosnian"},
        {"ca", "Catalan"}, {"ce", "Chechen"}, {"cs", "Czech"}, {"da", "Danish"}, {"ka", "Georgian"}, {"de", "German"},
        {"el", "Greek"}, {"es", "Spanish"}, {"et", "Estonian"}, {"fa", "Persian"}, {"fi", "Finnish"}, {"fr", "French"},
        {"ga", "Irish"}, {"gl", "Galician"}, {"gn", "Guarani"}, {"he", "Hebrew"}, {"hi", "Hindi"}, {"hr", "Croatian"},
        {"hu", "Hungarian"}, {"id", "Indonesian"}, {"is", "Icelandic"}, {"it", "Italian"}, {"kk", "Kazakh"}, {"ks", "Kashmiri"},
        {"ku", "Kurdish"}, {"ky", "Kirghiz"}, {"lt", "Lithuanian"}, {"lv", "Latvian"}, {"mi", "Maori"}, {"mk", "Macedonian"},
        {"mn", "Mongolian"}, {"mt", "Maltese"}, {"no|nb|nn", "Norwegian"}, {"ne", "Nepali"}, {"nl", "Dutch (Nederlands)"},
        {"pa", "Punjabi"}, {"pl", "Polish"}, {"ps", "Pushto"}, {"pt", "Portuguese"}, {"ro", "Romanian"}, {"si", "Sinhalese"},
        {"sk", "Slovak"}, {"sl", "Slovenian"}, {"sm", "Samoan"}, {"so", "Somali"}, {"sr", "Serbian"}, {"sv", "Swedish"},
        {"sw", "Swahili"}, {"ta", "Tamil"}, {"tg", "Tajik"}, {"th", "Thai"}, {"tk", "Turkmen"}, {"tr", "Turkish"},
        {"tt", "Tatar"}, {"ur", "Urdu"}, {"uz", "Uzbek"}, {"vi", "Vietnamese"}, {"yi", "Yiddish"}};

    // The core's year list: Any, this year and the four before, then 5-year spans written "end+5-end" (as the core does).
    static List<String> years(int now) {
        List<String> out = new ArrayList<>();
        out.add("Any");
        for (int a = 0; a < 5; a++) out.add(String.valueOf(now - a));
        for (int i = 95; i > 0; i -= 5) {
            int end = now - (99 - i);
            out.add((end + 5) + "-" + end);
        }
        return out;
    }

    /** The choices: cat (a Kinds.Kind's id), rating (a RATINGS' query), genres (ids) and langs (codes) set, year ("" any,
     * a year, or a span from years()). */
    record Filter(String cat, String rating, Set<String> genres, Set<String> langs, String year, String sort, Set<String> not) {
        static final Filter START = new Filter("movie", "", Set.of(), Set.of(), "");

        Filter(String cat, String rating, Set<String> genres, Set<String> langs, String year) {
            this(cat, rating, genres, langs, year, "", Set.of());
        }

        boolean tv() {
            return kind().tv();
        }

        Filter with(String cat, String rating, Set<String> genres, Set<String> langs, String year) {
            return new Filter(cat, rating, genres, langs, year, sort, not);
        }

        Filter sorted(String sort) {
            return new Filter(cat, rating, genres, langs, year, sort, not);
        }

        Filter without(Set<String> not) {
            return new Filter(cat, rating, genres, langs, year, sort, not);
        }

        // The country whose popularity it goes by (Popular); "" none
        String popularIn() {
            return sort.startsWith(IN) ? sort.substring(IN.length()) : "";
        }

        // The years asked, {from, to}; 0 any
        int[] years() {
            if (year.isEmpty()) return new int[] {0, 0};
            String[] y = year.split("-"); // a span is written "end-start"
            return new int[] {Integer.parseInt(y[y.length - 1]), Integer.parseInt(y[0])};
        }

        // Whether a title is what the filter asks for, by TMDB's details of it with its keywords: where the list is not discover's.
        boolean keeps(JSONObject m) {
            Kinds.Kind k = kind();
            Set<String> has = new java.util.HashSet<>(), words = new java.util.HashSet<>();
            JSONArray g = m.optJSONArray("genres");
            for (int i = 0; g != null && i < g.length(); i++) if (g.optJSONObject(i) != null) has.add(g.optJSONObject(i).optString("id"));
            JSONObject w = m.optJSONObject("keywords");
            JSONArray all = w == null ? null : w.optJSONArray(tv() ? "results" : "keywords");
            for (int i = 0; all != null && i < all.length(); i++) if (all.optJSONObject(i) != null) words.add(all.optJSONObject(i).optString("id"));
            String lang = m.optString("original_language");
            if (m.optBoolean("adult") || !java.util.Collections.disjoint(words, List.of(TmdbGuard.WITHOUT.substring(TmdbGuard.WITHOUT.indexOf('=') + 1).split(",")))) return false;
            if (noAnime() && (lang.equals(k.drop()) || words.stream().anyMatch(x -> Kinds.in(k.keywords(), x)))) return false;
            if (has.stream().anyMatch(x -> Kinds.in(k.without(), x))) return false;
            if (k.anyOf() ? has.stream().noneMatch(x -> genres.isEmpty() ? Kinds.in(k.with(), x) : genres.contains(x))
                : !has.containsAll(genres) || !k.with().isEmpty() && !has.containsAll(List.of(k.with().split(",")))) return false;
            if (!langs.isEmpty() || !k.lang().isEmpty()) {
                boolean one = lang.equals(k.lang());
                for (String l : langs) one |= List.of(l.split("\\|")).contains(lang);
                if (!one) return false;
            }
            if (!rating.isEmpty()) {
                String[] r = rating.split("-");
                double v = m.optDouble("vote_average", 0);
                if (v < Integer.parseInt(r[0]) || r.length > 1 && v > Integer.parseInt(r[1])) return false;
            }
            int[] y = years();
            if (y[0] > 0) {
                String date = Film.text(m, tv() ? "first_air_date" : "release_date");
                int in = date.matches("\\d{4}-.*") ? Integer.parseInt(date.substring(0, 4)) : 0;
                if (in < y[0] || in > y[1]) return false;
            }
            return allowed(m);
        }

        // Not made in a country left out, not in part either
        boolean allowed(JSONObject m) {
            JSONArray c = m.optJSONArray("origin_country");
            for (int i = 0; c != null && i < c.length(); i++) if (not.contains(c.optString(i))) return false;
            return true;
        }

        Kinds.Kind kind() {
            return Kinds.get(cat);
        }

        // Cartoons and Animated series are without anime, unless Japanese is what was asked for.
        boolean noAnime() {
            return !kind().drop().isEmpty() && !langs.contains(kind().drop());
        }

        // queryForTMDB(): the path and query the core builds, then what its Api adds (page, language, key).
        String url(int page) {
            return url(page, java.time.LocalDate.now());
        }

        String url(int page, java.time.LocalDate today) {
            String type = tv() ? "tv" : "movie";
            List<String> q = new ArrayList<>();
            if (!rating.isEmpty()) {
                String[] r = rating.split("-");
                q.add("vote_average.gte=" + r[0]);
                if (r.length > 1) q.add("vote_average.lte=" + r[1]);
            }
            String need = tv() ? "first_air_date" : "primary_release_date";
            boolean newest = sort.equals("new"); // not what is only announced
            if (newest && !year.contains("-")) q.add(need + ".lte=" + today);
            if (!year.isEmpty()) {
                if (year.contains("-")) {
                    String end = year.split("-")[0] + "-12-31";
                    q.add(need + ".lte=" + (newest && end.compareTo(today.toString()) > 0 ? today : end));
                    q.add(need + ".gte=" + year.split("-")[1] + "-01-01");
                } else {
                    q.add((tv() ? "first_air_date_year=" : "primary_release_year=") + year);
                }
            }
            Kinds.Kind k = kind();
            Set<String> g = new LinkedHashSet<>(genres);
            if (!k.without().isEmpty()) q.add("without_genres=" + Kinds.enc(k.without()));
            if (k.anyOf()) q.add("with_genres=" + (g.isEmpty() ? Kinds.enc(k.with()) : String.join("%7C", g))); // any of them
            else if (!k.with().isEmpty()) g.add(k.with());
            if (!k.anyOf() && !g.isEmpty()) q.add("with_genres=" + String.join(",", g));
            Set<String> l = new LinkedHashSet<>(langs);
            if (!k.lang().isEmpty()) l.add(k.lang());
            if (!l.isEmpty()) q.add("with_original_language=" + Kinds.enc(String.join("|", l)));
            // TMDB has no "not from": every country but those (it passes over an unknown parameter without a word)
            if (!not.isEmpty()) q.add("with_origin_country=" + String.join("%7C", java.util.Arrays.stream(java.util.Locale.getISOCountries()).filter(c -> !not.contains(c)).collect(java.util.stream.Collectors.toList())));
            switch (sort) {
                case "rating" -> q.add("sort_by=vote_average.desc&vote_count.gte=" + MIN_VOTES);
                case "new" -> q.add("sort_by=" + need + ".desc&vote_count.gte=1"); // one nobody voted for is mostly an empty page
                case "votes" -> q.add("sort_by=vote_count.desc");
                default -> { } // TMDB's own: popularity
            }
            q.add("include_adult=false");
            q.add(TmdbGuard.WITHOUT.substring(1) + (noAnime() && !k.keywords().isEmpty() ? "," + k.keywords() : "")); // softcore titles the adult flag misses
            q.add("page=" + page);
            q.add("language=" + Workerless.LANG);
            q.add("api_key=" + Workerless.key());
            return Workerless.API + "discover/" + type + "?" + String.join("&", q);
        }

        // "Movies · Rating from 8 · Action, Comedy" for the result page's line.
        String line() {
            List<String> parts = new ArrayList<>();
            parts.add(Lang.t(kind().name()));
            if (!rating.isEmpty()) parts.add(label(RATINGS, rating));
            if (!genres.isEmpty()) parts.add(names(tv() ? GENRES_TV : GENRES_MOVIE, genres));
            if (!langs.isEmpty()) parts.add(names(LANGS, langs));
            if (!year.isEmpty()) parts.add(year);
            if (!not.isEmpty()) parts.add(Lang.f("Without: {countries}", "countries", countries(not)));
            if (!sort.isEmpty()) parts.add(sortName(sort));
            return String.join(" · ", parts);
        }
    }

    // [sort, label]: "" TMDB's popularity, the whole world's; IN and a country's code: that country's (Popular)
    static final String IN = "in:";
    static final String[][] SORTS = {{"", "Popular"}, {IN, "Popular in a country"}, {"rating", "Highest rated"}, {"new", "Newest"}, {"votes", "Most votes"}};
    private static final int MIN_VOTES = 200; // else ten votes of 10 come first

    static String sortName(String sort) {
        return sort.startsWith(IN) && sort.length() > IN.length() ? Lang.f("Popular in: {country}", "country", country(sort.substring(IN.length()))) : label(SORTS, sort);
    }

    // The countries to leave out: the ones films and series come from
    private static final String MAKERS = "US GB CA AU NZ IE FR DE IT ES PT NL BE AT CH SE NO DK FI IS PL CZ SK HU RO BG GR RS HR UA BY RU KZ GE AM LT LV EE "
        + "TR IL IR EG SA AE IN PK CN HK TW JP KR TH VN ID PH MY SG BR MX AR CO CL ZA NG";

    static String[][] makers() {
        return countryTable(MAKERS);
    }

    // [code, name] in the interface language, by name
    static String[][] countryTable(String codes) {
        java.text.Collator by = java.text.Collator.getInstance(Lang.locale());
        return java.util.Arrays.stream(codes.split(" ")).map(c -> new String[] {c, country(c)}).sorted((x, y) -> by.compare(x[1], y[1])).toArray(String[][]::new);
    }

    static String country(String code) {
        return new java.util.Locale.Builder().setRegion(code).build().getDisplayCountry(Lang.locale());
    }

    static String countries(Set<String> codes) {
        return String.join(", ", codes.stream().map(MenuLists::country).sorted().collect(java.util.stream.Collectors.toList()));
    }

    static String label(String[][] table, String value) {
        for (String[] r : table) if (r[0].equals(value)) return Lang.t(r[1]); // shown: sheet rows and the result line
        return value;
    }

    static String names(String[][] table, Set<String> values) {
        List<String> out = new ArrayList<>();
        for (String[] r : table) if (values.contains(r[0])) out.add(Lang.t(r[1]));
        return String.join(", ", out);
    }
}
