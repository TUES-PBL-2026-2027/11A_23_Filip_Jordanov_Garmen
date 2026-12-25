package bg.tues.garmin;

import bg.tues.garmin.Activity.Split;
import bg.tues.garmin.Dashboard.Figure;
import bg.tues.garmin.Dashboard.Group;
import bg.tues.garmin.Dashboard.PeriodDays;
import bg.tues.garmin.Dashboard.ResortDays;
import bg.tues.garmin.Dashboard.SourceCount;
import bg.tues.garmin.Dashboard.TypeTime;
import bg.tues.garmin.Dashboard.Unit;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Calculates totals, trophies and chart numbers, and filters the activity table. */
@Service
public class DashboardService {

    private static final int SHOWN_TYPES = 8;

    private final ActivityRepository repository;
    private final GearService gear;
    private final TabRepository tabs;

    public DashboardService(ActivityRepository repository, GearService gear, TabRepository tabs) {
        this.tabs = tabs;
        this.repository = repository;
        this.gear = gear;
    }

    /**
     * @param period the first year of a season, or a calendar year, or null for everything
     * @param source only activities from here, or null for all
     */
    public Dashboard dashboard(long userId, Sport sport, Integer period, Source source, Long tab) {
        return dashboard(userId, sport, period, source, tab, null);
    }

    /** @param resort only the alpine days in this resort, or null for everything */
    public Dashboard dashboard(long userId, Sport sport, Integer period, Source source, Long tab, String resort) {
        List<Activity> all = repository.findAll(userId);
        Set<String> countedIds = DayRules.counted(all);
        Predicate<Activity> inTab = inTab(userId, sport, tab);
        List<Activity> ofSport = all.stream().filter(inTab).filter(from(source)).toList();
        List<Activity> everywhere = inPeriod(ofSport, sport, period);
        Map<String, String> resorts = resorts(userId, all);
        List<Activity> chosen = everywhere.stream().filter(in(resort, resorts)).toList();
        List<Activity> counted = chosen.stream().filter(activity -> countedIds.contains(activity.id())).toList();
        return new Dashboard(
                sources(all, inTab),
                periods(ofSport, sport, countedIds),
                days(counted),
                chosen.size() - counted.size(),
                groups(sport, counted).stream()
                        // A category of backcountry tours does not need the alpine numbers.
                        .filter(group -> tab == null || sport != Sport.SKIING
                                || counted.stream().anyMatch(activity -> activity.category() == group.category()))
                        .toList(),
                Trophies.of(sport, counted),
                timePerType(counted),
                // All resorts of the period, also while one of them is chosen.
                resortDays(everywhere.stream().filter(activity -> countedIds.contains(activity.id())).toList(), resorts));
    }

    /** @param step the time per bar, or null to let the app choose */
    public Timeline timeline(long userId, Sport sport, Integer period, Timeline.Step step, Source source, Long tab) {
        return timeline(userId, sport, period, step, source, tab, null);
    }

    public Timeline timeline(long userId, Sport sport, Integer period, Timeline.Step step, Source source, Long tab,
            String resort) {
        List<Activity> all = repository.findAll(userId);
        Set<String> countedIds = DayRules.counted(all);
        List<Activity> counted = all.stream().filter(from(source))
                .filter(inTab(userId, sport, tab)).filter(activity -> countedIds.contains(activity.id()))
                .filter(in(resort, resorts(userId, all)))
                .toList();
        return Timeline.of(inPeriod(counted, sport, period), step);
    }

    public List<ActivityRow> activities(long userId, Sport sport, Integer period, Set<Category> categories, String search,
            boolean countedOnly, Source source, ActivityRow.Sort sort, boolean descending, Long tab) {
        return activities(userId, sport, period, categories, search, countedOnly, source, sort, descending, tab, null);
    }

    public List<ActivityRow> activities(long userId, Sport sport, Integer period, Set<Category> categories, String search,
            boolean countedOnly, Source source, ActivityRow.Sort sort, boolean descending, Long tab, String resort) {
        List<Activity> all = repository.findAll(userId);
        Set<String> countedIds = DayRules.counted(all);
        String text = search.strip().toLowerCase();
        return inPeriod(all.stream().filter(inTab(userId, sport, tab)).filter(from(source)).toList(), sport, period).stream()
                .filter(in(resort, resorts(userId, all)))
                .filter(activity -> categories.isEmpty() || categories.contains(activity.category()))
                .filter(activity -> !countedOnly || countedIds.contains(activity.id()))
                .filter(activity -> matches(activity, text))
                .map(activity -> ActivityRow.of(activity, countedIds.contains(activity.id())))
                .sorted(sort.comparator(descending))
                .toList();
    }

