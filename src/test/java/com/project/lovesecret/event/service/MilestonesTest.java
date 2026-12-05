package com.project.lovesecret.event.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.event.dto.ElapsedUnit;
import com.project.lovesecret.event.entity.EventCountType;
import com.project.lovesecret.event.service.Milestones.Elapsed;
import com.project.lovesecret.event.service.Milestones.Milestone;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** SPEC 5.2: milestone arithmetic (BR-EV-3…5, BR-EV-8…10), including the mandatory test table. */
class MilestonesTest {

    private static final int STEP = 100;
    private static final List<Integer> DAYS_BEFORE = List.of(3, 1);

    private static LocalDate d(String iso) {
        return LocalDate.parse(iso);
    }

    // --- SPEC 5.2 mandatory table ---

    /** Each row: the day before the milestone it is next, and on the day itself it is "today" (daysUntil 0). */
    @ParameterizedTest(name = "{0} {1} +{2} = {3}")
    @CsvSource({
        "2026-01-01, DAY,   100, 2026-04-10",
        "2026-01-31, MONTH, 1,   2026-02-28",
        "2026-01-31, MONTH, 2,   2026-03-31",
        "2026-03-31, MONTH, 1,   2026-04-30",
        "2028-01-31, MONTH, 1,   2028-02-29",
        "2024-02-29, YEAR,  1,   2025-02-28",
        "2024-02-29, YEAR,  4,   2028-02-29"
    })
    void BR_EV_3_4_5_specTable(LocalDate origin, EventCountType type, long ordinal, LocalDate expected) {
        assertThat(Milestones.next(origin, type, expected.minusDays(1), STEP))
                .isEqualTo(new Milestone(expected, ordinal, 1));
        assertThat(Milestones.next(origin, type, expected, STEP)).isEqualTo(new Milestone(expected, ordinal, 0));
    }

    @Test
    void BR_EV_4_secondMonthNotChainedFromClampedFirst() {
        // 31/01 + 1 month = 28/02; the next is 31/03 from the origin, not 28/03 from 28/02.
        assertThat(Milestones.next(d("2026-01-31"), EventCountType.MONTH, d("2026-03-01"), STEP))
                .isEqualTo(new Milestone(d("2026-03-31"), 2, 30));
    }

    // --- BR-EV-3: counting by day ---

    @Test
    void BR_EV_3_originTodayIsDayOne_firstMilestoneIsOriginPlus99() {
        LocalDate origin = d("2026-11-17");

        assertThat(Milestones.elapsed(origin, EventCountType.DAY, origin)).isEqualTo(new Elapsed(1, ElapsedUnit.DAY));
        assertThat(Milestones.next(origin, EventCountType.DAY, origin, STEP))
                .isEqualTo(new Milestone(origin.plusDays(99), 100, 99));
    }

    @Test
    void BR_EV_8_milestoneToday_thenNextOneFromTheDayAfter() {
        LocalDate origin = d("2026-01-01");

        assertThat(Milestones.next(origin, EventCountType.DAY, d("2026-04-10"), STEP))
                .isEqualTo(new Milestone(d("2026-04-10"), 100, 0));
        assertThat(Milestones.elapsed(origin, EventCountType.DAY, d("2026-04-10")))
                .isEqualTo(new Elapsed(100, ElapsedUnit.DAY));
        assertThat(Milestones.next(origin, EventCountType.DAY, d("2026-04-11"), STEP))
                .isEqualTo(new Milestone(d("2026-07-19"), 200, 99));
    }

    @Test
    void BR_EV_8_monthMilestoneToday_isTodayNotNextMonth() {
        assertThat(Milestones.next(d("2025-02-20"), EventCountType.MONTH, d("2026-11-20"), STEP))
                .isEqualTo(new Milestone(d("2026-11-20"), 21, 0));
        assertThat(Milestones.next(d("2025-02-20"), EventCountType.MONTH, d("2026-11-21"), STEP))
                .isEqualTo(new Milestone(d("2026-12-20"), 22, 29));
    }

    // --- BR-EV-10: the number on the stamp ---

