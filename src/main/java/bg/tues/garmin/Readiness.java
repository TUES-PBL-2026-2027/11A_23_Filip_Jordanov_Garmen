package bg.tues.garmin;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Is the user ready to train hard? Each activity has a load from its heart rate. Fitness is the usual load
 * per day over about six weeks, and fatigue the load per day over about one week. Fatigue far above
 * fitness means that the user is tired.
 *
 * <p>The load is Edwards' method: the minutes in each heart rate zone times the number of the zone.
 * The two averages come from Banister's model of fitness and fatigue.
 *
 * @param advice what this means for today, in one or two sentences
 * @param fitness the usual load per day
 * @param fatigue the recent load per day
 */
public record Readiness(State state, String advice, long fitness, long fatigue) {

    public enum State { TIRED, READY, FRESH, RESTED }

    static final int FITNESS_DAYS = 42;
    static final int FATIGUE_DAYS = 7;
    /** For a user who hardly trains, one activity must not look like a huge jump. */
    private static final double LOWEST_FITNESS = 10;
    /** When no activity has a heart rate, this stands for the user's highest one. */
    private static final double TYPICAL_HIGHEST_HEART_RATE = 190;

    /** Empty before there are six weeks of activities, because the usual load is not known yet. */
    static Optional<Readiness> of(List<Activity> all, LocalDate today) {
        // A boat with a motor is not training, but a short activity still tires a little.
        List<Activity> counted = all.stream()
                .filter(activity -> !activity.day().isAfter(today) && !activity.type().startsWith("boating"))
                .toList();
        LocalDate first = counted.stream().map(Activity::day).min(Comparator.naturalOrder()).orElse(today);
        LocalDate start = first.plusDays(FITNESS_DAYS);
        if (start.isAfter(today)) {
            return Optional.empty();
        }
        double highest = counted.stream().map(Activity::maxHeartRate).filter(Objects::nonNull)
                .mapToDouble(Double::doubleValue).max().orElse(TYPICAL_HIGHEST_HEART_RATE);
        Map<LocalDate, Double> loads = counted.stream().collect(Collectors.groupingBy(Activity::day,
                Collectors.summingDouble(activity -> load(activity, highest))));

        // Both averages start from the first six weeks. Starting from zero would make the user look tired.
        double usual = first.datesUntil(start).mapToDouble(day -> loads.getOrDefault(day, 0.0)).sum()
                / FITNESS_DAYS;
        double fitness = usual;
        double fatigue = usual;
        for (LocalDate day = start; !day.isAfter(today); day = day.plusDays(1)) {
            double load = loads.getOrDefault(day, 0.0);
            fitness += (load - fitness) * (1 - Math.exp(-1.0 / FITNESS_DAYS));
            fatigue += (load - fatigue) * (1 - Math.exp(-1.0 / FATIGUE_DAYS));
        }

        State state = state(fatigue / Math.max(fitness, LOWEST_FITNESS));
        return Optional.of(new Readiness(state, advice(state), Math.round(fitness), Math.round(fatigue)));
    }

    private static State state(double fatigueToFitness) {
        if (fatigueToFitness > 1.3) {
            return State.TIRED;
        }
        if (fatigueToFitness >= 0.8) {
            return State.READY;
        }
        return fatigueToFitness >= 0.4 ? State.FRESH : State.RESTED;
    }

    private static String advice(State state) {
        return switch (state) {
            case TIRED -> "You did much more in the last week than you are used to. Rest today, or keep it very easy.";
            case READY -> "Your last week is about your usual. A normal training day is fine.";
            case FRESH -> "You did less than usual lately. It is a good day for a hard session.";
            case RESTED -> "You trained much less than usual lately. Start again gently.";
        };
    }

    /** The minutes in each heart rate zone times the number of the zone. */
    static double load(Activity activity, double highestHeartRate) {
        List<Double> zones = activity.details().heartRateZoneSeconds();
        if (zones.stream().anyMatch(seconds -> seconds > 0)) {
            double load = 0;
            for (int zone = 0; zone < zones.size(); zone++) {
                load += (zone + 1) * zones.get(zone) / 60;
            }
            return load;
        }
        // Without zones, the whole time counts in the zone of the average heart rate. Zone 1 is below 60% of
        // the highest one, and each next zone starts 10% higher. Without any heart rate, an alpine day counts
        // as easy, because much of it is on lifts.
        int zone = activity.averageHeartRate() != null
                ? Math.clamp((long) (activity.averageHeartRate() * 10 / highestHeartRate) - 4, 1, 5)
                : activity.category() == Category.ALPINE ? 1 : 2;
        return zone * activity.durationSeconds() / 60;
    }
}
