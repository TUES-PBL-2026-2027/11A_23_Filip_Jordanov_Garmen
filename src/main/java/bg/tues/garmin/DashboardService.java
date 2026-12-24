package bg.tues.garmin;

import bg.tues.garmin.Activity.Split;
import bg.tues.garmin.Dashboard.Alpine;
import bg.tues.garmin.Dashboard.Backcountry;
import bg.tues.garmin.Dashboard.SeasonChoice;
import bg.tues.garmin.Dashboard.TypeTime;
import bg.tues.garmin.Dashboard.Week;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Calculates the ski totals and chart numbers, and filters the activity table. */
@Service
public class DashboardService {

    private static final int SHOWN_TYPES = 8;

    private final ActivityRepository repository;

    public DashboardService(ActivityRepository repository) {
        this.repository = repository;
    }

    /** @param season the first year of a season, or null for all seasons */
    public Dashboard dashboard(Integer season) {
        List<Activity> all = repository.findAll();
        List<Activity> chosen = inSeason(all, season);
        List<Activity> alpine = inCategory(chosen, Category.ALPINE);
        List<Activity> backcountry = inCategory(chosen, Category.BACKCOUNTRY);
        return new Dashboard(
                seasons(all),
                days(chosen.stream().filter(activity -> activity.category().isSkiing()).toList()),
                new Alpine(days(alpine), runs(alpine), sum(alpine, Activity::ownDistanceMeters)),
                new Backcountry(days(backcountry), sum(backcountry, Activity::ownAscentMeters),
                        sum(backcountry, Activity::ownDistanceMeters)),
                weeks(chosen),
                timePerType(chosen));
    }

    public List<ActivityRow> activities(Integer season, Set<Category> categories, String search,
            ActivityRow.Sort sort, boolean descending) {
        String text = search.strip().toLowerCase();
        return inSeason(repository.findAll(), season).stream()
                .filter(activity -> categories.isEmpty() || categories.contains(activity.category()))
                .filter(activity -> matches(activity, text))
                .map(ActivityRow::of)
                .sorted(sort.comparator(descending))
                .toList();
    }

    public Optional<Activity> activity(String id) {
        return repository.findAll().stream().filter(activity -> activity.id().equals(id)).findFirst();
    }

    private static boolean matches(Activity activity, String text) {
        String place = Objects.toString(activity.details().location(), "");
        String all = activity.name() + " " + activity.type().replace('_', ' ') + " " + place;
        return all.toLowerCase().contains(text);
    }

    private static List<Activity> inSeason(List<Activity> activities, Integer season) {
        return season == null ? activities : activities.stream()
                .filter(activity -> Season.of(activity.day()).startYear() == season)
                .toList();
    }

    private static List<Activity> inCategory(List<Activity> activities, Category category) {
        return activities.stream().filter(activity -> activity.category() == category).toList();
    }

    private static List<SeasonChoice> seasons(List<Activity> activities) {
        return activities.stream()
                .map(activity -> Season.of(activity.day()))
                .distinct()
                .sorted(Comparator.comparing(Season::startYear).reversed())
                .map(season -> new SeasonChoice(season.startYear(), season.label()))
                .toList();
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

    /** Weeks without activities are included with zeros, so the chart shows the breaks. */
    private static List<Week> weeks(List<Activity> activities) {
        Map<LocalDate, List<Activity>> byWeek = activities.stream()
                .collect(Collectors.groupingBy(activity -> monday(activity.day()), TreeMap::new, Collectors.toList()));
        List<Week> weeks = new ArrayList<>();
        if (byWeek.isEmpty()) {
            return weeks;
        }
        LocalDate last = ((TreeMap<LocalDate, List<Activity>>) byWeek).lastKey();
        for (LocalDate week = byWeek.keySet().iterator().next(); !week.isAfter(last); week = week.plusWeeks(1)) {
            List<Activity> inWeek = byWeek.getOrDefault(week, List.of());
            weeks.add(new Week(week,
                    sum(inCategory(inWeek, Category.ALPINE), Activity::ownDistanceMeters),
                    sum(inCategory(inWeek, Category.BACKCOUNTRY), Activity::ownDistanceMeters),
                    sum(inCategory(inWeek, Category.OTHER), Activity::ownDistanceMeters)));
        }
        return weeks;
    }

    private static LocalDate monday(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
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