    @Test
    void BR_EV_10_monthsReachedFollowMilestones_notChronoUnitBetween() {
        // ChronoUnit.MONTHS.between(31/01, 28/02) is 0, yet the 1-month milestone is 28/02 (BR-EV-5).
        assertThat(Milestones.elapsed(d("2026-01-31"), EventCountType.MONTH, d("2026-02-28")))
                .isEqualTo(new Elapsed(1, ElapsedUnit.MONTH));
        assertThat(Milestones.elapsed(d("2026-01-31"), EventCountType.MONTH, d("2026-03-30")))
                .isEqualTo(new Elapsed(1, ElapsedUnit.MONTH));
        assertThat(Milestones.elapsed(d("2026-01-31"), EventCountType.MONTH, d("2026-03-31")))
                .isEqualTo(new Elapsed(2, ElapsedUnit.MONTH));
    }

    @Test
    void BR_EV_10_yearsReachedFollowMilestones_leapDay() {
        assertThat(Milestones.elapsed(d("2024-02-29"), EventCountType.YEAR, d("2025-02-28")))
                .isEqualTo(new Elapsed(1, ElapsedUnit.YEAR));
        assertThat(Milestones.elapsed(d("2024-02-29"), EventCountType.YEAR, d("2028-02-28")))
                .isEqualTo(new Elapsed(3, ElapsedUnit.YEAR));
        assertThat(Milestones.elapsed(d("2024-02-29"), EventCountType.YEAR, d("2028-02-29")))
                .isEqualTo(new Elapsed(4, ElapsedUnit.YEAR));
    }

    @Test
    void BR_EV_10_beforeFirstWholeUnit_countsDays() {
        // 12 days in, counted by month or year: "12 ngày", not "0 tháng" (day N as in BR-EV-3).
        assertThat(Milestones.elapsed(d("2026-11-06"), EventCountType.MONTH, d("2026-11-17")))
                .isEqualTo(new Elapsed(12, ElapsedUnit.DAY));
        assertThat(Milestones.elapsed(d("2026-01-31"), EventCountType.MONTH, d("2026-02-27")))
                .isEqualTo(new Elapsed(28, ElapsedUnit.DAY));
        assertThat(Milestones.elapsed(d("2024-02-29"), EventCountType.YEAR, d("2025-02-27")))
                .isEqualTo(new Elapsed(365, ElapsedUnit.DAY));
    }

    @Test
    void BR_EV_10_birthday_daysSinceLastBirthday_andNextOne() {
        LocalDate born = d("2000-02-14");
        LocalDate today = d("2026-12-05");

        assertThat(Milestones.elapsed(born, EventCountType.BIRTHDAY, today))
                .isEqualTo(new Elapsed(294, ElapsedUnit.DAY));
        assertThat(Milestones.next(born, EventCountType.BIRTHDAY, today, STEP))
                .isEqualTo(new Milestone(d("2027-02-14"), 27, 71));
    }

    @Test
    void BR_EV_10_birthday_backToZeroOnTheBirthday() {
        LocalDate born = d("2000-02-14");

        assertThat(Milestones.elapsed(born, EventCountType.BIRTHDAY, d("2027-02-14")))
                .isEqualTo(new Elapsed(0, ElapsedUnit.DAY));
        assertThat(Milestones.next(born, EventCountType.BIRTHDAY, d("2027-02-14"), STEP))
                .isEqualTo(new Milestone(d("2027-02-14"), 27, 0));
        assertThat(Milestones.elapsed(born, EventCountType.BIRTHDAY, d("2027-02-15")))
                .isEqualTo(new Elapsed(1, ElapsedUnit.DAY));
    }

    @Test
    void BR_EV_5_birthdayOnLeapDay_celebratedOn28FebInCommonYears() {
        LocalDate born = d("2000-02-29");

        assertThat(Milestones.next(born, EventCountType.BIRTHDAY, d("2026-02-28"), STEP))
                .isEqualTo(new Milestone(d("2026-02-28"), 26, 0));
        assertThat(Milestones.elapsed(born, EventCountType.BIRTHDAY, d("2026-02-28")))
                .isEqualTo(new Elapsed(0, ElapsedUnit.DAY));
        assertThat(Milestones.next(born, EventCountType.BIRTHDAY, d("2026-03-01"), STEP))
                .isEqualTo(new Milestone(d("2027-02-28"), 27, 364));
        assertThat(Milestones.next(born, EventCountType.BIRTHDAY, d("2027-03-01"), STEP))
                .isEqualTo(new Milestone(d("2028-02-29"), 28, 365));
    }

