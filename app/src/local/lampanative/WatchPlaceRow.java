package local.lampanative;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import local.lampanative.WatchPlace.Alt;
import local.lampanative.WatchPlace.Answers;
import local.lampanative.WatchPlace.Arm;
import local.lampanative.WatchPlace.Part;
import local.lampanative.WatchPlace.Place;
import local.lampanative.WatchPlace.Q;
import local.lampanative.WatchPlace.Verdict;
import local.lampanative.WatchPlaceStore.WatchCard;
import org.json.JSONObject;

/**
 * The plugin's watch-timeline, watch-resume and watch-menu blocks (lines 1196-1645) as pure logic: a list element placed (hashOf),
 * the pinned row of "По сериям" (pinRow, pinVariants, pinSeason), the "continue" targets, and the match menu's options.
 * Lampa's timeline storage, the dialog and the fetching are the host's; what they decide is here.
 */
final class WatchPlaceRow {
    private WatchPlaceRow() {}

    /**
     * A list element (a source's row) as the watch reads and marks it: season and episode as the source numbers them (null: not a
     * number), watch_info (src, part, span), and what hashOf leaves: place (watch_place), pending (watch_pending), q (watch_q).
     */
    static final class Elt {
        Integer season, episode;
        String src = "";
        Supplier<Part> part;     // watch_info.part (a function in the plugin: the place is kept until the lists change)
        Supplier<int[][]> span;  // watch_info.span
        Place place;
        boolean pending;
        boolean wantAlt;         // hashOf asked for the other sources' lists (this.alt(card))
        boolean wantArm;         // hashOf asked for arm's answers for the franchise's parts (this.arm(card, all))
        Q q;

        Elt(Integer season, Integer episode) {
            this.season = season;
            this.episode = episode;
        }
    }

    // hashOf (1205): the place of a list element, null = keep the source's own key. Sets place, pending and q on the element, and
    // wantAlt / wantArm for the fetches the plugin starts here. items: the list it is in (null: one file without its list, TorBox).
    // stored: the title's answers as kept (the store's object for watch.id(card)); anime: animeSkip.isAnime(card, skipOf(element)).
    static Place hashOf(WatchCard card, String balancer, Elt el, List<Elt> items, int seasons, JSONObject stored, Alt alt, boolean anime,
                        Function<String, Arm> armOf) {
        el.place = null;
        el.pending = false;
        el.q = null;
        el.wantAlt = false;
        el.wantArm = false;
        Integer season = el.season, episode = el.episode;
        Map<Integer, Integer> split = WatchPlaceStore.splitOf(card);
        // without original_title the key would be shared by every show
        if (card == null || card.originalTitle().isEmpty() || season == null || season == 0 || episode == null) return null;
        // a movie card (a source listing its several videos as season 1) has no episodes of Lampa's
        if (!card.series()) return null;
        // Lampa splits a single TMDB season on its card; until that split is known, keep the source's own key
        if (card.countSeasons() == 1 && split == null) return null;
        Map<Integer, Integer> counts = WatchPlaceStore.counts(card);
        Answers map = WatchPlaceStore.answersFor(stored, counts);
        int min = episode, max = episode;
        for (Elt i : items == null ? List.<Elt>of() : items) {
            if (i != null && season.equals(i.season) && i.episode != null && i.episode >= 0) {
                min = Math.min(min, i.episode);
                max = Math.max(max, i.episode);
            }
        }
        Q q = new Q();
        q.src = el.src;
        q.part = el.part == null ? null : el.part.get();
        q.balancer = balancer;
        q.season = season;
        q.episode = episode;
        q.min = min;
        q.max = max;
        q.split = WatchPlaceStore.isSplit(card);
        q.seasons = seasons;
        // the source's [min, max] per season, for sources whose lists hold one season at a time
        q.span = el.span == null ? null : el.span.get();
        q.tmdb = card.tmdb() ? card.tmdbId() : 0;
        Verdict v = WatchPlace.place(map, counts, anime, q, alt, armOf);
        // what the rules cannot prove another source may: fetched once, used when the list is placed again
        boolean pend = v.kind() == WatchPlace.Kind.PENDING;
        el.wantAlt = pend && anime && (q.src.isEmpty() || q.src.startsWith("shiki:")) && items != null;
        el.wantArm = pend && q.part != null && q.part.index() < 0 && q.part.all() != null && items != null;
        // read by the match menu
        el.q = q;
        // one file without its list (TorBox) proves no run-on numbering: only its own numbers
        if (items == null && v.placed() && (v.season() != season || v.episode() != episode)) v = Verdict.PENDING;
        el.pending = v.kind() == WatchPlace.Kind.PENDING;
        el.place = v.place();
        return el.place;
    }

