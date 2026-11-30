package local.lampanative;

/** What a TMDB request or image path must not be: adult, or the text "null". No android.* here (TmdbGuardTest). */
final class TmdbGuard {
    // TMDB's adult flag misses softcore titles ("Nude", 9.3): these keywords (softcore, erotic movie, nude photography,
    // sexploitation, erotica, pornography) are left out of every discover list.
    static final String WITHOUT = "&without_keywords=155477,190370,239225,10053,325693,445";

    private TmdbGuard() {}

    // A discover URL with adult titles and those keywords left out; any other URL as it is.
    static String clean(String url) {
        if (!url.contains("api.themoviedb.org/3/discover/")) return url;
        if (!url.contains("include_adult=")) url += "&include_adult=false";
        return url.contains("without_keywords=") ? url : url + WITHOUT;
    }

    // Whether an image path exists: org.json's optString turns a JSON null into the text "null".
    static boolean has(String path) {
        return path != null && !path.isEmpty() && !path.equals("null");
    }
}
