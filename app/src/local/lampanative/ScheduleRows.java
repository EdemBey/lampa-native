package local.lampanative;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

/** Schedule's month (the owner's ask, 2026-12-09: a calendar, not a list): which days its grid shows. */
final class ScheduleRows {
    private ScheduleRows() {}

    // Whole weeks, Monday first: from the week of this month's first day to the week four weeks ahead of today (what
    // LocalMine's "coming" reaches), so the end of a month shows the next one's start too.
    static List<LocalDate> days(LocalDate today) {
        LocalDate from = today.withDayOfMonth(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate to = today.plusDays(28).with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
        List<LocalDate> out = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) out.add(d);
        return out;
    }
}
