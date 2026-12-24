package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.Activity.Split;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TrainingTest {

    /** A Thursday. */
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 7);
    private static final Goal GOAL = new Goal(500, 60, LocalDate.of(2027, 3, 31), LocalDate.of(2027, 1, 5));

    private static Activity activity(String id, String type, LocalDate day, int minutes, Split... splits) {
        LocalDateTime start = day.atTime(9, 0);
        return new Activity(id, id, type, start.toInstant(ZoneOffset.UTC), start, minutes * 60.0, 5000.0, 200.0,
                null, null, null, Details.EMPTY, List.of(splits), null, null);
    }

    private static Split climb(double meters, int minutes) {
        return new Split("ASCENT_SPLIT", 1, minutes * 60.0, null, meters, null, null);
    }

    @Test
    void estimatesTheGoalFromTheFastestRecentClimb() {
        var all = List.of(
                activity("slow", "backcountry_skiing", TODAY.minusDays(10), 120, climb(400, 100)),
                activity("fast", "backcountry_skiing", TODAY.minusDays(20), 120, climb(450, 60)),
                activity("tooShort", "backcountry_skiing", TODAY.minusDays(5), 30, climb(100, 5)),
                activity("old", "backcountry_skiing", TODAY.minusDays(200), 120, climb(600, 60)));

        var progress = Training.of(all, Optional.of(GOAL), TODAY, true).goal();

        assertThat(progress.best().activityId()).isEqualTo("fast");
        assertThat(progress.best().goalMinutes()).isCloseTo(66.7, within(0.1));
        assertThat(progress.weeksLeft()).isEqualTo(11);
        assertThat(progress.reached()).isFalse();
    }

    @Test
    void showsTheWeekAndItsRecords() {
        var all = List.of(
                activity("earlier", "running", TODAY.minusDays(30), 40),
                activity("monday", "running", TODAY.minusDays(3), 50),
                activity("park", "running", TODAY.minusDays(2), 10),
                activity("boat", "boating_v2", TODAY.minusDays(1), 90));

        var training = Training.of(all, Optional.empty(), TODAY, true);

        assertThat(training.monday()).isEqualTo(LocalDate.of(2027, 1, 4));
        assertThat(training.week().days()).isEqualTo(1);
        assertThat(training.records()).first()
                .satisfies(record -> assertThat(record.allTime()).isTrue());
        assertThat(training.plan()).isEmpty();
    }

    @Test
    void theLongestActivityTicksOffTheLongSession() {
        var all = List.of(
                activity("short", "running", TODAY.minusDays(3), 30),
                activity("long", "backcountry_skiing", TODAY.minusDays(1), 150));

        var plan = Training.of(all, Optional.of(GOAL), TODAY, true).plan();

        assertThat(plan).extracting(session -> session.done() == null ? null : session.done().id())
                .containsExactly("long", "short", null);
    }

    @Test
    void aShortActivityIsNotTheLongSession() {
        var all = List.of(activity("short", "running", TODAY.minusDays(3), 40));

        var plan = Training.of(all, Optional.of(GOAL), TODAY, true).plan();

        assertThat(plan.get(0).done()).isNull();
        assertThat(plan.get(1).done().id()).isEqualTo("short");
    }

    @Test
    void afterFourRestDaysTheRestOfTheWeekGetsThreeWorkouts() {
        var days = Training.of(List.of(), Optional.empty(), TODAY, false).days();

        assertThat(days.subList(0, 4)).allSatisfy(day -> assertThat(day.suggestion()).isNull());
        assertThat(days.subList(4, 7)).extracting(day -> day.suggestion().effort())
                .containsExactly(Training.Effort.THRESHOLD, Training.Effort.LONG, Training.Effort.HARD);
    }

    @Test
    void trainingDaysAlreadyDoneLeaveLessToSuggest() {
        var all = List.of(activity("a", "running", TODAY.minusDays(3), 40), activity("b", "running", TODAY.minusDays(1), 40));

        var days = Training.of(all, Optional.empty(), TODAY, true).days();

        assertThat(days.subList(3, 7)).extracting(day -> day.suggestion().effort())
                .containsExactly(Training.Effort.LONG, Training.Effort.REST, Training.Effort.REST, Training.Effort.REST);
    }

    @Test
    void everyFourthWeekIsLighter() {
        var third = Training.of(List.of(), Optional.of(GOAL), LocalDate.of(2027, 1, 20), true);
        var fourth = Training.of(List.of(), Optional.of(GOAL), LocalDate.of(2027, 1, 27), true);

        assertThat(third.lightWeek()).isFalse();
        assertThat(third.plan().get(0).what()).startsWith("110 minutes");
        assertThat(fourth.lightWeek()).isTrue();
        assertThat(fourth.plan().get(2).title()).isEqualTo("Time test");
    }
}
