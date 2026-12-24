package bg.tues.garmin;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The main chart: what happened, and when. Every bar also has its activities. */
public record Timeline(Step step, List<Bar> bars) {

    /** With more days than this, one bar per month is easier to read. */
    private static final int MOST_DAY_BARS = 14;

    /** The time that one bar covers. */
    public enum Step {
        DAY, WEEK, MONTH;

        LocalDate startOf(LocalDate day) {
            return switch (this) {
                case DAY -> day;
                case WEEK -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                case MONTH -> day.withDayOfMonth(1);
            };
        }

        LocalDate next(LocalDate start) {
            return switch (this) {
                case DAY -> start.plusDays(1);
                case WEEK -> start.plusWeeks(1);
                case MONTH -> start.plusMonths(1);
            };
        }
    }

    /** @param days the number of different days with an activity */
    public record Bar(LocalDate start, int days, List<Part> parts, List<ActivityRow> activities) {
    }

    /** The part of a bar that belongs to one category. */
    public record Part(Category category, double distanceMeters, double seconds, double climbMeters, double descentMeters) {
    }

    /** @param chosen the time per bar, or null to choose it from the number of days */
    public static Timeline of(List<Activity> activities, Step chosen) {
        Step step = chosen != null ? chosen : days(activities) > MOST_DAY_BARS ? Step.MONTH : Step.DAY;
        TreeMap<LocalDate, List<Activity>> groups = activities.stream()
                .collect(Collectors.groupingBy(activity -> step.startOf(activity.day()), TreeMap::new, Collectors.toList()));
        if (step != Step.DAY && !groups.isEmpty()) {
            addBreaks(groups, step);
        }
        List<Bar> bars = new ArrayList<>();
        groups.forEach((start, members) -> bars.add(toBar(start, members)));
        return new Timeline(step, bars);
    }

    /** Weeks and months without activities stay in the chart as empty places. */
    private static void addBreaks(TreeMap<LocalDate, List<Activity>> groups, Step step) {
        LocalDate last = groups.lastKey();
        for (LocalDate start = groups.firstKey(); start.isBefore(last); start = step.next(start)) {
            groups.putIfAbsent(start, List.of());
        }
    }

    private static Bar toBar(LocalDate start, List<Activity> members) {
        List<Part> parts = Arrays.stream(Category.values())
                .map(category -> members.stream().filter(activity -> activity.category() == category).toList())
                .filter(ofCategory -> !ofCategory.isEmpty())
                .map(Timeline::toPart)
                .toList();
        List<ActivityRow> rows = members.stream()
                .sorted(Comparator.comparing(Activity::startedLocal))
                .map(activity -> ActivityRow.of(activity, true))
                .toList();
        return new Bar(start, days(members), parts, rows);
    }

    private static Part toPart(List<Activity> members) {
        return new Part(members.getFirst().category(),
                sum(members, Activity::ownDistanceMeters),
                sum(members, Activity::durationSeconds),
                sum(members, Activity::ownAscentMeters),
                sum(members, Timeline::descent));
    }

    /** Skied down on the runs of an alpine day. For all others, Garmin's total. */
    private static Double descent(Activity activity) {
        return activity.category() == Category.ALPINE
                ? activity.verticalMeters()
                : activity.details().elevationLossMeters();
    }

    private static int days(List<Activity> activities) {
        return (int) activities.stream().map(Activity::day).distinct().count();
    }

    private static double sum(List<Activity> members, Function<Activity, Double> value) {
        return members.stream().map(value).filter(Objects::nonNull).mapToDouble(Double::doubleValue).sum();
    }
}
