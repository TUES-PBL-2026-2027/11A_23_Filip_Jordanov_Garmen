package bg.tues.garmin;

import bg.tues.garmin.Activity.Split;
import bg.tues.garmin.Dashboard.Figure;
import bg.tues.garmin.Dashboard.Group;
import bg.tues.garmin.Dashboard.PeriodDays;
import bg.tues.garmin.Dashboard.Trophy;
import bg.tues.garmin.Dashboard.TypeTime;
import bg.tues.garmin.Dashboard.Unit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/** Calculates totals, trophies and chart numbers, and filters the activity table. */
@Service
public class DashboardService {

    private static final int SHOWN_TYPES = 8;

    private final ActivityRepository repository;

    public DashboardService(ActivityRepository repository) {
        this.repository = repository;
    }

    /** @param period the first year of a season, or a calendar year, or null for everything */
    public Dashboard dashboard(Sport sport, Integer period) {
        List<Activity> all = repository.findAll();
        Set<String> countedIds = DayRules.counted(all);
        List<Activity> ofSport = all.stream().filter(sport::includes).toList();
        List<Activity> chosen = inPeriod(ofSport, sport, period);
        List<Activity> counted = chosen.stream().filter(activity -> countedIds.contains(activity.id())).toList();
        return new Dashboard(
                periods(ofSport, sport, countedIds),
                days(counted),
                chosen.size() - counted.size(),
                groups(sport, counted),
                trophies(sport, counted),
                timePerType(counted));
    }

    /** @param step the time per bar, or null to let the app choose */
    public Timeline timeline(Sport sport, Integer period, Timeline.Step step) {
        List<Activity> all = repository.findAll();
        Set<String> countedIds = DayRules.counted(all);
        List<Activity> counted = all.stream()
                .filter(activity -> sport.includes(activity) && countedIds.contains(activity.id()))
                .toList();
        return Timeline.of(inPeriod(counted, sport, period), step);
    }

    public List<ActivityRow> activities(Sport sport, Integer period, Set<Category> categories, String search,
            boolean countedOnly, ActivityRow.Sort sort, boolean descending) {
        List<Activity> all = repository.findAll();
        Set<String> countedIds = DayRules.counted(all);
        String text = search.strip().toLowerCase();
        return inPeriod(all.stream().filter(sport::includes).toList(), sport, period).stream()
                .filter(activity -> categories.isEmpty() || categories.contains(activity.category()))
                .filter(activity -> !countedOnly || countedIds.contains(activity.id()))
                .filter(activity -> matches(activity, text))
                .map(activity -> ActivityRow.of(activity, countedIds.contains(activity.id())))
                .sorted(sort.comparator(descending))
                .toList();
    }

    public Optional<ActivityPage> activity(String id) {
        List<Activity> all = repository.findAll();
        Set<String> countedIds = DayRules.counted(all);
        return all.stream()
                .filter(activity -> activity.id().equals(id))
                .findFirst()
                .map(activity -> new ActivityPage(ActivityRow.of(activity, countedIds.contains(id)), activity));
    }

    /** @param choice true or false for the user's own choice, or null to let the app decide */
    public Optional<ActivityPage> chooseDay(String id, Boolean choice) {
        return repository.saveDayChoice(id, choice) ? activity(id) : Optional.empty();
    }

    /** The table values together with all details. */
    public record ActivityPage(ActivityRow summary, Activity activity) {
    }

    private static boolean matches(Activity activity, String text) {
        String place = Objects.toString(activity.details().location(), "");
        String all = activity.name() + " " + activity.type().replace('_', ' ') + " " + place;
        return all.toLowerCase().contains(text);
    }

    private static List<Activity> inPeriod(List<Activity> activities, Sport sport, Integer period) {
        return period == null ? activities : activities.stream()
                .filter(activity -> sport.periodOf(activity.day()).startYear() == period)
                .toList();
    }

    private static List<Activity> inCategory(List<Activity> activities, Category category) {
        return activities.stream().filter(activity -> activity.category() == category).toList();
    }

    /** Newest first. */
    private static List<PeriodDays> periods(List<Activity> activities, Sport sport, Set<String> countedIds) {
        return activities.stream()
                .collect(Collectors.groupingBy(activity -> sport.periodOf(activity.day())))
                .entrySet().stream()
                .map(entry -> new PeriodDays(entry.getKey().startYear(), entry.getKey().label(),
                        days(entry.getValue().stream().filter(activity -> countedIds.contains(activity.id())).toList())))
                .sorted(Comparator.comparing(PeriodDays::startYear).reversed())
                .toList();
    }

