package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.Activity.Split;
import bg.tues.garmin.ActivityRow.Sort;
import bg.tues.garmin.Dashboard.Figure;
import bg.tues.garmin.Dashboard.Group;
import bg.tues.garmin.Dashboard.PeriodDays;
import bg.tues.garmin.Dashboard.TrophyCase;
import bg.tues.garmin.Dashboard.TypeTime;
import bg.tues.garmin.Dashboard.Unit;
import bg.tues.garmin.Dashboard.Winner;
import bg.tues.garmin.Sport.Period;
import bg.tues.garmin.Timeline.Bar;
import bg.tues.garmin.Timeline.Part;
import bg.tues.garmin.Timeline.Step;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DashboardServiceTest {

    private static final long USER = 1;
    private static final LocalDate SATURDAY = LocalDate.parse("2026-12-19");

    // One alpine day with a backcountry tour in two parts on the same day.
    private final Activity resort = activity("resort", "Borovets", "resort_skiing", "2026-12-19T11:00", 37000.0, 3600.0,
            new Split("SKI_RUN_SPLIT", 11, null, 23000.0, null, 4400.0, null),
            new Split("SKI_LIFT_SPLIT", 11, null, 14000.0, 3500.0, null, null));
    private final Activity morningTour = activity("tour-1", "Samokov", "backcountry_skiing", "2026-12-19T07:00", 2500.0, 250.0);
    private final Activity eveningTour = activity("tour-2", "Samokov", "backcountry_skiing", "2026-12-19T17:00", 1500.0, 200.0);
    private final Activity park = activity("park", "Sofia", "backcountry_skiing", "2026-12-03T17:00", 1500.0, 8.0);
    private final Activity oldTour = activity("old", "Vitosha", "backcountry_skiing", "2026-03-01T08:00", 9000.0, 1000.0);
    private final Activity enduro = activity("enduro", "Trail", "enduro_mtb", "2026-08-22T09:00", 40000.0, 900.0);
    private final Activity road = activity("road", "Road", "road_biking", "2026-10-31T09:00", 60000.0, 700.0);
    private final Activity shop = activity("shop", "To the shop", "cycling", "2026-10-23T09:00", 2600.0, 40.0);
    private final Activity run = activity("run", "Sofia", "running", "2026-12-01T07:00", 5000.0, null);

    private final ActivityRepository repository = mock(ActivityRepository.class);
    private final DashboardService service = new DashboardService(repository, mock(GearService.class), mock(TabRepository.class));

    @BeforeEach
    void saveActivities() {
        save(eveningTour, resort, morningTour, park, run, road, shop, enduro, oldTour);
    }

    @Test
    void countsOnlyRealSkiDaysAndEveryDayOnce() {
        Dashboard dashboard = service.dashboard(USER, Sport.SKIING, 2026, null, null);

        assertThat(dashboard.days()).isEqualTo(1);
        assertThat(dashboard.activitiesNotCounted()).isEqualTo(1);
        assertThat(dashboard.groups()).containsExactly(
                new Group(Category.ALPINE, List.of(
                        new Figure("days", 1, Unit.COUNT),
                        new Figure("runs", 11, Unit.COUNT),
                        new Figure("skied, without lifts", 23000.0, Unit.DISTANCE))),
                new Group(Category.BACKCOUNTRY, List.of(
                        new Figure("days", 1, Unit.COUNT),
                        new Figure("climbed", 450.0, Unit.METERS),
                        new Figure("whole tours", 4000.0, Unit.DISTANCE))));
    }

    @Test
    void addsAllKindsOfCyclingTogether() {
        Dashboard dashboard = service.dashboard(USER, Sport.CYCLING, null, null, null);

        assertThat(dashboard.days()).isEqualTo(2);
        assertThat(dashboard.activitiesNotCounted()).isEqualTo(1);
        assertThat(dashboard.groups()).containsExactly(new Group(Category.CYCLING, List.of(
                new Figure("ridden", 100000.0, Unit.DISTANCE),
                new Figure("climbed", 1600.0, Unit.METERS),
                new Figure("on the bike", 7200.0, Unit.TIME))));
        assertThat(dashboard.trophies()).singleElement().satisfies(trophies -> {
            assertThat(trophies.kind()).isEqualTo("CYCLING");
            assertThat(winners(trophies, "Longest ride")).containsExactly("road", "enduro");
            assertThat(winners(trophies, "Biggest climb")).containsExactly("enduro", "road");
        });
    }

    @Test
    void boatDoesNotWinAgainstSportOnLand() {
        save(road, run, resort, activity("boat", "Sea", "boating_v2", "2026-07-01T09:00", 77000.0, null));

        List<TrophyCase> cases = service.dashboard(USER, Sport.ALL, null, null, null).trophies();

        assertThat(cases).extracting(TrophyCase::kind).containsExactly("ALL", "ALPINE", "CYCLING", "FOOT", "WATER");
        assertThat(winners(cases.getFirst(), "Longest distance on land")).containsExactly("road", "resort", "run");
        assertThat(winners(cases.getLast(), "Longest distance")).containsExactly("boat");
    }

    @Test
    void wrongSpeedOnFootDoesNotWin() {
        save(withSpeed(run, 39.7), withSpeed(road, 16.0));

        assertThat(winners(service.dashboard(USER, Sport.ALL, null, null, null).trophies().getFirst(), "Top speed on skis or a bike"))
                .containsExactly("road");
    }

    @Test
    void findsTheResortFromTheStartPointAndFiltersByIt() {
        Activity bansko = skiDay("bansko", "2026-01-10T10:00", "Razlog", 41.83, 23.48);
        Activity borovets = skiDay("borovets", "2026-01-11T10:00", "Samokov", 42.27, 23.60);
        Activity abroad = skiDay("abroad", "2026-02-01T10:00", "Aosta", 45.70, 7.00);
        save(bansko, borovets, abroad, morningTour);

        assertThat(service.dashboard(USER, Sport.SKIING, 2025, null, null).resorts())
                .extracting(Dashboard.ResortDays::name).containsExactly("Aosta", "Bansko", "Borovets");
        Dashboard one = service.dashboard(USER, Sport.SKIING, 2025, null, null, "Bansko");
        assertThat(one.days()).isEqualTo(1);
        assertThat(one.resorts()).hasSize(3);
    }

    @Test
    void usesTheUsersNameForEveryDayAtThatPlace() {
        save(skiDay("first", "2026-02-01T10:00", "Aosta", 45.70, 7.00),
                skiDay("second", "2026-02-02T10:00", "Aosta", 45.71, 7.01));
        when(repository.resortChoices(USER)).thenReturn(java.util.Map.of("first", "Pila"));

        assertThat(service.dashboard(USER, Sport.SKIING, 2025, null, null).resorts())
                .containsExactly(new Dashboard.ResortDays("Pila", 2));
    }

    private static Activity skiDay(String id, String start, String town, double latitude, double longitude) {
        var details = new Details(town, null, null, null, null, null, null, null, null, null, List.of(), latitude,
                longitude);
        LocalDateTime local = LocalDateTime.parse(start);
        return new Activity(id, town, "resort_skiing", local.toInstant(ZoneOffset.UTC), local, 3600.0, 1000.0, null,
                null, null, null, details, List.of(), null, null);
    }

    private static Activity withSpeed(Activity a, double speed) {
        var details = new Details(null, null, null, null, null, null, null, speed, null, null, List.of(), null, null);
        return new Activity(a.id(), a.name(), a.type(), a.startedAt(), a.startedLocal(), a.durationSeconds(),
                a.distanceMeters(), a.elevationGainMeters(), null, null, null, details, a.splits(), null, null);
    }

    private static List<String> winners(TrophyCase trophies, String title) {
        return trophies.trophies().stream().filter(trophy -> trophy.title().equals(title))
                .flatMap(trophy -> trophy.best().stream()).map(Winner::activityId).toList();
    }

    @Test
    void knowsCyclingTypes() {
        assertThat(List.of("cycling", "mountain_biking", "enduro_mtb", "e_bike_mountain", "gravel_cycling", "virtual_ride"))
                .allMatch(type -> Category.of(type) == Category.CYCLING);
        assertThat(List.of("motorcycling", "running", "boating_v2")).allMatch(type -> Category.of(type) == Category.OTHER);
    }

    @Test
    void shortMountainTourCountsButParkDoesNot() {
        save(activity("short", "Short tour", "backcountry_skiing", "2026-12-01T15:00", 3900.0, 290.0), park);

        assertThat(service.activity(USER, "short", Sport.ALL, null).orElseThrow().summary().counted()).isTrue();
        assertThat(service.activity(USER, "park", Sport.ALL, null).orElseThrow().summary().counted()).isFalse();
    }

    @Test
    void userChoiceWinsOverTheRule() {
        save(withChoice(park, true), withChoice(oldTour, false), withChoice(shop, true));

        assertThat(ids(Sport.SKIING, null, Set.of(), "", true)).containsExactly("park");
        assertThat(service.dashboard(USER, Sport.CYCLING, null, null, null).days()).isEqualTo(1);
    }

    @Test
    void heightDifferenceCountsWhenGarminRecordsLittleClimb() {
        var details = new Details(null, null, null, null, 1400.0, 1873.0, null, null, null, null, List.of(), null, null);
        save(new Activity("low", "Tour", "backcountry_skiing", oldTour.startedAt(), oldTour.startedLocal(), 3600.0,
                5200.0, 124.0, null, null, null, details, List.of(), null, null));

        assertThat(service.dashboard(USER, Sport.SKIING, null, null, null).days()).isEqualTo(1);
    }

    @Test
    void skiSeasonStartsInSeptemberAndCyclingUsesYears() {
        assertThat(Sport.SKIING.periodOf(LocalDate.parse("2026-08-31"))).isEqualTo(new Period(2025, "2025/26"));
        assertThat(Sport.SKIING.periodOf(LocalDate.parse("2026-09-01"))).isEqualTo(new Period(2026, "2026/27"));
        assertThat(Sport.SKIING.periodOf(LocalDate.parse("2099-12-01")).label()).isEqualTo("2099/00");
        assertThat(Sport.CYCLING.periodOf(LocalDate.parse("2026-09-01"))).isEqualTo(new Period(2026, "2026"));
        assertThat(service.dashboard(USER, Sport.SKIING, 2025, null, null).periods())
                .containsExactly(new PeriodDays(2026, "2026/27", 1), new PeriodDays(2025, "2025/26", 1));
    }

    @Test
    void showsOneBarPerRealDayWithItsActivities() {
        Timeline timeline = service.timeline(USER, Sport.SKIING, 2026, null, null, null);

        assertThat(timeline.step()).isEqualTo(Step.DAY);
        assertThat(timeline.bars()).singleElement().satisfies(bar -> {
            assertThat(bar.start()).isEqualTo(SATURDAY);
            assertThat(bar.days()).isEqualTo(1);
            assertThat(bar.parts()).containsExactly(
                    new Part(Category.ALPINE, 23000.0, 3600.0, 0, 4400.0),
                    new Part(Category.BACKCOUNTRY, 4000.0, 7200.0, 450.0, 0));
            assertThat(bar.activities()).extracting(ActivityRow::id).containsExactly("tour-1", "resort", "tour-2");
        });
    }

    @Test
    void monthsAndWeeksKeepBreaks() {
        Timeline months = service.timeline(USER, Sport.CYCLING, null, Step.MONTH, null, null);
        assertThat(months.bars()).extracting(Bar::start).containsExactly(
                LocalDate.parse("2026-08-01"), LocalDate.parse("2026-09-01"), LocalDate.parse("2026-10-01"));
        assertThat(months.bars()).extracting(Bar::days).containsExactly(1, 0, 1);

        save(run, resort);
        assertThat(service.timeline(USER, Sport.ALL, null, Step.WEEK, null, null).bars()).extracting(Bar::start).containsExactly(
                LocalDate.parse("2026-11-30"), LocalDate.parse("2026-12-07"), LocalDate.parse("2026-12-14"));
    }

    @Test
    void usesMonthsWhenThereAreManyDays() {
        when(repository.findAll(USER)).thenReturn(IntStream.rangeClosed(10, 24)
                .mapToObj(day -> activity("d" + day, "Run", "running", "2026-12-" + day + "T07:00", 5000.0, null))
                .toList());

        assertThat(service.timeline(USER, Sport.ALL, null, null, null, null).step()).isEqualTo(Step.MONTH);
    }

    @Test
    void addsSmallTypesTogether() {
        when(repository.findAll(USER)).thenReturn(IntStream.rangeClosed(1, 10)
                .mapToObj(i -> activity("a" + i, "Test", "type_" + i, "2026-12-01T07:00", null, null))
                .toList());

        assertThat(service.dashboard(USER, Sport.ALL, null, null, null).timePerType())
                .hasSize(8)
                .last().isEqualTo(new TypeTime("all_smaller_types", Category.OTHER, 3 * 3600.0));
    }

    @Test
    void worksWithoutActivities() {
        save();

        for (Sport sport : Sport.values()) {
            Dashboard dashboard = service.dashboard(USER, sport, null, null, null);
            assertThat(dashboard.days()).isZero();
            assertThat(dashboard.trophies()).isEmpty();
            assertThat(service.timeline(USER, sport, null, null, null, null).bars()).isEmpty();
        }
    }

    @Test
    void filtersTheTable() {
        assertThat(ids(Sport.SKIING, null, Set.of(Category.ALPINE), "", false)).containsExactly("resort");
        assertThat(ids(Sport.SKIING, 2026, Set.of(), "", false)).containsExactly("tour-2", "resort", "tour-1", "park");
        assertThat(ids(Sport.SKIING, 2026, Set.of(), "", true)).containsExactly("tour-2", "resort", "tour-1");
        assertThat(ids(Sport.CYCLING, null, Set.of(), "", true)).containsExactly("road", "enduro");
        assertThat(ids(Sport.ALL, null, Set.of(), " SAMOKOV ", false)).containsExactly("tour-2", "tour-1");
    }

    @Test
    void sortsTheTableWithMissingValuesLast() {
        save(eveningTour, resort, morningTour, run, oldTour);

        assertThat(sorted(false)).containsExactly("tour-2", "tour-1", "old", "resort", "run");
        assertThat(sorted(true)).containsExactly("old", "tour-1", "tour-2", "resort", "run");
    }

    @Test
    void findsOneActivity() {
        assertThat(service.activity(USER, "park", Sport.ALL, null)).hasValueSatisfying(page -> {
            assertThat(page.activity()).isEqualTo(park);
            assertThat(page.summary().counted()).isFalse();
        });
        assertThat(service.activity(USER, "unknown", Sport.ALL, null)).isEmpty();
        assertThat(service.chooseDay(USER, "unknown", true)).isEmpty();
    }

    @Test
    void findsPreviousAndNextInTheSameTab() {
        var page = service.activity(USER, "tour-1", Sport.SKIING, null).orElseThrow();
        assertThat(page.previous().id()).isEqualTo("park");
        assertThat(page.next().id()).isEqualTo("resort");

        save(eveningTour, run, oldTour);
        assertThat(service.activity(USER, "tour-2", Sport.SKIING, null).orElseThrow().next()).isNull();
        assertThat(service.activity(USER, "tour-2", Sport.SKIING, null).orElseThrow().previous().id()).isEqualTo("old");
        assertThat(service.activity(USER, "tour-2", Sport.ALL, null).orElseThrow().previous().id()).isEqualTo("run");
    }

    private void save(Activity... activities) {
        when(repository.findAll(USER)).thenReturn(List.of(activities));
    }

    private List<String> sorted(boolean descending) {
        return service.activities(USER, Sport.ALL, null, Set.of(), "", false, null, Sort.ASCENT, descending, null).stream()
                .map(ActivityRow::id).toList();
    }

    private List<String> ids(Sport sport, Integer period, Set<Category> categories, String search, boolean countedOnly) {
        return service.activities(USER, sport, period, categories, search, countedOnly, null, Sort.DATE, true, null).stream()
                .map(ActivityRow::id).toList();
    }

    @Test
    void showsOnlyTheChosenSource() {
        Activity watch = activity("watch", "Tour", "backcountry_skiing", "2026-12-01T09:00:00", 5000.0, 500.0);
        Activity ride = activity("ride", "Ride", "cycling", "2026-12-02T09:00:00", 20000.0, 500.0);
        Activity other = activity("file", "Tour", "backcountry_skiing", "2026-12-05T09:00:00", 6000.0, 600.0);
        Activity file = new Activity(other.id(), other.name(), other.type(), other.startedAt(), other.startedLocal(),
                other.durationSeconds(), other.distanceMeters(), other.elevationGainMeters(), null, null, null,
                Details.EMPTY, List.of(), null, null, Source.FILE);
        save(file, ride, watch);

        Dashboard all = service.dashboard(USER, Sport.SKIING, null, null, null);
        assertThat(all.sources()).containsExactly(
                new Dashboard.SourceCount(Source.GARMIN, 1), new Dashboard.SourceCount(Source.FILE, 1));
        assertThat(all.days()).isEqualTo(2);
        Dashboard files = service.dashboard(USER, Sport.SKIING, null, Source.FILE, null);
        assertThat(files.days()).isEqualTo(1);
        assertThat(files.sources()).isEqualTo(all.sources());
        assertThat(service.timeline(USER, Sport.SKIING, null, Step.DAY, Source.GARMIN, null).bars()).hasSize(1);
        assertThat(service.activities(USER, Sport.ALL, null, Set.of(), "", false, Source.FILE, Sort.DATE, true, null))
                .extracting(ActivityRow::id).containsExactly("file");
    }

    private static Activity activity(String id, String name, String type, String start, Double distance,
            Double ascent, Split... splits) {
        LocalDateTime startedLocal = LocalDateTime.parse(start);
        return new Activity(id, name, type, startedLocal.toInstant(ZoneOffset.ofHours(2)), startedLocal, 3600.0,
                distance, ascent, null, null, null, Details.EMPTY, List.of(splits), null, null);
    }

    private static Activity withChoice(Activity a, boolean choice) {
        return new Activity(a.id(), a.name(), a.type(), a.startedAt(), a.startedLocal(), a.durationSeconds(),
                a.distanceMeters(), a.elevationGainMeters(), a.calories(), a.averageHeartRate(), a.maxHeartRate(),
                a.details(), a.splits(), choice, a.ownName());
    }
}
