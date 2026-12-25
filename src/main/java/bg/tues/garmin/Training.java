package bg.tues.garmin;

import bg.tues.garmin.Activity.Split;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.IntStream;

/**
 * The training week: what was done, its records, the goal with its estimate, and the plan.
 *
 * @param readiness how ready the user is today, or null when there is too little data
 */
public record Training(
        LocalDate monday,
        List<Day> days,
        Totals week,
        Totals lastWeek,
        List<Record> records,
        Progress goal,
        List<Session> plan,
        boolean lightWeek,
        Readiness readiness) {

    /** Shorter activities do not count as training, for example a few minutes in a park. */
    static final double SHORTEST_SECONDS = 20 * 60;
    /** A shorter climb is too short to tell how fast the user climbs for 500 m. */
    static final double SHORTEST_CLIMB_METERS = 300;
    /** Older climbs do not tell the user's shape today. */
    static final int RECENT_DAYS = 90;

    /** @param suggestion what to do on a day that is still open, or null */
    public record Day(LocalDate date, List<Done> activities, Suggestion suggestion) {
    }

    public enum Effort { THRESHOLD, LONG, HARD, TEST, REST }

    /** @param what the workout in a few words */
    public record Suggestion(Effort effort, String what) {
    }

    public record Done(String id, String name, String type, Category category, double seconds, Double climbMeters) {
    }

    public record Totals(int days, double seconds, double climbMeters, double distanceMeters) {
    }

    /** The best of this week. allTime is true when no earlier activity of this kind was better. */
    public record Record(String title, Dashboard.Unit unit, double value, String activityId, String type,
            boolean allTime) {
    }

    /** One climb on skis and how long the goal height would take at its speed. */
    public record Climb(LocalDate day, String activityId, double metersPerHour, double goalMinutes) {
    }

    /**
     * @param best the fastest recent climb, or null when there is none
     * @param usual the middle speed of all climbs, or null when there is none
     */
    public record Progress(Goal target, long weeksLeft, Climb best, Double usualMinutes, boolean reached) {
    }

    /** @param done the activity that ticked this session off, or null */
    public record Session(String title, String what, Done done) {
    }

    /** @param todayOpen true when there is still time to train today */
    static Training of(List<Activity> all, Optional<Goal> goal, LocalDate today, boolean todayOpen) {
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<Activity> training = all.stream().filter(Training::isTraining).toList();
        List<Activity> week = between(training, monday, monday.plusDays(7));
        List<Day> days = IntStream.range(0, 7).mapToObj(monday::plusDays)
                .map(date -> new Day(date, week.stream().filter(activity -> activity.day().equals(date))
                        .sorted(Comparator.comparing(Activity::startedLocal))
                        .map(Training::done).toList(), null))
                .toList();
        long weekNumber = goal.map(target -> ChronoUnit.WEEKS.between(
                target.created().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), monday)).orElse(0L);
        boolean light = weekNumber % 4 == 3;
        Readiness readiness = Readiness.of(all, today).orElse(null);
        // A tired user gets no session today.
        boolean tired = readiness != null && readiness.state() == Readiness.State.TIRED;
        LocalDate firstOpen = todayOpen && !tired ? today : today.plusDays(1);
        return new Training(monday, suggest(days, firstOpen, (int) Math.max(0, weekNumber), light && goal.isPresent()),
                totals(week),
                totals(between(training, monday.minusDays(7), monday)),
                records(training, week, monday),
                goal.map(target -> progress(target, all, today)).orElse(null),
                goal.map(target -> plan(target, week, (int) Math.max(0, weekNumber), light)).orElse(List.of()),
                light && goal.isPresent(),
                readiness);
    }

    /**
     * Three training days a week: one threshold session, one long and easy, and one short and hard. Hard sessions never follow each other. The other open days are for rest.
     * A day that is done counts for one of the three.
     */
    private static List<Day> suggest(List<Day> days, LocalDate firstOpen, int weekNumber, boolean light) {
        int steps = weekNumber - weekNumber / 4;
        var threshold = new Suggestion(Effort.THRESHOLD,
                light ? "1 × 10 min, comfortably hard" : (steps < 6 ? 2 : 3) + " × 12 min, comfortably hard");
        var easy = new Suggestion(Effort.LONG,
                (light ? 60 : Math.min(180, 90 + 10 * steps)) + " min, easy enough to talk");
        var hard = light ? new Suggestion(Effort.TEST, "Time your usual climb")
                : new Suggestion(Effort.HARD, Math.min(8, 4 + steps / 2) + " × 4 min uphill, short and hard");
        var rest = new Suggestion(Effort.REST, "Rest");

        long trained = days.stream().filter(day -> !day.activities().isEmpty()).count();
        List<LocalDate> open = days.stream()
                .filter(day -> !day.date().isBefore(firstOpen) && day.activities().isEmpty())
                .map(Day::date).toList();
        // The long day goes between the two harder ones. With one day left, the long one is the most useful.
        List<Suggestion> wanted = new ArrayList<>(switch ((int) Math.max(0, 3 - trained)) {
            case 3 -> List.of(threshold, easy, hard);
            case 2 -> List.of(threshold, easy);
            case 1 -> List.of(easy);
            default -> List.<Suggestion>of();
        });
        if (open.size() < wanted.size()) {
            wanted = new ArrayList<>(open.size() == 2 ? List.of(threshold, easy) : List.of(easy));
        }
        List<Suggestion> plan = new ArrayList<>(wanted);
        while (plan.size() < open.size()) {
            plan.add(rest);
        }
        return days.stream().map(day -> {
            int place = open.indexOf(day.date());
            return place < 0 ? day : new Day(day.date(), day.activities(), plan.get(place));
        }).toList();
    }

    /** A boat with a motor is not training. */
    static boolean isTraining(Activity activity) {
        return activity.durationSeconds() >= SHORTEST_SECONDS && !activity.type().startsWith("boating");
    }

    private static List<Activity> between(List<Activity> activities, LocalDate from, LocalDate before) {
        return activities.stream()
                .filter(activity -> !activity.day().isBefore(from) && activity.day().isBefore(before))
                .toList();
    }

    private static Done done(Activity activity) {
        return new Done(activity.id(), activity.displayName(), activity.type(), activity.category(),
                activity.durationSeconds(), activity.ownAscentMeters());
    }

    private static Totals totals(List<Activity> activities) {
        return new Totals((int) activities.stream().map(Activity::day).distinct().count(),
                sum(activities, Activity::durationSeconds),
                sum(activities, Activity::ownAscentMeters),
                sum(activities, Activity::ownDistanceMeters));
    }

    private static double sum(List<Activity> activities, Function<Activity, Double> value) {
        return activities.stream().map(value).filter(Objects::nonNull).mapToDouble(Double::doubleValue).sum();
    }

    private static List<Record> records(List<Activity> training, List<Activity> week, LocalDate monday) {
        List<Activity> before = training.stream().filter(activity -> activity.day().isBefore(monday)).toList();
        var records = new ArrayList<Record>();
        record("Longest time", Dashboard.Unit.TIME, Activity::durationSeconds, week, before).ifPresent(records::add);
        record("Longest distance", Dashboard.Unit.DISTANCE, Activity::ownDistanceMeters, week, before)
                .ifPresent(records::add);
        record("Biggest climb", Dashboard.Unit.METERS, Activity::ownAscentMeters, week, before)
                .ifPresent(records::add);
        return records;
    }

    private static Optional<Record> record(String title, Dashboard.Unit unit, Function<Activity, Double> value,
            List<Activity> week, List<Activity> before) {
        return week.stream()
                .filter(activity -> value.apply(activity) != null && value.apply(activity) > 0)
                .max(Comparator.comparing(value))
                .map(best -> new Record(title, unit, value.apply(best), best.id(), best.type(),
                        before.stream().filter(other -> other.category() == best.category()
                                        && other.type().equals(best.type()))
                                .map(value).filter(Objects::nonNull)
                                .allMatch(earlier -> earlier < value.apply(best))));
    }

    private static Progress progress(Goal goal, List<Activity> all, LocalDate today) {
        List<Climb> climbs = all.stream()
                .filter(activity -> activity.category() == Category.BACKCOUNTRY)
                .flatMap(activity -> climb(goal, activity).stream())
                .toList();
        Climb best = climbs.stream()
                .filter(climb -> !climb.day().isBefore(today.minusDays(RECENT_DAYS)) && !climb.day().isAfter(today))
                .max(Comparator.comparing(Climb::metersPerHour))
                .orElse(null);
        double[] speeds = climbs.stream().mapToDouble(Climb::metersPerHour).sorted().toArray();
        Double usual = speeds.length == 0 ? null : goal.climbMeters() * 60
                / ((speeds[(speeds.length - 1) / 2] + speeds[speeds.length / 2]) / 2);
        long weeks = Math.max(0, ChronoUnit.WEEKS.between(today, goal.due()));
        boolean reached = climbs.stream().anyMatch(climb -> !climb.day().isBefore(goal.created())
                && climb.metersPerHour() >= goal.metersPerHour());
        return new Progress(goal, weeks, best, usual, reached);
    }

    /** The speed uses only the time spent climbing, without the descents and the stops at the top. */
    private static Optional<Climb> climb(Goal goal, Activity activity) {
        return activity.splits().stream()
                .filter(split -> split.type().equals("ASCENT_SPLIT"))
                .filter(split -> split.ascentMeters() != null && split.ascentMeters() >= SHORTEST_CLIMB_METERS
                        && split.durationSeconds() != null && split.durationSeconds() > 0)
                .findFirst()
                .map((Split split) -> {
                    double speed = split.ascentMeters() * 3600 / split.durationSeconds();
                    return new Climb(activity.day(), activity.id(), speed, goal.climbMeters() * 60 / speed);
                });
    }

    /**
     * Three sessions a week. They grow slowly, and every fourth week is lighter. The longest activity of the week
     * ticks off the long session, and the next training days tick off the others in their order.
     */
    private static List<Session> plan(Goal goal, List<Activity> week, int weekNumber, boolean light) {
        int steps = weekNumber - weekNumber / 4; // light weeks do not add anything
        int longMinutes = Math.min(180, 90 + 10 * steps);
        int repeats = Math.min(8, 4 + steps / 2);
        int blocks = steps < 6 ? 2 : 3;
        long pace = Math.round(goal.metersPerHour() / 10) * 10;
        if (light) {
            longMinutes = 60;
            repeats = 3;
            blocks = 1;
        }
        // A much shorter activity is not the long session.
        double enough = longMinutes * 60 * 0.75;
        Activity longest = week.stream().filter(activity -> activity.durationSeconds() >= enough)
                .max(Comparator.comparing(Activity::durationSeconds)).orElse(null);
        List<Activity> others = week.stream()
                .filter(activity -> longest == null || !activity.day().equals(longest.day()))
                .sorted(Comparator.comparing(Activity::startedLocal))
                .collect(java.util.stream.Collectors.toMap(Activity::day, Function.identity(), (first, second) -> first,
                        java.util.LinkedHashMap::new))
                .values().stream().toList();
        return List.of(
                new Session("Long and easy", longMinutes + " minutes on a tour, a run, or a ride, at a pace where "
                        + "you can talk.", longest == null ? null : done(longest)),
                new Session("Hill repeats", repeats + " times 4 minutes hard uphill. Go down easy between them.",
                        others.isEmpty() ? null : done(others.get(0))),
                new Session(light ? "Time test" : "Goal pace", light
                        ? "Climb your usual test slope as fast as you can, and compare the time."
                        : blocks + " times 12 minutes uphill at " + pace + " m per hour, then 15 minutes of leg strength.",
                        others.size() < 2 ? null : done(others.get(1))));
    }
}
