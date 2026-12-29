package local.lampanative;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Settings → "Block LGBT content" (Lampa's lgbt_content_block, off by default). Lampa marks a card blocked (full/start
 * process, app.min.js "data.movie.lgbt") when its {@code <id>_<tv|movie>} is in the list of tmdb.<cub domain>/lgbt.json
 * (init$4: kept 10 days) or one of its TMDB keywords is in Keys.lgbt, and shows dmca_title_lgbt / dmca_descr_lgbt instead
 * of the page. Called from FilmPage.showFilm; nothing is kept in memory: the list is read from its file per page.
 */
final class LgbtBlock {
    private LgbtBlock() {}

    static final String KEY = "lgbt_content_block";
    static String url() {
        return Categories.cub() + "lgbt.json";
    }
    static final long TTL_MS = 10L * 24 * 60 * 60 * 1000; // Cache.getData('other', 'lgbt', 60 * 24 * 10) minutes

    // Keys.lgbt, app.min.js; compared with a keyword's lower-cased name as a whole
    static final Set<String> KEYWORDS = Set.of("bisexual man", "bisexuality", "black lgbt", "closeted homosexual", "drag queen",
        "female homosexuality", "gay  hardcore", "gay adoption", "gay artist", "gay bar", "gay club", "gay couple", "gay erotica",
        "gay for pay", "gay friend", "gay history", "gay interest", "gay kiss", "gay love", "gay love story", "gay man",
        "gay marriage", "gay men", "gay muslim", "gay parent", "gay pornography", "gay pride", "gay priest", "gay relationship",
        "gay rights", "gay romance", "gay sauna", "gay sex", "gay son", "gay teenager", "gay theme", "gay youth", "gender transition",
        "homoerotic", "homoeroticism", "homoerotism", "homofobia", "homophobia", "homophobic", "homophobic attack", "homosexual",
        "homosexual father", "homosexuality", "indigenous lgbt", "intersex", "intersexuality", "lesbian", "lesbian couple",
        "lesbian love", "lesbian maid", "lesbian nun", "lesbian relationship", "lesbian sex", "lgbt", "lgbt activist", "lgbt athlete",
        "lgbt history", "lgbt in africa", "lgbt in the military", "lgbt parenting", "lgbt rights", "lgbt teen", "male homosexuality",
        "queer", "queer cinema", "queer history", "queer loneliness", "queer love", "queer romance", "queer sexuality", "repressed gay",
        "teenage lesbian romance", "trans man", "trans woman", "transgender", "transgender rights", "transition", "transsexual",
        "transsexuality", "transvestism", "transvestite", "boys' love", "boys love");

    // The list's lines: [{id, type}] -> {"id_type"}
    static Set<String> parse(String json) throws JSONException {
        JSONArray a = new JSONArray(json);
        Set<String> out = new HashSet<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) out.add(o.optInt("id") + "_" + o.optString("type"));
        }
        return out;
    }

    // Whether the card is blocked: in the list, or tagged with one of Keys.lgbt (shortcut: Lampa checks the keywords only
    // once its list has loaded; here they count without it, so a list that can't be had still blocks by keyword).
    static boolean blocked(Set<String> list, String type, int id, List<String> tags) {
        if (list.contains(id + "_" + type)) return true;
        for (String t : tags) if (KEYWORDS.contains(t.toLowerCase(java.util.Locale.ROOT))) return true;
        return false;
    }

    // The list from file, fetched again once it is 10 days old (the old copy stands when the fetch fails); empty with neither.
    static Set<String> list(File file, long now) {
        try {
            if (!file.exists() || now - file.lastModified() > TTL_MS) {
                try {
                    Files.write(file.toPath(), Net.read(url()));
                } catch (IOException e) {
                    if (!file.exists()) return Set.of();
                }
            }
            return parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            return Set.of();
        }
    }
}