    /** @param sport the tab that the user came from. The previous and next activity are from the same tab. */
    public Optional<ActivityPage> activity(long userId, String id, Sport sport, Long tab) {
        List<Activity> all = repository.findAll(userId);
        Set<String> countedIds = DayRules.counted(all);
        return all.stream()
                .filter(activity -> activity.id().equals(id))
                .findFirst()
                .map(activity -> {
                    Predicate<Activity> inTab = inTab(userId, sport, tab);
                    List<Activity> list = all.stream()
                            .filter(other -> inTab.test(other) || other == activity)
                            .toList();
                    int place = list.indexOf(activity);
                    return new ActivityPage(ActivityRow.of(activity, countedIds.contains(id)), activity,
                            neighbor(list, place + 1), neighbor(list, place - 1), gear.questions(userId, activity),
                            resorts(userId, all).get(id));
                });
    }

    /** @param choice true or false for the user's own choice, or null to let the app decide */
    public Optional<ActivityPage> chooseDay(long userId, String id, Boolean choice) {
        return repository.saveDayChoice(userId, id, choice) ? activity(userId, id, Sport.ALL, null) : Optional.empty();
    }

    /** @param name an empty name brings back the name from Garmin */
    public Optional<ActivityPage> rename(long userId, String id, String name) {
        String clean = name == null || name.isBlank() ? null : name.strip();
        return repository.saveOwnName(userId, id, clean) ? activity(userId, id, Sport.ALL, null) : Optional.empty();
    }

    /** @param name an empty name lets the app find the resort again */
    public Optional<ActivityPage> chooseResort(long userId, String id, String name) {
        String clean = name == null || name.isBlank() ? null : name.strip();
        return repository.saveOwnResort(userId, id, clean) ? activity(userId, id, Sport.ALL, null) : Optional.empty();
    }

    /** The table values, all details, the activities before and after it, and the gear to ask about. */
    public record ActivityPage(ActivityRow summary, Activity activity, Neighbor previous, Neighbor next,
            List<GearService.Question> gear, String resort) {
    }

    public record Neighbor(String id, String name, LocalDate day) {
    }

    private static Neighbor neighbor(List<Activity> newestFirst, int place) {
        if (place < 0 || place >= newestFirst.size()) {
            return null;
        }
        Activity activity = newestFirst.get(place);
        return new Neighbor(activity.id(), activity.displayName(), activity.day());
    }

    private static boolean matches(Activity activity, String text) {
        String place = Objects.toString(activity.details().location(), "");
        String all = activity.displayName() + " " + activity.type().replace('_', ' ') + " " + place;
        return all.toLowerCase().contains(text);
    }

    /** A tab of the user's own, or else the ready tab of the sport. A tab that is gone shows nothing. */
    private Predicate<Activity> inTab(long userId, Sport sport, Long tab) {
        if (tab == null) {
            return sport::includes;
        }
        return tabs.find(userId, tab).<Predicate<Activity>>map(own -> own::includes).orElse(activity -> false);
    }

    private Map<String, String> resorts(long userId, List<Activity> all) {
        return Resorts.of(all, repository.resortChoices(userId));
    }

    private static Predicate<Activity> in(String resort, Map<String, String> resorts) {
        return activity -> resort == null || resort.isEmpty() || resort.equals(resorts.get(activity.id()));
    }

    /** The resort with the most days first. */
    private static List<ResortDays> resortDays(List<Activity> counted, Map<String, String> resorts) {
        return counted.stream()
                .filter(activity -> resorts.containsKey(activity.id()))
                .collect(Collectors.groupingBy(activity -> resorts.get(activity.id())))
                .entrySet().stream()
                .map(entry -> new ResortDays(entry.getKey(), days(entry.getValue())))
                .sorted(Comparator.comparingInt(ResortDays::days).reversed().thenComparing(ResortDays::name))
                .toList();
    }

    private static Predicate<Activity> from(Source source) {
        return activity -> source == null || activity.source() == source;
    }

    private static List<SourceCount> sources(List<Activity> all, Predicate<Activity> inTab) {
        return Arrays.stream(Source.values())
                .filter(source -> all.stream().anyMatch(from(source)))
                .map(source -> new SourceCount(source,
                        (int) all.stream().filter(from(source)).filter(inTab).count()))
                .toList();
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