    // A source's list placed as the plugin's list is (hashOf per element, the season's elements its items): the source's own
    // [season, episode] of Lampa's pin, else its own numbers when nothing in its list is placed and it numbers by TMDB (pinRow's
    // raw); null: the source has no such episode. bySeason: the source's seasons and their elements, in its order.
    static int[] sourceOf(WatchCard card, String balancer, Map<Integer, List<Elt>> bySeason, Place pin, Alt alt, boolean anime) {
        return sourceOf(card, placeAll(card, balancer, bySeason, alt, anime), pin, alt);
    }

    /** A list placed as far as it was asked: its elements by their place (the first of each) and, unplaced, by their own numbers. */
    static final class Placed {
        final Map<Place, int[]> placed = new java.util.HashMap<>(), raw = new java.util.HashMap<>();
        private final WatchCard card;
        private final String balancer;
        private final Map<Integer, List<Elt>> bySeason;
        private final Alt alt;
        private final boolean anime;
        private final Function<String, Arm> armOf;
        private final java.util.Iterator<List<Elt>> seasons;
        private List<Elt> items;
        private int next;
        private final List<Elt> loose = new ArrayList<>(); // pending entries of a source's own release (Kodik's shiki:)

        Placed(WatchCard card, String balancer, Map<Integer, List<Elt>> bySeason, Alt alt, boolean anime, Function<String, Arm> armOf) {
            this.card = card;
            this.balancer = balancer;
            this.bySeason = bySeason;
            this.alt = alt;
            this.anime = anime;
            this.armOf = armOf;
            this.seasons = bySeason.values().iterator();
        }

        // the highest episode of the source's n-th season, 0 without one
        int last(int n) {
            return bySeason.getOrDefault(n, List.of()).stream().mapToInt(e -> e.episode == null ? 0 : e.episode).max().orElse(0);
        }

        // arm has the source's n-th season in another show (Boruto in Naruto's list)
        boolean foreign(int n) {
            Arm a = arm(n);
            return a != null && a.d() != 0 && a.d() != card.tmdbId();
        }

        // the source's n-th season is not known to be TMDB's n-th: it has no MAL id, arm has it in another season, or an
        // earlier one is in the same season. A season Lampa splits is one to arm: nothing is said by its number.
        boolean elsewhere(int n) {
            if (bySeason.getOrDefault(n, List.of()).stream().noneMatch(e -> SHIKI.matcher(e.src).matches())) return true;
            Arm a = arm(n);
            if (WatchPlaceStore.isSplit(card) || a == null || a.s() < 1) return false;
            if (a.s() != n) return true;
            for (int k = 1; k < n; k++) {
                Arm b = arm(k);
                if (b != null && b.d() == a.d() && b.s() == a.s()) return true;
            }
            return false;
        }

        // arm's answer for the source's n-th season (its first entry with a MAL id); null: none
        private Arm arm(int n) {
            for (Elt el : bySeason.getOrDefault(n, List.of())) {
                Matcher m = SHIKI.matcher(el.src);
                if (m.matches()) return armOf.apply(m.group(1));
            }
            return null;
        }

        // places elements in the list's order until pin is placed or the list ends (hashOf is slow on a long list: a
        // playlist's episodes go on where the last one stopped)
        synchronized int[] find(Place pin) {
            while (!placed.containsKey(pin)) {
                while (items == null || next >= items.size()) {
                    if (!seasons.hasNext()) return placed.containsKey(pin) ? placed.get(pin) : raw.containsKey(pin) ? raw.get(pin) : guess(pin);
                    items = seasons.next();
                    next = 0;
                }
                Elt el = items.get(next++);
                Place p = hashOf(card, balancer, el, items, bySeason.size(), null, alt, anime, armOf);
                if (el.season == null || el.episode == null) continue;
                int[] own = {el.season, el.episode};
                if (p != null) placed.putIfAbsent(p, own);
                else if (el.src.isEmpty()) raw.putIfAbsent(new Place(el.season, el.episode), own);
                else if (el.pending && SHIKI.matcher(el.src).matches()) loose.add(el); // Naruto Based's without a MAL id: siteOf
            }
            return placed.get(pin);
        }

