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
}
