package local.lampanative;

import java.util.ArrayList;
import java.util.List;

/**
 * What the Sources screen's "Search" sheet offers the public parsers (MaxVol, Jacred) to be asked by: one row per
 * query that exists for the film, each showing the very text sent as Query=. No android.* here.
 */
final class ParserQuery {
    private ParserQuery() {}

    // kind: "imdb", "kp", "title" or "original" (the sheet words it); query: what the parsers are asked
    record Option(String kind, String query) {}

    // imdb: "" or an id (only tt… is offered); kp: the Kinopoisk id, 0 none (asked as "kp<id>": MaxVol answers it, bare digits 0)
    static List<Option> offered(String imdb, int kp, String name, String original, String year) {
        List<Option> out = new ArrayList<>();
        if (imdb != null && imdb.matches("tt\\d+")) out.add(new Option("imdb", imdb));
        if (kp > 0) out.add(new Option("kp", "kp" + kp));
        String n = name == null ? "" : name.trim(), o = original == null ? "" : original.trim();
        String y = year == null ? "" : year.trim();
        if (!n.isEmpty()) out.add(new Option("title", (n + " " + y).trim()));
        if (!o.isEmpty() && !o.equalsIgnoreCase(n)) out.add(new Option("original", (o + " " + y).trim()));
        return out;
    }

    private static final List<String> CIS = List.of("RU", "UA", "BY", "KZ", "UZ", "KG", "TJ", "AM", "AZ", "GE", "MD");
    private static final List<String> CIS_LANG = List.of("ru", "uk", "be", "kk");

    // A Russian/Ukrainian/CIS title: its origin countries (TMDB's origin_country), or with none its original language
    static boolean cis(List<String> countries, String lang) {
        if (countries != null && !countries.isEmpty()) {
            for (String c : countries) if (CIS.contains(c.toUpperCase(java.util.Locale.ROOT))) return true;
            return false;
        }
        return lang != null && CIS_LANG.contains(lang.toLowerCase(java.util.Locale.ROOT));
    }

    // What Auto asks the parsers by, in order: "kp" first for a CIS title, or one with no IMDb id (the owner's call,
    // 2026-12-29), with a known Kinopoisk id (MaxVol answers kp<id>, measured: kp4540126 167 results, the bare id 0), then "imdb" (when there is one), then "names".
    static List<String> autoOrder(String imdb, int kp, boolean cis) {
        List<String> out = new ArrayList<>();
        if (kp > 0 && (cis || imdb == null || imdb.isEmpty())) out.add("kp");
        if (imdb != null && imdb.matches("tt\\d+")) out.add("imdb");
        out.add("names");
        return out;
    }
}
