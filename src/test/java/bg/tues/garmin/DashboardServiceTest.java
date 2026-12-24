package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.Activity.Split;
import bg.tues.garmin.ActivityRow.Sort;
import bg.tues.garmin.Dashboard.Alpine;
import bg.tues.garmin.Dashboard.Backcountry;
import bg.tues.garmin.Dashboard.SeasonChoice;
import bg.tues.garmin.Dashboard.TypeTime;
import bg.tues.garmin.Dashboard.Week;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DashboardServiceTest {

    // Saturday 19 December 2026 has one alpine and two backcountry activities.
    private final Activity resort = activity("resort", "Borovets", "resort_skiing", "2026-12-19T11:00", 37000.0, 3600.0,
            new Split("SKI_RUN_SPLIT", 11, null, 23000.0, null, 4400.0, null),
            new Split("SKI_LIFT_SPLIT", 11, null, 14000.0, 3500.0, null, null));
    private final Activity morningTour = activity("tour-1", "Samokov", "backcountry_skiing", "2026-12-19T07:00", 2500.0, 400.0);
    private final Activity eveningTour = activity("tour-2", "Samokov", "backcountry_skiing", "2026-12-19T17:00", 1500.0, 200.0);
    private final Activity run = activity("run", "Sofia", "running", "2026-12-01T07:00", 5000.0, null);
    private final Activity oldTour = activity("old", "Vitosha", "backcountry_skiing", "2026-03-01T08:00", 9000.0, 1000.0);

    private final ActivityRepository repository = mock(ActivityRepository.class);
    private final DashboardService service = new DashboardService(repository);

    @BeforeEach
    void saveActivities() {
        when(repository.findAll()).thenReturn(List.of(eveningTour, resort, morningTour, run, oldTour));
    }

    @Test
    void countsEveryDayOnce() {
        Dashboard dashboard = service.dashboard(null);

        assertThat(dashboard.skiDays()).isEqualTo(2);
        assertThat(dashboard.alpine()).isEqualTo(new Alpine(1, 11, 23000.0));
        assertThat(dashboard.backcountry()).isEqualTo(new Backcountry(2, 1600.0, 13000.0));
    }

    @Test
    void showsOneSeason() {
        Dashboard dashboard = service.dashboard(2025);

        assertThat(dashboard.seasons())
                .containsExactly(new SeasonChoice(2026, "2026/27"), new SeasonChoice(2025, "2025/26"));
        assertThat(dashboard.skiDays()).isEqualTo(1);
        assertThat(dashboard.alpine()).isEqualTo(new Alpine(0, 0, 0));
        assertThat(dashboard.backcountry()).isEqualTo(new Backcountry(1, 1000.0, 9000.0));
    }

    @Test
    void seasonStartsInSeptember() {
        assertThat(Season.of(LocalDate.parse("2026-08-31")).label()).isEqualTo("2025/26");
        assertThat(Season.of(LocalDate.parse("2026-09-01")).label()).isEqualTo("2026/27");
        assertThat(Season.of(LocalDate.parse("2099-12-01")).label()).isEqualTo("2099/00");
    }

    @Test
    void addsDistancePerWeekAndKeepsEmptyWeeks() {
        assertThat(service.dashboard(2026).weeks()).containsExactly(
                new Week(LocalDate.parse("2026-11-30"), 0, 0, 5000.0),
                new Week(LocalDate.parse("2026-12-07"), 0, 0, 0),
                new Week(LocalDate.parse("2026-12-14"), 23000.0, 4000.0, 0));
    }

    @Test
    void addsSmallTypesTogether() {
        when(repository.findAll()).thenReturn(IntStream.rangeClosed(1, 10)
                .mapToObj(i -> activity("a" + i, "Test", "type_" + i, "2026-12-01T07:00", null, null))
                .toList());

        assertThat(service.dashboard(null).timePerType())
                .hasSize(8)
                .last().isEqualTo(new TypeTime("all_smaller_types", Category.OTHER, 3 * 3600.0));
    }

    @Test
    void worksWithoutActivities() {
        when(repository.findAll()).thenReturn(List.of());

        Dashboard dashboard = service.dashboard(null);

        assertThat(dashboard.skiDays()).isZero();
        assertThat(dashboard.weeks()).isEmpty();
        assertThat(dashboard.timePerType()).isEmpty();
    }

    @Test
    void filtersTheTable() {
        assertThat(ids(null, Set.of(Category.ALPINE), "")).containsExactly("resort");
        assertThat(ids(null, Set.of(Category.ALPINE, Category.BACKCOUNTRY), " SAMOKOV ")).containsExactly("tour-2", "tour-1");
        assertThat(ids(null, Set.of(), "backcountry ski")).containsExactly("tour-2", "tour-1", "old");
        assertThat(ids(2025, Set.of(), "")).containsExactly("old");
    }

    @Test
    void sortsTheTableWithMissingValuesLast() {
        assertThat(service.activities(null, Set.of(), "", Sort.ASCENT, false)).extracting(ActivityRow::id)
                .containsExactly("tour-2", "tour-1", "old", "resort", "run");
        assertThat(service.activities(null, Set.of(), "", Sort.ASCENT, true)).extracting(ActivityRow::id)
                .containsExactly("old", "tour-1", "tour-2", "resort", "run");
    }

    @Test
    void findsOneActivity() {
        assertThat(service.activity("resort")).contains(resort);
        assertThat(service.activity("unknown")).isEmpty();
    }

    private List<String> ids(Integer season, Set<Category> categories, String search) {
        return service.activities(season, categories, search, Sort.DATE, true).stream().map(ActivityRow::id).toList();
    }

    private static Activity activity(String id, String name, String type, String start, Double distance,
            Double ascent, Split... splits) {
        LocalDateTime startedLocal = LocalDateTime.parse(start);
        return new Activity(id, name, type, startedLocal.toInstant(ZoneOffset.ofHours(2)), startedLocal, 3600.0,
                distance, ascent, null, null, null, Details.EMPTY, List.of(splits));
    }
}
