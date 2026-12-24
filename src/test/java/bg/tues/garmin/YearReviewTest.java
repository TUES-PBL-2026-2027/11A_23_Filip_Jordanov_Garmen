package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class YearReviewTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 3, 2);

    private static Activity activity(String id, String type, LocalDate day, int minutes) {
        var start = day.atTime(10, 0);
        return new Activity(id, id, type, start.toInstant(ZoneOffset.UTC), start, minutes * 60.0, 1000.0, 100.0,
                null, null, null, Activity.Details.EMPTY, List.of(), null, null);
    }

    @Test
    void tellsTheNewestYearAndComparesItWithTheOneBefore() {
        var review = YearReview.of(List.of(activity("a", "running", MONDAY, 30), activity("b", "running",
                MONDAY.plusDays(1), 90), activity("c", "hiking", MONDAY.plusDays(7), 60),
                activity("d", "boating", MONDAY, 500), activity("old", "running", MONDAY.minusYears(1), 20)), null);

        assertThat(review.year()).isEqualTo(2026);
        assertThat(review.years()).containsExactly(2026, 2025);
        assertThat(review.totals()).isEqualTo(new YearReview.Totals(3, 3, 180 * 60, 3000, 300));
        assertThat(review.before().activities()).isEqualTo(1);
        assertThat(review.monthSeconds()).hasSize(12).element(2).isEqualTo(180 * 60.0);
        assertThat(review.types()).extracting(YearReview.TypeShare::type).containsExactly("running", "hiking");
        assertThat(review.favouriteDay()).isEqualTo(DayOfWeek.MONDAY);
        assertThat(review.streak()).isEqualTo(new YearReview.Streak(2, MONDAY, MONDAY.plusDays(1)));
        assertThat(review.bests().getFirst().activityId()).isEqualTo("b");
        assertThat(review.snow()).isNull();
        assertThat(review.bike()).isNull();
    }

    @Test
    void hasNoStoryWithoutActivities() {
        assertThat(YearReview.of(List.of(), 2026).year()).isNull();
    }
}
