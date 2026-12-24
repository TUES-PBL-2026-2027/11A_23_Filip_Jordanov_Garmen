package bg.tues.garmin;

import bg.tues.garmin.Activity.Split;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.function.Function;

/** One line of the activity table. */
public record ActivityRow(
        String id,
        LocalDateTime startedLocal,
        String name,
        String type,
        Category category,
        Double distanceMeters,
        Double durationSeconds,
        Double ascentMeters,
        Double descentMeters,
        Integer runs,
        Double averageHeartRate,
        boolean counted,
        Source source) {

    public static ActivityRow of(Activity activity, boolean counted) {
        return new ActivityRow(
                activity.id(),
                activity.startedLocal(),
                activity.displayName(),
                activity.type(),
                activity.category(),
                activity.ownDistanceMeters(),
                activity.durationSeconds(),
                activity.ownAscentMeters(),
                activity.details().elevationLossMeters(),
                activity.runs().map(Split::count).orElse(null),
                activity.averageHeartRate(),
                counted,
                activity.source());
    }

    /** The columns that the table can be sorted by. */
    public enum Sort {
        DATE(ActivityRow::startedLocal),
        NAME(row -> row.name() == null ? null : row.name().toLowerCase()),
        TYPE(ActivityRow::type),
        SOURCE(ActivityRow::source),
        DISTANCE(ActivityRow::distanceMeters),
        TIME(ActivityRow::durationSeconds),
        ASCENT(ActivityRow::ascentMeters),
        DESCENT(ActivityRow::descentMeters),
        RUNS(ActivityRow::runs),
        HEART_RATE(ActivityRow::averageHeartRate);

        private final Function<ActivityRow, Comparable<?>> value;

        Sort(Function<ActivityRow, Comparable<?>> value) {
            this.value = value;
        }

        /** Rows without a value always come last. */
        @SuppressWarnings("unchecked")
        public Comparator<ActivityRow> comparator(boolean descending) {
            Comparator<Comparable<Object>> order = descending ? Comparator.reverseOrder() : Comparator.naturalOrder();
            return Comparator.comparing(row -> (Comparable<Object>) value.apply(row), Comparator.nullsLast(order));
        }
    }
}
