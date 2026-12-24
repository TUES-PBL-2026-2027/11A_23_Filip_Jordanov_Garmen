package bg.tues.garmin;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Finds out if two activities are the same one, recorded or copied twice. */
final class Duplicates {

    /** A watch and a phone never start and stop in the same second, but they share most of the time. */
    private static final double SHARED_TIME = 0.5;
    /** Two devices never measure exactly the same. */
    private static final double DIFFERENCE = 0.1;
    private static final double SMALL_METERS = 300;
    private static final double SMALL_SECONDS = 120;

    private Duplicates() {
    }

    /** MAYBE means that only the user can know. */
    enum Answer { SAME, MAYBE, DIFFERENT }

    /** @param activity the activity that the user already has */
    record Match(Answer answer, Activity activity) {
    }

    /** Finds the best match in the list. A sure one wins. */
    static Optional<Match> find(Activity activity, List<Activity> others) {
        Match maybe = null;
        for (Activity other : others) {
            Answer answer = compare(activity, other);
            if (answer == Answer.SAME) {
                return Optional.of(new Match(answer, other));
            }
            if (answer == Answer.MAYBE && maybe == null) {
                maybe = new Match(answer, other);
            }
        }
        return Optional.ofNullable(maybe);
    }

    static Answer compare(Activity a, Activity b) {
        boolean knowsDistance = a.distanceMeters() != null && b.distanceMeters() != null;
        boolean sameDistance = knowsDistance && isClose(a.distanceMeters(), b.distanceMeters(), SMALL_METERS);
        if (sharesTime(a, b)) {
            return sameDistance || !knowsDistance ? Answer.SAME : Answer.MAYBE;
        }
        // Some apps write a wrong clock time or time zone. But two equal rides to school are also possible.
        return a.day().equals(b.day()) && sameDistance && Trophies.kindOf(a) == Trophies.kindOf(b)
                && isClose(a.durationSeconds(), b.durationSeconds(), SMALL_SECONDS)
                ? Answer.MAYBE : Answer.DIFFERENT;
    }

    private static boolean sharesTime(Activity a, Activity b) {
        Instant start = a.startedAt().isAfter(b.startedAt()) ? a.startedAt() : b.startedAt();
        Instant end = end(a).isBefore(end(b)) ? end(a) : end(b);
        double shared = Duration.between(start, end).toMillis() / 1000.0;
        return shared > SHARED_TIME * Math.max(seconds(a), seconds(b));
    }

    private static Instant end(Activity activity) {
        return activity.startedAt().plusMillis(Math.round(seconds(activity) * 1000));
    }

    /** The time with breaks, because the clock does not stop. */
    private static double seconds(Activity activity) {
        Double elapsed = activity.details().elapsedSeconds();
        return Math.max(1, Math.max(activity.durationSeconds(), elapsed == null ? 0 : elapsed));
    }

    private static boolean isClose(double a, double b, double small) {
        return Math.abs(a - b) <= Math.max(small, DIFFERENCE * Math.max(a, b));
    }
}
