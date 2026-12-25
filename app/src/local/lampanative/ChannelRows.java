package local.lampanative;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * What the Android TV launcher's channels hold, as LAMPA's Android app has them (lampa-app/LAMPA: LampaChannels.kt,
 * ChannelManager.kt, content/*.kt). No android.* here (ChannelRowsTest); Channels writes them.
 */
final class ChannelRows {
    private ChannelRows() {}

    /** The channels in LampaChannels.update's order: the kind, and its name (strings.xml ch_*). */
    static final String[][] ALL = {{"recs", "Recommendations"}, {"like", "Like"}, {"book", "Bookmarks"}, {"history", "History"},
        {"look", "Looking"}, {"viewed", "Viewed"}, {"scheduled", "Scheduled"}, {"continued", "Continued"}, {"thrown", "Thrown"}};
    static final int MAX = 40; // LAMPA writes the whole list: 500 bookmarks would not fit one transaction
    static final int MARKS_MAX = 20; // each may be a request to TMDB, as Favorites' marks (MenuScreens.PER_MARK)
    static final int RECS_MAX = 30; // MAX_RECS_CAP

    // A list's cards, newest first. A mark ("movie_603") without a card in any list comes with an empty name:
    // Workerless.named asks TMDB for it.
    static List<Home.Card> cards(LocalMine mine, String kind) {
        Map<String, List<Home.Card>> lists = mine.lists();
        List<Home.Card> l = lists.get(kind);
        if (l != null) return l.subList(0, Math.min(MAX, l.size()));
        Map<String, Home.Card> known = new HashMap<>();
        for (List<Home.Card> cards : lists.values()) for (Home.Card c : cards) known.put(Timeline.card(c), c);
        List<Home.Card> out = new ArrayList<>();
        for (String key : MenuLists.keysOf(mine.marks(), kind, MARKS_MAX)) {
            if (!key.matches("(movie|tv)_\\d{1,9}")) continue; // CUB's marks can hold another source's id
            int u = key.indexOf('_');
            Home.Card c = known.get(key);
            out.add(c != null ? c : new Home.Card(Integer.parseInt(key.substring(u + 1)), key.substring(0, u), "", "", "", 0, ""));
        }
        return out;
    }

    // TMDB's recommendations for the titles watched: recomends.js search() (the last 20 years, nothing from the
    // history), then Recs.kt (rating > 6, popularity > 4, a title once, shuffled) and filterViewed.
    static List<Home.Card> recs(List<JSONObject> answers, Set<String> seen, int year, Random random) {
        Map<String, Home.Card> out = new LinkedHashMap<>();
        for (JSONObject answer : answers) {
            JSONArray a = answer.optJSONArray("results");
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject m = a.optJSONObject(i);
                if (m == null || m.optDouble("vote_average", 0) <= 6 || m.optDouble("popularity", 0) <= 4) continue;
                Home.Card c = Home.Card.tmdb(m, m.optString("media_type").equals("tv") ? "tv" : "movie");
                if (c.year().compareTo(String.valueOf(year - 20)) <= 0 || seen.contains(Timeline.card(c))) continue;
                out.putIfAbsent(Timeline.card(c), c);
            }
        }
        List<Home.Card> all = new ArrayList<>(out.values());
        Collections.shuffle(all, random);
        return List.copyOf(all.subList(0, Math.min(RECS_MAX, all.size())));
    }

    // HomeWatch.kt: a title taken off a channel on the launcher leaves its list too: the /mine/<list> that does it
    // ("": none, a recommendation).
    static String removal(String kind) {
        return switch (kind) {
            case "recs" -> "";
            case "history", "book", "like", "wath" -> "un" + kind;
            default -> "none"; // a mark
        };
    }

    // The titles the user took off a channel on the launcher, which stay off it while their list has them: what was
    // written there and is gone from it, with those known before. (Google's launcher deletes the row and tells nobody.)
    static Set<String> hidden(Set<String> written, Set<String> there, Set<String> before, List<Home.Card> cards) {
        Set<String> out = new HashSet<>();
        for (Home.Card c : cards) {
            String key = Timeline.card(c);
            if (!there.contains(key) && (written.contains(key) || before.contains(key))) out.add(key);
        }
        return out;
    }

    // createPreviewProgram's genre line, of what a card here knows: "7.4 · TV Series"
    static String info(Home.Card c, String series) {
        List<String> info = new ArrayList<>();
        if (c.score() > 0) info.add(String.format(Locale.ROOT, "%.1f", c.score() / 10.0));
        if (c.type().equals("tv")) info.add(series);
        return String.join(" · ", info);
    }
}
