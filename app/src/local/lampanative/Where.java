package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The logic of the "Where to watch" screen, ported from Online Mod's variantsScreen: a source's badge and state, the
 * summary line and the saved order of the sources. No android.*: tested on the Mac (WhereTest).
 */
final class Where {
    private Where() {}

    enum State { LOADING, OK, ERROR, EMPTY, CHOOSE }

    /** One source as the summary sees it. */
    record Src(String title, State state, String badge, int voices) {}

    /** The column head's line and bar, the best badge (and whose) and the voices found. */
    record Summary(String found, float progress, String best, String bestSource, int voices) {}

    static final int TOP = Integer.MIN_VALUE; // move(): to the first place

    private static final Pattern P = Pattern.compile("(\\d{3,4})p", Pattern.CASE_INSENSITIVE);
    private static final Pattern K = Pattern.compile("\\b4k\\b", Pattern.CASE_INSENSITIVE);

    // qualityBadge: the best resolution any quality names (cap > 0: at most that) as 4K, FHD, HD or SD; "" when none.
    static String badge(List<String> qualities, int cap) {
        int best = 0;
        for (String q : qualities) {
            String s = q == null ? "" : q;
            Matcher m = P.matcher(s);
            while (m.find()) best = Math.max(best, Integer.parseInt(m.group(1)));
            if (K.matcher(s).find()) best = Math.max(best, 2160);
        }
        if (cap > 0) best = Math.min(best, cap);
        return best == 0 ? "" : best >= 2160 ? "4K" : best >= 1080 ? "FHD" : best >= 720 ? "HD" : "SD";
    }

    static int rank(String badge) {
        return switch (badge) {
            case "4K" -> 4;
            case "FHD" -> 3;
            case "HD" -> 2;
            case "SD" -> 1;
            default -> 0;
        };
    }

    // The mono's letters: the first of two words, else the first two letters.
    static String initials(String title) {
        String[] w = (title == null ? "" : title).replaceAll("[^A-Za-zА-Яа-яЁё0-9]+", " ").trim().split(" ");
        String s = w.length > 1 ? w[0].charAt(0) + "" + w[1].charAt(0) : w[0].substring(0, Math.min(2, w[0].length()));
        return s.toUpperCase(Locale.ROOT);
    }

    // The plugin colours a source by its internal name (Balancers[].name), not its title: the same colours here.
    static String pluginName(String label) {
        return switch (label) {
            case "HDrezka" -> "rezka2";
            case "AniLibria.top" -> "anilibria2";
            default -> label.toLowerCase(Locale.ROOT);
        };
    }

    static int hue(String name) {
        int h = 0;
        for (int i = 0; i < name.length(); i++) h = (h * 31 + name.charAt(i)) % 360;
        return h;
    }

    // The choose state's texts (the plugin's en strings online_mod_variants_choose / _pick / _reset).
    static final String CHOOSE_SUB = "several matches: pick one", PICK = "Pick the title", FORGET = "Forget the picked title";

    // fill(): not answered yet loading; failed (or a problem with nothing found) error; several titles to pick
    // from choose; no voices empty. A choose row stays in the list (place(): only error and empty move to the folded row).
    static State state(boolean answered, boolean failed, boolean choose, int voices) {
        return !answered ? State.LOADING : failed ? State.ERROR : choose ? State.CHOOSE : voices > 0 ? State.OK : State.EMPTY;
    }

    // The folded row's second line: the first three voices and how many more.
    static String folded(List<String> voices) {
        String s = String.join(", ", voices.subList(0, Math.min(3, voices.size())));
        return voices.size() > 3 ? s + " +" + (voices.size() - 3) : s;
    }

    static Summary summary(List<Src> all) {
        int loading = 0, ok = 0, voices = 0;
        Src top = null;
        for (Src s : all) {
            if (s.state() == State.LOADING) loading++;
            if (s.state() != State.OK) continue;
            ok++;
            voices += s.voices();
            if (top == null || rank(s.badge()) > rank(top.badge())) top = s;
        }
        // online_mod.js variantsScreen: online_mod_variants_found + ' · ' + online_mod_variants_searching
        String found = Lang.f("Found in {x} of {n}", "x", String.valueOf(ok), "n", String.valueOf(all.size()))
            + (loading > 0 ? " · " + Lang.f("{k} still searching", "k", String.valueOf(loading)) : "");
        float progress = all.isEmpty() ? 1f : (all.size() - loading) / (float) all.size();
        return new Summary(found, progress, top == null ? "" : top.badge(), top == null || top.badge().isEmpty() ? "" : top.title(), voices);
    }

    // applyOrder: the saved names first in their order, the rest after them in the order they came.
    static List<String> order(List<String> names, String savedCsv) {
        List<String> out = new ArrayList<>();
        for (String s : savedCsv == null ? new String[0] : savedCsv.split(",")) if (names.contains(s) && !out.contains(s)) out.add(s);
        for (String n : names) if (!out.contains(n)) out.add(n);
        return out;
    }

    static String csv(List<String> names) {
        return String.join(",", names);
    }

    // moveBalancer: a place up (-1), down (1) or to the top (TOP); the same list when it can't move.
    static List<String> move(List<String> names, String name, int delta) {
        int i = names.indexOf(name);
        if (i < 0) return names;
        int j = delta == TOP ? 0 : Math.max(0, Math.min(names.size() - 1, i + delta));
        if (j == i) return names;
        List<String> out = new ArrayList<>(names);
        out.add(j, out.remove(i));
        return out;
    }
}
