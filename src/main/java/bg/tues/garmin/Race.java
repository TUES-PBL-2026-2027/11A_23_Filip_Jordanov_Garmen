package bg.tues.garmin;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Objects;
import java.util.function.ToDoubleFunction;
import java.util.stream.Stream;

/**
 * The weekly race of one group. It shows only nicknames and totals, never places, maps, names of activities, or
 * health values.
 */
public record Race(
        LocalDate monday,
        String code,
        Ranking thisWeek,
        Ranking lastWeek,
        List<Profile> profiles,
        boolean countsFiles) {

    static final int MEDALS = 3;

    /** One person, with the activities that count. */
    record Runner(String nickname, boolean me, LocalDate joined, List<Activity> activities) {
    }

    public record Ranking(List<Place> time, List<Place> climb) {
    }

    /** @param place 1 is first. Equal values share a place. 0 means nothing yet. */
    public record Place(int place, String nickname, boolean me, double value) {
    }

    /** Medals from all finished weeks, and the best week of each kind, since the person joined. */
    public record Profile(String nickname, boolean me, int gold, int silver, int bronze, double bestSeconds,
            double bestClimbMeters) {
    }

    static Race of(String code, List<Runner> runners, LocalDate today, boolean countsFiles) {
        LocalDate monday = monday(today);
        return new Race(monday, code,
                ranking(runners, monday),
                ranking(runners.stream().filter(runner -> took(runner, monday.minusWeeks(1))).toList(),
                        monday.minusWeeks(1)),
                runners.stream().map(runner -> profile(runner, runners, monday)).toList(),
                countsFiles);
    }

    /** What counts for the race: real training, not a motor, and normally only what Garmin recorded. */
    static boolean counts(Activity activity, boolean countsFiles) {
        return Training.isTraining(activity)
                && !Trophies.hasMotor(activity)
                && (countsFiles || activity.source() == Source.GARMIN);
    }

    private static LocalDate monday(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static boolean took(Runner runner, LocalDate week) {
        return !monday(runner.joined()).isAfter(week);
    }

    private static Ranking ranking(List<Runner> runners, LocalDate week) {
        return new Ranking(places(runners, runner -> seconds(runner, week)),
                places(runners, runner -> climb(runner, week)));
    }

    private static List<Place> places(List<Runner> runners, ToDoubleFunction<Runner> value) {
        double[] values = runners.stream().mapToDouble(value).toArray();
        return runners.stream()
                .map(runner -> {
                    double own = value.applyAsDouble(runner);
                    int place = own > 0 ? 1 + (int) java.util.Arrays.stream(values).filter(other -> other > own).count() : 0;
                    return new Place(place, runner.nickname(), runner.me(), own);
                })
                .sorted((first, second) -> Double.compare(second.value(), first.value()))
                .toList();
    }

    private static Profile profile(Runner runner, List<Runner> all, LocalDate monday) {
        int[] medals = new int[MEDALS];
        double bestSeconds = 0;
        double bestClimb = 0;
        for (LocalDate week = monday(runner.joined()); !week.isAfter(monday); week = week.plusWeeks(1)) {
            LocalDate thisWeek = week;
            bestSeconds = Math.max(bestSeconds, seconds(runner, week));
            bestClimb = Math.max(bestClimb, climb(runner, week));
            List<Runner> racing = all.stream().filter(other -> took(other, thisWeek)).toList();
            if (week.equals(monday) || racing.size() < 2) {
                continue; // a week in progress has no winner yet, and nobody wins alone
            }
            Ranking ranking = ranking(racing, week);
            Stream.concat(ranking.time().stream(), ranking.climb().stream())
                    .filter(place -> place.nickname().equals(runner.nickname()))
                    .filter(place -> place.place() >= 1 && place.place() <= MEDALS)
                    .forEach(place -> medals[place.place() - 1]++);
        }
        return new Profile(runner.nickname(), runner.me(), medals[0], medals[1], medals[2], bestSeconds, bestClimb);
    }

    private static double seconds(Runner runner, LocalDate week) {
        return ofWeek(runner, week).mapToDouble(Activity::durationSeconds).sum();
    }

    /** Lift rides are not climbing. */
    private static double climb(Runner runner, LocalDate week) {
        return ofWeek(runner, week).map(Activity::ownAscentMeters).filter(Objects::nonNull)
                .mapToDouble(Double::doubleValue).sum();
    }

    private static Stream<Activity> ofWeek(Runner runner, LocalDate week) {
        return runner.activities().stream()
                .filter(activity -> !activity.day().isBefore(week) && activity.day().isBefore(week.plusWeeks(1)));
    }
}
