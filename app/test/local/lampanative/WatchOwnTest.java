package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import local.lampanative.WatchPlaceStore.TmdbSeason;
import local.lampanative.WatchPlaceStore.WatchCard;
import org.json.JSONArray;
import org.json.JSONObject;

// The app's half of Naruto Based's placement, moved out of NarutoBasedRowsTest when the source became a plugin: the plugin's
// Own list (its MAL entries and numbers) is placed by WatchPlace, arm's answers given here instead of asking the network.
class WatchOwnTest {
    // Mushoku Tensei as the site has it: a season per MAL entry, a special between them; TMDB has 23, 24 and 14 episodes.
    private static final int[][] MUSHOKU = {{39535, 11}, {45576, 12}, {55818, 1}, {51179, 12}, {55888, 12}, {59193, 14}};

    private static WatchCard card(int... episodes) {
        List<TmdbSeason> s = new ArrayList<>();
        for (int i = 0; i < episodes.length; i++) s.add(new TmdbSeason(i + 1, episodes[i]));
        return new WatchCard("tmdb_94664", 94664, "無職転生", true, s.size(), s, null);
    }

    private static List<Plugin.Own> own(int[][] seasons) {
        List<Plugin.Own> out = new ArrayList<>();
        for (int i = 0; i < seasons.length; i++) {
            int mal = seasons[i][0];
            for (int e = seasons[i][1]; e > 0; e--) {
                out.add(new Plugin.Own(i + 1, String.valueOf(e), "shiki:" + mal, String.valueOf(mal), true));
            }
        }
        return out;
    }

    private static void arms(Map<Integer, Integer> arm, long now) {
        WatchOwn.forgetArms();
        for (int[] s : MUSHOKU) {
            Integer v = arm.get(s[0]);
            WatchOwn.rememberArm(String.valueOf(s[0]), v == null ? new WatchPlace.Arm(now, 0, 0, true, false)
                : v == 0 ? new WatchPlace.Arm(now, 0, 0, true, true) : new WatchPlace.Arm(now, 94664, v, false, false));
        }
    }

    // The site's {season, episode} that plays the given MAL entry and number ("" when the site hasn't got it).
    private static String slug(WatchCard c, Map<Integer, Integer> arm, int season, int episode) {
        arms(arm, System.currentTimeMillis());
        int[] at = WatchOwn.place(c, "Naruto Based", season, episode, own(MUSHOKU));
        return at == null ? "" : at[0] + "-" + at[1];
    }

    void testEpisodeIsPlacedByItsMalEntry() {
        Map<Integer, Integer> arm = Map.of(39535, 1, 45576, 1, 55818, 0, 51179, 2, 55888, 2, 59193, 3);
        WatchCard c = card(23, 24, 14);
        assert slug(c, arm, 2, 11).equals("4-11") : slug(c, arm, 2, 11); // MAL 51179 is the site's 4th entry (season 2's second part)
        assert slug(c, arm, 1, 11).equals("1-11") && slug(c, arm, 1, 12).equals("2-1") && slug(c, arm, 1, 23).equals("2-12");
        assert slug(c, arm, 2, 13).equals("5-1") && slug(c, arm, 2, 24).equals("5-12") && slug(c, arm, 3, 1).equals("6-1");
        assert slug(c, arm, 3, 15).isEmpty() && slug(c, arm, 4, 1).isEmpty();
        // arm down: season 1 by the site's numbers, no guess at a season the site splits its own way
        assert slug(c, Map.of(), 1, 3).equals("1-3") && slug(c, Map.of(), 2, 11).isEmpty();
        // nothing fills TMDB's seasons, yet arm says the site's first one is season 3: not played as season 1 (Attack on Titan)
        assert slug(card(25, 25, 25), Map.of(39535, 3, 45576, 3, 55818, 0, 51179, 3, 55888, 3, 59193, 3), 1, 1).isEmpty();
        // as many seasons and the same length: the site's own number stands against arm's (Jujutsu Kaisen's third)
        assert slug(card(11, 9, 9, 9, 9, 14), Map.of(39535, 1, 45576, 1, 55818, 0, 51179, 1, 55888, 1, 59193, 1), 6, 2).equals("6-2");
        // as many seasons as TMDB, two of them in arm's one: the later is not that season (Attack on Titan's finale as S4E1)
        assert slug(card(11, 9, 9, 9, 9, 28), Map.of(39535, 1, 45576, 6, 55818, 6, 51179, 6, 55888, 6, 59193, 6), 6, 1).isEmpty();
        // as many seasons as TMDB: the site's own numbers; a page without the card: as asked
        assert slug(card(11, 12, 1, 12, 12, 14), Map.of(), 4, 2).equals("4-2");
        assert java.util.Arrays.equals(WatchOwn.place(new WatchCard("tmdb_94664", 94664, "無職転生", true, 6, List.of(), null), "Naruto Based", 1, 2, own(MUSHOKU)), new int[] {1, 2});
    }

    // Naruto's list also has Boruto (arm: another show) and films without a MAL id: neither is a season of Naruto
    void testForeignAndUnnamedSeasons() {
        long now = System.currentTimeMillis();
        WatchOwn.forgetArms();
        WatchOwn.rememberArm("34566", new WatchPlace.Arm(now, 70881, 1, false, false));
        WatchOwn.rememberArm("20", new WatchPlace.Arm(now, 94664, 0, false, false));
        List<Plugin.Own> own = new ArrayList<>();
        // season 1: a film with no MAL id; season 2: Boruto's MAL 34566; season 3: MAL 20
        own.add(new Plugin.Own(1, "1", "naruto-based:film", "", true));
        own.add(new Plugin.Own(2, "1", "shiki:34566", "34566", true));
        own.add(new Plugin.Own(3, "1", "shiki:20", "20", true));
        WatchCard c = card(52, 52, 54);
        assert WatchOwn.place(c, "Naruto Based", 1, 1, own) == null;
        assert WatchOwn.place(c, "Naruto Based", 2, 1, own) == null;
        assert WatchOwn.place(c, "Naruto Based", 3, 1, own)[0] == 3;
    }

    // A card whose TMDB seasons aren't loaded yet: the plugin's list is asked as the caller gave it.
    void testNoCardAsAsked() {
        WatchOwn.forgetArms();
        assert java.util.Arrays.equals(WatchOwn.place(new Home.Card(1, "tv", "x", "2020", "", 0, ""), new Film("x", "", "", "", List.of(), List.of(), "", List.of(), "", List.of(), "", List.of()),
            2, 3, List.of(new Plugin.Own(1, "1", "", "", true))), new int[] {2, 3});
    }
}
