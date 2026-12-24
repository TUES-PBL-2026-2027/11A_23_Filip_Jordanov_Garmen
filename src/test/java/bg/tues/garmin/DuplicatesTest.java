package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.Duplicates.Answer;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class DuplicatesTest {

    private final Activity ride = activity("road_biking", "2026-06-10T18:00", 60, 25000.0);

    @Test
    void sameTimeAndDistanceIsTheSame() {
        check(activity("road_biking", "2026-06-10T18:00", 60, 25000.0), Answer.SAME);
        check(activity("cycling", "2026-06-10T18:04", 55, 24100.0), Answer.SAME); // a phone that started later
        check(activity("other", "2026-06-10T18:01", 60, null), Answer.SAME);
    }

    @Test
    void asksWhenOnlyAPartFits() {
        check(activity("road_biking", "2026-06-10T18:00", 60, 12000.0), Answer.MAYBE);
        check(activity("road_biking", "2026-06-10T15:00", 61, 25100.0), Answer.MAYBE); // a wrong time zone
    }

    @Test
    void differentDayDistanceOrKindIsDifferent() {
        check(activity("road_biking", "2026-06-11T18:00", 60, 25000.0), Answer.DIFFERENT);
        check(activity("road_biking", "2026-06-10T08:00", 60, 31000.0), Answer.DIFFERENT);
        check(activity("road_biking", "2026-06-10T08:00", 90, 25000.0), Answer.DIFFERENT);
        check(activity("running", "2026-06-10T08:00", 60, 25000.0), Answer.DIFFERENT);
        check(activity("road_biking", "2026-06-10T08:00", 60, null), Answer.DIFFERENT);
        check(activity("walking", "2026-06-10T18:20", 10, 700.0), Answer.DIFFERENT); // a short part of the time
    }

    @Test
    void aSureMatchWins() {
        Activity maybe = activity("road_biking", "2026-06-10T09:00", 60, 25000.0);
        Activity same = activity("road_biking", "2026-06-10T18:02", 60, 25000.0);

        assertThat(Duplicates.find(ride, List.of(maybe, same)).orElseThrow().activity()).isSameAs(same);
        assertThat(Duplicates.find(ride, List.of(maybe)).orElseThrow().answer()).isEqualTo(Answer.MAYBE);
        assertThat(Duplicates.find(ride, List.of())).isEmpty();
    }

    private void check(Activity other, Answer answer) {
        assertThat(Duplicates.compare(ride, other)).isEqualTo(answer);
        assertThat(Duplicates.compare(other, ride)).isEqualTo(answer);
    }

    private static Activity activity(String type, String start, int minutes, Double distance) {
        LocalDateTime local = LocalDateTime.parse(start);
        return new Activity(start, null, type, local.toInstant(ZoneOffset.ofHours(3)), local, minutes * 60.0, distance,
                null, null, null, null, Details.EMPTY, List.of(), null, null);
    }
}
