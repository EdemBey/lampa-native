package local.lampanative;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Your own data kept on the device: /timeline, /mine, /mine/history, /mine/unwatch and
 * /mine/<list>/<movie|tv>/<id> answered as Lampa's CUB-backed history and lists (the reference worker's
 * timeline, mine, historyPage, unwatch, bookmark), as far as the pages read it. What CUB alone holds
 * (grades, follows, Coming up, For you, What's new) stays empty in its shape. No android.* here: tested on the Mac
 * (LocalMineTest); LocalStore keeps it in the app's private storage.
 */
final class LocalMine {
    static final int POINTS_MAX = 2000; // plugin/gdrive.js keeps as many: with another number here each would read the other's cut as removals
    static final int HISTORY_MAX = 100; // HISTORY_MAX of the worker's page, and what Lampa keeps itself
    static final int BOOK_MAX = 500;
    static final int MARKS_MAX = 1000;
    static final int CONTINUE_MAX = 19; // Lampa's Continue browsing
    static final int MY_LIST_ROW = 40;
    // The worker's rules (FILM_STARTED_S, TRIED_S): a film is begun after 3 min, a play under a minute is a release
    // tried. A debug build can shorten both (shorten) so a short test play reaches Continue.
    static final int FILM_STARTED_S = 180;
    static final int TRIED_S = 60;
    static final int SHOWS_MAX = 300; // series whose episode counts are kept (~100 B each)
    private static final Pattern LIST = Pattern.compile("^/mine/(history|unhistory|book|unbook|like|unlike|wath|unwath|viewed|scheduled|thrown|none)"
        + "/(movie|tv)/(\\d+)$");
    private static final Pattern HASH = Pattern.compile("^\\d{1,10}$");
    private static final Pattern CARD = Pattern.compile("^(movie|tv)_\\d{1,9}$");

    /** A resume point: seconds, seconds, percent, when (ms), and the card and episode it was sent with (0: none). */
    record Pt(int time, int duration, int percent, long updated, String card, int season, int episode) {}

    /** A history or My list entry: when it went in (ms) and its card. */
    record Entry(long t, Home.Card card) {}

    /** Where a series was marked Watched it: when (ms; 0: not known), its card, the last episode out then. */
    record Viewed(long t, Home.Card card, int season, int episode) {}

    record Result(int code, String body) {}

    private final Map<String, Pt> points = new HashMap<>();
    private final Map<String, java.util.Set<String>> titles = new HashMap<>(); // "tv_37854" -> its original title: its marks are kept as runs (MarkRuns)
    private final List<Entry> history = new ArrayList<>(); // newest first
    // Lampa's bookmarks, each kind by itself as Lampa keeps them (the owner's ask, 2026-12-09): Bookmarks, Like,
    // Later; newest first
    private final List<Entry> book = new ArrayList<>(), like = new ArrayList<>(), wath = new ArrayList<>();
    private final Map<String, String> marks = new LinkedHashMap<>(); // "movie_603" -> viewed|scheduled|thrown
    // A series marked Watched it: all that was out was watched, up to here ("tv_1399" -> its card and last aired episode then; the
    // owner's ask, 2026-12-29). Later episodes are new ones. A mark without one (an older one, CUB's) gets it with the series' next dates (caughtUp).
    private final Map<String, Viewed> viewed = new LinkedHashMap<>();
    private Map<String, String> cubMarks = Map.of(); // the marks that are in CUB alone, as last read (view)
    private final Map<Integer, Show> shows = new LinkedHashMap<>(); // series id -> its counts, oldest noted first
    private final Map<Integer, Air> airs = new LinkedHashMap<>(); // series id -> its air dates, oldest noted first
    private final Map<Integer, List<Ep>> eps = new LinkedHashMap<>(); // series id -> its airing season's episodes
    private final Map<Integer, Voiced> voiced = new LinkedHashMap<>(); // series id -> its episode found in your voice
    private int filmStartedS = FILM_STARTED_S, triedS = TRIED_S;
    private boolean changed;
    // A view over CUB's dump (view) has the account's Finish later (Scheduled) as its row.
    private final List<Entry> later = new ArrayList<>();
    static final int HISTORY_TITLES = 150; // the worker's HISTORY_TITLES: the newest titles of CUB's history read

    /** A series' episode counts as TMDB's /card gives them: {season, episodes} for each, and the last episode aired. */
    record Show(int[][] seasons, int lastS, int lastE) {
        int count(int season) {
            for (int[] s : seasons) if (s[0] == season) return s[1];
            return 0;
        }

        private int before(int season) {
            int n = 0;
            for (int[] s : seasons) if (s[0] > 0 && s[0] < season) n += s[1];
            return n;
        }

        // TMDB numbers some series on through their seasons (One Piece S23 = 1156..1180); the screens and the points count each season
        // from 1 (Film.fromOne). TMDB's number as counted here, any other as it is: Lampa on the web keeps TMDB's in the shared file.
        // Such a series is known by its last episode, numbered above its season's count.
        int own(int s, int e) {
            int first = before(s) + 1;
            return numberedOn() && e >= first && first > count(s) ? e - first + 1 : e;
        }

        boolean numberedOn() {
            return lastE > count(lastS) && lastE > before(lastS);
        }

        // Our number's TMDB one (the web's key and number); e itself where the series is not numbered on, and for an episode past the count:
        // the counts may be a season behind, and it would be another season's
        int tmdb(int s, int e) {
            int t = e + before(s);
            return t != e && e <= count(s) && own(s, t) == e ? t : e;
        }

        // ... and back; a number past the count stays TMDB's until the counts are new (note)
        int ours(int s, int e) {
            int o = own(s, e);
            return o <= count(s) ? o : e;
        }

        // The episode after (s, e), the next season's first after a season's last; null: not known to exist, or not aired
        int[] after(int s, int e) {
            int c = count(s);
            if (c == 0) return null;
            int[] next = {s, e + 1};
            if (e >= c) {
                int n = Integer.MAX_VALUE;
                for (int[] x : seasons) if (x[0] > s && x[1] > 0 && x[0] < n) n = x[0];
                if (n == Integer.MAX_VALUE) return null;
                next = new int[] {n, 1};
            }
            return next[0] < lastS || next[0] == lastS && next[1] <= own(lastS, lastE) ? next : null;
        }

        // The aired episodes after (s, e): the worker's "26 ep"
        int left(int s, int e) {
            int n = 0;
            for (int[] x : seasons) {
                if (x[0] < s) continue;
                n += (x[0] < lastS ? x[1] : x[0] == lastS ? Math.min(own(lastS, lastE), x[1]) : 0) - (x[0] == s ? e : 0);
            }
            return Math.max(0, n);
        }
    }

    // The debug build's shorter rule for a film begun and a release tried (seconds).
    synchronized void shorten(int seconds) {
        filmStartedS = triedS = seconds;
    }

    // A series' counts, from the card the page just read: kept only when they changed (a card opens often).
    // The aired episode after (s, e) of a series noted (Show.after): null when not noted, or none out yet
    synchronized int[] after(int id, int s, int e) {
        Show x = shows.get(id);
        return x == null ? null : x.after(s, e);
    }

    // A series' seasons as noted (Lampa's split when it splits TMDB's only one); null: not opened yet
    synchronized int[][] seasons(int id) {
        Show s = shows.get(id);
        return s == null ? null : s.seasons;
    }

    /** A series' air dates as TMDB gave them with its card ("" none): the next episode to air and the last aired. */
    record Air(String nextDate, int nextS, int nextE, String lastDate, int lastS, int lastE) {}

    // An episode's number counted from 1 in its season, as the screens have it (Show.own)
    private int own(int id, int s, int e) {
        Show x = shows.get(id);
        return x == null ? e : x.own(s, e);
    }

    // A series' air dates, the episodes counted from 1 in their season
    private Air aired(int id) {
        Air a = airs.get(id);
        return a == null ? null : new Air(a.nextDate, a.nextS, own(id, a.nextS, a.nextE), a.lastDate, a.lastS, own(id, a.lastS, a.lastE));
    }

    /** A series' newest episode found in the voice of the source last played here: when (ms) and the voice. */
    record Voiced(int season, int episode, long t, String voice) {}

    synchronized void voiced(int id, int season, int episode, long t, String voice) {
        voiced.remove(id);
        voiced.put(id, new Voiced(season, episode, t, voice));
        for (Iterator<Integer> i = voiced.keySet().iterator(); voiced.size() > SHOWS_MAX && i.hasNext(); ) {
            i.next();
            i.remove();
        }
        changed = true;
    }

    // What's new's episode of a series ({season, episode}) while it is not yet found in your voice: the one to ask
    // the source about; null: none, or found
    synchronized int[] fresh(Home.Card c, long now) {
        Air a = aired(c.id());
        if (a == null || !news(a, watched(key(c)), Math.floorDiv(now, DAY))) return null;
        Voiced v = voiced.get(c.id());
        return v != null && v.season == a.lastS && v.episode == a.lastE ? null : new int[] {a.lastS, a.lastE};
    }

    // The last aired episode is news: aired in the past two weeks and past the furthest one watched
    private static boolean news(Air a, int[] watched, long today) {
        if (!DATE.matcher(a.lastDate).matches() || !(a.lastS > watched[0] || a.lastS == watched[0] && a.lastE > watched[1])) return false;
        long d = java.time.LocalDate.parse(a.lastDate).toEpochDay();
        return d <= today && d >= today - 14;
    }

    // Your voice among a source's voices for an episode (WhereScreen.mine's rule: the kept voice, or the only one
    // there is when none was kept)
    static boolean inVoice(java.util.Collection<String> voices, String kept) {
        return kept.isEmpty() ? new HashSet<>(voices).size() == 1 : voices.contains(kept);
    }

    /** An episode of the season a series is airing, with its day ("" none yet). */
    record Ep(String date, int season, int episode) {}

    // The airing season's episodes (Schedule's month): asked with the air dates, once a day
    synchronized void episodes(int id, List<Ep> all) {
        if (all.equals(eps.get(id))) return;
        eps.remove(id);
        eps.put(id, List.copyOf(all));
        for (Iterator<Integer> i = eps.keySet().iterator(); eps.size() > SHOWS_MAX && i.hasNext(); ) {
            i.next();
            i.remove();
        }
        changed = true;
    }

    private final Map<Integer, Long> learnt = new HashMap<>(); // series id -> when a newer last episode of it was first seen here (ms)

    synchronized void air(int id, Air a) {
        air(id, a, System.currentTimeMillis());
    }

    synchronized void air(int id, Air a, long now) {
        Air was = airs.get(id);
        if (a.equals(was)) return;
        if (was != null && (a.lastS > was.lastS || a.lastS == was.lastS && a.lastE > was.lastE)) learnt.put(id, now);
        airs.remove(id);
        airs.put(id, a);
        for (Iterator<Integer> i = airs.keySet().iterator(); airs.size() > SHOWS_MAX && i.hasNext(); ) {
            i.next();
            i.remove();
        }
        changed = true;
    }

    // The series whose air dates are worth asking: the history's something was watched of, newest first, at most max; then as many
    // marked Watched it: the ones with a date ahead (or none asked yet), the ended ones in turn, day by day.
    synchronized List<Home.Card> series(int max, long now) {
        List<Home.Card> out = new ArrayList<>(), ahead = new ArrayList<>(), ended = new ArrayList<>();
        List<Home.Card> quiet = new ArrayList<>();
        List<Home.Card> older = new ArrayList<>(); // played long ago, more to come (or not asked yet): a new episode brings them to Continue's front
        for (Entry e : history) {
            String key = key(e.card);
            if (!e.card.type().equals("tv") || away(key) || "viewed".equals(marks.get(key)) || newest(key, false) == null) continue;
            Air a = airs.get(e.card.id());
            if (out.size() < max) out.add(e.card);
            else if (a != null && a.nextDate.isEmpty()) quiet.add(e.card);
            else if (older.size() < max) older.add(e.card);
        }
        out.addAll(older);
        for (int i = 0; i < Math.min(5, quiet.size()); i++) out.add(quiet.get((int) Math.floorMod(Math.floorDiv(now, DAY) * 5 + i, (long) quiet.size()))); // a next season may have been announced
        for (Map.Entry<String, String> k : marks.entrySet()) {
            if (!k.getValue().equals("viewed") || !k.getKey().matches("tv_\\d{1,9}")) continue; // CUB's marks can hold another source's id
            int id = Integer.parseInt(k.getKey().substring(3));
            Air a = airs.get(id);
            Viewed v = viewed.get(k.getKey());
            (a != null && !a.nextDate.isEmpty() ? ahead : ended).add(v != null ? v.card : new Home.Card(id, "tv", "", "", "", 0, ""));
        }
        if (ahead.size() > max) ahead = ahead.subList(ahead.size() - max, ahead.size()); // the newest marks
        out.addAll(ahead);
        int left = Math.min(max - ahead.size(), ended.size());
        for (int i = 0; i < left; i++) out.add(ended.get((int) Math.floorMod(Math.floorDiv(now, DAY) * left + i, (long) ended.size())));
        return out;
    }

    // The series marked by hand before a mark put them into the history, or to its front (FilmPage.markWatched): found once, when a store without "due" is
    // read; in the history once their cards come, at the time of the mark (the owner's One Piece, 2026-12-29).
    private final Set<Integer> owed = new java.util.TreeSet<>();

    synchronized List<Integer> owed() {
        return new ArrayList<>(owed);
    }

    synchronized void pay(Home.Card c) {
        if (!owed.remove(c.id())) return;
        long at = 0;
        for (Pt p : points.values()) if (key(c).equals(p.card) && byHand(p.duration, p.percent)) at = Math.max(at, p.updated);
        if (at > 0 && !c.name().isEmpty()) union(history, List.of(new Entry(at, c)), HISTORY_MAX);
        changed = true;
    }

    private void owe() {
        Map<String, Long> in = new HashMap<>();
        for (Entry e : history) in.put(key(e.card), e.t);
        for (Pt p : points.values()) { // one marked since it was last played
            if (byHand(p.duration, p.percent) && p.card != null && p.card.matches("tv_\\d{1,9}") && !"thrown".equals(marks.get(p.card))
                && in.getOrDefault(p.card, 0L) < p.updated) owed.add(Integer.parseInt(p.card.substring(3)));
        }
    }

    // The series watched before the last episode's mark was theirs (finished), and the ones whose dates weren't known then: judged once, when
    // they are (the owner's ask, 2026-12-29: the ones he had watched to the last episode stayed in Continue browsing).
    private final Set<Integer> unjudged = new java.util.TreeSet<>();

    // Whether one was marked
    synchronized boolean judge() {
        boolean any = false;
        for (int id : new ArrayList<>(unjudged)) any |= judge(id);
        return any;
    }

    synchronized boolean unjudged() {
        return !unjudged.isEmpty();
    }

    private boolean judge(int id) {
        if (lastOut(id)[0] == 0 || !unjudged.remove(id)) return false;
        changed = true;
        String key = "tv_" + id;
        if (marked(key) != null) return false;
        for (Pt p : new ArrayList<>(points.values())) {
            if (!key.equals(p.card)) continue;
            finished(p, p.updated);
            if ("viewed".equals(marks.get(key))) return true;
        }
        return false;
    }

    // A series' card and dates came from TMDB (air, note): a mark with no starting point starts here.
    synchronized void caughtUp(Home.Card c) {
        String key = key(c);
        if (!"viewed".equals(marked(key))) return;
        Viewed had = viewed.get(key);
        if (had == null) {
            starts(c, 0);
        } else if (had.card.name().isEmpty()) { // marked with its card not known: from there still
            viewed.put(key, new Viewed(had.t, c, had.season, had.episode));
            changed = true;
        }
    }

    // The title's mark, the device's or CUB's
    private String marked(String key) {
        return marks.containsKey(key) ? marks.get(key) : cubMarks.get(key);
    }

    private void starts(Home.Card c, long now) {
        Air a = airs.get(c.id());
        Show s = shows.get(c.id());
        if (a == null && s == null) return; // no dates yet: caughtUp
        int[] out = lastOut(c.id());
        viewed.put(key(c), new Viewed(now, c, out[0], out[1]));
        changed = true;
    }

    // Whether it is the last episode out of its series, as far as the dates are known
    private boolean last(Pt p) {
        if (p.card == null || !p.card.startsWith("tv_") || p.season <= 0) return false;
        int id = Integer.parseInt(p.card.substring(3));
        int[] out = lastOut(id);
        return out[0] > 0 && (p.season > out[0] || p.season == out[0] && own(id, p.season, p.episode) >= own(id, out[0], out[1]));
    }

    // {season, episode} of the last one aired, in TMDB's numbers (the shared file's); {0, 0}: not known, or none
    private int[] lastOut(int id) {
        Air a = airs.get(id);
        Show s = shows.get(id);
        return a != null && a.lastS > 0 ? new int[] {a.lastS, a.lastE} : s == null ? new int[2] : new int[] {s.lastS, s.lastE};
    }

    // The last episode out watched, played or marked by hand: the series is Watched it by itself (the owner's ask, 2026-12-29).
    // Not interested stays as it is.
    private void finished(Pt p, long now) {
        if (p.percent < 90 || !last(p) || "thrown".equals(marked(p.card))) return;
        Viewed had = viewed.get(p.card);
        Home.Card card = had == null ? null : had.card;
        for (List<Entry> l : List.of(history, book, like, wath)) for (Entry e : l) if (card == null && key(e.card).equals(p.card)) card = e.card;
        mark(p.card, "viewed");
        viewed.remove(p.card);
        starts(card != null ? card : new Home.Card(Integer.parseInt(p.card.substring(3)), "tv", "", "", "", 0, ""), now); // its card comes with its next dates (caughtUp)
    }

    // The furthest episode watched, the ones a Watched it mark covers too
    private int[] watched(String key) {
        int[] w = furthest(key);
        Viewed v = viewed.get(key);
        if (v == null) return w;
        int e = own(v.card.id(), v.season, v.episode);
        return v.season > w[0] || v.season == w[0] && e > w[1] ? new int[] {v.season, e} : w;
    }

    // Whether a series marked Watched it has an episode out past what was watched
    private boolean behind(String key) {
        Viewed v = viewed.get(key);
        if (v == null) return false;
        int[] w = watched(key);
        Air a = aired(v.card.id());
        Show s = shows.get(v.card.id());
        return s != null && w[0] > 0 && s.after(w[0], w[1]) != null || a != null && (a.lastS > w[0] || a.lastS == w[0] && a.lastE > w[1]);
    }

    // The history and the series marked Watched it that were never played here (Coming up, the bell, Continue browsing)
    private List<Entry> followed() {
        List<Entry> out = new ArrayList<>(history);
        Set<String> in = new HashSet<>();
        for (Entry e : history) in.add(key(e.card));
        for (Map.Entry<String, Viewed> v : viewed.entrySet()) {
            if (!in.contains(v.getKey()) && "viewed".equals(marks.get(v.getKey()))) out.add(new Entry(v.getValue().t, v.getValue().card));
        }
        return out;
    }

    // Continue browsing's titles, newest first, CONTINUE_MAX at most: not the ones marked away; a series marked Watched it only while it has a
    // new episode. A series watched up to a new episode moves to the day that came out, before what was played earlier (the owner's ask,
    // 2026-12-29); one of the past two weeks is in the row however much was played since.
    private List<Entry> continuing(long now) {
        List<Entry> all = new ArrayList<>();
        Set<Entry> fresh = Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Entry e : followed()) {
            String key = key(e.card);
            boolean seen = "viewed".equals(marks.get(key));
            if (away(key) || seen && !behind(key)) continue;
            Air a = aired(e.card.id());
            if (!e.card.type().equals("tv") || a == null || !DATE.matcher(a.lastDate).matches() || !seen && !caughtUpTo(a, key)) {
                all.add(e);
                continue;
            }
            // when this device learnt of it; not known: the day's end (TMDB has the day alone)
            long at = learnt.getOrDefault(e.card.id(), (java.time.LocalDate.parse(a.lastDate).toEpochDay() + 1) * DAY);
            Entry moved = new Entry(Math.max(e.t, Math.min(now, at)), e.card);
            all.add(moved);
            if (news(a, watched(key), Math.floorDiv(now, DAY))) fresh.add(moved);
        }
        all.sort((x, y) -> Long.compare(y.t, x.t));
        int others = Math.max(0, CONTINUE_MAX - fresh.size());
        List<Entry> out = new ArrayList<>();
        for (Entry e : all) if (out.size() < CONTINUE_MAX && (fresh.contains(e) || others-- > 0)) out.add(e);
        return out;
    }

    // Whether what is out past the furthest episode watched is new alone: three episodes at most, or a new season. An airing series left
    // half way would come to the front every week. An episode begun past the furthest counts as being up to it.
    private boolean caughtUpTo(Air a, String key) {
        int[] w = watched(key);
        int id = Integer.parseInt(key.substring(3));
        Pt going = going(key, id, w);
        return caughtUpTo(a, id, w) || going != null && caughtUpTo(a, id, new int[] {going.season, own(id, going.season, going.episode) - 1});
    }

    private boolean caughtUpTo(Air a, int id, int[] w) {
        Show s = shows.get(id);
        if (w[0] == 0 || s == null || !(a.lastS > w[0] || a.lastS == w[0] && a.lastE > w[1])) return false;
        int left = s.left(w[0], w[1]);
        return left <= 3 || a.lastS > w[0] && left <= a.lastE;
    }

    private static final long DAY = 86_400_000L;
    private static final Pattern DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    // Coming up and What's new (the owner's ask, 2026-12-09; the worker's are gone with it): a watched series'
    // episodes from this month's first day to four weeks ahead, by day ("aired" or "airs"; only the next one when
    // its season's dates are not known); its last aired one of the past two weeks when it is past the furthest
    // episode watched, newest first.
    private void airing(long now, JSONArray coming, JSONArray news) throws JSONException {
        long today = Math.floorDiv(now, DAY);
        List<JSONArray> ahead = new ArrayList<>(), out = new ArrayList<>();
        for (Entry e : followed()) {
            String key = key(e.card);
            Air a = aired(e.card.id());
            boolean all = "viewed".equals(marks.get(key)); // all that was out was watched
            if (a == null || !e.card.type().equals("tv") || away(key) || !all && newest(key, false) == null) continue;
            List<Ep> season = eps.get(e.card.id());
            if (season == null) season = List.of(new Ep(a.nextDate, a.nextS, a.nextE));
            long from = java.time.LocalDate.ofEpochDay(today).withDayOfMonth(1).toEpochDay();
            Voiced v = voiced.get(e.card.id());
            for (Ep raw : season) {
                Ep p = new Ep(raw.date, raw.season, own(e.card.id(), raw.season, raw.episode));
                if (!DATE.matcher(p.date).matches()) continue;
                long d = java.time.LocalDate.parse(p.date).toEpochDay();
                boolean mine = v != null && v.season == p.season && v.episode == p.episode; // in your voice
                if (d >= from && d <= today + 28) ahead.add(new JSONArray().put(p.date).put(array(e.card))
                    .put("S" + p.season + " E" + p.episode).put(mine ? "out" : d < today ? "aired" : "airs")
                    .put(new JSONArray().put(p.season).put(p.episode)));
            }
            if (news(a, watched(key), today) && (!all || viewed.containsKey(key))) {
                boolean found = v != null && v.season == a.lastS && v.episode == a.lastE;
                out.add(new JSONArray().put(found ? v.t : java.time.LocalDate.parse(a.lastDate).toEpochDay() * DAY).put(array(e.card))
                    .put(e.card.name() + " · S" + a.lastS + " E" + a.lastE)
                    .put(found ? "Out in your voice" + (v.voice.isEmpty() ? "" : " · " + v.voice) : "New episode"));
            }
        }
        ahead.sort((x, y) -> x.optString(0).compareTo(y.optString(0)));
        out.sort((x, y) -> Long.compare(y.optLong(0), x.optLong(0)));
        for (JSONArray x : ahead) coming.put(x);
        for (JSONArray x : out) news.put(x);
    }

    synchronized void note(int id, int[][] seasons, int lastS, int lastE) {
        Show n = new Show(seasons, lastS, lastE), was = shows.get(id);
        if (was != null && java.util.Arrays.deepEquals(was.seasons, seasons) && was.lastS == lastS && was.lastE == lastE) return;
        shows.remove(id);
        shows.put(id, n);
        if (was != null && was.numberedOn()) unfold(id, was, n);
        fold(id);
        for (Iterator<Integer> i = shows.keySet().iterator(); shows.size() > SHOWS_MAX && i.hasNext(); ) {
            i.next();
            i.remove();
        }
        changed = true;
    }

    // The paths this answers beside /mine's own and /home, /search, /card/ (Workerless.serves).
    static boolean serves(String path) {
        return path.equals("/timeline") || path.equals("/mine") || path.equals("/mine/history") || path.equals("/mine/unwatch")
            || LIST.matcher(path).matches();
    }

    // These lists need the card a request does not carry (the worker asks TMDB): the caller supplies it.
    static boolean needsCard(String path) {
        Matcher m = LIST.matcher(path);
        return m.matches() && (List.of("history", "book", "like", "wath").contains(m.group(1)) || viewedSeries(path));
    }

    static boolean viewedSeries(String path) {
        return path.startsWith("/mine/viewed/tv/");
    }

    // True once since the last call when a request changed what is kept: the caller saves it.
    synchronized boolean takeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    /** One request: post is whether a body was sent (a method), card the entry for history and book. */
    synchronized Result handle(boolean post, String path, String query, byte[] body, Home.Card card, long now) {
        try {
            if (path.equals("/timeline")) return post ? write(body, now) : timelines(param(query, "hash"));
            if (path.equals("/mine") && !post) return new Result(200, mine(now).toString());
            if (path.equals("/mine/history") && !post) return new Result(200, page(param(query, "tz")).toString());
            if (path.equals("/mine/unwatch") && post) return unwatch(body, now);
            Matcher m = LIST.matcher(path);
            if (post && m.matches()) return list(m.group(1), m.group(2), Integer.parseInt(m.group(3)), card, now);
        } catch (JSONException | NumberFormatException e) {
            return new Result(400, "{}");
        }
        return new Result(404, "{}");
    }

    // GET /timeline[?hash=a,b] -> {timelines: {hash: {time, duration, percent, updated[, card, season, episode]}}}
    private Result timelines(String only) throws JSONException {
        JSONObject out = new JSONObject();
        Iterable<String> keys = points.keySet();
        if (!only.isEmpty()) {
            List<String> some = new ArrayList<>();
            for (String h : only.split(",")) if (points.containsKey(h)) some.add(h);
            keys = some;
        }
        for (String h : keys) {
            Pt p = points.get(h);
            JSONObject o = new JSONObject().put("time", p.time).put("duration", p.duration).put("percent", p.percent)
                .put("updated", p.updated);
            if (p.card != null) {
                o.put("card", p.card);
                if (p.season > 0) o.put("season", p.season).put("episode", p.episode);
            }
            out.put(h, o);
        }
        return new Result(200, new JSONObject().put("timelines", out).toString());
    }

    // POST /timeline {timelines: [{hash, time, duration, percent[, updated, card, season, episode]}]} -> 204. Per
    // point the newer wins (updated, stamped now when missing); a bad one refuses the lot (400), as the worker does.
    private Result write(byte[] body, long now) throws JSONException {
        JSONArray list = new JSONObject(new String(body, StandardCharsets.UTF_8)).optJSONArray("timelines");
        if (list == null || list.length() > POINTS_MAX) return new Result(400, "{}");
        for (int i = 0; i < list.length(); i++) {
            JSONObject t = list.optJSONObject(i);
            if (t == null || !HASH.matcher(String.valueOf(t.opt("hash"))).matches() || !(t.opt("time") instanceof Number)
                || !(t.opt("duration") instanceof Number) || !(t.opt("percent") instanceof Number)
                || t.has("updated") && !(t.opt("updated") instanceof Number)) return new Result(400, "{}");
        }
        for (int i = 0; i < list.length(); i++) {
            JSONObject t = list.getJSONObject(i);
            String hash = String.valueOf(t.get("hash"));
            // Never later than now: a stamp from a clock that was ahead would win over every later report
            boolean stamped = !t.has("updated");
            long updated = stamped ? now : Math.min(now, Math.round(t.getDouble("updated")));
            Pt was = points.get(hash);
            if (!stamped && was != null && updated <= was.updated) continue;
            String card = CARD.matcher(t.optString("card")).matches() ? t.optString("card") : null;
            int season = t.optInt("season"), episode = t.optInt("episode");
            if (season <= 0) season = episode = 0;
            if (card == null && was != null) { // COALESCE: what it came with stays
                card = was.card;
                season = season > 0 ? season : was.season;
                episode = season > 0 && episode > 0 ? episode : was.episode;
            }
            points.put(hash, new Pt((int) Math.round(t.getDouble("time")), (int) Math.round(t.getDouble("duration")),
                (int) Math.round(t.getDouble("percent")), updated, card, season, episode));
            changed = true;
            finished(points.get(fold(hash)), now);
            if (card != null && card.matches("tv_\\d{1,9}") && t.getDouble("percent") >= 90) {
                int id = Integer.parseInt(card.substring(3));
                if (lastOut(id)[0] == 0) unjudged.add(id);
            }
        }
        prune();
        return new Result(204, "");
    }

    // What is past the limits goes (MarkRuns.cut)
    private void prune() {
        if (points.size() <= POINTS_MAX) return;
        Map<String, JSONArray> kept = arrays();
        MarkRuns.cut(kept, titles);
        points.keySet().retainAll(kept.keySet());
    }

    private Map<String, JSONArray> arrays() {
        Map<String, JSONArray> out = new HashMap<>();
        for (Map.Entry<String, Pt> e : points.entrySet()) {
            Pt p = e.getValue();
            out.put(e.getKey(), new JSONArray().put(p.time).put(p.duration).put(p.percent).put(p.updated)
                .put(p.card == null ? "" : p.card).put(p.season).put(p.episode));
        }
        return out;
    }

    // A series' original title, known when its card opens: what Lampa's keys of its episodes are made of
    synchronized void titled(int id, String original) {
        if (original.isEmpty() || !titles.computeIfAbsent("tv_" + id, k -> new java.util.TreeSet<>()).add(original)) return;
        for (Pt p : points.values()) changed |= ("tv_" + id).equals(p.card); // kept as runs from now on
        fold(id);
        prune(); // by their limit too: past it a reader would leave out the last ones, not the oldest
    }

    // One point an episode, in our numbering (the owner's ask, 2026-12-29): a point made by Lampa on the web with TMDB's number
    // (One Piece S23 E1164, ours S23 E9) moves to our key and number, the newer one winning; a tie keeps the one with a time, else ours.
    // Needs the series' counts (note) and its original title (titled, or a run of the file).
    private void fold() {
        for (int id : new ArrayList<>(shows.keySet())) fold(id);
    }

    private void fold(int id) {
        Show s = shows.get(id);
        if (s == null || !s.numberedOn() || !titles.containsKey("tv_" + id)) return; // nearly every series
        for (String h : new ArrayList<>(points.keySet())) if (("tv_" + id).equals(points.get(h).card)) fold(h);
    }

    // A season that grew to its first number (12 episodes from 13 on, now 13) is no more told from one counted from 1: the screens show
    // TMDB's numbers again (Film.fromOne), and so do the points
    private void unfold(int id, Show was, Show now) {
        for (String h : new ArrayList<>(points.keySet())) {
            Pt p = points.get(h);
            if (!("tv_" + id).equals(p.card) || p.season <= 0) continue;
            int t = was.tmdb(p.season, p.episode);
            if (t == p.episode || now.ours(p.season, t) != t) continue;
            for (String title : titles.getOrDefault(p.card, Set.of())) {
                if (!Timeline.key(title, p.season, p.episode).equals(h)) continue;
                points.remove(h);
                points.merge(Timeline.key(title, p.season, t), new Pt(p.time, p.duration, p.percent, p.updated, p.card, p.season, t), (a, b) -> a.updated >= b.updated ? a : b);
                changed = true;
                break;
            }
        }
    }

    // Where the point of hash is after: its own key, or ours
    private String fold(String hash) {
        Pt p = points.get(hash);
        if (p == null || p.card == null || p.season <= 0 || !p.card.startsWith("tv_") || !CARD.matcher(p.card).matches()) return hash;
        Show sh = shows.get(Integer.parseInt(p.card.substring(3)));
        int e = sh == null ? p.episode : sh.ours(p.season, p.episode);
        if (e == p.episode) return hash;
        for (String t : titles.getOrDefault(p.card, Set.of())) {
            if (!Timeline.key(t, p.season, p.episode).equals(hash)) continue;
            String ours = Timeline.key(t, p.season, e);
            Pt o = points.get(ours);
            points.remove(hash);
            if (o == null || p.updated > o.updated || p.updated == o.updated && p.time > 0 && o.time == 0) {
                points.put(ours, new Pt(p.time, p.duration, p.percent, p.updated, p.card, p.season, e));
            }
            changed = true;
            return ours;
        }
        return hash;
    }

    // json()'s points: each of a series numbered on also in TMDB's number and key (same values), so an older LampaX and Lampa on the web
    // find theirs. Newest first up to the
    // limits of MarkRuns.cut, so that cut leaves them be.
    private Map<String, JSONArray> forFile() {
        Map<String, JSONArray> all = arrays();
        int hand = 0, rest = 0;
        for (Map.Entry<String, JSONArray> e : all.entrySet()) {
            if (MarkRuns.title(e.getKey(), e.getValue(), titles) == null) rest++;
            else hand++;
        }
        List<Map.Entry<String, JSONArray>> more = new ArrayList<>();
        for (Map.Entry<String, Pt> e : points.entrySet()) {
            Pt p = e.getValue();
            Show sh = p.card == null || !p.card.startsWith("tv_") || !CARD.matcher(p.card).matches() || p.season <= 0 ? null : shows.get(Integer.parseInt(p.card.substring(3)));
            int t = sh == null ? p.episode : sh.tmdb(p.season, p.episode);
            if (t == p.episode) continue;
            for (String title : titles.getOrDefault(p.card, Set.of())) {
                if (!Timeline.key(title, p.season, p.episode).equals(e.getKey())) continue;
                more.add(Map.entry(Timeline.key(title, p.season, t), new JSONArray().put(p.time).put(p.duration).put(p.percent).put(p.updated)
                    .put(p.card).put(p.season).put(t)));
                break;
            }
        }
        more.sort(Comparator.<Map.Entry<String, JSONArray>>comparingLong(e -> -e.getValue().optLong(3)).thenComparing(Map.Entry::getKey));
        for (Map.Entry<String, JSONArray> e : more) {
            boolean byHand = MarkRuns.title(e.getKey(), e.getValue(), titles) != null;
            if (all.containsKey(e.getKey()) || (byHand ? hand >= MarkRuns.HAND_MAX : rest >= POINTS_MAX)) continue;
            all.put(e.getKey(), e.getValue());
            if (byHand) hand++;
            else rest++;
        }
        return all;
    }

    // A point nothing was played for (Timeline.watchedBody)
    static boolean byHand(int duration, int percent) {
        return duration == 0 && percent == 100;
    }

    // POST /mine/unwatch {hashes: [...]} -> 204: the points back to the start, stamped now.
    private Result unwatch(byte[] body, long now) throws JSONException {
        JSONArray hashes = new JSONObject(new String(body, StandardCharsets.UTF_8)).optJSONArray("hashes");
        if (hashes == null || hashes.length() == 0 || hashes.length() > POINTS_MAX) return new Result(400, "{}");
        for (int i = 0; i < hashes.length(); i++) {
            if (!HASH.matcher(String.valueOf(hashes.opt(i))).matches()) return new Result(400, "{}");
        }
        for (int i = 0; i < hashes.length(); i++) {
            String h = String.valueOf(hashes.get(i));
            Pt p = points.get(h);
            if (p == null) continue;
            points.put(h, new Pt(0, p.duration, 0, now, p.card, p.season, p.episode));
            if (last(p) && "viewed".equals(marks.get(p.card))) { // the last one out isn't watched: nor is the series
                marks.remove(p.card);
                viewed.remove(p.card);
            }
        }
        changed = true;
        return new Result(204, "");
    }

    // POST /mine/<list>/<type>/<id> -> 204. history and book move the card to the front (once each); unhistory and
    // unbook take it out; viewed, scheduled and thrown mark it (one at a time), none clears the mark.
    // CUB's history, My list and marks into the device's, so Drive's file has them too (the owner's ask, 2026-12-09):
    // a title once, at its newer time; a mark the device has stays the device's. Changed only when CUB had more.
    synchronized void fold(Cloud c) {
        boolean more = union(history, c.history, HISTORY_MAX) | union(book, c.book, BOOK_MAX) | union(like, c.like, BOOK_MAX)
            | union(wath, c.wath, BOOK_MAX);
        for (Map.Entry<String, String> e : c.marks.entrySet()) more |= marks.putIfAbsent(e.getKey(), e.getValue()) == null;
        if (more) changed = true;
    }

    // to: the newest of both lists, a title once at its newer time, newest first; whether to changed
    private static boolean union(List<Entry> to, List<Entry> from, int max) {
        Map<String, Entry> all = new LinkedHashMap<>();
        for (Entry e : to) all.put(key(e.card), e);
        for (Entry e : from) {
            Entry was = all.get(key(e.card));
            if (was == null || e.t > was.t) all.put(key(e.card), e);
        }
        List<Entry> out = new ArrayList<>(all.values());
        out.sort((x, y) -> Long.compare(y.t, x.t));
        while (out.size() > max) out.remove(out.size() - 1);
        if (out.equals(to)) return false;
        to.clear();
        to.addAll(out);
        return true;
    }

    // Drive's merge (DriveRows.merge) in place of this device's points, history, My list and marks; the rest
    // (season counts, air dates, voices found) is the device's own
    // was: json() as it went into the merge. What was played or marked while Drive answered stays, for the next sync.
    void take(String json, String was) {
        // The merge may be a plugin's, which takes its time: not under the store's lock, where the screens would wait for it. What changed
        // meanwhile is merged again below, with the app's own, which is quick.
        String mine;
        synchronized (this) {
            mine = json();
        }
        String merged = json;
        try {
            if (!mine.equals(was)) merged = SyncRunner.merge(was, "", mine, json, "", 0);
        } catch (JSONException e) {
            return; // never: numbers and strings only
        }
        synchronized (this) {
            String now = json();
            try {
                if (!now.equals(mine)) merged = DriveRows.merge(was, now, json);
            } catch (JSONException e) {
                return;
            }
            apply(merged, now);
        }
    }

    static final int RESCUE = 10; // history titles a merged file may take from this device before the device's own copy is kept

    static final int COPIES = 3;

    /** Where the device's own JSON goes when a merged file drops RESCUE history titles or more: LocalStore gives it to keepCopy. */
    volatile Consumer<String> rescue = s -> { };

    // A file of its own in dir, the newest COPIES kept: a harmless one (the first sync of two long lists) must not take a later loss's place
    static void keepCopy(File dir, String json, long now) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no " + dir.getName());
        try (FileOutputStream out = new FileOutputStream(new File(dir, now + ".json"))) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        }
        String[] all = dir.list();
        if (all == null) return;
        Arrays.sort(all); // times of one length: the oldest first
        for (int i = 0; i < all.length - COPIES; i++) new File(dir, all[i]).delete();
    }

    // The merged file in place of the store; now: json() as it was
    private void apply(String json, String now) {
        LocalMine got = parse(json);
        Set<String> kept = new HashSet<>();
        for (Entry e : got.history) kept.add(key(e.card));
        int gone = 0;
        for (Entry e : history) if (!kept.contains(key(e.card))) gone++;
        if (gone >= RESCUE) rescue.accept(now);
        Set<String> here = new HashSet<>();
        for (Pt p : points.values()) here.add(p.card);
        for (int id : got.unjudged) if (!here.contains("tv_" + id)) unjudged.add(id); // watched on another device, new to this one
        points.clear();
        points.putAll(got.points);
        got.titles.forEach((card, of) -> titles.computeIfAbsent(card, k -> new java.util.TreeSet<>()).addAll(of));
        fold();
        prune();
        history.clear();
        history.addAll(got.history);
        for (List<Entry> to : List.of(book, like, wath)) to.clear();
        book.addAll(got.book);
        like.addAll(got.like);
        wath.addAll(got.wath);
        marks.clear();
        marks.putAll(got.marks);
        viewed.keySet().removeIf(k -> !"viewed".equals(marks.get(k)));
        viewed.putAll(got.viewed); // a file written by a version without them: this device's stay
        changed = true;
    }

    private Result list(String list, String type, int id, Home.Card card, long now) {
        String key = type + "_" + id;
        if (card == null && List.of("history", "book", "like", "wath").contains(list)) return new Result(502, "{}"); // no TMDB card
        if (List.of("viewed", "scheduled", "thrown", "none").contains(list)) viewed.remove(key);
        if (list.equals("viewed") && type.equals("tv")) starts(card != null ? card : new Home.Card(id, "tv", "", "", "", 0, ""), now);
        switch (list) {
            case "history" -> add(history, card, key, now, HISTORY_MAX);
            case "book" -> add(book, card, key, now, BOOK_MAX);
            case "like" -> add(like, card, key, now, BOOK_MAX);
            case "wath" -> add(wath, card, key, now, BOOK_MAX);
            case "unlike" -> like.removeIf(e -> key(e.card).equals(key));
            case "unwath" -> wath.removeIf(e -> key(e.card).equals(key));
            case "unhistory" -> history.removeIf(e -> key(e.card).equals(key));
            case "unbook" -> book.removeIf(e -> key(e.card).equals(key));
            case "none" -> marks.remove(key);
            default -> mark(key, list);
        }
        changed = true;
        return new Result(204, "");
    }

    private void mark(String key, String mark) {
        marks.remove(key); // re-added last: the oldest go first
        marks.put(key, mark);
        for (Iterator<String> i = marks.keySet().iterator(); marks.size() > MARKS_MAX && i.hasNext(); ) {
            i.next();
            i.remove();
        }
    }

    private static void add(List<Entry> to, Home.Card card, String key, long now, int max) {
        to.removeIf(e -> key(e.card).equals(key));
        to.add(0, new Entry(now, card));
        while (to.size() > max) to.remove(to.size() - 1);
    }

    private static String key(Home.Card c) {
        return c.type() + "_" + c.id();
    }

    // A card kept before TMDB had its backdrop (a new title: score 0, none) takes the one learnt since, in each list,
    // at its own time; one that has a backdrop keeps it. Drive's merge sees the entry changed and takes it over.
    synchronized void backdrop(Home.Card c, String path) {
        if (path.isEmpty()) return;
        for (List<Entry> l : List.of(history, book, like, wath)) {
            for (int i = 0; i < l.size(); i++) {
                Home.Card k = l.get(i).card;
                if (!key(k).equals(key(c)) || !k.backdrop().isEmpty()) continue;
                l.set(i, new Entry(l.get(i).t, new Home.Card(k.id(), k.type(), k.name(), k.year(), k.poster(), k.score(), path, k.anime())));
                changed = true;
            }
        }
    }

    // The launcher's channels (ChannelRows): each list's cards, newest first, and the marks, newest last
    synchronized Map<String, List<Home.Card>> lists() {
        Map<String, List<Home.Card>> out = new HashMap<>();
        out.put("history", cardsOf(history));
        out.put("book", cardsOf(book));
        out.put("like", cardsOf(like));
        out.put("wath", cardsOf(wath));
        return out;
    }

    private static List<Home.Card> cardsOf(List<Entry> list) {
        List<Home.Card> out = new ArrayList<>(list.size());
        for (Entry e : list) out.add(e.card);
        return out;
    }

    synchronized Map<String, String> marks() {
        return new LinkedHashMap<>(marks);
    }

    // Not followed any more; a series marked Watched it still is (behind).
    private boolean away(String key) {
        String m = marks.get(key);
        return "thrown".equals(m) || "scheduled".equals(m) || "viewed".equals(m) && !key.startsWith("tv_");
    }

    // The newest point of a film or a series' episode of a card.
    private Pt newest(String key, boolean onlyPartly) {
        Pt best = null;
        for (Pt p : points.values()) {
            if (key.equals(p.card) && (!onlyPartly || p.percent < 90) && (best == null || p.updated > best.updated)) best = p;
        }
        return best;
    }

    // GET /mine: {rows, marks, grades, new, mylist, left, percent, seen, next, coming, follows, news, because}.
    // Continue browsing: Lampa's continues() (core/favorite.js): the history, newest first, but for what is marked
    // Watched (a series: until its next episode, continuing()) or Not interested (and Finish later, its own row), its first 19, played here or not. A film begun shows
    // its time left; "next" is a series' episode to go on with ("S2 E4 · 12m left", "S2 E5 · up next"). My list: the books.
    private JSONObject mine(long now) throws JSONException {
        JSONArray cont = new JSONArray();
        JSONObject lefts = new JSONObject(), percent = new JSONObject(), next = new JSONObject();
        JSONArray seen = new JSONArray(), mylist = new JSONArray(), mine = new JSONArray();
        for (Entry e : history) {
            String key = key(e.card);
            Pt film = e.card.type().equals("movie") ? newest(key, false) : null;
            if (film != null && film.percent >= 90) seen.put(key);
        }
        for (Entry e : continuing(now)) {
            String key = key(e.card);
            Pt film = e.card.type().equals("movie") ? newest(key, false) : null;
            if (film != null) {
                if (film.time >= filmStartedS && film.percent < 90) {
                    lefts.put(key, Math.max(0, film.duration - film.time));
                    percent.put(key, film.percent);
                }
            } else if (e.card.type().equals("tv")) {
                String n = nextOf(key, e.card.id(), lefts);
                if (n != null) next.put(key, n);
            }
            cont.put(array(e.card));
        }
        JSONArray rows = new JSONArray();
        if (cont.length() > 0) rows.put(new JSONArray().put("Continue browsing").put(cont));
        // My list: Bookmarks and Later together, newest first (the worker's row); not a film watched, a series stays: its mark comes by itself
        List<Entry> listed = new ArrayList<>(book);
        union(listed, wath, BOOK_MAX);
        for (Entry b : listed) {
            mylist.put(key(b.card));
            if (mine.length() < MY_LIST_ROW && !(b.card.type().equals("movie") && "viewed".equals(marks.get(key(b.card))))) mine.put(array(b.card));
        }
        if (mine.length() > 0) rows.put(new JSONArray().put("My list").put(mine));
        // Lampa's Favorites screen (components/bookmarks.js): each kind's titles, and its first 20 as a row
        JSONObject books = new JSONObject();
        JSONArray bookmarks = new JSONArray();
        String[][] kinds = {{"book", "Bookmarks"}, {"like", "Like"}, {"wath", "Later"}};
        for (String[] k : kinds) {
            List<Entry> l = k[0].equals("book") ? book : k[0].equals("like") ? like : wath;
            JSONArray keys = new JSONArray(), cards = new JSONArray();
            for (Entry e : l) {
                keys.put(key(e.card));
                if (cards.length() < 20) cards.put(array(e.card));
            }
            books.put(k[0], keys);
            if (cards.length() > 0) bookmarks.put(new JSONArray().put(k[1]).put(cards));
        }
        JSONArray seenKeys = new JSONArray(); // Lampa's menu has History among them
        for (Entry e : history) seenKeys.put(key(e.card));
        books.put("history", seenKeys);
        JSONArray finish = new JSONArray();
        for (Entry l : later) {
            Pt film = l.card.type().equals("movie") ? newest(key(l.card), false) : null;
            if (!"viewed".equals(marks.get(key(l.card))) && (film == null || film.percent < 90) && finish.length() < MY_LIST_ROW) {
                finish.put(array(l.card));
            }
        }
        if (finish.length() > 0) rows.put(new JSONArray().put("Finish later").put(finish));
        JSONArray coming = new JSONArray(), news = new JSONArray();
        airing(now, coming, news);
        return new JSONObject().put("rows", rows).put("marks", new JSONObject(marks)).put("grades", new JSONObject())
            .put("new", new JSONObject()).put("mylist", mylist).put("books", books).put("bookmarks", bookmarks).put("left", lefts).put("percent", percent).put("seen", seen)
            .put("next", next).put("coming", coming).put("follows", new JSONArray()).put("news", news)
            .put("because", new JSONObject());
    }

    // The episode being watched past the furthest one watched (w); null: none
    private Pt going(String key, int id, int[] w) {
        Pt going = null;
        for (Pt p : points.values()) {
            if (key.equals(p.card) && p.season > 0 && (p.season > w[0] || p.season == w[0] && own(id, p.season, p.episode) > w[1]) && p.percent < 90
                && p.time >= triedS && p.duration > p.time && (going == null || p.updated > going.updated)) going = p;
        }
        return going;
    }

    // A series' episode to go on with: the one being watched past triedS after its furthest episode watched to 90 %
    // ("S2 E4 · 12m left"), else the one after that ("S2 E5 · up next") when the counts (note) say it exists and has
    // aired: none known, no "next". Nothing watched to 90 % yet: only an episode being watched. null: no Continue.
    // Puts the series' aired episodes after the furthest into lefts ("26 ep", the worker's) when the counts say.
    private String nextOf(String key, int id, JSONObject lefts) throws JSONException {
        int[] w = watched(key);
        int ws = w[0], we = w[1];
        Show show = shows.get(id);
        if (ws > 0 && show != null && show.count(ws) > 0 && show.left(ws, we) > 0) lefts.put(key, show.left(ws, we) + " ep");
        Pt going = going(key, id, w);
        if (ws == 0 && going != null && show != null && show.count(going.season) > 0 && show.left(going.season, own(id, going.season, going.episode) - 1) > 0) {
            lefts.put(key, show.left(going.season, own(id, going.season, going.episode) - 1) + " ep"); // begun, none watched to 90 %: from this one on
        }
        if (going != null) return "S" + going.season + " E" + own(id, going.season, going.episode) + " · " + leftText(going.duration - going.time);
        int[] n = ws == 0 || show == null ? null : show.after(ws, we);
        return n == null ? null : "S" + n[0] + " E" + n[1] + " · up next";
    }

    // The furthest episode of a series watched to 90 % ({0, 0}: none).
    private int[] furthest(String key) {
        int ws = 0, we = 0;
        for (Pt p : points.values()) {
            if (!key.equals(p.card) || !key.startsWith("tv_") || p.season <= 0 || p.percent < 90 || p.season < ws) continue;
            int e = own(Integer.parseInt(key.substring(3)), p.season, p.episode);
            if (p.season > ws || e > we) {
                ws = p.season;
                we = e;
            }
        }
        return new int[] {ws, we};
    }

    static String leftText(int seconds) {
        int m = Math.max(1, Math.round(seconds / 60f));
        return m >= 60 ? m / 60 + "h " + m % 60 + "m left" : m + "m left";
    }

    // GET /mine/history?tz=: {items: [[t, card, what, left, lampa, [hash, ...]], ...]}, newest first, HISTORY_MAX. The
    // worker's contract: a title once for each DAY it was played (its points of that day past triedS or finished: the
    // episodes "S1 E6 and E7", the points Mark unwatched takes back, the newest one's seconds left: 0 watched, -1 no
    // point); "lampa" 0: all of it was played here. A title played since its last day with a point (a try under
    // triedS, or marked unwatched): one more row at its history time, left -1.
    private JSONObject page(String tz) throws JSONException {
        long offset = 0;
        try {
            offset = Math.max(-840, Math.min(840, Long.parseLong(tz))) * 60_000L;
        } catch (NumberFormatException e) {
            // UTC
        }
        List<Object[]> rows = new ArrayList<>(); // {t, JSONArray row}
        for (Entry e : history) {
            String key = key(e.card);
            Map<Long, List<Map.Entry<String, Pt>>> days = new java.util.TreeMap<>();
            long latest = Long.MIN_VALUE;
            for (Map.Entry<String, Pt> x : points.entrySet()) {
                Pt p = x.getValue();
                if (!key.equals(p.card) || p.time < triedS && p.percent < 90) continue;
                days.computeIfAbsent(Math.floorDiv(p.updated + offset, 86_400_000L), d -> new ArrayList<>()).add(x);
                latest = Math.max(latest, p.updated);
            }
            if (days.isEmpty() || e.t > latest && !days.containsKey(Math.floorDiv(e.t + offset, 86_400_000L))) {
                days.put(Long.MAX_VALUE, new ArrayList<>()); // the history's own row
            }
            for (List<Map.Entry<String, Pt>> day : days.values()) {
                day.sort(Comparator.<Map.Entry<String, Pt>>comparingInt(x -> x.getValue().season)
                    .thenComparingInt(x -> x.getValue().episode));
                Pt last = null;
                JSONArray hashes = new JSONArray(), eps = new JSONArray();
                for (Map.Entry<String, Pt> x : day) {
                    Pt p = x.getValue();
                    if (last == null || p.updated > last.updated) last = p;
                    hashes.put(x.getKey());
                    if (e.card.type().equals("tv") && p.season > 0) eps.put(new JSONArray().put(p.season).put(own(e.card.id(), p.season, p.episode)));
                }
                long t = last == null ? e.t : last.updated;
                int left = last == null ? -1 : last.percent >= 90 ? 0 : Math.max(0, last.duration - last.time);
                rows.add(new Object[] {t, new JSONArray().put(t).put(array(e.card)).put(episodes(eps)).put(left).put(0)
                    .put(hashes)});
            }
        }
        rows.sort((a, b) -> Long.compare((Long) b[0], (Long) a[0]));
        JSONArray items = new JSONArray();
        for (Object[] r : rows) {
            if (items.length() < HISTORY_MAX) items.put(r[1]);
        }
        return new JSONObject().put("items", items);
    }

    // [[season, episode], ...] in order -> "S1 E6", "S1 E6 and E7", "S1 E3 to E7" (one run), "S1 E1, E5 and S2 E1"
    // (the worker's episodesText)
    static String episodes(JSONArray eps) throws JSONException {
        int n = eps.length();
        if (n == 0) return "";
        List<String> names = new ArrayList<>();
        boolean run = true;
        for (int i = 0; i < n; i++) {
            int s = eps.getJSONArray(i).getInt(0), e = eps.getJSONArray(i).getInt(1);
            boolean same = i > 0 && s == eps.getJSONArray(i - 1).getInt(0);
            names.add(same ? "E" + e : "S" + s + " E" + e);
            run &= i == 0 || same && e == eps.getJSONArray(i - 1).getInt(1) + 1;
        }
        if (n > 2 && run) return names.get(0) + " to E" + eps.getJSONArray(n - 1).getInt(1);
        if (n == 1) return names.get(0);
        return String.join(", ", names.subList(0, n - 1)) + " and " + names.get(n - 1);
    }

    // [id, type, name, year, poster_path, score, backdrop_path]: a card as Home's rows carry it
    static JSONArray array(Home.Card c) {
        return new JSONArray().put(c.id()).put(c.type()).put(c.name()).put(c.year()).put(c.poster()).put(c.score())
            .put(c.backdrop());
    }

    // The store as one JSON text, and back (a damaged or empty one: nothing kept).
    synchronized String json() {
        try {
            JSONObject out = new JSONObject();
            MarkRuns.write(out, forFile(), titles);
            JSONObject counts = new JSONObject();
            for (Map.Entry<Integer, Show> e : shows.entrySet()) {
                Show sh = e.getValue();
                JSONArray all = new JSONArray();
                for (int[] x : sh.seasons) all.put(new JSONArray().put(x[0]).put(x[1]));
                counts.put(String.valueOf(e.getKey()), new JSONArray().put(sh.lastS).put(sh.lastE).put(all));
            }
            JSONObject air = new JSONObject();
            for (Map.Entry<Integer, Air> e : airs.entrySet()) {
                Air a = e.getValue();
                air.put(String.valueOf(e.getKey()), new JSONArray().put(a.nextDate).put(a.nextS).put(a.nextE).put(a.lastDate)
                    .put(a.lastS).put(a.lastE));
            }
            JSONObject found = new JSONObject();
            for (Map.Entry<Integer, Voiced> e : voiced.entrySet()) {
                Voiced v = e.getValue();
                found.put(String.valueOf(e.getKey()), new JSONArray().put(v.season).put(v.episode).put(v.t).put(v.voice));
            }
            JSONObject seasons = new JSONObject();
            for (Map.Entry<Integer, List<Ep>> e : eps.entrySet()) {
                JSONArray all = new JSONArray();
                for (Ep p : e.getValue()) all.put(new JSONArray().put(p.date).put(p.season).put(p.episode));
                seasons.put(String.valueOf(e.getKey()), all);
            }
            // the original titles of the series with points: the file's runs have only the ones marked by hand
            JSONObject names = new JSONObject();
            Set<String> with = new java.util.TreeSet<>();
            for (Pt p : points.values()) if (p.card != null && titles.containsKey(p.card)) with.add(p.card);
            for (String card : with) names.put(card, new JSONArray(titles.get(card)));
            JSONObject news = new JSONObject();
            for (Map.Entry<Integer, Long> e : learnt.entrySet()) if (airs.containsKey(e.getKey())) news.put(String.valueOf(e.getKey()), e.getValue().longValue());
            JSONArray starts = new JSONArray(); // as the lists' entries: DriveRows merges them alike
            for (Viewed v : viewed.values()) starts.put(new JSONArray().put(v.t).put(array(v.card)).put(v.season).put(v.episode));
            return out.put("history", entries(history)).put("book", entries(book)).put("like", entries(like)).put("wath", entries(wath))
                .put("marks", new JSONObject(marks)).put("viewed", starts).put("shows", counts).put("air", air).put("eps", seasons).put("voiced", found).put("due", new JSONArray(owed)).put("judge", new JSONArray(unjudged)).put("learnt", news).put("titles", names).toString();
        } catch (JSONException e) {
            throw new AssertionError(e); // numbers and strings only
        }
    }

    private static JSONArray entries(List<Entry> list) throws JSONException {
        JSONArray a = new JSONArray();
        for (Entry e : list) a.put(new JSONArray().put(e.t).put(array(e.card)));
        return a;
    }

    // A bad element is skipped, the rest kept; a text that is no JSON at all gives an empty store.
    static LocalMine parse(String json) {
        LocalMine s = new LocalMine();
        JSONObject o;
        try {
            o = new JSONObject(json);
        } catch (JSONException e) {
            return s; // not kept: a start from nothing beats a crash on every launch
        }
        for (Map.Entry<String, JSONArray> e : MarkRuns.read(o, s.titles).entrySet()) {
            try {
                JSONArray p = e.getValue();
                s.points.put(e.getKey(), new Pt(p.getInt(0), p.getInt(1), p.getInt(2), p.getLong(3), p.getString(4).isEmpty() ? null
                    : p.getString(4), p.getInt(5), p.getInt(6)));
            } catch (JSONException x) {
                // skipped
            }
        }
        read(o.optJSONArray("history"), s.history, HISTORY_MAX);
        read(o.optJSONArray("book"), s.book, BOOK_MAX);
        read(o.optJSONArray("like"), s.like, BOOK_MAX);
        read(o.optJSONArray("wath"), s.wath, BOOK_MAX);
        JSONObject air = o.optJSONObject("air");
        for (Iterator<String> i = air == null ? List.<String>of().iterator() : air.keys(); i.hasNext(); ) {
            String id = i.next();
            JSONArray a = air.optJSONArray(id);
            try {
                if (a != null) s.airs.put(Integer.parseInt(id), new Air(a.optString(0), a.optInt(1), a.optInt(2), a.optString(3),
                    a.optInt(4), a.optInt(5)));
            } catch (NumberFormatException e) {
                // skipped
            }
        }
        JSONObject found = o.optJSONObject("voiced");
        for (Iterator<String> i = found == null ? List.<String>of().iterator() : found.keys(); i.hasNext(); ) {
            String id = i.next();
            JSONArray a = found.optJSONArray(id);
            try {
                if (a != null) s.voiced.put(Integer.parseInt(id), new Voiced(a.optInt(0), a.optInt(1), a.optLong(2), a.optString(3)));
            } catch (NumberFormatException e) {
                // skipped
            }
        }
        JSONObject months = o.optJSONObject("eps");
        for (Iterator<String> i = months == null ? List.<String>of().iterator() : months.keys(); i.hasNext(); ) {
            String id = i.next();
            JSONArray a = months.optJSONArray(id);
            List<Ep> all = new ArrayList<>();
            for (int j = 0; a != null && j < a.length(); j++) {
                JSONArray p = a.optJSONArray(j);
                if (p != null) all.add(new Ep(p.optString(0), p.optInt(1), p.optInt(2)));
            }
            try {
                s.eps.put(Integer.parseInt(id), all);
            } catch (NumberFormatException e) {
                // skipped
            }
        }
        JSONObject counts = o.optJSONObject("shows");
        for (Iterator<String> i = counts == null ? List.<String>of().iterator() : counts.keys(); i.hasNext(); ) {
            String id = i.next();
            try {
                JSONArray c = counts.getJSONArray(id), all = c.getJSONArray(2);
                int[][] seasons = new int[all.length()][];
                for (int j = 0; j < seasons.length; j++) seasons[j] = new int[] {all.getJSONArray(j).getInt(0), all.getJSONArray(j).getInt(1)};
                s.shows.put(Integer.parseInt(id), new Show(seasons, c.getInt(0), c.getInt(1)));
            } catch (JSONException | NumberFormatException e) {
                // skipped
            }
        }
        JSONObject m = o.optJSONObject("marks");
        for (Iterator<String> i = m == null ? List.<String>of().iterator() : m.keys(); i.hasNext(); ) {
            String k = i.next();
            try {
                s.marks.put(k, m.getString(k));
            } catch (JSONException e) {
                // skipped
            }
        }
        JSONArray starts = o.optJSONArray("viewed");
        for (int i = 0; starts != null && i < starts.length(); i++) {
            try {
                JSONArray v = starts.getJSONArray(i);
                Home.Card c = Home.card(v.getJSONArray(1));
                s.viewed.put(key(c), new Viewed(v.getLong(0), c, v.getInt(2), v.getInt(3)));
            } catch (JSONException e) {
                // skipped
            }
        }
        JSONObject news = o.optJSONObject("learnt");
        for (Iterator<String> i = news == null ? List.<String>of().iterator() : news.keys(); i.hasNext(); ) {
            String id = i.next();
            if (id.matches("\\d{1,9}")) s.learnt.put(Integer.parseInt(id), news.optLong(id));
        }
        JSONObject names = o.optJSONObject("titles");
        for (Iterator<String> i = names == null ? List.<String>of().iterator() : names.keys(); i.hasNext(); ) {
            String card = i.next();
            JSONArray of = names.optJSONArray(card);
            for (int j = 0; of != null && j < of.length(); j++) s.titles.computeIfAbsent(card, k -> new java.util.TreeSet<>()).add(of.optString(j));
        }
        s.fold();
        s.prune();
        JSONArray due = o.optJSONArray("due");
        for (int i = 0; due != null && i < due.length(); i++) s.owed.add(due.optInt(i));
        if (due == null) s.owe();
        JSONArray judge = o.optJSONArray("judge");
        for (int i = 0; judge != null && i < judge.length(); i++) s.unjudged.add(judge.optInt(i));
        if (judge == null) {
            for (Pt p : s.points.values()) if (p.percent >= 90 && p.card != null && p.card.matches("tv_\\d{1,9}")) s.unjudged.add(Integer.parseInt(p.card.substring(3)));
        }
        return s;
    }

    private static void read(JSONArray a, List<Entry> to, int max) {
        for (int i = 0; a != null && i < a.length() && to.size() < max; i++) {
            try {
                to.add(new Entry(a.getJSONArray(i).getLong(0), Home.card(a.getJSONArray(i).getJSONArray(1))));
            } catch (JSONException e) {
                // skipped
            }
        }
    }


    // ---- Signed in to CUB: the reads and writes of CUB (the reference worker's mine, historyPage,
    // bookmark), done from the device. CUB's dump {bookmarks: [{id, type, card_id, card_type: movie|tv, time (ms), data:
    // Lampa's card as JSON text, ...}]} gives the history, My list and Finish later; the points stay the device's own.

    // Lampa's marks as CUB keeps them (Premium accounts only; the app's own go to the device's store)
    private static final Set<String> MARKS_CUB = Set.of("look", "viewed", "scheduled", "continued", "thrown");
    private static final String[] LAMPA_FIELDS = {"poster_path", "overview", "release_date", "id", "original_title",
        "original_language", "title", "backdrop_path", "popularity", "vote_count", "vote_average", "imdb_id", "original_name",
        "name", "first_air_date", "origin_country", "status", "number_of_seasons", "number_of_episodes"};

    /** The account's lists out of the dump: each title once, newest first, and its marks ("movie_603": viewed). */
    record Cloud(List<Entry> history, List<Entry> book, List<Entry> like, List<Entry> wath, List<Entry> scheduled,
                 Map<String, String> marks) {
        Cloud map(UnaryOperator<Home.Card> f) {
            return new Cloud(mapped(history, f), mapped(book, f), mapped(like, f), mapped(wath, f), mapped(scheduled, f), marks);
        }

        private static List<Entry> mapped(List<Entry> l, UnaryOperator<Home.Card> f) {
            List<Entry> out = new ArrayList<>();
            for (Entry e : l) out.add(new Entry(e.t, f.apply(e.card)));
            return out;
        }
    }

    // null: not a dump (CUB answered something else): the worker's 502.
    static Cloud cloud(JSONObject dump) {
        JSONArray all = dump == null ? null : dump.optJSONArray("bookmarks");
        if (all == null) return null;
        List<JSONObject> list = new ArrayList<>();
        Map<String, String> marks = new LinkedHashMap<>();
        for (int i = 0; i < all.length(); i++) {
            JSONObject b = all.optJSONObject(i);
            if (b == null || !b.optString("card_type").matches("movie|tv")) continue;
            if (MARKS_CUB.contains(b.optString("type"))) marks.put(b.optString("card_type") + "_" + b.optString("card_id"), b.optString("type"));
            list.add(b);
        }
        list.sort(Comparator.comparingLong((JSONObject b) -> b.optLong("time")).reversed());
        return new Cloud(titles(list, HISTORY_TITLES, "history"), titles(list, BOOK_MAX, "book"), titles(list, BOOK_MAX, "like"),
            titles(list, BOOK_MAX, "wath"),
            titles(list, MY_LIST_ROW, "scheduled"), marks);
    }

    // The newest bookmarks of these types, a title once, with a TMDB card (the worker's bookmarkCard), max of them.
    private static List<Entry> titles(List<JSONObject> newest, int max, String... types) {
        List<Entry> out = new ArrayList<>();
        Set<String> once = new HashSet<>();
        for (JSONObject b : newest) {
            if (out.size() >= max) break;
            if (!List.of(types).contains(b.optString("type"))) continue;
            Home.Card c = bookmarkCard(b);
            if (c != null && once.add(b.optString("card_type") + "_" + b.optString("card_id"))) out.add(new Entry(b.optLong("time"), c));
        }
        return out;
    }

    // A bookmark's card: Lampa's card in "data" (JSON text); none for one without a TMDB id (another source's).
    static Home.Card bookmarkCard(JSONObject b) {
        try {
            Object d = b.opt("data");
            JSONObject m = d instanceof String t ? new JSONObject(t) : d instanceof JSONObject o ? o : null;
            if (m == null || m.optInt("id") <= 0 || !m.optString("source").isEmpty() && !m.optString("source").matches("(?i)tmdb|cub")) {
                return null;
            }
            return Home.card(Workerless.card(m, b.optString("card_type")));
        } catch (JSONException e) {
            return null;
        }
    }

    // A view of the account for one answer: the device's points, counts and marks (over CUB's own marks) with the
    // account's history and books. Nothing of it is kept.
    synchronized LocalMine view(Cloud c) {
        LocalMine v = new LocalMine();
        v.filmStartedS = filmStartedS;
        v.triedS = triedS;
        v.points.putAll(points);
        v.shows.putAll(shows);
        v.airs.putAll(airs);
        v.learnt.putAll(learnt);
        v.eps.putAll(eps);
        v.voiced.putAll(voiced);
        v.marks.putAll(c.marks);
        v.marks.putAll(marks);
        cubMarks = new HashMap<>(c.marks);
        if (viewed.keySet().removeIf(k -> !"viewed".equals(v.marks.get(k)))) changed = true; // taken off in CUB: put again, it starts anew
        v.viewed.putAll(viewed);
        // CUB's and the device's (what Drive brought from the other devices), a title once
        v.history.addAll(c.history);
        union(v.history, history, HISTORY_TITLES);
        v.book.addAll(c.book);
        union(v.book, book, BOOK_MAX);
        v.like.addAll(c.like);
        union(v.like, like, BOOK_MAX);
        v.wath.addAll(c.wath);
        union(v.wath, wath, BOOK_MAX);
        // Finish later: the history's Scheduled ones, then CUB's own, each once (the worker's `later`)
        Set<String> once = new HashSet<>();
        for (Entry e : c.history) if ("scheduled".equals(v.marks.get(key(e.card))) && once.add(key(e.card))) v.later.add(e);
        for (Entry e : c.scheduled) if (once.add(key(e.card))) v.later.add(e);
        while (v.later.size() > MY_LIST_ROW) v.later.remove(v.later.size() - 1);
        return v;
    }

    // {list, type, id} of a request that CUB keeps too (the worker's bookmark(): history, book and their removals);
    // null: the others (marks) stay on the device, as the worker keeps them in its own database.
    static String[] cubWrite(String path) {
        Matcher m = LIST.matcher(path);
        if (!m.matches() || !List.of("history", "book", "like", "wath", "unbook", "unlike", "unwath", "unhistory").contains(m.group(1))) return null;
        return new String[] {m.group(1), m.group(2), m.group(3)};
    }

    // The card as the worker adds it to CUB: Lampa's fields of TMDB's answer (m), source tmdb, genre ids, and the img.
    static JSONObject lampaCard(JSONObject m) throws JSONException {
        JSONObject card = new JSONObject().put("source", "tmdb");
        JSONArray ids = new JSONArray(), genres = m.optJSONArray("genres");
        for (int i = 0; genres != null && i < genres.length(); i++) {
            if (genres.optJSONObject(i) != null) ids.put(genres.getJSONObject(i).opt("id"));
        }
        card.put("genre_ids", ids);
        for (String k : LAMPA_FIELDS) if (!m.isNull(k)) card.put(k, m.get(k));
        if (!card.optString("poster_path").isEmpty()) card.put("img", "https://image.tmdb.org/t/p/w300" + card.getString("poster_path"));
        return card;
    }

    // What to send CUB for a write, from the dump: {method, kind, bookmark id, data} for each. Removing (unbook,
    // unhistory): every bookmark of the card of those kinds, with the card CUB keeps in it; adding: one "add" of the
    // card, over the bookmark of that list when there is one (id "0": a new one).
    static List<String[]> sends(JSONObject dump, String list, String type, int id, String card) {
        List<String[]> out = new ArrayList<>();
        JSONArray all = dump.optJSONArray("bookmarks");
        String removes = list.startsWith("un") ? list.substring(2) : null; // each kind by itself, as Lampa's Favorite.toggle
        String own = "0";
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject b = all.optJSONObject(i);
            if (b == null || !b.optString("card_id").equals(String.valueOf(id)) || !b.optString("card_type").equals(type)) continue;
            if (removes == null && b.optString("type").equals(list) && own.equals("0")) own = b.optString("id");
            if (removes != null && List.of(removes.split(" ")).contains(b.optString("type"))) {
                out.add(new String[] {"remove", b.optString("type"), b.optString("id"), b.opt("data") instanceof String t ? t
                    : String.valueOf(b.opt("data"))});
            }
        }
        if (removes == null) out.add(new String[] {"add", list, own, card});
        return out;
    }

    // A ?name=value of a query string: "" when it has none.
    private static String param(String query, String name) {
        for (String p : query.split("&")) {
            int eq = p.indexOf('=');
            if (eq > 0 && p.substring(0, eq).equals(name)) return p.substring(eq + 1);
        }
        return "";
    }

    // Test access
    synchronized Map<Integer, Show> shows() {
        return new HashMap<>(shows);
    }

    synchronized Map<String, Pt> points() {
        return new HashMap<>(points);
    }
}
