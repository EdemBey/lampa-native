package local.lampanative;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The card's Wiki button, as the owner's WikiFind plugin (tvigl.github.io/plugins/WikiFind.js) does it: Wikipedia's search
 * for "title year film|series|animation", every hit scored against the title and year (its ranking, rules for rules),
 * the list shown best first. Only English Wikipedia: the app's titles are TMDB's en-US, so the plugin's ru and uk
 * searches would look for names the card never has. An article opens as Wikipedia's plain-text extract instead of the
 * plugin's iframe of the mobile site. Tested on the Mac (WikiTest).
 */
final class Wiki {
    private Wiki() {}

    record Hit(String title, int score) {}

    private static final String API = "https://en.wikipedia.org/w/api.php";
    private static final Pattern NOT_WORD = Pattern.compile("[^'’\\-\\p{L}\\p{N}\\s]");
    private static final Pattern DROP = Pattern.compile("[^'’\\-\\p{L}\\p{N}]");
    private static final Pattern YEAR = Pattern.compile("\\d{4}");
    private static final String[] TRASH = {"in film", "in television", "list of", "filmography", "(disambiguation)"};
    private static final String[] LOW = {"(book)", "(novel)", "(comics)", "(character)", "(soundtrack)", "(album)", "(song)"};

    // The plugin's clean(): letters, digits, apostrophes and hyphens kept, the rest one space.
    static String clean(String s) {
        return s == null ? "" : NOT_WORD.matcher(s).replaceAll(" ").replaceAll("\\s+", " ").trim();
    }

    private static String normalize(String s) {
        return DROP.matcher(s.toLowerCase(Locale.ROOT)).replaceAll("").replaceAll("['’\\-]", "");
    }

    // The titles to look for (the name; the original too when it differs) and the word that tells a film from a book.
    static List<String> titles(String name, String original) {
        Set<String> out = new LinkedHashSet<>();
        String n = clean(name), o = clean(original);
        if (!o.isEmpty()) out.add(o);
        if (!n.isEmpty()) out.add(n);
        return new ArrayList<>(out);
    }

    static String suffix(boolean tv, boolean animation) {
        return tv ? "series" : animation ? "animation" : "film";
    }

    static String searchUrl(String title, String year, String suffix) {
        String term = title + " " + (year.isEmpty() ? "" : year + " ") + suffix;
        return API + "?action=query&list=search&srsearch=" + Url.enc(term)
            + "&srlimit=10&srprop=snippet&format=json";
    }

    // The hits of one search that pass the plugin's filters, scored; best first (ties: the first found).
    static List<Hit> rank(String json, String title, String year, String suffix) throws JSONException {
        JSONObject q = new JSONObject(json).optJSONObject("query");
        JSONArray found = q == null ? null : q.optJSONArray("search");
        List<Hit> out = new ArrayList<>();
        String searchTitle = title.toLowerCase(Locale.ROOT), normSearch = normalize(title);
        for (int i = 0; found != null && i < found.length(); i++) {
            JSONObject item = found.getJSONObject(i);
            String t = item.getString("title"), lower = t.toLowerCase(Locale.ROOT);
            String snippet = item.optString("snippet").replaceAll("<[^>]*>", "").toLowerCase(Locale.ROOT);
            String normTitle = normalize(t), normClean = normalize(t.replaceAll("\\s\\(.*\\)$", ""));
            int score = 0;
            if (normClean.equals(normSearch)) score += 100;
            else if (normTitle.contains(normSearch)) score += 10;
            boolean hasTitle = normTitle.contains(normSearch);
            if (!lower.contains(searchTitle) && !hasTitle) score -= 70;
            boolean yearInTitle = !year.isEmpty() && lower.contains(year), yearInSnippet = !year.isEmpty() && snippet.contains(year);
            if (!year.isEmpty()) {
                int y = Integer.parseInt(year);
                String before = String.valueOf(y - 1), after = String.valueOf(y + 1);
                if (yearInTitle) score += 50;
                else if (yearInSnippet) score += 20;
                else if (lower.contains(before) || snippet.contains(before) || lower.contains(after) || snippet.contains(after)) score += 10;
            }
            if (lower.contains(suffix)) score += 15;
            if (normTitle.equals(normSearch)) score += 10;
            if (lower.contains("(") && lower.contains(")")) {
                if (lower.contains(suffix)) score += 10;
                if (yearInTitle) score += 20;
            }
            boolean hasSuffix = lower.contains(suffix) || snippet.contains(suffix);
            boolean disambiguation = snippet.contains("may refer to") || snippet.contains("disambiguation page")
                || lower.contains("(disambiguation)");
            boolean exact = lower.equals(searchTitle);
            if (exact && disambiguation) score -= 150;
            else if (exact) score += 80;
            if (disambiguation && !exact) score -= 150;
            boolean trash = exact && disambiguation;
            for (String w : TRASH) trash |= lower.contains(w);
            for (String w : LOW) if (lower.contains(w)) score -= 40;
            boolean bio = (snippet.contains(" is a ") || snippet.contains(" was an ") || snippet.contains(" born ")
                || snippet.contains(" director ") || snippet.contains(" actor ")) && !hasSuffix && !yearInTitle;
            if (bio) score -= 50;
            if (lower.contains("soundtrack") || lower.contains("album") || lower.contains("song")) score -= 100;
            if (lower.contains("score") && !lower.contains("film")) score -= 50;
            java.util.regex.Matcher ym = YEAR.matcher(lower);
            boolean wrongYear = ym.find() && !year.isEmpty() && !ym.group().equals(year)
                && !searchTitle.contains(ym.group()); // "Blade Runner 2049", "1917": the number belongs to the title
            if (trash || wrongYear) continue;
            boolean anyWord = normClean.isEmpty();
            for (String w : normSearch.split("\\s+")) if (w.length() > 2 && normClean.contains(w)) anyWord = true;
            boolean inSnippet = snippet.contains(searchTitle) || snippet.contains(normSearch);
            boolean ok;
            if (!anyWord) ok = false;
            else if (yearInTitle && (hasTitle || inSnippet)) ok = true;
            else if (hasTitle && (yearInSnippet || hasSuffix || !YEAR.matcher(lower).find())) ok = true;
            else if (inSnippet && yearInSnippet && hasSuffix) {
                score += 20;
                ok = true;
            } else ok = false;
            if (ok) out.add(new Hit(t, score));
        }
        out.sort(Comparator.comparingInt(Hit::score).reversed());
        return out;
    }

