package local.lampanative;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The title a user chose from a source's list (online_mod.js similarTitles): kept per card, source and level, and found
 * again among the next search's candidates by its key. No android.* here (SimilarTest); the app's prefs come in as Store.
 */
final class Similar {
    private Similar() {}

    // The Kinopoisk lookup's own "source": one choice per card, shared by the sources that ask by the Kinopoisk id.
    static final String KP = "Kinopoisk";

    interface Store {
        String get(String slot); // null: none

        void put(String slot, String key); // null: forget it
    }

    static volatile Store store; // set by ExtraScores at start (the "similar" prefs file)

    // similarTitles' own slot: the card, the source and the level.
    static String slot(String card, String source, String level) {
        return card + ":" + source + ":" + level;
    }

    // similarTitles.key: the candidate's id (link, Kinopoisk id), else its title and year.
    static String key(String id, String title, String year) {
        return id != null && !id.isEmpty() && !id.equals("0") ? id : (title == null ? "" : title) + "/" + (year == null ? "" : year);
    }

    static String saved(String card, String source, String level) {
        Store s = store;
        return s == null ? null : s.get(slot(card, source, level));
    }

    static void save(String card, String source, Online.Candidate c) {
        Store s = store;
        if (s != null && c != null) s.put(slot(card, source, c.level()), c.key());
    }

    // similarTitles.clear: both levels of the source.
    static void forget(String card, String source) {
        Store s = store;
        if (s == null) return;
        s.put(slot(card, source, "src"), null);
        s.put(slot(card, source, "find"), null);
    }

    static boolean has(String card, String source) {
        return saved(card, source, "src") != null || saved(card, source, "find") != null;
    }

    // The first candidate whose key is the saved one; null when nothing is saved or it is not among them.
    static Online.Candidate match(List<Online.Candidate> items, String savedKey) {
        if (savedKey == null || savedKey.isEmpty()) return null;
        for (Online.Candidate c : items) if (c.key().equals(savedKey)) return c;
        return null;
    }

    // A "Show more" page joins the list held, a page already there once (a link seen) left out.
    static List<Online.Candidate> merge(List<Online.Candidate> held, List<Online.Candidate> page) {
        List<Online.Candidate> out = new ArrayList<>(held);
        Set<String> seen = new HashSet<>();
        for (Online.Candidate c : held) seen.add(c.key());
        for (Online.Candidate c : page) if (seen.add(c.key())) out.add(c);
        return out;
    }

    // variantsScreen.choose: the line's second text, "year · original title".
    static String sub(Online.Candidate c) {
        List<String> parts = new ArrayList<>();
        if (!c.year().isEmpty()) parts.add(c.year());
        if (!c.original().isEmpty()) parts.add(c.original());
        return String.join(" · ", parts);
    }

    // component.similars' info line: the original title when it differs, then the counts ("Seasons: 2").
    static String info(String title, String original, int seasons, int episodes) {
        List<String> parts = new ArrayList<>();
        if (!original.isEmpty() && !original.equals(title)) parts.add(original);
        if (seasons > 0) parts.add(Lang.t("Seasons: ") + seasons);
        if (episodes > 0) parts.add(Lang.t("Episodes: ") + episodes);
        return parts.isEmpty() ? "" : String.join(" / ", parts);
    }

    // object.clarification (filter.onSearch -> Activity.replace {search, search_date: '', clarification: true}): the typed
    // query is the title, with no original, year or imdb, and the card's ids and the kept pick are not used. The sources
    // read all of that off the film and card they are given, so they get these; the id is a card of its own (negative,
    // per card and query) so nothing kept under the real card (kept finds, Kinopoisk id, picked title) is found again.
    static Home.Card clarified(Home.Card c, String query) {
        int id = -1 - ((c.type() + c.id() + "|" + query).hashCode() & 0x3fffffff);
        return new Home.Card(id, c.type(), query, "", c.poster(), c.score(), c.backdrop(), c.anime());
    }

    static Film clarified(Film f, String query) {
        return new Film(query, "", f.line(), f.overview(), f.scores(), f.seasons(), "", f.episodes(), f.people(), f.cast(),
            f.collection(), f.parts(), f.trailer(), f.runtime(), f.similar(), f.where(), f.family(), f.cert());
    }
}
