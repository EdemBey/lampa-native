package local.lampanative;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the Online Mod page shows of a balancer's rows: one row a voice (a balancer lists a voice once a quality), the
 * quality the Filter's "Default video quality" picks, the info line and the Filter pill's summary. No android.*: tested
 * on the Mac (OnlineListTest).
 */
final class OnlineList {
    private OnlineList() {}

    /** A voice and every row it has, in the balancer's order. */
    record Group(String voice, List<Online.Row> rows) {}

    // The rows by voice, in the order the voices first appear; a row without one is the film's own ("").
    static List<Group> group(List<Online.Row> rows) {
        Map<String, List<Online.Row>> by = new LinkedHashMap<>();
        for (Online.Row r : rows) by.computeIfAbsent(r.voice() == null ? "" : r.voice(), k -> new ArrayList<>()).add(r);
        List<Group> out = new ArrayList<>();
        by.forEach((v, l) -> out.add(new Group(v, l)));
        return out;
    }

    private static final Pattern NUMBER = Pattern.compile("\\d{3,4}");

    // "1080p" → 1080; "4K" and "HD" say no number: -1 (below every p).
    static int number(String quality) {
        if (quality == null) return -1;
        Matcher m = NUMBER.matcher(quality);
        return m.find() ? Integer.parseInt(m.group()) : "4K".equalsIgnoreCase(quality.trim()) ? 2160
            : "2K".equalsIgnoreCase(quality.trim()) ? 1440 : -1; // getDefaultQuality's ladder names both
    }

    // Every quality the rows name once, the best first.
    static List<String> qualities(List<Online.Row> rows) {
        List<String> out = new ArrayList<>();
        for (Online.Row r : rows) if (r.quality() != null && !r.quality().isEmpty() && !out.contains(r.quality())) out.add(r.quality());
        out.sort((a, b) -> Integer.compare(number(b), number(a)));
        return out;
    }

    // Lampa's Settings → Player → Default video quality (video_quality_default, app.min.js: 480 … 2160, 1080 unset).
    static final String[] PLAYER_QUALITIES = {"480p", "720p", "1080p", "1440p", "2160p"};
    private static final List<String> LADDER = List.of("2160p", "2160", "4K", "1440p", "1440", "2K", "1080p Ultra", "1080p",
        "1080", "720p", "720", "480p", "480", "360p", "360", "240p", "240");

    // online_mod.js getDefaultQuality (~20572): of the labels a link lists, the one to play: the stored quality ("" unset:
    // unsetDefault), 1080p read as 1080p Ultra, then down the ladder, then up. null when no label is on the ladder.
    static String defaultQuality(java.util.Collection<String> labels, String stored, String unsetDefault) {
        String want = stored == null || stored.isEmpty() ? unsetDefault + "p" : stored.matches("\\d+") ? stored + "p" : stored;
        if (want.equals("1080p")) want = "1080p Ultra";
        int idx = LADDER.indexOf(want);
        if (idx < 0) return null;
        for (int i = idx; i < LADDER.size(); i++) if (labels.contains(LADDER.get(i))) return LADDER.get(i);
        for (int i = idx - 1; i >= 0; i--) if (labels.contains(LADDER.get(i))) return LADDER.get(i);
        return null;
    }

    // The quality while none is chosen: Lampa's 1080, 2160 on Alloha (getDefaultQuality(..., '2160')); 720 for every
    // source on Android 6 to 8 (the legacy APK's boxes; the owner's call of 2026-12-08: a 4K playlist outgrows their heap).
    static String unset(String provider, int sdk) {
        return sdk < 28 ? "720" : "Alloha".equals(provider) ? "2160" : "1080";
    }

    // The voice's row for a wanted quality: that quality, else the best below it, else the lowest above (getDefaultQuality's walk:
    // Lampa's default quality is a ceiling, not a demand). "" (never chosen) is unset(): 1080, 2160 on Alloha, 720 on
    // Android 6 to 8; "1080p Ultra" ranks above "1080p" as in its ladder.
    static Online.Row pick(Group g, String wanted, int sdk) {
        List<Online.Row> rows = new ArrayList<>(g.rows());
        rows.sort((a, b) -> Integer.compare(rank(b.quality()), rank(a.quality())));
        boolean unset = wanted == null || wanted.isEmpty();
        if (!unset) for (Online.Row r : rows) if (r.quality().equals(wanted)) return r;
        int ceiling = number(unset ? unset(rows.get(0).provider(), sdk) : wanted);
        for (Online.Row r : rows) if (number(r.quality()) <= ceiling) return r;
        return rows.get(rows.size() - 1);
    }

    private static int rank(String quality) {
        return number(quality) * 2 + (quality != null && quality.contains("Ultra") ? 1 : 0);
    }

    // The episodes of a season's playlist in order: max of them (Settings → Playlist size; 0: all) around the pressed one,
    // as many before it as after where the season allows (the plugin takes every episode, resolveLazyPlaylist).
    static List<Integer> playlist(int count, int pressed, int max) {
        int n = max <= 0 ? count : Math.min(max, count);
        int from = Math.max(1, Math.min(pressed - (n - 1) / 2, count - n + 1));
        List<Integer> out = new ArrayList<>();
        for (int e = from; e < from + n; e++) out.add(e);
        if (!out.contains(pressed)) out.add(pressed < from ? 0 : out.size(), pressed); // episode 0 before 1, past count at the end: stays ascending
        return out;
    }

    static final int PLAYLIST_DEFAULT = 25;
    static final int[] PLAYLIST_SIZES = {0, 1, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55, 60, 65, 70, 75, 80, 85, 90, 95, 100};

    // "360p ~ 1080p": the lowest and the best of what the voice has (qualities() is best first); one: itself; none: "".
    static String range(List<String> qualities) {
        if (qualities.isEmpty()) return "";
        String best = qualities.get(0), low = qualities.get(qualities.size() - 1);
        return best.equals(low) ? best : low + " ~ " + best;
    }

    // The row's second line, Lampa's "quality / source": the voice's quality range, the title the balancer gave when it
    // isn't the film's or the voice's, the balancer. Only what the rows hold.
    static String info(Group g, Online.Row picked, String film, String provider) {
        List<String> parts = new ArrayList<>();
        String q = range(qualities(g.rows()));
        if (!q.isEmpty()) parts.add(q);
        String t = picked.title() == null ? "" : picked.title();
        if (!t.isEmpty() && !t.equals(film) && !t.equals(g.voice())) parts.add(t);
        parts.add(provider);
        return String.join(" / ", parts);
    }

    // The Filter pill's chip: what is chosen, "All" when nothing is.
    static String summary(String voice, String quality) {
        List<String> parts = new ArrayList<>();
        if (voice != null && !voice.isEmpty()) parts.add(voice);
        if (quality != null && !quality.isEmpty()) parts.add(quality);
        return parts.isEmpty() ? Lang.t("All") : String.join(", ", parts);
    }

    // The balancer a page opens with: the last one chosen (the plugin keeps one for all titles, online_mod_balanser, and
    // falls back to its default when it is gone) else the first there is.
    static String balancer(String saved, List<String> names) {
        return saved != null && names.contains(saved) ? saved : names.isEmpty() ? "" : names.get(0);
    }

    // A season picked from the Filter keeps the episode number when the season has it, else starts at 1.
    static int episodeIn(int episode, int count) {
        return episode >= 1 && episode <= count ? episode : 1;
    }
}
