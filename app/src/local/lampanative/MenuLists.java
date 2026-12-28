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
        return "https://tmdb.cub.best/?sort=releases&results=20&page=" + page;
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
        return source != null ? source.collections(page) : Cub.API + "collections/list?category=new&page=" + page;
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
        if (source == null) return Categories.CUB + "collections/" + id + "?page=" + page;
        return "/trakt/collection/" + id + "?page=" + page + (source == ListSource.TRAKT ? "" : "&base=" + Url.enc(source.base()));
    }

    // ---- Filter (the core's) ----

    // [cat, label]: the core's type list; "multmovie" is Cartoons, "multtv" Animated series.
    static final String[][] TYPES = {{"movie", "Movies"}, {"multmovie", "Cartoons"}, {"tv", "Series"}, {"multtv", "Animated series"},
        {"anime", "Anime"}};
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

    /** The choices: cat (a TYPES' first), rating (a RATINGS' query), genres (ids) and langs (codes) set, year ("" any,
     * a year, or a span from years()). */
    record Filter(String cat, String rating, Set<String> genres, Set<String> langs, String year) {
        static final Filter START = new Filter("movie", "", Set.of(), Set.of(), "");

        boolean tv() {
            return !cat.contains("movie");
        }

        Filter with(String cat, String rating, Set<String> genres, Set<String> langs, String year) {
            return new Filter(cat, rating, genres, langs, year);
        }

        // queryForTMDB(): the path and query the core builds, then what its Api adds (page, language, key).
        String url(int page) {
            String type = tv() ? "tv" : "movie";
            List<String> q = new ArrayList<>();
            if (!rating.isEmpty()) {
                String[] r = rating.split("-");
                q.add("vote_average.gte=" + r[0]);
                if (r.length > 1) q.add("vote_average.lte=" + r[1]);
            }
            if (!year.isEmpty()) {
                String need = tv() ? "first_air_date" : "primary_release_date";
                if (year.contains("-")) {
                    q.add(need + ".lte=" + year.split("-")[0] + "-12-31");
                    q.add(need + ".gte=" + year.split("-")[1] + "-01-01");
                } else {
                    q.add((tv() ? "first_air_date_year=" : "primary_release_year=") + year);
                }
            }
            Set<String> g = new LinkedHashSet<>(genres);
            if (cat.equals("multmovie") || cat.equals("multtv")) g.add("16");
            if (cat.equals("movie") || cat.equals("tv")) q.add("without_genres=16");
            if (!g.isEmpty()) q.add("with_genres=" + String.join(",", g));
            Set<String> l = new LinkedHashSet<>(langs);
            if (cat.equals("anime")) l.add("ja");
            if (!l.isEmpty()) q.add("with_original_language=" + String.join("|", l));
            q.add("include_adult=false");
            q.add(TmdbGuard.WITHOUT.substring(1)); // softcore titles the adult flag misses
            q.add("page=" + page);
            q.add("language=" + Workerless.LANG);
            q.add("api_key=" + Workerless.key());
            return Workerless.API + "discover/" + type + "?" + String.join("&", q);
        }

        // "Movies · Rating from 8 · Action, Comedy" for the result page's line.
        String line() {
            List<String> parts = new ArrayList<>();
            parts.add(label(TYPES, cat));
            if (!rating.isEmpty()) parts.add(label(RATINGS, rating));
            if (!genres.isEmpty()) parts.add(names(tv() ? GENRES_TV : GENRES_MOVIE, genres));
            if (!langs.isEmpty()) parts.add(names(LANGS, langs));
            if (!year.isEmpty()) parts.add(year);
            return String.join(" · ", parts);
        }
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
