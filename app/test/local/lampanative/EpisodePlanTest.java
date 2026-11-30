package local.lampanative;

import java.time.LocalDate;

class EpisodePlanTest {
    void testFirstFocusIsSeasonCardUnlessResuming() {
        assert EpisodePlan.firstFocus(null, 1) == -1;
        assert EpisodePlan.firstFocus(new int[] {2, 4}, 2) == 3;
        assert EpisodePlan.firstFocus(new int[] {2, 4}, 1) == -1; // a season that isn't shown
    }

    void testAllSourcesTakesFirstUnwatched() {
        assert EpisodePlan.allSourcesEpisode(5, e -> e <= 2 ? Timeline.State.WATCHED : Timeline.State.NONE) == 3;
        assert EpisodePlan.allSourcesEpisode(3, e -> Timeline.State.WATCHED) == 1;
    }

    void testDaysLeft() {
        LocalDate t = LocalDate.of(2026, 11, 30);
        assert "10 - Days left: 6".equals(EpisodePlan.daysLeft(10, "2026-12-06", t));
        assert EpisodePlan.daysLeft(10, "2026-11-30", t).isEmpty();
        assert EpisodePlan.daysLeft(10, "", t).isEmpty();
    }
}