    // --- BR-EV-8: origin as early as 1900 ---

    @Test
    void BR_EV_8_originIn1900_computedFromOriginWithoutLooping() {
        LocalDate today = d("2026-11-17");

        assertThat(Milestones.next(d("1900-01-31"), EventCountType.MONTH, today, STEP))
                .isEqualTo(new Milestone(d("2026-11-30"), 1522, 13));
        assertThat(Milestones.elapsed(d("1900-01-31"), EventCountType.MONTH, today))
                .isEqualTo(new Elapsed(1521, ElapsedUnit.MONTH));
        assertThat(Milestones.elapsed(d("1900-01-01"), EventCountType.YEAR, today))
                .isEqualTo(new Elapsed(126, ElapsedUnit.YEAR));

        Milestone byDay = Milestones.next(d("1900-01-01"), EventCountType.DAY, today, STEP);
        long dayToday =
                Milestones.elapsed(d("1900-01-01"), EventCountType.DAY, today).value();
        assertThat(dayToday).isEqualTo(46_342);
        assertThat(byDay).isEqualTo(new Milestone(d("1900-01-01").plusDays(46_400 - 1), 46_400, 58));
    }

    @Test
    void originAfterToday_nothingElapsedYet_firstMilestoneStillCountedFromToday() {
        LocalDate origin = d("2026-11-18");
        LocalDate today = d("2026-11-17");

        assertThat(Milestones.elapsed(origin, EventCountType.DAY, today)).isEqualTo(new Elapsed(1, ElapsedUnit.DAY));
        assertThat(Milestones.next(origin, EventCountType.MONTH, today, STEP))
                .isEqualTo(new Milestone(d("2026-12-18"), 1, 31));
    }

    // --- BR-EV-9: reminders only on D-3 and D-1 ---

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"2026-04-06, 0", "2026-04-07, 3", "2026-04-08, 0", "2026-04-09, 1", "2026-04-10, 0"})
    void BR_EV_9_remindsExactlyOnDMinus3AndDMinus1(LocalDate today, int expectedDaysBefore) {
        Optional<Milestones.Reminder> due =
                Milestones.dueReminder(d("2026-01-01"), EventCountType.DAY, today, DAYS_BEFORE, STEP);

        if (expectedDaysBefore == 0) {
            assertThat(due).isEmpty();
        } else {
            assertThat(due)
                    .contains(new Milestones.Reminder(
                            new Milestone(d("2026-04-10"), 100, expectedDaysBefore), expectedDaysBefore));
        }
    }

    @Test
    void BR_EV_9_birthdayReminder_forTheComingBirthday() {
        assertThat(Milestones.dueReminder(d("2000-02-14"), EventCountType.BIRTHDAY, d("2027-02-11"), DAYS_BEFORE, STEP))
                .contains(new Milestones.Reminder(new Milestone(d("2027-02-14"), 27, 3), 3));
    }

    @Test
    void BR_EV_9_reminderText_warmAndShort() {
        Milestones.Reminder dMinus3 = new Milestones.Reminder(new Milestone(d("2026-04-10"), 500, 3), 3);
        Milestones.Reminder dMinus1 = new Milestones.Reminder(new Milestone(d("2027-02-14"), 27, 1), 1);

        assertThat(ReminderTexts.of("Ngày yêu nhau", EventCountType.DAY, dMinus3))
                .isEqualTo("Còn 3 ngày nữa là “Ngày yêu nhau” tròn 500 ngày.");
        assertThat(ReminderTexts.of("Sinh nhật em", EventCountType.BIRTHDAY, dMinus1))
                .isEqualTo("Ngày mai là “Sinh nhật em” (14/02).");
    }
}