        // The owner's call (2026-12-08), not the plugin's (its page lists every row and lets an unproven one play; ours asks for
        // one episode): an entry the rules could not prove (an airing show: TMDB lists 12, Kodik 9) is still played. By the
        // parts before it in YummyAnime's order, else by its own numbers; never a row the user marked "never link".
        private int[] guess(Place pin) {
            int abs = pin.episode();
            for (WatchPlaceStore.TmdbSeason s : card == null ? List.<WatchPlaceStore.TmdbSeason>of() : card.seasons()) {
                if (s.number() > 0 && s.number() < pin.season()) abs += s.episodes();
            }
            int[] own = null;
            for (Elt el : loose) {
                Matcher m = SHIKI.matcher(el.src);
                int k = m.matches() && alt != null && alt.ys != null && alt.y != null ? alt.ys.indexOf(m.group(1)) : -1;
                if (k >= 0 && k < alt.y.length && el.season == 1) {
                    if (WatchPlace.bounds(alt.y)[k] + el.episode == abs) return new int[] {el.season, el.episode};
                } else if (own == null && el.season == pin.season() && el.episode == pin.episode()) {
                    own = new int[] {el.season, el.episode};
                }
            }
            return own;
        }
    }

    // sourceOf's pass over the list, kept by a caller whose list is asked for many pins (a playlist's every episode)
    static Placed placeAll(WatchCard card, String balancer, Map<Integer, List<Elt>> bySeason, Alt alt, boolean anime) {
        return new Placed(card, balancer, bySeason, alt, anime, mal -> null);
    }

    // the same with arm's answers known (Naruto Based's parts)
    static Placed placeAll(WatchCard card, String balancer, Map<Integer, List<Elt>> bySeason, Alt alt, boolean anime, Function<String, Arm> armOf) {
        return new Placed(card, balancer, bySeason, alt, anime, armOf);
    }

    static int[] sourceOf(WatchCard card, Placed all, Place pin, Alt alt) {
        // the screens count a season TMDB numbers on (One Piece S23 = 1156..) from 1 (Film.fromOne); places are TMDB's numbers
        WatchPlace.Verdict t = WatchPlace.tmdb(alt, WatchPlace.Verdict.at(pin.season(), pin.episode()), card == null ? Map.of() : WatchPlaceStore.counts(card));
        return all.find(new Place(t.season(), t.episode()));
    }

    // waiting (1305): the row is not placed only because arm has not answered yet for one of the franchise's parts: it will be placed
    // without the user, so it is neither asked about nor kept in a cache
    static boolean waiting(Elt el, Function<String, Arm> armOf) {
        Part part = el != null && el.pending && el.q != null ? el.q.part : null;
        if (part == null || part.index() != -1 || part.all() == null) return false;
        for (WatchPlace.PartEntry c : part.all()) if (armOf.apply(c.shiki) == null) return true;
        return false;
    }

    // ask (1600-1611): whether the question "which episode is it?" is asked before playback at all: only for a pending row, not for
    // Kodik's own seasons (one shikimori entry each, matched from the menu), not while a part waits for arm's answer
    static boolean asks(Elt el, Function<String, Arm> armOf) {
        if (el == null || !el.pending) return false;
        if (el.q != null && !el.q.src.isEmpty() && el.q.part == null) return false;
        return !waiting(el, armOf);
    }

    // view's chained (1288): a row placed among seasons that are chunks of one run-on count: its own key is no real episode's when its
    // number is past what TMDB has in that season
    static boolean chained(Elt el, Map<Integer, Integer> counts) {
        if (el.q == null || !WatchPlace.chain(el.q.span, el.q.seasons)) return false;
        Integer c = el.season == null ? null : counts.get(el.season);
        return !(c != null && el.episode != null && c >= el.episode);
    }

    // view's migration (1289): a mark under the source's own key moves to the placed key once, when the placed key has none and the
    // own key is not itself the placed episode's (raw: the key of the row's own numbers)
    static boolean migrate(String hash, String legacy, String rawHash, boolean placedHasMark, boolean chained) {
        return !hash.isEmpty() && !hash.equals(legacy) && !placedHasMark && (chained || !legacy.equals(rawHash));
    }

    // ---- pinned row (1384-1421) ----

    /** One entry of the item menu: the host's item and its element. */
    record PinRow<T>(T item, Elt element) {}

