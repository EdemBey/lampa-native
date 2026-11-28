package local.lampanative;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The episode ratings page's logic (a series' grid, a season a row): the rows with IMDb's scores (the worker's /ratings) or
 * TMDB's (/season), each cell's band and text, the foot's lines, the cursor and the window of rows and columns on the
 * screen. No android.*. Tested on the Mac (RatingsTest).
 */
final class Ratings {
    private Ratings() {}

    /** A season: score[i] is episode i + 1's rating x 10 (0: none, -1: not read yet). */
    record Row(int season, int[] score) {}

    // 404: no row of IMDb's (too few votes, or no Mac that posts them): TMDB's then.
    static String url(String imdb) {
        return Home.worker + "/ratings/" + imdb;
    }

    // The series' seasons (TMDB's, as the names, marks and sources go by), every score the same.
    static List<Row> blank(List<Film.Season> seasons, int score) {
        List<Row> rows = new ArrayList<>(seasons.size());
        for (Film.Season s : seasons) {
            int[] all = new int[s.episodes()];
            Arrays.fill(all, score);
            if (all.length > 0) rows.add(new Row(s.number(), all));
        }
        return rows;
    }

    // /ratings, {"d": [[season, [rating x 10 of episode 1, 2, ...]]]}, into those seasons. IMDb numbers some series its
    // own way: one season of all episodes (One Piece) is laid along TMDB's; when over a tenth of the ratings still
    // have no place, null (TMDB's scores then), not another episode's score.
    // ponytail: the tenth misses a series numbered apart in a few episodes only; per-episode ids if one shows up
    static List<Row> imdb(List<Film.Season> seasons, String json) throws JSONException {
        JSONArray d = new JSONObject(json).getJSONArray("d");
        List<Row> rows = blank(seasons, 0);
        // about as many as TMDB's seasons have together: not a first season an episode longer, the second unrated yet
        int total = rows.stream().mapToInt(r -> r.score().length).sum();
        boolean along = d.length() == 1 && d.getJSONArray(0).getInt(0) == 1
            && d.getJSONArray(0).getJSONArray(1).length() * 10 >= total * 9;
        int rated = 0, placed = 0;
        for (int i = 0; i < d.length(); i++) {
            JSONArray scores = d.getJSONArray(i).getJSONArray(1);
            int season = d.getJSONArray(i).getInt(0);
            for (int e = 0; e < scores.length(); e++) {
                int score = scores.getInt(e), at = e;
                if (score == 0) continue;
                rated++;
                for (Row r : rows) {
                    if (along && at >= r.score().length) {
                        at -= r.score().length;
                    } else if (along || r.season() == season && at < r.score().length) {
                        r.score()[at] = score;
                        placed++;
                        break;
                    }
                }
            }
        }
        return rated > 0 && placed * 10 >= rated * 9 ? rows : null;
    }

    // A season's TMDB scores into its row.
    // before: the episodes of the seasons before it (Ratings.before).
    static void fill(Row row, List<Film.Episode> episodes, int before) {
        Arrays.fill(row.score(), 0);
        for (Film.Episode e : episodes) {
            int at = e.number() - start(episodes, before);
            if (at >= 0 && at < row.score().length) row.score()[at] = e.vote();
        }
    }

    // TMDB numbers some seasons on from the ones before (One Piece's second starts at 62).
    private static int start(List<Film.Episode> episodes, int before) {
        return !episodes.isEmpty() && before > 0 && episodes.get(0).number() == before + 1 ? before + 1 : 1;
    }

    // A season's nth episode.
    static Film.Episode about(List<Film.Episode> episodes, int nth, int before) {
        for (Film.Episode e : episodes) if (e.number() == start(episodes, before) + nth - 1) return e;
        return null;
    }

    // How many episodes the seasons before this one have.
    static int before(List<Row> rows, int season) {
        int n = 0;
        for (Row r : rows) if (r.season() < season) n += r.score().length;
        return n;
    }

    // The row whose /season is read next, one at a time: the focused one (its names), then, for TMDB's scores, the
    // others on the screen; -1: none. asked: the seasons read already, or failed.
    static int next(List<Row> rows, Set<Integer> asked, int focused, int first, int shown, boolean scores) {
        if (!asked.contains(rows.get(focused).season())) return focused;
        for (int i = first; scores && i < Math.min(rows.size(), first + shown); i++) {
            if (!asked.contains(rows.get(i).season())) return i;
        }
        return -1;
    }

    // The cell's band, the design's: 0 below 8 (an outline), 1 from 8.0, 2 from 9.0, 3 from 9.5.
    static int band(int score) {
        return score >= 95 ? 3 : score >= 90 ? 2 : score >= 80 ? 1 : 0;
    }

    // "8.6", "10" (a cell is 42 dp wide), "" with no rating.
    static String text(int score) {
        return TEXT[Math.max(0, Math.min(100, score))];
    }

    // made once: the grid draws ~100 of them a press
    private static final String[] TEXT = new String[101];
    static {
        for (int i = 1; i < 100; i++) TEXT[i] = i / 10 + "." + i % 10;
        TEXT[0] = "";
        TEXT[100] = "10";
    }

    // 0 while a score isn't read yet: nothing is called the best.
    static int best(List<Row> rows) {
        int best = 0;
        for (Row r : rows) for (int s : r.score()) {
            if (s < 0) return 0;
            best = Math.max(best, s);
        }
        return best;
    }

    // The foot's first line: "S5 E14 · Ozymandias"; the number alone while the name is unknown (or TMDB's stand-in).
    static String title(int season, int episode, Film.Episode about) {
        String head = "S" + season + " E" + episode;
        return about == null || about.name().isEmpty() || about.name().equals("Episode " + about.number()) ? head
            : head + " · " + about.name();
    }

    // Its second: "IMDb 10 · the best of the series · 47m · not watched yet". source: "IMDb" or "TMDB"; mark: Timeline's
    // episodeMark ("" never played); runtime in minutes (0: unknown).
    static String line(String source, int score, boolean best, int runtime, String mark) {
        List<String> parts = new ArrayList<>();
        if (score >= 0) parts.add(score > 0 ? source + " " + text(score) : "no " + source + " rating");
        if (best && score > 0) parts.add("the best of the series");
        if (runtime > 0) parts.add(Film.length(runtime));
        parts.add(mark.isEmpty() ? "not watched yet" : Character.toLowerCase(mark.charAt(0)) + mark.substring(1));
        return String.join(" · ", parts);
    }

    // Left and Right stay in their row (the ends stop: PLAN rule 9); Up and Down go to the season above or below with
    // the same episode, or its last when it has fewer. Returns {row, column}.
    static int[] move(List<Row> rows, int row, int col, int dRow, int dCol) {
        int r = Math.max(0, Math.min(rows.size() - 1, row + dRow));
        int c = Math.max(0, Math.min(rows.get(r).score().length - 1, col + dCol));
        return new int[] {r, c};
    }

    // Left or Right held moves faster: a season of a thousand episodes is not 1,000 presses.
    static int step(int repeat) {
        return repeat >= 6 ? 5 : 1;
    }

    // The first row or column drawn so that sel shows, scrolled the least from first (whole rows, no animation).
    static int first(int count, int shown, int sel, int first) {
        int f = sel < first ? sel : sel >= first + shown ? sel - shown + 1 : first;
        return Math.max(0, Math.min(f, count - shown));
    }
}
