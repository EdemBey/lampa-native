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
    private static final String KEY = "season_badges";
    private static final int PARALLEL = 4;
    private Map<Integer, Seasons.Rec> cache; // UI thread only; null until first used
    private final Set<Integer> asked = new HashSet<>(); // this run: a failed one is not asked again
    private int active;
    private final Runnable save = () -> BigCache.write(m, KEY, Seasons.json(cache));

    SeasonBadges(Main m) {
        super(m);
    }

    private Map<Integer, Seasons.Rec> cache() {
        if (cache == null) cache = new HashMap<>(Seasons.parse(BigCache.read(m, KEY), System.currentTimeMillis()));
        return cache;
    }

    // The badge's text for a card: null for a film, an unasked series and one with no badge.
    String label(Home.Card c) {
        Seasons.Rec r = "tv".equals(c.type()) ? cache().get(c.id()) : null;
        return r == null ? null : r.label();
    }

    // A poster that is on the screen: its series' season is asked unless known or asked.
    void want(ImageView p) {
        if (active >= PARALLEL) return; // asked again at the next window update
        ViewParent f = p.getParent(), tile = f == null || f.getParent() == null ? null : f.getParent().getParent();
        if (!(f instanceof FrameLayout frame) || !(tile instanceof View t) || !(t.getTag() instanceof Home.Card c)
            || !"tv".equals(c.type()) || cache().containsKey(c.id()) || !asked.add(c.id())) return;
        active++;
        m.lookup(() -> {
            Seasons.Rec r = null;
            try {
                r = Seasons.compact(new JSONObject(new String(Net.read(Workerless.API + "tv/" + c.id() + "?language="
                    + Workerless.LANG + "&api_key=" + Workerless.key()), java.nio.charset.StandardCharsets.UTF_8)),
                    System.currentTimeMillis());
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