    // pinRow (1384): the list row of the pinned episode; a film (no pin): its first row
    static <T> T pinRow(Place pin, List<PinRow<T>> rows) {
        if (pin == null) return rows != null && !rows.isEmpty() ? rows.get(0).item() : null;
        T raw = null;
        for (PinRow<T> r : rows == null ? List.<PinRow<T>>of() : rows) {
            Elt el = r.element() == null ? new Elt(null, null) : r.element();
            Place w = el.place;
            if (w != null && w.season() == pin.season() && w.episode() == pin.episode()) return r.item();
            // an episode whose place is not proven: its own numbers only move the focus; a source numbering by its own
            // releases (Kodik's parts with an OVA as a season, AniLibria) is never taken by its numbers
            if (w == null && raw == null && el.season != null && el.season == pin.season() && el.episode != null && el.episode == pin.episode()
                && el.src.isEmpty()) raw = r.item();
        }
        return raw;
    }

    /** A row of "По сериям": the source's season index, the voice and the element. */
    record VRow(int season, String voice, Elt element) {}

    // pinVariants (1399): per voice, the row of the pinned episode (rows in the source's order)
    static List<VRow> pinVariants(Place pin, List<VRow> rows) {
        Map<String, List<PinRow<VRow>>> by = new LinkedHashMap<>();
        for (VRow r : rows == null ? List.<VRow>of() : rows) by.computeIfAbsent(r.voice(), k -> new ArrayList<>()).add(new PinRow<>(r, r.element()));
        List<VRow> out = new ArrayList<>();
        for (List<PinRow<VRow>> list : by.values()) {
            VRow r = pinRow(pin, list);
            if (r != null) out.add(r);
        }
        return out;
    }

    private static final Pattern DIGITS = Pattern.compile("(\\d+)");
    private static final Pattern SHIKI = Pattern.compile("^shiki:(\\d+)$");

    // pinSeason (1415): the balancer season whose label carries the pinned season's number, -1 if none
    static int pinSeason(Place pin, List<String> labels) {
        for (int i = 0; labels != null && i < labels.size(); i++) {
            Matcher m = DIGITS.matcher(labels.get(i) == null ? "" : labels.get(i));
            if (m.find() && m.group(1).replaceFirst("^0+(?=.)", "").equals(String.valueOf(pin.season()))) return i;
        }
        return -1;
    }

    // ---- watch-resume (1424) ----

    /** A "continue" record (remember, line 1502): the source, voice, the source's season index, when, and the episode played (null: not proven). */
    record Rec(String b, String v, int s, long t, Place p) {
        Rec(Place p, int s) {
            this("", "", s, 0, p);
        }
    }

    /** A continue target: the episode to pin and the source's season index guess. */
    record Target(Place pin, int s) {}

    // recOf (1428): a record keeps the episode as an older version placed it (counted from 1): in TMDB's number
    static Rec recOf(Alt alt, Rec rec, Map<Integer, Integer> counts) {
        Verdict v = WatchPlace.tmdb(alt, Verdict.at(rec.p().season(), rec.p().episode()), counts);
        return new Rec(rec.b(), rec.v(), rec.s(), rec.t(), v.place());
    }

    // resumeTarget (1435): the episode last played, or the next one when it is finished (percent >= 90); percent NaN: unknown
    static Target resumeTarget(Rec rec, Map<Integer, Integer> counts, double percent, int[][] runs) {
        Place p = rec.p();
        if (!(percent >= 90)) return new Target(new Place(p.season(), p.episode()), rec.s());
        // the Absolute runs (alt.a) know the order: the episode after this one, when the runs list it
        int pos = 0;
        for (int[] r : runs == null ? new int[0][] : runs) {
            if (r[1] == p.season() && p.episode() >= r[2] && p.episode() < r[2] + r[3]) pos = r[0] + p.episode() - r[2];
        }
        int[] last = runs == null || runs.length == 0 ? null : runs[runs.length - 1];
        Verdict to = pos != 0 && last != null && pos < last[0] + last[3] - 1 ? WatchPlace.absolute(runs, pos + 1, counts) : Verdict.NEVER;
        if (to.placed()) {
            // an absolutely numbered season (One Piece S22 = 1089..1155) means a source with one season: its index stays
            int[] lead = null;
            for (int[] r : runs) if (r[1] == to.season()) {
                lead = r;
                break;
            }
            Integer c = counts.get(to.season());
            return new Target(to.place(), c != null && lead[2] > c ? rec.s() : rec.s() + (to.season() - p.season()));
        }
        Integer cp = counts.get(p.season());
        if (cp != null && cp > p.episode()) return new Target(new Place(p.season(), p.episode() + 1), rec.s());
        // absolutely numbered seasons without runs (or past them) stay in the season
        if (cp != null && p.episode() > cp) return new Target(new Place(p.season(), p.episode() + 1), rec.s());
        if (WatchPlace.n(counts, p.season() + 1) > 0) return new Target(new Place(p.season() + 1, 1), rec.s() + 1);
        return new Target(new Place(p.season(), p.episode()), rec.s());
    }

