package local.lampanative;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What TMDB is asked for as Movies, Series, TV shows, Cartoons, Anime: the Filter's types, and what the menu's sections, the
 * Catalog and Home's rows leave out by them. The rules are data, so a plugin of the interface (part "kinds") can put others in
 * their place with no new version of the app (the owner's ask, 2026-12-29); these are the app's own. No android.* here.
 */
final class Kinds {
    private Kinds() {}

    /**
     * with: the genres it is made of ("16"; "10763|10764|10767" any of them; "" any title); without: the genres and keywords: the
     * keywords left out; lang: the original language it is in; drop: the one it leaves out. "" none.
     */
    record Kind(String id, String name, boolean tv, String with, String without, String keywords, String lang, String drop) {
        // Whether it is told by several genres, any of them (shows): only those can be picked in it
        boolean anyOf() {
            return with.contains("|");
        }

        // The genres to pick from: not the ones it leaves out, which would find nothing
        String[][] genres() {
            String[][] all = tv ? MenuLists.GENRES_TV : MenuLists.GENRES_MOVIE;
            return Arrays.stream(all).filter(g -> anyOf() ? in(with, g[0]) : !in(without, g[0])).toArray(String[][]::new);
        }
    }

    static final String PART = "kinds";
    private static final List<Kind> OWN = List.of(
        new Kind("movie", "Movies", false, "", "16", "", "", ""),
        new Kind("multmovie", "Cartoons", false, "16", "", "210024", "", "ja"), // 210024: TMDB's keyword "anime"
        new Kind("tv", "Series", true, "", "16|10763|10764|10767", "", "", ""), // news, reality, talk
        new Kind("multtv", "Animated series", true, "16", "", "210024", "", "ja"),
        new Kind("shows", "TV shows", true, "10763|10764|10767", "", "", "", ""),
        new Kind("anime", "Anime", true, "16", "", "", "ja", "")); // the core's anime is anything Japanese, live action too

    private static volatile List<Kind> now = OWN;

    static List<Kind> all() {
        return now;
    }

    // One by its id; one that is gone (another plugin's): the first.
    static Kind get(String id) {
        List<Kind> all = now;
        for (Kind k : all) if (k.id.equals(id)) return k;
        return all.get(0);
    }

    // The rules of the first of these plugins whose data can be read; none: the app's own.
    static void use(List<String> data) {
        for (String d : data) {
            List<Kind> k = parse(d);
            if (k != null) {
                now = k;
                return;
            }
        }
        now = OWN;
    }

    // The shows' genres as a request has them ("|" escaped: the URL parser refuses a bare one), and the anime keyword
    static String shows() {
        return enc(get("shows").with);
    }

    static String animeKeyword() {
        return get("multtv").keywords;
    }

    static String enc(String genres) {
        return genres.replace("|", "%7C");
    }

    static boolean in(String genres, String id) {
        return List.of(genres.split("[|,]")).contains(id);
    }

    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,20}"), NUMBERS = Pattern.compile("(\\d{1,8}([|,]\\d{1,8}){0,19})?"), WORDS = Pattern.compile("(\\d{1,8}(,\\d{1,8}){0,19})?"), LANG = Pattern.compile("([a-z]{2})?");
    private static final int MAX = 12;

    // {"kinds": [{"id", "name", "tv", "with", "without", "keywords", "lang", "drop"}]}; what goes into a request is digits and letters
    // alone. null: not such, or without a type the app's screens ask for by its id.
    static List<Kind> parse(String data) {
        List<Kind> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(data).getJSONArray("kinds");
            if (a.length() > MAX) return null;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Kind k = new Kind(o.optString("id"), o.optString("name").trim(), o.optBoolean("tv"), o.optString("with"), o.optString("without"),
                    o.optString("keywords"), o.optString("lang"), o.optString("drop"));
                if (!ID.matcher(k.id).matches() || k.name.isEmpty() || k.name.length() > 40 || !NUMBERS.matcher(k.with).matches() || !NUMBERS.matcher(k.without).matches()
                    || !WORDS.matcher(k.keywords).matches() || !LANG.matcher(k.lang).matches() || !LANG.matcher(k.drop).matches()
                    || out.stream().anyMatch(x -> x.id.equals(k.id))) return null;
                out.add(k);
            }
        } catch (JSONException e) {
            return null;
        }
        boolean whole = !out.isEmpty() && out.get(0).id.equals("movie") && !out.get(0).tv; // the Filter starts with it
        for (String id : new String[] {"tv", "multtv", "shows"}) whole &= out.stream().anyMatch(k -> k.id.equals(id) && k.tv);
        return whole && out.stream().noneMatch(k -> k.id.equals("shows") && k.with.isEmpty() || k.id.equals("multtv") && k.keywords.isEmpty()) ? out : null;
    }
}
