package local.lampanative;

import android.view.View;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.json.JSONObject;

/**
 * The season badge on a series poster (plugin/seasons.js): one TMDB tv/{id} per series, asked only for a poster that is
 * on the screen, at most 4 at a time and on the pool, so scrolling never waits for it. The answers are kept a day
 * (Seasons.TTL) on the stick, 500 at most, as the plugin keeps them.
 */
final class SeasonBadges extends Main.Part {
    // one per interface language: a series' name is kept with its badge (name()), and one kept in English named Home's
    // cards in English after the switch to Russian
    private static String key() {
        return "season_badges_" + Workerless.LANG;
    }
    private static final int PARALLEL = 4;
    private Map<Integer, Seasons.Rec> cache; // UI thread only; null until first used
    private final Set<Integer> asked = new HashSet<>(); // this run: a failed one is not asked again
    private int active;
    private final Runnable save = () -> BigCache.write(m, key(), Seasons.json(cache));

    SeasonBadges(Main m) {
        super(m);
    }

    private Map<Integer, Seasons.Rec> cache() {
        if (cache == null) cache = new HashMap<>(Seasons.parse(BigCache.read(m, key()), System.currentTimeMillis()));
        return cache;
    }

    // The badge's text for a card: null for a film, an unasked series and one with no badge.
    String label(Home.Card c) {
        Seasons.Rec r = "tv".equals(c.type()) ? cache().get(c.id()) : null;
        return r == null ? null : Seasons.lampa(r, Workerless.seasonsOf(c.id())).label();
    }

    // A series' TMDB name in the interface language, once its badge was asked; null: not known
    String name(Home.Card c) {
        Seasons.Rec r = "tv".equals(c.type()) ? cache().get(c.id()) : null;
        return r == null || r.name().isEmpty() ? null : r.name();
    }

    // A poster near the screen: its series' season is asked unless known or asked, a known one drawn.
    void want(ImageView p) {
        ViewParent f = p.getParent(), tile = f == null || f.getParent() == null ? null : f.getParent().getParent();
        if (!(f instanceof FrameLayout frame) || !(tile instanceof View t) || !(m.extra.card(t) instanceof Home.Card c)
            || !"tv".equals(c.type())) return;
        // an answer that came while its row was built again went to the old tile: the new one gets it here
        if (cache().containsKey(c.id())) {
            m.seasonChip(frame, c);
            return;
        }
        if (active >= PARALLEL || !asked.add(c.id())) return; // asked again at the next window update
        active++;
        m.lookup(() -> {
            Seasons.Rec r = null;
            try {
                JSONObject d = new JSONObject(new String(Net.read(Workerless.API + "tv/" + c.id() + "?language="
                    + Workerless.LANG + "&api_key=" + Workerless.key()), java.nio.charset.StandardCharsets.UTF_8));
                r = Seasons.compact(d, System.currentTimeMillis());
                if (r.s() == 1 && Workerless.seasonsOf(c.id()) == null) Workerless.noteSeasons(d); // Lampa's split, before opening
            } catch (Exception e) {
                android.util.Log.w(Main.TAG, "season " + c.id(), e);
            }
            Seasons.Rec got = r;
            m.ui.post(() -> {
                active--;
                if (got == null) return;
                cache().put(c.id(), got);
                m.ui.removeCallbacks(save);
                m.ui.postDelayed(save, 2500); // the plugin's own debounce
                m.seasonChip(frame, c);
            });
        });
    }
}
