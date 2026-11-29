package cl.relay.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.entry;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The weekly hours without Spring: when an area attends, and which ranges are refused and why. */
class OpeningHoursTest {

    private static final ZoneId SANTIAGO = ZoneId.of("America/Santiago");
    /** The weekday of each test is found from this date, so no test depends on the calendar. */
    private static final LocalDate REFERENCE = LocalDate.of(2026, 10, 18);

    // attends

    @Test
    void anAreaWithoutRangesAttendsAtAnyTime() {
        assertThat(OpeningHours.attends(List.of(), at(DayOfWeek.SUNDAY, "03:00")))
                .isTrue();
        assertThat(OpeningHours.attends(List.of(), at(DayOfWeek.WEDNESDAY, "23:59:59.999")))
                .isTrue();
    }

    @Test
    void theStartOfARangeIsIncludedAndItsEndIsNot() {
        List<HoursRange> ranges = List.of(range(DayOfWeek.MONDAY, "09:00", "13:00"));

        assertThat(attends(ranges, DayOfWeek.MONDAY, "09:00")).isTrue();
        assertThat(attends(ranges, DayOfWeek.MONDAY, "08:59:59.999")).isFalse();
        assertThat(attends(ranges, DayOfWeek.MONDAY, "12:59:59.999")).isTrue();
        assertThat(attends(ranges, DayOfWeek.MONDAY, "13:00")).isFalse();
    }

    @Test
    void aRangeThatClosesAt2359RunsUntilMidnight() {
        List<HoursRange> ranges = List.of(range(DayOfWeek.MONDAY, "18:00", "23:59"));

        assertThat(attends(ranges, DayOfWeek.MONDAY, "23:59:30")).isTrue();
        assertThat(attends(ranges, DayOfWeek.MONDAY, "23:59:59.999")).isTrue();
        assertThat(attends(ranges, DayOfWeek.TUESDAY, "00:00")).isFalse();
    }

    @Test
    void aRangeOnlyAttendsOnItsOwnWeekday() {
        List<HoursRange> ranges = List.of(range(DayOfWeek.MONDAY, "09:00", "13:00"));

        assertThat(attends(ranges, DayOfWeek.MONDAY, "10:00")).isTrue();
        assertThat(attends(ranges, DayOfWeek.TUESDAY, "10:00")).isFalse();
        assertThat(attends(ranges, DayOfWeek.SUNDAY, "10:00")).isFalse();
    }

    @Test
    void weekdaysAreIsoSoSundayIsSeven() {
        List<HoursRange> ranges = List.of(range(DayOfWeek.SUNDAY, "10:00", "11:00"));

        assertThat(attends(ranges, DayOfWeek.SUNDAY, "10:30")).isTrue();
        assertThat(attends(ranges, DayOfWeek.MONDAY, "10:30")).isFalse();
    }

    @Test
    void anAreaAttendsInsideAnyOfTheRangesOfADay() {
        List<HoursRange> ranges = List.of(
                range(DayOfWeek.MONDAY, "09:00", "13:00"),
                range(DayOfWeek.MONDAY, "15:00", "19:00"),
                range(DayOfWeek.TUESDAY, "09:00", "13:00"));

        assertThat(attends(ranges, DayOfWeek.MONDAY, "10:00")).isTrue();
        assertThat(attends(ranges, DayOfWeek.MONDAY, "14:00")).isFalse();
        assertThat(attends(ranges, DayOfWeek.MONDAY, "15:00")).isTrue();
        assertThat(attends(ranges, DayOfWeek.MONDAY, "19:00")).isFalse();
        assertThat(attends(ranges, DayOfWeek.TUESDAY, "14:00")).isFalse();
    }

    // validate

    @Test
    void noRangesAreValid() {
        assertThat(OpeningHours.validate(List.of())).isEmpty();
    }

    @Test
    void theRangesComeBackSortedByWeekdayThenOpening() {
        List<HoursRange> given = List.of(
                range(DayOfWeek.WEDNESDAY, "09:00", "10:00"),
                range(DayOfWeek.MONDAY, "15:00", "19:00"),
                range(DayOfWeek.MONDAY, "09:00", "13:00"),
                range(DayOfWeek.WEDNESDAY, "08:00", "08:30"));

        assertThat(OpeningHours.validate(given))
                .containsExactly(
                        range(DayOfWeek.MONDAY, "09:00", "13:00"),
                        range(DayOfWeek.MONDAY, "15:00", "19:00"),
                        range(DayOfWeek.WEDNESDAY, "08:00", "08:30"),
                        range(DayOfWeek.WEDNESDAY, "09:00", "10:00"));
    }

