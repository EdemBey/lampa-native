package local.lampanative;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.function.IntFunction;

// The choices of the episodes screen that need no view (EpisodePlanTest).
final class EpisodePlan {
    private EpisodePlan() {}

    // The row focus starts on: the episode to go on with (to: {season, episode}), else the season card (-1), as the
    // reference does for a series not started.
    static int firstFocus(int[] to, int shownSeason) {
        return to != null && to[0] == shownSeason ? to[1] - 1 : -1;
    }

    // The episode "All sources" opens: the first not watched, else the first.
    static int allSourcesEpisode(int episodes, IntFunction<Timeline.State> state) {
        for (int e = 1; e <= episodes; e++) if (state.apply(e) != Timeline.State.WATCHED) return e;
        return 1;
    }

    // The reference's poster overlay for an episode not out yet: "10 - Days left: 6" ("": out, or no date).
    static String daysLeft(int episode, String airDate, LocalDate today) {
        LocalDate at = Cub.date(airDate);
        if (at == null || !at.isAfter(today)) return "";
        return episode + Lang.t(" - Days left: ") + ChronoUnit.DAYS.between(today, at);
    }
}