    /** A mark of Lampa's own timeline: the card link it carries ("" none), its episode when it has the link, progress and time. */
    record Mark(String card, int season, int episode, double percent, long updated) {}

    /** lastSeen's answer. */
    record Seen(int season, int episode, double percent, long updated) {}

    // lastSeen (1355): Lampa's timeline: the card's most recently watched episode, by its card link (link = Timeline.link(card,1,1).card)
    // and by its title key (names: original_title, original_name; hash: Lampa.Utils.hash of the key text); a tie goes to the later episode
    static Seen lastSeen(Map<String, Mark> all, String link, List<String> names, Function<String, String> hash, Map<Integer, Integer> counts, Alt alt) {
        Seen[] best = {null};
        java.util.function.BiConsumer<Mark, int[]> take = (v, se) -> {
            if (v == null || !(v.percent() > 0) || !(se[0] > 0) || !(se[1] > 0)) return;
            long u = v.updated();
            Seen b = best[0];
            if (b != null && (u < b.updated() || u == b.updated() && se[0] * 1000 + se[1] <= b.season() * 1000 + b.episode())) return;
            best[0] = new Seen(se[0], se[1], v.percent(), u);
        };
        if (link != null && !link.isEmpty()) {
            for (Mark v : all.values()) if (v != null && link.equals(v.card())) take.accept(v, new int[] {v.season(), v.episode()});
        }
        int[][] runs = alt == null ? null : alt.a;
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            if (name == null || name.isEmpty() || i > 0 && name.equals(names.get(0))) continue;
            for (Map.Entry<Integer, Integer> c : new java.util.TreeMap<>(counts).entrySet()) {
                int s = c.getKey();
                // a season TMDB numbers on from the earlier ones (One Piece S22 = 1089..1155)
                int off = Math.max(0, WatchPlace.runOn(runs, s, counts) - 1);
                for (int e = 1 + off; e <= c.getValue() + off; e++) take.accept(all.get(hash.apply(WatchPlace.key(name, s, e))), new int[] {s, e});
            }
        }
        return best[0];
    }

    /** What "continue" goes on with (resumeOf, line 1475): the record (null when only Lampa's timeline knows), its source, the target. */
    record Resume(Rec rec, Rec src, Target target, String pickVoice, int pickSeason) {}

    // resumeOf (1475): stored = the card's record as kept (null none); marks, link, names, hash as lastSeen; originalTitle: the card's, for the
    // timeline key of the record's episode; null = never played
    static Resume resumeOf(Rec stored, Map<String, Mark> marks, String link, List<String> names, String originalTitle, Function<String, String> hash,
                           Map<Integer, Integer> counts, Alt alt) {
        Rec rec = stored != null && stored.b() != null && !stored.b().isEmpty() ? stored : null;
        // src: the title's own source and voice, even when no episode place was proven (rec.p)
        Rec src = rec;
        if (rec != null && rec.p() == null) rec = null;
        if (rec != null) rec = recOf(alt, rec, counts);
        Seen seen = lastSeen(marks, link, names, hash, counts, alt);
        int[][] runs = alt == null ? null : alt.a;
        // an episode Lampa saw played after our record (not from our list) wins
        if (seen != null && (rec == null || seen.updated() > rec.t() && (seen.season() != rec.p().season() || seen.episode() != rec.p().episode()))) {
            return new Resume(null, src, resumeTarget(new Rec(new Place(seen.season(), seen.episode()), seen.season() - 1), counts, seen.percent(), runs), null, 0);
        }
        if (rec == null) return src != null ? new Resume(null, src, null, null, 0) : null;
        Mark tl = marks.get(hash.apply(WatchPlace.key(originalTitle, rec.p().season(), rec.p().episode())));
        double pct = tl != null && tl.percent() > 0 ? tl.percent()
            : seen != null && seen.season() == rec.p().season() && seen.episode() == rec.p().episode() ? seen.percent() : Double.NaN;
        Target target = resumeTarget(rec, counts, pct, runs);
        return new Resume(rec, src, target, rec.v(), target.s());
    }

    // startSeason (1459): the episodes screen opens on the season to continue: the next season when that episode is finished; never
    // watched: the first real season
    static int startSeason(Map<Integer, Integer> counts, Resume r) {
        int first = counts.isEmpty() ? 0 : new java.util.TreeMap<>(counts).firstKey();
        if (r == null || r.target() == null) return first != 0 ? first : 1;
        int s = r.target().pin().season();
        return WatchPlace.n(counts, s) > 0 || counts.isEmpty() ? s : first;
    }

    // remember (1502): what "continue" replays: the source, voice, season index and canonical place of the last played episode; the
    // place is not proven: the title's source and voice are still its own, the old place stays only for the same source; 100 titles kept
    static void remember(LinkedHashMap<String, Rec> all, String id, String balancer, String voice, int seasonIndex, Elt el, long now) {
        if (balancer == null || balancer.isEmpty() || el == null || el.season == null || el.season == 0) return;
        Rec old = all.remove(id);
        Rec rec = new Rec(balancer, voice == null ? "" : voice, seasonIndex, now, null);
        if (el.place != null) rec = new Rec(rec.b(), rec.v(), rec.s(), rec.t(), new Place(el.place.season(), el.place.episode()));
        else if (old != null && old.p() != null && old.b().equals(balancer)) rec = new Rec(balancer, rec.v(), old.s(), old.t(), old.p());
        all.put(id, rec);
        while (all.size() > 100) all.remove(all.keySet().iterator().next());
    }

    // ---- watch-menu (1525) ----

    /**
     * An entry of the match menu (options, line 1533): kind "parts" (a season list of YummyAnime / TMDB: by names them, parts the list),
     * "same" (as in Lampa), "manual" (a pick of the season and episode; manual is the answer key) or "none" (no link). patch is what
     * save() writes (values Integer, int[] or null = delete); place the episode the entry makes of this one (null: none).
     */
    record Option(String kind, Place place, String by, int[] parts, Map<String, Object> patch, String manual) {}

    // options (1533): what the sources' lists make of this episode first, then Lampa's own numbers, a manual pick, no link
    static List<Option> options(Map<Integer, Integer> counts, Alt alt, Q q) {
        String key = WatchPlace.answerKey(q);
        List<Option> out = new ArrayList<>();
        String[] names = {"YummyAnime", "TMDB"};
        int[][] lists = {alt == null ? null : alt.y, alt == null ? null : alt.g};
        for (int i = 0; i < 2; i++) {
            Verdict place = WatchPlace.byParts(lists[i], counts, q);
            if (!place.placed()) continue;
            if (!out.isEmpty() && Arrays.equals(out.get(0).parts(), lists[i])) {
                Option f = out.get(0);
                out.set(0, new Option(f.kind(), f.place(), f.by() + " + " + names[i], f.parts(), f.patch(), f.manual()));
            } else {
                Map<String, Object> patch = new LinkedHashMap<>();
                patch.put("parts", lists[i]);
                patch.put("std", null);
                patch.put(key, null);
                out.add(new Option("parts", place.place(), names[i], lists[i], patch, null));
            }
        }
        Verdict same = WatchPlace.n(counts, q.season) > 0 ? WatchPlace.canon(new int[] {1, q.season, 1}, q.episode, counts) : Verdict.PENDING;
        // std is for the whole title; the anchor settles this season whatever the list's numbers
        // Kodik's season is its own part number, not TMDB's: no "as in Lampa" row for it
        if (same.placed() && q.src.isEmpty()) {
            Map<String, Object> patch = new LinkedHashMap<>();
            if (q.seasons == 0 || q.seasons == counts.size()) {
                patch.put("std", 1);
                patch.put("parts", null);
            }
            patch.put(key, new int[] {1, q.season, 1});
            out.add(new Option("same", same.place(), "", null, patch, null));
        }
        if (WatchPlace.n(counts, 1) > 0) out.add(new Option("manual", null, "", null, Map.of(), key));
        Map<String, Object> none = new LinkedHashMap<>();
        none.put(key, 0);
        out.add(new Option("none", null, "", null, none, null));
        return out;
    }

    // dialog's manual pick (1590-1594): the anchor [source episode, season, episode] the pick writes for the entry's key
    static Map<String, Object> manualPatch(String manualKey, int sourceEpisode, int season, int episode) {
        Map<String, Object> patch = new LinkedHashMap<>();
        patch.put(manualKey, new int[] {sourceEpisode, season, episode});
        return patch;
    }
}