    @Test
    void rangesOfOneDayMayTouchButNotCross() {
        assertThat(OpeningHours.validate(
                        List.of(range(DayOfWeek.MONDAY, "09:00", "13:00"), range(DayOfWeek.MONDAY, "13:00", "15:00"))))
                .hasSize(2);
        assertThat(OpeningHours.validate(
                        List.of(range(DayOfWeek.MONDAY, "09:00", "13:00"), range(DayOfWeek.TUESDAY, "09:00", "13:00"))))
                .hasSize(2);
    }

    @Test
    void aRangeThatEndsAtTheLastMinuteOfTheDayIsValid() {
        assertThat(OpeningHours.validate(List.of(range(DayOfWeek.FRIDAY, "00:00", "23:59:59"))))
                .hasSize(1);
    }

    @Test
    void anIncompleteRangeIsRefused() {
        assertRefused(
                List.of(new HoursRange(1, null, LocalTime.of(13, 0))), "Completa la hora de inicio y de término.");
        assertRefused(List.of(new HoursRange(1, LocalTime.of(9, 0), null)), "Completa la hora de inicio y de término.");
        assertRefused(Arrays.asList((HoursRange) null), "Completa la hora de inicio y de término.");
    }

    @Test
    void aWeekdayOutsideOneToSevenIsRefused() {
        assertRefused(
                List.of(new HoursRange(0, LocalTime.of(9, 0), LocalTime.of(13, 0))), "Elige un día de la semana.");
        assertRefused(
                List.of(new HoursRange(8, LocalTime.of(9, 0), LocalTime.of(13, 0))), "Elige un día de la semana.");
    }

    @Test
    void aRangeMustCloseAfterItOpens() {
        String message = "La hora de término debe ser posterior a la de inicio.";

        assertRefused(List.of(range(DayOfWeek.MONDAY, "13:00", "09:00")), message);
        assertRefused(List.of(range(DayOfWeek.MONDAY, "09:00", "09:00")), message);
    }

    @Test
    void rangesOfOneDayMayNotOverlapWhateverTheirOrder() {
        String message = "Los tramos de un mismo día no pueden cruzarse.";

        assertRefused(
                List.of(range(DayOfWeek.MONDAY, "09:00", "13:00"), range(DayOfWeek.MONDAY, "12:00", "15:00")), message);
        assertRefused(
                List.of(range(DayOfWeek.MONDAY, "12:00", "15:00"), range(DayOfWeek.MONDAY, "09:00", "13:00")), message);
    }

    @Test
    void aDayHasAtMostSixRanges() {
        List<HoursRange> six = List.of(
                range(DayOfWeek.MONDAY, "00:00", "01:00"),
                range(DayOfWeek.MONDAY, "01:00", "02:00"),
                range(DayOfWeek.MONDAY, "02:00", "03:00"),
                range(DayOfWeek.MONDAY, "03:00", "04:00"),
                range(DayOfWeek.MONDAY, "04:00", "05:00"),
                range(DayOfWeek.MONDAY, "05:00", "06:00"));
        assertThat(OpeningHours.validate(six)).hasSize(6);

        List<HoursRange> seven = new ArrayList<>(six);
        seven.add(range(DayOfWeek.MONDAY, "06:00", "07:00"));
        assertRefused(seven, "Usa como máximo 6 tramos por día.");
    }

    private static void assertRefused(List<HoursRange> ranges, String message) {
        InvalidScheduleException error =
                catchThrowableOfType(() -> OpeningHours.validate(ranges), InvalidScheduleException.class);
        assertThat(error).as("refused: %s", message).isNotNull();
        assertThat(error.errors()).containsExactly(entry("ranges", message));
    }

    private static boolean attends(List<HoursRange> ranges, DayOfWeek day, String time) {
        return OpeningHours.attends(ranges, at(day, time));
    }

    private static ZonedDateTime at(DayOfWeek day, String time) {
        LocalDate date = REFERENCE.with(TemporalAdjusters.nextOrSame(day));
        return ZonedDateTime.of(date, LocalTime.parse(time), SANTIAGO);
    }

    private static HoursRange range(DayOfWeek day, String opens, String closes) {
        return new HoursRange(day.getValue(), LocalTime.parse(opens), LocalTime.parse(closes));
    }
}
