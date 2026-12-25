package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;

import bg.tues.garmin.Activity.Details;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ReadinessTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 1, 7);

    private static Activity activity(LocalDate day, int minutes, Double averageHeartRate, List<Double> zones) {
        LocalDateTime start = day.atTime(9, 0);
        Details details = new Details(null, null, null, null, null, null, null, null, null, null, zones, null, null);
        return new Activity(day.toString(), "Run", "running", start.toInstant(ZoneOffset.UTC), start, minutes * 60.0,
                null, null, null, averageHeartRate, 190.0, details, List.of(), null, null);
    }

    /** An hour in zone 3 on the given days before today, so a load of 180 on each. */
    private static List<Activity> everyOtherDay(int from, int until) {
        var all = new ArrayList<Activity>();
        for (int ago = from; ago > until; ago -= 2) {
            all.add(activity(TODAY.minusDays(ago), 60, null, List.of(0.0, 0.0, 3600.0, 0.0, 0.0)));
        }
        return all;
    }

    private static Readiness.State state(List<Activity> all) {
        return Readiness.of(all, TODAY).orElseThrow().state();
    }

    @Test
    void theLoadIsMinutesTimesTheZone() {
        var zones = activity(TODAY, 45, null, List.of(0.0, 1800.0, 0.0, 600.0, 0.0));
        var average = activity(TODAY, 30, 145.0, List.of());

        assertThat(Readiness.load(zones, 190)).isEqualTo(30 * 2 + 10 * 4);
        // 145 is 76% of 190, so zone 3.
        assertThat(Readiness.load(average, 190)).isEqualTo(30 * 3);
    }

    @Test
    void saysNothingBeforeSixWeeks() {
        assertThat(Readiness.of(everyOtherDay(40, 0), TODAY)).isEqualTo(Optional.empty());
        assertThat(Readiness.of(List.of(), TODAY)).isEmpty();
    }

    @Test
    void aUsualWeekIsReady() {
        var readiness = Readiness.of(everyOtherDay(120, 0), TODAY).orElseThrow();

        assertThat(readiness.state()).isEqualTo(Readiness.State.READY);
        assertThat(readiness.fitness()).isBetween(85L, 95L);
    }

    @Test
    void aMuchHarderWeekIsTired() {
        var all = new ArrayList<>(everyOtherDay(120, 7));
        for (int ago = 6; ago >= 0; ago--) {
            all.add(activity(TODAY.minusDays(ago), 90, null, List.of(0.0, 0.0, 0.0, 5400.0, 0.0)));
        }

        assertThat(state(all)).isEqualTo(Readiness.State.TIRED);
        // A tired user gets no session today.
        var training = Training.of(all, Optional.empty(), TODAY, true);
        assertThat(training.days().get(TODAY.getDayOfWeek().getValue() - 1).suggestion()).isNull();
    }

    @Test
    void afterAShortRestTheUserIsFreshAndAfterALongOneStartsGently() {
        assertThat(state(everyOtherDay(120, 4))).isEqualTo(Readiness.State.FRESH);
        assertThat(state(everyOtherDay(120, 14))).isEqualTo(Readiness.State.RESTED);
    }
}
