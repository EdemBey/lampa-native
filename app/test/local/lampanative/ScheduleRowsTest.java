package local.lampanative;

import java.time.LocalDate;
import java.util.List;

class ScheduleRowsTest {
    void testTheGridIsWholeWeeksFromTheMonthsFirstToFourWeeksAhead() {
        List<LocalDate> d = ScheduleRows.days(LocalDate.of(2026, 12, 9)); // a Wednesday; 1 Dec is a Tuesday
        assert d.get(0).equals(LocalDate.of(2026, 11, 30)) : d.get(0);
        assert d.get(d.size() - 1).equals(LocalDate.of(2027, 1, 10)) : d.get(d.size() - 1); // 6 Jan's week
        assert d.size() % 7 == 0 && d.size() == 42;
        assert ScheduleRows.days(LocalDate.of(2026, 6, 1)).get(0).equals(LocalDate.of(2026, 6, 1)); // a Monday
    }
}