    private static List<Group> groups(Sport sport, List<Activity> counted) {
        return switch (sport) {
            case SKIING -> {
                List<Activity> alpine = inCategory(counted, Category.ALPINE);
                List<Activity> tours = inCategory(counted, Category.BACKCOUNTRY);
                yield List.of(
                        new Group(Category.ALPINE, List.of(
                                new Figure("days", days(alpine), Unit.COUNT),
                                new Figure("runs", runs(alpine), Unit.COUNT),
                                new Figure("skied, without lifts", sum(alpine, Activity::ownDistanceMeters), Unit.DISTANCE))),
                        new Group(Category.BACKCOUNTRY, List.of(
                                new Figure("days", days(tours), Unit.COUNT),
                                new Figure("climbed", sum(tours, Activity::ownAscentMeters), Unit.METERS),
                                new Figure("whole tours", sum(tours, Activity::ownDistanceMeters), Unit.DISTANCE))));
            }
            case CYCLING -> List.of(new Group(Category.CYCLING, List.of(
                    new Figure("ridden", sum(counted, Activity::distanceMeters), Unit.DISTANCE),
                    new Figure("climbed", sum(counted, Activity::elevationGainMeters), Unit.METERS),
                    new Figure("on the bike", sum(counted, Activity::durationSeconds), Unit.TIME))));
            case ALL -> List.of(new Group(Category.OTHER, List.of(
                    new Figure("activities", counted.size(), Unit.COUNT),
                    new Figure("moved, without lifts", sum(counted, Activity::ownDistanceMeters), Unit.DISTANCE),
                    new Figure("active", sum(counted, Activity::durationSeconds), Unit.TIME))));
        };
    }

    private static List<Trophy> trophies(Sport sport, List<Activity> counted) {
        List<Activity> alpine = inCategory(counted, Category.ALPINE);
        List<Activity> tours = inCategory(counted, Category.BACKCOUNTRY);
        Function<Activity, Double> topSpeed = activity -> activity.details().maxSpeed();
        Function<Activity, Double> highestPoint = activity -> activity.details().maxElevationMeters();
        Stream<Optional<Trophy>> trophies = switch (sport) {
            case SKIING -> Stream.of(
                    best("Top speed", counted, topSpeed, Unit.SPEED),
                    best("Most runs", alpine, activity -> activity.runs().map(run -> (double) run.count()).orElse(null), Unit.COUNT),
                    best("Longest alpine day", alpine, Activity::ownDistanceMeters, Unit.DISTANCE),
                    best("Longest tour", tours, Activity::distanceMeters, Unit.DISTANCE),
                    best("Biggest climb", tours, Activity::ownAscentMeters, Unit.METERS),
                    best("Highest point", counted, highestPoint, Unit.METERS));
            case CYCLING -> Stream.of(
                    best("Top speed", counted, topSpeed, Unit.SPEED),
                    best("Longest ride", counted, Activity::distanceMeters, Unit.DISTANCE),
                    best("Most time on the bike", counted, Activity::durationSeconds, Unit.TIME),
                    best("Biggest climb", counted, Activity::elevationGainMeters, Unit.METERS),
                    best("Biggest descent", counted, activity -> activity.details().elevationLossMeters(), Unit.METERS),
                    best("Highest point", counted, highestPoint, Unit.METERS));
            case ALL -> Stream.of(
                    best("Longest distance", counted, Activity::ownDistanceMeters, Unit.DISTANCE),
                    best("Longest time", counted, Activity::durationSeconds, Unit.TIME),
                    best("Highest point", counted, highestPoint, Unit.METERS));
        };
        return trophies.flatMap(Optional::stream).toList();
    }

    private static Optional<Trophy> best(String title, List<Activity> activities, Function<Activity, Double> value, Unit unit) {
        return activities.stream()
                .filter(activity -> value.apply(activity) != null && value.apply(activity) > 0)
                .max(Comparator.comparing(value))
                .map(activity -> new Trophy(title, value.apply(activity), unit, activity.id(), activity.name(), activity.day()));
    }

    /** Two activities on the same day are one day. */
    private static int days(List<Activity> activities) {
        return (int) activities.stream().map(Activity::day).distinct().count();
    }

    private static int runs(List<Activity> activities) {
        return activities.stream().flatMap(activity -> activity.runs().stream()).mapToInt(Split::count).sum();
    }

    private static double sum(List<Activity> activities, Function<Activity, Double> value) {
        return activities.stream().map(value).filter(Objects::nonNull).mapToDouble(Double::doubleValue).sum();
    }

    /** The types with the most time. The smaller ones are added together. */
    private static List<TypeTime> timePerType(List<Activity> activities) {
        List<TypeTime> sorted = activities.stream()
                .collect(Collectors.groupingBy(Activity::type, Collectors.summingDouble(Activity::durationSeconds)))
                .entrySet().stream()
                .map(entry -> new TypeTime(entry.getKey(), Category.of(entry.getKey()), entry.getValue()))
                .sorted(Comparator.comparing(TypeTime::seconds).reversed())
                .toList();
        if (sorted.size() <= SHOWN_TYPES) {
            return sorted;
        }
        List<TypeTime> shown = new ArrayList<>(sorted.subList(0, SHOWN_TYPES - 1));
        double rest = sorted.stream().skip(SHOWN_TYPES - 1).mapToDouble(TypeTime::seconds).sum();
        shown.add(new TypeTime("all_smaller_types", Category.OTHER, rest));
        return shown;
    }
}
