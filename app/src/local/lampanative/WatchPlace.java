package local.lampanative;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which TMDB season and episode a source's row is: the plugin's `watch` object (plugin/online_mod.js, the blocks watch-index,
 * watch-proofs and watch-rules, lines 397-772), as pure functions. A verdict is a place, "never linked" (the plugin's false),
 * "not proven" (null) or, inside the rules only, "no opinion" (undefined). No android.*, no network: what the plugin
 * fetches (arm, YummyAnime, TMDB's episode groups) arrives as plain values. The line numbers in the comments are the plugin's.
 */
final class WatchPlace {
    private WatchPlace() {}

    record Place(int season, int episode) {}

    enum Kind { PLACED, NEVER, PENDING, UNDECIDED }

    /** {season, episode} | false (NEVER) | null (PENDING) | undefined (UNDECIDED: the next rule decides). */
    record Verdict(Kind kind, int season, int episode) {
        static final Verdict NEVER = new Verdict(Kind.NEVER, 0, 0);
        static final Verdict PENDING = new Verdict(Kind.PENDING, 0, 0);
        static final Verdict UNDECIDED = new Verdict(Kind.UNDECIDED, 0, 0);

        static Verdict at(int season, int episode) {
            return new Verdict(Kind.PLACED, season, episode);
        }

        boolean placed() {
            return kind == Kind.PLACED;
        }

        Place place() {
            return placed() ? new Place(season, episode) : null;
        }
    }

    /** An arm.haglund.dev answer for a MAL id (armOf, line 853): d the TMDB show, s its season; e a failed lookup, u one without a mapping. */
    record Arm(long t, int d, int s, boolean e, boolean u) {}

    /** One franchise part with its episode count and lowest number (kodikPart's `all`, line 575); mutable for nbParts. */
    static final class PartEntry {
        final String shiki;
        int n;
        int first;

        PartEntry(String shiki, int n, int first) {
            this.shiki = shiki;
            this.n = n;
            this.first = first;
        }
    }

    /** Where a source's season sits among a franchise's parts (kodikPart, line 575): index -1 not a TV part, -2 not known yet; all/at for armed(). */
    record Part(int index, int[] bounds, int first, List<PartEntry> all, int at) {
        Part(int index, int[] bounds, int first) {
            this(index, bounds, first, null, -1);
        }
    }

    /** The other sources' season lists of a card (altOf, line 902): null = the plugin's 0 / absent. */
    static final class Alt {
        long t;
        int k;
        int[] y;          // YummyAnime's TV parts (episodes each)
        List<String> ys;  // their shikimori ids
        int[] g;          // TMDB's "Seasons" group
        int[][] a;        // TMDB's Absolute runs [n, season, firstEp, len]
        boolean aKnown;   // the runs were asked ('a' in have, line 915): a stored 0 is an answer

        Alt y(int... v) {
            y = v;
            return this;
        }

        Alt ys(String... v) {
            ys = List.of(v);
            return this;
        }

        Alt g(int... v) {
            g = v;
            return this;
        }

        Alt a(int[]... v) {
            a = v;
            return this;
        }
    }

    /** The user's answers for a title (map, line 1098): std, a season list, anchors [e0, S, E] per key, 0 per key = never link. */
    static final class Answers {
        boolean std;
        int[] parts;
        int[] c; // the season sizes the answers were given for
        final Map<String, int[]> anchor = new HashMap<>();
        final Set<String> none = new HashSet<>();

        boolean has(String key) {
            return anchor.containsKey(key) || none.contains(key);
        }
    }

    /** The plugin's q (hashOf, line 1238): what a row is, to place it. by: the rule that answered. */
    static final class Q {
        String src = "";
        Part part;
        String balancer = "";
        int season, episode, min, max, seasons, tmdb;
        boolean split;
        int[][] span;
        String by = "";
    }

    // ---- counts ----

    // counts[s] as a number: 0 for a season TMDB does not list (undefined in the plugin: falsy, and no comparison with it holds)
    static int n(Map<Integer, Integer> counts, int s) {
        Integer v = counts.get(s);
        return v == null ? 0 : v;
    }

    // ---- watch-index (397) ----

    // key (404): Lampa's own timeline key of a card episode, the text Timeline.key hashes
    static String key(String originalTitle, int season, int episode) {
        return "" + season + (season > 10 ? ":" : "") + episode + originalTitle;
    }

    // canon (409): anchor [e0, S, E]: source episode e0 is canonical S:E, the rest run on into the next seasons; the last keeps the overflow
    static Verdict canon(int[] anchor, int episode, Map<Integer, Integer> counts) {
        int s = anchor[1];
        int e = anchor[2] + (episode - anchor[0]);
        if (!(e >= 1)) return Verdict.PENDING;
        while (n(counts, s) > 0 && n(counts, s + 1) > 0 && e > n(counts, s)) {
            e -= n(counts, s);
            s++;
        }
        return n(counts, s) > 0 ? Verdict.at(s, e) : Verdict.PENDING;
    }

    // at (421): the n-th episode of the show counted on from the first through the seasons
    static Verdict at(int n, Map<Integer, Integer> counts) {
        return canon(new int[] {1, 1, 1}, n, counts);
    }

    // before (425): the episodes of the seasons before this one
    static int before(Map<Integer, Integer> counts, int season) {
        int sum = 0;
        for (int s = 1; s < season; s++) sum += n(counts, s);
        return sum;
    }

    // ends (431): every n at which a season ends when the seasons are counted on from the first; 0 is one
    static Set<Integer> ends(Map<Integer, Integer> counts) {
        Set<Integer> out = new HashSet<>();
        out.add(0);
        int sum = 0;
        for (int s = 1; n(counts, s) > 0; s++) {
            sum += n(counts, s);
            out.add(sum);
        }
        return out;
    }

    // whole (440): n episodes are exactly whole TMDB seasons counted from the first
    static boolean whole(int n, Map<Integer, Integer> counts) {
        int sum = 0;
        for (int s = 1; n(counts, s) > 0; s++) {
            sum += n(counts, s);
            if (sum == n) return true;
        }
        return false;
    }

    // firstOf (448): the lowest episode_number TMDB gives a season in the Absolute runs; 0 when unknown
    static int firstOf(int[][] runs, int season) {
        int first = 0;
        for (int[] r : runs == null ? new int[0][] : runs) {
            if (r[1] == season && (first == 0 || r[2] < first)) first = r[2];
        }
        return first;
    }

    // runOn (457): TMDB numbers a season on from the earlier ones (One Piece S22 = 1089..1155) when its first number is above its own count
    static int runOn(int[][] runs, int season, Map<Integer, Integer> counts) {
        int first = firstOf(runs, season);
        int own = counts == null ? 0 : n(counts, season);
        return first > (own > 0 ? own : Integer.MAX_VALUE) ? first : 0;
    }

    // tmdb (465): the one conversion, a number counted from 1 becomes the number TMDB gives the episode
    static Verdict tmdb(Alt alt, Verdict r, Map<Integer, Integer> counts) {
        int first = r.placed() && alt != null && alt.a != null ? runOn(alt.a, r.season(), counts) : 0;
        boolean fits = first > 0 && r.placed() && r.episode() < first && (r.episode() <= n(counts, r.season()) || n(counts, r.season() + 1) == 0);
        return fits ? Verdict.at(r.season(), r.episode() + first - 1) : r;
    }

    // absolute (471): the source's absolute episode n as TMDB numbers it: NEVER below 1, PENDING when TMDB has seasons after the
    // group's last one (stale group), otherwise past-the-end runs on in the last season
    static Verdict absolute(int[][] a, int n, Map<Integer, Integer> counts) {
        if (a == null || a.length == 0 || !(n >= 1)) return Verdict.NEVER;
        for (int[] r : a) {
            if (n >= r[0] && n < r[0] + r[3]) return Verdict.at(r[1], r[2] + (n - r[0]));
        }
        int[] r = a[a.length - 1];
        if (counts != null && n(counts, r[1] + 1) > 0) return Verdict.PENDING;
        return Verdict.at(r[1], r[2] + (n - r[0]));
    }

    // ---- watch-proofs (482) ----

    // bounds (486): [12, 13] -> [0, 12, 25]
    static int[] bounds(int[] parts) {
        int[] out = new int[parts.length + 1];
        for (int i = 0; i < parts.length; i++) out[i + 1] = out[i] + parts[i];
        return out;
    }

    // stacked (495): a Kodik franchise part placed by the episodes of the TV parts before it
    static Verdict stacked(Part part, int episode, Map<Integer, Integer> counts) {
        if (part.index() == -2) return Verdict.PENDING;
        if (part.index() < 0 || episode < 1) return Verdict.NEVER;
        int from = part.bounds()[part.index()];
        Set<Integer> ends = ends(counts);
        boolean hi = false;
        for (int i = part.index() + 1; i < part.bounds().length; i++) {
            if (ends.contains(part.bounds()[i])) hi = true;
        }
        if (!hi && !ends.contains(from)) return Verdict.PENDING;
        if (part.first() > 1 && part.first() != from + 1) return Verdict.PENDING;
        Verdict at = at(part.first() > 1 ? episode : from + episode, counts);
        Verdict start = at(from + 1, counts);
        if (!at.placed() || !start.placed()) return Verdict.NEVER;
        // a part that starts past TMDB's last known episode cannot be placed (it would land in the overflow)
        if (start.episode() > n(counts, start.season())) return Verdict.PENDING;
        return hi || at.season() == start.season() ? at : Verdict.PENDING;
    }

    // armed (516): a Kodik part YummyAnime does not list: arm says which TMDB season it belongs to, the parts of that season lie end to end
    static Verdict armed(Part part, Q q, Map<Integer, Integer> counts, Function<String, Arm> armOf) {
        PartEntry me = part.at() >= 0 && part.at() < part.all().size() ? part.all().get(part.at()) : null;
        // shortcut (plugin): a Lampa-split season, run-on numbering and an entry with several seasons are not placed here
        if (me == null || q.split || !(q.tmdb > 0) || q.episode < 1 || me.first > 1) return Verdict.NEVER;
        for (int i = 0; i < part.all().size(); i++) {
            if (i != part.at() && part.all().get(i).shiki.equals(me.shiki)) return Verdict.NEVER;
        }
        Arm mine = armOf.apply(me.shiki);
        if (mine == null) return Verdict.PENDING;
        if (mine.d() != q.tmdb || !(mine.s() >= 1)) return Verdict.NEVER;
        int before = 0, sum = 0;
        boolean wait = false, lost = false;
        for (int i = 0; i < part.all().size(); i++) {
            PartEntry c = part.all().get(i);
            Arm a = armOf.apply(c.shiki);
            if (a == null) wait = true;
            // an earlier part arm failed on may sit in this season: the offset is unknown; a part arm has no mapping for (u) is skipped
            if (a != null && a.e() && !a.u() && i < part.at()) lost = true;
            if (a == null || a.d() != mine.d() || a.s() != mine.s()) continue;
            if (i < part.at()) before += c.n;
            sum += c.n;
        }
        if (wait) return Verdict.PENDING;
        if (lost) return Verdict.NEVER;
        int total = n(counts, mine.s());
        // a short last season (running) is only known to start at its first part
        if (total == 0 || sum > total || sum < total && (n(counts, mine.s() + 1) > 0 || before > 0) || q.episode > me.n) return Verdict.NEVER;
        return Verdict.at(mine.s(), before + q.episode);
    }

    // chain (550): a source's own seasons (span: [min, max] of each) are consecutive chunks of one absolute numbering
    static boolean chain(int[][] span, int seasons) {
        if (span == null || !(seasons > 1) || span.length != seasons) return false;
        for (int i = 0; i < span.length; i++) {
            int[] s = span[i];
            if (s == null || s[1] < s[0]) return false;
            if (i > 0 ? !(s[0] > span[i - 1][0] && Math.abs(s[0] - span[i - 1][1] - 1) <= 1) : s[0] != 1) return false;
        }
        return true;
    }

    /** One entry of a voice's list for spanOf: {season_id, episode_id}. */
    record SpanEp(String seasonId, String episodeId) {}

    // parseInt: leading digits, null when there are none (NaN)
    static Integer jsInt(String s) {
        Matcher m = Pattern.compile("^\\s*([+-]?\\d+)").matcher(s == null ? "" : s);
        if (!m.find()) return null;
        try {
            return Integer.valueOf(m.group(1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // spanOf (557): [min, max] of the episode numbers of each season id over the lists of several voices; null for a season nobody has
    static int[][] spanOf(List<String> ids, List<List<SpanEp>> lists) {
        Map<String, int[]> by = new HashMap<>();
        if (lists != null) for (List<SpanEp> list : lists) {
            if (list == null) continue;
            for (SpanEp e : list) {
                Integer v = e == null ? null : jsInt(e.episodeId());
                if (v == null || v < 0) continue;
                int[] r = by.computeIfAbsent(e.seasonId(), k -> new int[] {v, v});
                r[0] = Math.min(r[0], v);
                r[1] = Math.max(r[1], v);
            }
        }
        int[][] out = new int[ids == null ? 0 : ids.size()][];
        for (int i = 0; i < out.length; i++) out[i] = by.get(ids.get(i));
        return out;
    }

    /** A merged Kodik season as kodikPart reads it (kodikPart, line 575): its id, whether it is a single video, Kodik's own key ("0" = specials; null none). */
    record PartSeason(int id, boolean single, String kodikKey) {}

    /** A Kodik row as kodikPart reads it: the shikimori id ("" none) and the episode keys it has per merged season id. */
    record PartRow(String shiki, Map<Integer, Set<String>> episodes) {}

    // kodikPart (575): where a merged Kodik season sits among the franchise's TV parts; tv = YummyAnime's TV parts' ids (null: not known)
    static Part kodikPart(List<PartSeason> seasons, List<PartRow> items, List<String> tv, int seasonId) {
        List<Integer> bounds = new ArrayList<>(List.of(0));
        int index = -1, first = 0, at = -1;
        List<PartEntry> all = new ArrayList<>();
        for (PartSeason season : seasons) {
            // Kodik's season "0" is the part's specials, never a TV season
            if (season.single() || "0".equals(season.kodikKey())) continue;
            Set<String> seen = new HashSet<>();
            String shiki = "";
            for (PartRow c : items) {
                Set<String> eps = c.episodes().get(season.id());
                if (eps == null) continue;
                if (shiki.isEmpty() && !c.shiki().isEmpty()) shiki = c.shiki();
                for (String e : eps) if (num(e) >= 1) seen.add(e);
            }
            if (shiki.isEmpty()) continue;
            int low = 0;
            boolean any = false;
            for (String k : seen) {
                int v = (int) num(k);
                if (!any || v < low) low = v;
                any = true;
            }
            if (season.id() == seasonId) at = all.size();
            all.add(new PartEntry(shiki, seen.size(), low));
            if (tv == null || !tv.contains(shiki)) continue;
            if (season.id() == seasonId) {
                index = bounds.size() - 1;
                first = low;
            }
            bounds.add(bounds.get(bounds.size() - 1) + seen.size());
        }
        int[] b = bounds.stream().mapToInt(Integer::intValue).toArray();
        return new Part(tv != null ? index : -2, tv != null ? b : new int[] {0}, tv != null ? first : 0, all, at);
    }

    // JS Number(key): NaN (false in every comparison) for what is no number
    private static double num(String s) {
        try {
            return s.trim().isEmpty() ? 0 : Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** One episode of Naruto Based as nbParts reads it: its MAL id ("" none) and episode number text. */
    record NbEpisode(String malId, String episodeNumber) {}

    // nbParts (611): the series' MAL entries, each numbered from 1; one shared list, a part per entry for armed()
    static Map<String, Part> nbParts(List<NbEpisode> episodes) {
        List<PartEntry> all = new ArrayList<>();
        Map<String, PartEntry> by = new LinkedHashMap<>();
        for (NbEpisode ep : episodes) {
            if (ep.malId().isEmpty()) continue;
            PartEntry c = by.get(ep.malId());
            if (c == null) {
                c = new PartEntry(ep.malId(), 0, 0);
                by.put(ep.malId(), c);
                all.add(c);
            }
            int num = ep.episodeNumber().matches("\\d+") ? Integer.parseInt(ep.episodeNumber()) : 0;
            if (num == 0) continue;
            c.n = Math.max(c.n, num);
            c.first = c.first != 0 ? Math.min(c.first, num) : num;
        }
        Map<String, Part> parts = new LinkedHashMap<>();
        for (int i = 0; i < all.size(); i++) parts.put(all.get(i).shiki, new Part(-1, new int[] {0}, all.get(i).first, all, i));
        return parts;
    }

    // byParts (631): a season list applied to this season: the balancer must have as many seasons and the listed numbers must fit
    static Verdict byParts(int[] parts, Map<Integer, Integer> counts, Q q) {
        if (parts == null || !q.src.isEmpty() || parts.length != q.seasons || q.season < 1 || q.season > parts.length || parts[q.season - 1] == 0) {
            return Verdict.PENDING;
        }
        int from = bounds(parts)[q.season - 1];
        int n = parts[q.season - 1];
        boolean run = q.season > 1 && q.min > from;
        long top = q.season < parts.length ? (run ? from : 0) + n : Long.MAX_VALUE;
        // run-on numbers that would also fit a season counted from 1 are not told apart
        if (q.max > top || run && q.max <= n) return Verdict.PENDING;
        return at(run ? q.episode : from + q.episode, counts);
    }

    // agree (644): a source's season list proves this season when the balancer has as many seasons, lists exactly this season's
    // episodes, and the list meets TMDB's seasons at an end; every list that fits must give the same episode
    static Verdict agree(Alt alt, Map<Integer, Integer> counts, Q q) {
        Verdict[] out = {null};
        boolean[] clash = {false};
        Set<Integer> ends = ends(counts);
        // a running last season legitimately differs (aired vs planned): every element but the last must match
        boolean confirmed = alt.g != null && alt.y != null && alt.g.length > 1 && alt.g.length == alt.y.length
            && java.util.Arrays.equals(java.util.Arrays.copyOf(alt.g, alt.g.length - 1), java.util.Arrays.copyOf(alt.y, alt.y.length - 1));
        // the two sources count this balancer's seasons differently: nothing is proven
        if (alt.g != null && alt.y != null && !confirmed && alt.g.length == q.seasons && alt.y.length == q.seasons) return Verdict.PENDING;
        int[][] lists = {alt.y, alt.g};
        for (int li = 0; li < 2; li++) {
            int[] parts = lists[li];
            if (parts == null || parts.length != q.seasons || q.season < 1 || q.season > parts.length || parts[q.season - 1] == 0) continue;
            int n = parts[q.season - 1];
            int[] bounds = bounds(parts);
            int from = bounds[q.season - 1];
            boolean run = q.min > 1;
            if (q.min != (run ? from + 1 : 1) || q.max != (run ? from : 0) + n) continue;
            // YummyAnime's viewing order is a watch order: a season counted from 1 needs TMDB's group to confirm it,
            // or must sit exactly between two of Lampa's season ends (run-on numbers do not depend on the order)
            if (li == 0 && !run && !confirmed && !(ends.contains(from) && ends.contains(from + n))) continue;
            take(out, clash, stacked(new Part(q.season - 1, bounds, q.min), q.episode, counts));
        }
        if (out[0] != null && q.seasons == counts.size() && q.min == 1 && q.max == n(counts, q.season) && n(counts, q.season) > 0) {
            take(out, clash, Verdict.at(q.season, q.episode));
        }
        return out[0] != null && !clash[0] ? out[0] : Verdict.PENDING;
    }

    private static void take(Verdict[] out, boolean[] clash, Verdict p) {
        if (!p.placed()) return;
        if (out[0] != null && (out[0].season() != p.season() || out[0].episode() != p.episode())) clash[0] = true;
        if (out[0] == null) out[0] = p;
    }

    private static final Pattern SHIKI = Pattern.compile("^shiki:(\\d+)$");

    // kodik (676): a Kodik entry (one shikimori id each) is the franchise's TV part with that id in YummyAnime's viewing order
    static Verdict kodik(Alt alt, Map<Integer, Integer> counts, Q q) {
        Matcher m = SHIKI.matcher(q.src);
        int k = m.matches() && alt.ys != null ? alt.ys.indexOf(m.group(1)) : -1;
        // an entry's own seasons other than 1 are not told apart here
        if (k < 0 || q.part != null || q.season != 1 || alt.y == null || k >= alt.y.length || q.min != 1 || q.max != alt.y[k]) return Verdict.PENDING;
        if (alt.g != null && !java.util.Arrays.equals(alt.g, alt.y)) return Verdict.PENDING;
        int[] bounds = bounds(alt.y);
        // without TMDB's group to confirm the order, the part must sit exactly between two of Lampa's season ends
        Set<Integer> ends = ends(counts);
        if (alt.g == null && !(ends.contains(bounds[k]) && ends.contains(bounds[k + 1]))) return Verdict.PENDING;
        Verdict r = stacked(new Part(k, bounds, 1), q.episode, counts);
        // only the user settles "never link"
        return r.kind() == Kind.NEVER ? Verdict.PENDING : r;
    }

    // ---- watch-rules (693) ----

    // answerKey (698): where the match menu keeps the answer for this row
    static String answerKey(Q q) {
        return !q.src.isEmpty() ? (q.part != null ? q.src + ":" + q.season : q.src) : q.balancer + ":" + q.season;
    }

    // order (705) and rule (706): the decisions in their order; the first with an opinion answers, q.by names it
    static Verdict rule(Answers map, Map<Integer, Integer> counts, boolean anime, Q q, Alt alt, Function<String, Arm> armOf) {
        String[] order = {"answer", "listed", "part", "group", "release", "season"};
        for (String name : order) {
            Verdict r = switch (name) {
                case "answer" -> answer(map, counts, q);
                case "listed" -> byParts(map.parts, counts, q).placed() ? byParts(map.parts, counts, q) : Verdict.UNDECIDED;
                case "part" -> part(counts, q, armOf);
                case "group" -> group(counts, q, alt);
                case "release" -> q.src.isEmpty() ? Verdict.UNDECIDED : Verdict.PENDING;
                default -> season(map, counts, anime, q);
            };
            if (r.kind() != Kind.UNDECIDED) {
                q.by = name;
                return r;
            }
        }
        return Verdict.UNDECIDED;
    }

    // decide.answer (717): the user's answer for this row: never link, or an anchor
    private static Verdict answer(Answers map, Map<Integer, Integer> counts, Q q) {
        String own = answerKey(q);
        boolean ownKnown = map.has(own);
        String use = !q.src.isEmpty() || ownKnown ? own : "std:" + q.season;
        if (map.none.contains(use)) return Verdict.NEVER;
        int[] saved = map.anchor.get(use);
        if (saved == null) return Verdict.UNDECIDED;
        Verdict c = canon(saved, q.episode, counts);
        return c.placed() ? c : Verdict.NEVER;
    }

    // decide.part (729): a part of a franchise (Kodik merged, Naruto Based): by arm's season, or by the TV parts before it
    private static Verdict part(Map<Integer, Integer> counts, Q q, Function<String, Arm> armOf) {
        if (q.part == null) return Verdict.UNDECIDED;
        return q.part.index() == -1 && q.part.all() != null ? armed(q.part, q, counts, armOf) : stacked(q.part, q.episode, counts);
    }

    // decide.group (735): numbered absolutely (One Piece): TMDB's Absolute group places it, with TMDB's own episode numbers
    private static Verdict group(Map<Integer, Integer> counts, Q q, Alt alt) {
        int c1 = n(counts, 1);
        boolean one = q.seasons == 1 && (q.season == 1 || q.season < 0) && c1 > 0
            && (q.max > c1 + n(counts, 2) || q.min == 1 && q.max > c1 && whole(q.max, counts));
        if (alt != null && alt.a != null && !q.split && (one || chain(q.span, q.seasons))
            && (q.src.isEmpty() || alt.ys != null && !alt.ys.isEmpty() && q.src.equals("shiki:" + alt.ys.get(0)))) {
            return absolute(alt.a, q.episode, counts);
        }
        return Verdict.UNDECIDED;
    }

    // decide.season (744): the source's own season and episode against TMDB's seasons
    private static Verdict season(Answers map, Map<Integer, Integer> counts, boolean anime, Q q) {
        Verdict same = Verdict.at(q.season, q.episode);
        // no TMDB list to check against: today's behaviour
        if (n(counts, 1) == 0) return same;
        if (n(counts, q.season) == 0) return anime ? Verdict.PENDING : same;
        int before = before(counts, q.season);
        boolean last = n(counts, q.season + 1) == 0;
        // numbers run on from the earlier seasons (season 2 starts at 13)
        if (before > 0 && q.min > before) {
            return q.max > n(counts, q.season) && (last || q.max <= before + n(counts, q.season)) ? at(q.episode, counts) : Verdict.PENDING;
        }
        if (q.max > n(counts, q.season) && !last) return q.season == 1 && whole(q.max, counts) ? at(q.episode, counts) : Verdict.PENDING;
        // anime seasons after the first are split differently too often: one answer per title (map.std)
        boolean alike = q.seasons == 0 || q.seasons == counts.size();
        boolean ok = !anime || q.season == 1 || map.std && alike
            || q.split && q.seasons == counts.size() && q.min == 1 && q.max == n(counts, q.season);
        return ok ? same : Verdict.PENDING;
    }

    // place (762): rule() first; what it cannot prove is checked against the other sources' season lists (alt); then tmdb()
    static Verdict place(Answers map, Map<Integer, Integer> counts, boolean anime, Q q, Alt alt, Function<String, Arm> armOf) {
        Verdict r = rule(map, counts, anime, q, alt, armOf);
        if (r.kind() == Kind.PENDING && alt != null) {
            r = !q.src.isEmpty() ? kodik(alt, counts, q) : agree(alt, counts, q);
            if (r.placed()) q.by = !q.src.isEmpty() ? "entry" : "agree";
        }
        return tmdb(alt, r.kind() == Kind.UNDECIDED ? Verdict.PENDING : r, counts);
    }
}