    // The searches' hits merged, one line a title, best first, 8 at most.
    static List<String> merge(List<List<Hit>> searches) {
        List<Hit> all = new ArrayList<>();
        for (List<Hit> s : searches) all.addAll(s);
        all.sort(Comparator.comparingInt(Hit::score).reversed());
        Set<String> titles = new LinkedHashSet<>();
        for (Hit h : all) if (titles.size() < 8) titles.add(h.title());
        return new ArrayList<>(titles);
    }

    // An article's plain text (the intro and every section; Wikipedia's own extract, no HTML).
    static String extractUrl(String title) {
        return API + "?action=query&prop=extracts&explaintext=1&redirects=1&format=json&titles="
            + Url.enc(title);
    }

    static String extract(String json) throws JSONException {
        JSONObject pages = new JSONObject(json).getJSONObject("query").getJSONObject("pages");
        String key = pages.keys().next();
        return pages.getJSONObject(key).optString("extract").trim();
    }

    // A heading (level 2 "== x ==", 3 "=== x ===") or a block of body text (level 0).
    record Part(String text, int level) {}

    private static final Pattern HEADING = Pattern.compile("^(={2,6})\\s*(.*?)\\s*\\1$");
    private static final Set<String> TAIL = Set.of("see also", "references", "external links", "further reading", "notes",
        "footnotes", "bibliography", "sources");

    // The extract as the article reads: Wikipedia marks a section title "== Title ==" in its plain text. Titles become
    // headings (level = number of "="), sections with no text (and the tail: See also, References, External
    // links...) go. A parent that holds only subsections stays when one of them has text.
    static List<Part> parts(String extract) {
        List<Part> all = new ArrayList<>();
        StringBuilder body = new StringBuilder();
        for (String line : extract.split("\n", -1)) {
            java.util.regex.Matcher h = HEADING.matcher(line.trim());
            if (h.matches() && !h.group(2).isEmpty()) {
                if (body.toString().trim().length() > 0) all.add(new Part(body.toString().trim(), 0));
                body.setLength(0);
                all.add(new Part(h.group(2), h.group(1).length()));
            } else {
                body.append(line).append('\n');
            }
        }
        if (body.toString().trim().length() > 0) all.add(new Part(body.toString().trim(), 0));
        List<Part> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            Part p = all.get(i);
            if (p.level() == 0) {
                out.add(p);
                continue;
            }
            int end = i + 1;
            boolean text = false;
            while (end < all.size() && (all.get(end).level() == 0 || all.get(end).level() > p.level())) {
                text |= all.get(end).level() == 0;
                end++;
            }
            if (TAIL.contains(p.text().toLowerCase(Locale.ROOT))) {
                i = end - 1; // its subsections too
            } else if (text) {
                out.add(p);
            }
        }
        return out;
    }
}
