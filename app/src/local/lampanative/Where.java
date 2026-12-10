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

    // ---- one list of voices (online_mod.js voiceKeys and variantsScreen voiceList) ----
    // The owner's call (2026-12-09): "Where to watch" lists voices, not sources, on the TV too; the plugin does it on phones.

    // online_mod.js voiceKeys: whole names only for the aliases («Украинский дубляж» is not «Дубляж»)
    private static final Pattern[] ALIAS = {
        Pattern.compile("^((рус\\.?|русский)\\s+)?(дубляж|дублированный|dub|dubbed|dubbing)$"), Pattern.compile("^кубик в кубе$|\\(kubik"),
        // a language tag before it, as a source's own spelling («Eng.Original», «(PT) Original»), is still the original
        Pattern.compile("^(\\(?[a-z]{2,3}\\)?[.\\s]*)?(оригинал|оригинальный|оригинальная дорожка|original)(\\s*\\(|$)"),
        // a Ukrainian dub by any spelling, Russian, Ukrainian or English (the owner's call, 2026-12-10)
        Pattern.compile("^((укр|украинский|украинская|український|українське|ukr|ukrainian|ua)\\.?\\s*)?"
            + "(дубльований|дубльована|дублювання|((укр|украинский|украинская|український|українське|ukr|ukrainian|ua)\\.?\\s+)"
            + "(дубляж|дублированный|дублированная|dub|dubbed|dubbing))$"),
        // a voice named only by the language («Украинский», Alloha's) is the Ukrainian dub too (the owner's call, 2026-12-10)
        Pattern.compile("^(укр|украинский|украинская|український|українська|ukr|ukrainian|ua)\\.?$")};
    private static final String[] ALIAS_KEY = {"dub", "kubik", "orig", "ukrdub", "ukrdub"};
    // a merged alias's own name, not the shortest of its sources' («Dub» beside «Дубляж»: the owner's call, 2026-12-09)
    private static final String[] ALIAS_NAME = {"Дубляж", "Кубик в Кубе", "Оригинал", "Украинский дубляж", "Украинский дубляж"};
    private static final List<String> SERVICE = List.of("озвучка", "озвучание", "студия", "субтитры", "studio", "subtitles", "subs", "voice",
        "mvo", "dvo", "avo"); // the kind of voice-over, not whose («(RU) MVO | AniMaunt»: the owner's TV, 2026-12-10)
    // one voice under other names, as keys (the owner's list, 2026-12-09: AniLibria is AniLiberty now)
    // «Дубляж Red Head Sound» is Red Head Sound's, a source's «Dubляж» (Latin and Cyrillic) is «Дубляж», «Яроцкий Михаил |
    // Kyberpunk» is «Яроцкий» (the owner's TV, 2026-12-09). Map.of takes 10 pairs: a longer list needs Map.ofEntries.
    private static final java.util.Map<String, String> SAME = java.util.Map.of("aniliberty", "anilibria", "anilibriatv", "anilibria",
        "anilibriatop", "anilibria", "anilibriya", "anilibria", "aniliberti", "anilibria", "anilibertytv", "anilibria",
        "dublyazhredheadsound", "redheadsound", "dublyazh", "dub", "yarockiymihailkyberpunk", "yarockiy", "yarockiymihail", "yarockiy");
    private static final String CYR = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя";
    private static final String[] LAT = {"a", "b", "v", "g", "d", "e", "e", "zh", "z", "i", "y", "k", "l", "m", "n", "o", "p", "r", "s", "t", "u", "f", "h", "c", "ch", "sh", "sh", "", "y", "", "e", "yu", "ya"};

    // Brackets that tag a release, not a voice (Filmix «Дубляж [1080+, Rus]»: the owner's report, 2026-12-09): quality and
    // Russian are dropped; another language stays as the voice's language, so «Дубляж [Ukr]» is not «Дубляж».
    private static final Pattern BRACKET = Pattern.compile("[(\\[]([^()\\[\\]]*)[)\\]]");
    private static final Pattern RESOLUTION = Pattern.compile("\\d{3,4}p?");
    private static final List<String> TAGS = List.of("rus", "ru", "рус", "русский", "russian", "uhd", "fhd", "hd", "sd", "hdr", "hdr10", "sdr",
        "dv", "dolby", "vision", "4k", "2k", "web", "dl", "webdl", "webrip", "bdrip", "hdrip", "remux");
    private static final java.util.Map<String, String> LANG = java.util.Map.of("ukr", "ukr", "укр", "ukr", "ua", "ukr", "украинский", "ukr",
        "ukrainian", "ukr", "eng", "eng", "en", "eng", "англ", "eng", "английский", "eng", "english", "eng");

    /** The keys of a voice's name: two names are one voice when they share one (each part, in and out of brackets, in Latin letters). */
    static List<String> voiceKeys(String name) {
        String s = (name == null ? "" : name).toLowerCase(Locale.ROOT);
        String lang = "";
        Matcher b = BRACKET.matcher(s);
        StringBuffer rest = new StringBuffer(); // appendReplacement takes a StringBuilder only from API 34
        while (b.find()) {
            boolean tags = true;
            String said = "";
            for (String w : b.group(1).split("[^a-zа-яё0-9]+")) {
                if (w.isEmpty() || TAGS.contains(w) || RESOLUTION.matcher(w).matches()) continue;
                if (LANG.containsKey(w)) said = LANG.get(w);
                else tags = false;
            }
            if (tags && !said.isEmpty()) lang = said;
            b.appendReplacement(rest, tags ? " " : Matcher.quoteReplacement(b.group()));
        }
        b.appendTail(rest);
        s = rest.toString().trim();
        List<String> out = new ArrayList<>();
        for (String k : base(s)) // the original has one language; a dub tagged Ukrainian is the Ukrainian dub
            out.add(lang.isEmpty() || k.equals("orig") ? k : k.equals("dub") && lang.equals("ukr") ? "ukrdub" : k + ":" + lang);
        return out;
    }

    private static List<String> base(String s) {
        for (int i = 0; i < ALIAS.length; i++) if (ALIAS[i].matcher(s).find()) return List.of(ALIAS_KEY[i]);
        List<String> keys = new ArrayList<>();
        for (String part : s.split("[()\\[\\]|]")) { // «A | B» names one voice twice, as brackets do
            List<String> ws = new ArrayList<>();
            boolean cyr = true; // every word in Cyrillic letters: a person's name, not a studio's («AniDUB Online»)
            for (String w : part.split("[^a-zа-яё0-9]+")) {
                if (w.isEmpty() || SERVICE.contains(w)) continue;
                cyr &= w.matches("[а-яё]+");
                StringBuilder k = new StringBuilder();
                for (char c : w.toCharArray()) {
                    int j = CYR.indexOf(c);
                    k.append(j < 0 ? String.valueOf(c) : LAT[j]);
                }
                ws.add(k.toString());
            }
            List<String> all = new ArrayList<>(List.of(String.join("", ws)));
            // one actor by initial and by name, either order (Collaps «А. Гаврилов», «В. Королев» beside «Андрей Гаврилов»,
            // «Королев», «Назаров Вадим»: the owner's call, 2026-12-10): an initial's name also stands by the surname alone.
            // shortcut: initials can't tell А. Гаврилов from В. Гаврилов, nor Андрей from Алексей; a list naming both is rare.
            if (ws.size() == 2 && ws.get(0).matches("[a-z]+") && ws.get(1).matches("[a-z]+")) {
                String a = ws.get(0), b = ws.get(1);
                if (a.length() == 1) all.add(b);
                else if (b.length() == 1) all.add(a);
                else {
                    all.add(a.charAt(0) + b);
                    all.add(b.charAt(0) + a);
                    // each word as a part key («~gavrilov»): it joins the surname alone, never another full name (see probes)
                    if (cyr) {
                        all.add("~" + a);
                        all.add("~" + b);
                    }
                }
            }
            for (String k : all) {
                String tilde = k.startsWith("~") ? "~" : "", w = k.substring(tilde.length());
                // shorter keys say too little: «(+субтитры)» or «(EN)» would join unrelated voices
                String key = SAME.getOrDefault(w, w);
                if (key.length() >= 3 && !keys.contains(tilde + key)) keys.add(tilde + key);
            }
        }
        return keys.isEmpty() ? List.of(s) : keys;
    }

    // The keys a voice is looked up by: its own, and for a part key of a full name («~gavrilov») the surname alone; a plain
    // key also finds a full name's part («Гаврилов» finds «Андрей Гаврилов»: the owner's call, 2026-12-10). Two part keys
    // never meet: two full names sharing a word (two Andreys) are two voices.
    private static List<String> probes(List<String> ks) {
        List<String> out = new ArrayList<>();
        for (String k : ks) {
            if (k.startsWith("~")) out.add(k.substring(1));
            else {
                out.add(k);
                out.add("~" + k);
            }
        }
        return out;
    }

    /** Whether two names are one voice, as the list joins them. */
    static boolean same(String a, String b) {
        List<String> ka = voiceKeys(a), kb = voiceKeys(b);
        return probes(ka).stream().anyMatch(kb::contains) || probes(kb).stream().anyMatch(ka::contains);
    }

    // A source's «(RU) MVO | AniMaunt»: a language tag and the kind of voice-over before the bar, the voice after it.
    private static final Pattern KIND = Pattern.compile("^\\s*([(\\[][a-z]{2,3}[)\\]])?\\s*(mvo|dvo|avo|svo|vo)?\\s*\\|\\s*(\\S.*)$",
        Pattern.CASE_INSENSITIVE);

    /** The voice's name as the screens show it: «(RU) MVO | AniMaunt» is AniMaunt, «(UA) DVO | X» is «X (UA)»: a language
     *  other than Russian stays after the name (the owner's call, 2026-12-10). Only for showing: the name as the source gives
     *  it stays the voice's key (the voice you watched, its sync). */
    static String label(String voice) {
        String v = voice == null ? "" : voice;
        Matcher x = KIND.matcher(v);
        if (!x.matches() || x.group(1) == null && x.group(2) == null) return v;
        String lang = x.group(1) == null ? "" : x.group(1).substring(1, x.group(1).length() - 1).toUpperCase(Locale.ROOT);
        return x.group(3).trim() + (lang.isEmpty() || lang.equals("RU") || lang.equals("RUS") ? "" : " (" + lang + ")");
    }

    /** A voice one source found: its badge, whether it is the voice played last, and the screen's own item. */
    record Found<T>(String source, String voice, String badge, boolean mine, T item) {}

    /** A voice of the list: its shortest name, its sources best first. */
    record Voice<T>(String name, String key, List<Found<T>> all, boolean mine) {}

    // variantsScreen voiceList: sources in the user's order, one row a voice; the voice you watched first; a voice's
    // sources by quality, the user's order among equal ones.
    static <T> List<Voice<T>> voices(List<Found<T>> found) {
        List<String> names = new ArrayList<>(), keys = new ArrayList<>();
        List<List<Found<T>>> alls = new ArrayList<>();
        List<Boolean> mine = new ArrayList<>();
        java.util.Map<String, Integer> by = new java.util.HashMap<>();
        for (Found<T> f : found) {
            String name = f.voice().isEmpty() ? f.source() : label(f.voice());
            List<String> ks = f.voice().isEmpty() ? List.of("src:" + f.source()) : voiceKeys(f.voice());
            // Naruto Based names its own voice-over «Dub» (languageLabel): its own voice, not the dub (the owner's call, 2026-12-10)
            if (f.source().equals(NarutoBasedRows.NAME) && ks.equals(List.of("dub"))) {
                ks = List.of("src:" + f.source());
                name = f.source();
            }
            Integer e = null;
            for (String k : probes(ks)) if (e == null) e = by.get(k);
            // a source never lists one voice twice: two of its voices on one key are two voices; but every dub is «Дубляж»
            // and every original «Оригинал», one source's two included (the owner's call, 2026-12-10)
            boolean alias = java.util.Arrays.asList(ALIAS_KEY).contains(ks.get(0));
            if (e != null && !alias && alls.get(e).stream().anyMatch(x -> x.source().equals(f.source()))) e = null;
            if (e == null) {
                e = names.size();
                names.add(name);
                keys.add(ks.stream().filter(k -> !k.startsWith("~")).collect(java.util.stream.Collectors.joining("|")));
                alls.add(new ArrayList<>());
                mine.add(false);
            }
            for (String k : ks) by.putIfAbsent(k, e);
            if (alias) names.set(e, ALIAS_NAME[java.util.Arrays.asList(ALIAS_KEY).indexOf(ks.get(0))]);
            else if (name.length() < names.get(e).length()) names.set(e, name);
            alls.get(e).add(f);
            if (f.mine()) mine.set(e, true);
        }
        List<Voice<T>> out = new ArrayList<>();
        // the owner's order (2026-12-09): the voice you watched, then by the best quality any source has it in, then by how
        // many sources have it, then as found (List.sort is stable)
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) idx.add(i);
        java.util.function.ToIntFunction<Integer> best = i -> alls.get(i).stream().mapToInt(x -> rank(x.badge())).max().orElse(0);
        idx.sort((a, b) -> mine.get(a) != mine.get(b) ? Boolean.compare(mine.get(b), mine.get(a))
            : best.applyAsInt(a) != best.applyAsInt(b) ? best.applyAsInt(b) - best.applyAsInt(a) : alls.get(b).size() - alls.get(a).size());
        for (int i : idx) {
            List<Found<T>> all = new ArrayList<>(alls.get(i));
            // Alloha always first (the owner's call, 2026-12-09: it plays FHD or 4K whatever its list says), then by
            // quality, then the user's order (List.sort is stable)
            all.sort((a, b) -> a.source().equals("Alloha") != b.source().equals("Alloha") ? Boolean.compare(b.source().equals("Alloha"), a.source().equals("Alloha"))
                : rank(b.badge()) - rank(a.badge()));
            out.add(new Voice<>(names.get(i), keys.get(i), all, mine.get(i)));
        }
        return out;
    }

    // A source's badge as the list shows it: Alloha's at least FHD (its list often names no quality, it plays FHD or 4K:
    // the owner's call, 2026-12-09).
    // Naruto Based's list names none either: FHD until its player route says (the owner's call, 2026-12-10).
    static String sourceBadge(String source, String badge) {
        if (source.equals("Naruto Based") && badge.isEmpty()) return "FHD";
        return source.equals("Alloha") && rank(badge) < rank("FHD") ? "FHD" : badge;
    }

    // HDrezka's badge cap: its plain "1080p" is 720p, only "1080p Ultra" is (the owner's report, 2026-12-09), so FHD only
    // once the account has played an Ultra tier (Rezka's accountBest, learned by RezkaSite.accountBest), else HD.
    static int rezkaCap(int accountBest) {
        return accountBest > 0 ? accountBest : 720;
    }
}
