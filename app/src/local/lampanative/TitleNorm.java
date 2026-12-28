package local.lampanative;

import java.util.Locale;
import java.util.regex.Pattern;

/** The plugin's normalizeTitle (online_mod.js), what the sources compare titles by. No android.* here. */
final class TitleNorm {
    private TitleNorm() {}

    private static final Pattern JUNK = Pattern.compile("[\\s.,:;’'`!?]+");
    private static final Pattern DASHES = Pattern.compile("[\\-‐-―⸺⸻﹘﹣－]+");

    // Lower case, one dash, "е" for "ё", the punctuation a space.
    static String norm(String s) {
        String t = DASHES.matcher(s.toLowerCase(Locale.ROOT)).replaceAll("-").replace('ё', 'е');
        return JUNK.matcher(t).replaceAll(" ").trim();
    }
}
