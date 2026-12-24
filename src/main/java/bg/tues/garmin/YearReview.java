package bg.tues.garmin;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * The story of one calendar year. It counts the same activities as the dashboard, but no boats with a motor.
 *
 * @param year the year of the story, or null when there is nothing to tell
 * @param before the year before, or null when it has no activities
 * @param monthSeconds twelve values, January first
 * @param favouriteDay the weekday with the most activities
 */
public record YearReview(List<Integer> years, Integer year, Totals totals, Totals before, List<Double> monthSeconds,
        List<TypeShare> types, DayOfWeek favouriteDay, Streak streak, List<Best> bests, Snow snow, Bike bike) {

    public record Totals(int activities, int days, double seconds, double meters, double ascentMeters) {
    }

    public record TypeShare(String type, int activities, double seconds) {
    }

    /** Days in a row with an activity. */
    public record Streak(int days, LocalDate from, LocalDate to) {
    }

    public record Best(String title, Dashboard.Unit unit, double value, String activityId, String name, String type,
            LocalDate day) {
    }

    public record Snow(int days, int runs, double descentMeters, double climbedMeters) {
    }

    public record Bike(int rides, double meters, double ascentMeters) {
    }

    /** @param wanted the year to show, or null for the newest one */
    static YearReview of(List<Activity> all, Integer wanted) {
        Set<String> countedIds = DayRules.counted(all);
        List<Activity> counted = all.stream()
                .filter(activity -> countedIds.contains(activity.id()) && !activity.type().startsWith("boating"))
                .toList();
        List<Integer> years = counted.stream().map(activity -> activity.day().getYear()).distinct()
                .sorted(Comparator.reverseOrder()).toList();
        if (years.isEmpty()) {
            return new YearReview(years, null, null, null, List.of(), List.of(), null, null, List.of(), null, null);
        }
        int year = wanted != null && years.contains(wanted) ? wanted : years.getFirst();
        List<Activity> chosen = in(counted, year);
        List<Activity> before = in(counted, year - 1);
        return new YearReview(years, year, totals(chosen), before.isEmpty() ? null : totals(before),
                IntStream.rangeClosed(1, 12)
                        .mapToObj(month -> sum(chosen.stream().filter(activity -> activity.day().getMonthValue() == month)
                                .toList(), Activity::durationSeconds))
                        .toList(),
                types(chosen), favouriteDay(chosen), streak(chosen), bests(chosen), snow(chosen), bike(chosen));
    }

    private static List<Activity> in(List<Activity> activities, int year) {
        return activities.stream().filter(activity -> activity.day().getYear() == year).toList();
    }

    private static Totals totals(List<Activity> activities) {
        return new Totals(activities.size(), days(activities), sum(activities, Activity::durationSeconds),
                sum(activities, Activity::ownDistanceMeters), sum(activities, Activity::ownAscentMeters));
    }

    private static int days(List<Activity> activities) {
        return (int) activities.stream().map(Activity::day).distinct().count();
    }

    private static double sum(List<Activity> activities, Function<Activity, Double> value) {
        return activities.stream().map(value).filter(Objects::nonNull).mapToDouble(Double::doubleValue).sum();
    }

    /** The three types with the most time. */
    private static List<TypeShare> types(List<Activity> activities) {
        return activities.stream().collect(Collectors.groupingBy(Activity::type)).entrySet().stream()
                .map(entry -> new TypeShare(entry.getKey(), entry.getValue().size(),
                        sum(entry.getValue(), Activity::durationSeconds)))
                .sorted(Comparator.comparingDouble(TypeShare::seconds).reversed().thenComparing(TypeShare::type))
                .limit(3)
                .toList();
    }

    private static DayOfWeek favouriteDay(List<Activity> activities) {
        return activities.stream()
                .collect(Collectors.groupingBy(activity -> activity.day().getDayOfWeek(), Collectors.counting()))
                .entrySet().stream()
                .max(java.util.Map.Entry.<DayOfWeek, Long>comparingByValue()
                        .thenComparing(java.util.Map.Entry.comparingByKey()))
                .orElseThrow().getKey();
    }

    private static Streak streak(List<Activity> activities) {
        List<LocalDate> days = activities.stream().map(Activity::day).distinct().sorted().toList();
        var best = new Streak(0, null, null);
        LocalDate from = days.getFirst();
        for (int i = 0; i < days.size(); i++) {
            if (i > 0 && !days.get(i - 1).plusDays(1).equals(days.get(i))) {
                from = days.get(i);
            }
            int length = (int) (days.get(i).toEpochDay() - from.toEpochDay()) + 1;
            if (length > best.days()) {
                best = new Streak(length, from, days.get(i));
            }
        }
        return best;
    }

    private static List<Best> bests(List<Activity> activities) {
        var bests = new ArrayList<Best>();
        best("Longest time", Dashboard.Unit.TIME, Activity::durationSeconds, activity -> true, activities)
                .ifPresent(bests::add);
        best("Longest distance", Dashboard.Unit.DISTANCE, Activity::ownDistanceMeters, activity -> true, activities)
                .ifPresent(bests::add);
        best("Biggest climb", Dashboard.Unit.METERS, Activity::ownAscentMeters, activity -> true, activities)
                .ifPresent(bests::add);
        // Only skiing and cycling, because other top speeds are often wrong or come from a vehicle.
        best("Top speed", Dashboard.Unit.SPEED, activity -> activity.details().maxSpeed(),
                activity -> activity.category() != Category.OTHER, activities).ifPresent(bests::add);
        return bests;
    }

    private static Optional<Best> best(String title, Dashboard.Unit unit, Function<Activity, Double> value,
            Predicate<Activity> which, List<Activity> activities) {
        return activities.stream()
                .filter(which)
                .filter(activity -> value.apply(activity) != null && value.apply(activity) > 0)
                .max(Comparator.comparingDouble(value::apply))
                .map(activity -> new Best(title, unit, value.apply(activity), activity.id(), activity.displayName(),
                        activity.type(), activity.day()));
    }

    /** Null without a ski day. */
    private static Snow snow(List<Activity> activities) {
        List<Activity> ski = activities.stream().filter(Sport.SKIING::includes).toList();
        return ski.isEmpty() ? null : new Snow(days(ski),
                ski.stream().flatMap(activity -> activity.runs().stream()).mapToInt(Activity.Split::count).sum(),
                sum(ski, Activity::ownDescentMeters), sum(ski, Activity::ownAscentMeters));
    }

    /** Null without a ride. */
    private static Bike bike(List<Activity> activities) {
        List<Activity> rides = activities.stream().filter(Sport.CYCLING::includes).toList();
        return rides.isEmpty() ? null : new Bike(rides.size(), sum(rides, Activity::distanceMeters),
                sum(rides, Activity::elevationGainMeters));
    }
}
