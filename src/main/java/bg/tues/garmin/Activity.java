package bg.tues.garmin;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * One activity. A value is null when its source does not have it.
 *
 * @param dayChoice the user's own choice whether this is a real day, or null if the app decides
 * @param ownName the name that the user gave it in Kinora, or null
 */
public record Activity(
        String id,
        String name,
        String type,
        Instant startedAt,
        LocalDateTime startedLocal,
        Double durationSeconds,
        Double distanceMeters,
        Double elevationGainMeters,
        Double calories,
        Double averageHeartRate,
        Double maxHeartRate,
        Details details,
        List<Split> splits,
        Boolean dayChoice,
        String ownName,
        Source source) {

    /** An activity from Garmin. */
    public Activity(String id, String name, String type, Instant startedAt, LocalDateTime startedLocal,
            Double durationSeconds, Double distanceMeters, Double elevationGainMeters, Double calories,
            Double averageHeartRate, Double maxHeartRate, Details details, List<Split> splits, Boolean dayChoice,
            String ownName) {
        this(id, name, type, startedAt, startedLocal, durationSeconds, distanceMeters, elevationGainMeters, calories,
                averageHeartRate, maxHeartRate, details, splits, dayChoice, ownName, Source.GARMIN);
    }

    /** The database needs these values for every activity. */
    public boolean isComplete() {
        return id != null && type != null && startedAt != null && startedLocal != null && durationSeconds != null;
    }

    public Category category() {
        return Category.of(type);
    }

    public LocalDate day() {
        return startedLocal.toLocalDate();
    }

    /** Ski runs of an alpine day, or descents of a backcountry day. */
    public Optional<Split> runs() {
        return switch (category()) {
            case ALPINE -> split("SKI_RUN_SPLIT");
            case BACKCOUNTRY -> split("DESCENT_SPLIT");
            case CYCLING, OTHER -> Optional.empty();
        };
    }

    /** The distance without lift rides. For other activities, the whole distance. */
    public Double ownDistanceMeters() {
        return category() == Category.ALPINE
                ? runs().map(Split::distanceMeters).orElse(distanceMeters)
                : distanceMeters;
    }

    /** Lift rides are not climbing, so an alpine day has no value. */
    public Double ownAscentMeters() {
        return category() == Category.ALPINE ? null : elevationGainMeters;
    }

    /** Skied down on the runs of an alpine day. For other activities, the whole descent. */
    public Double ownDescentMeters() {
        return category() == Category.ALPINE ? verticalMeters() : details.elevationLossMeters();
    }

    /** The user's own name wins over the name from Garmin. */
    public String displayName() {
        return ownName != null ? ownName : name;
    }

    /** Skied down on an alpine day, climbed on all others. */
    public Double verticalMeters() {
        return category() == Category.ALPINE
                ? runs().map(Split::descentMeters).orElse(details.elevationLossMeters())
                : elevationGainMeters;
    }

    private Optional<Split> split(String splitType) {
        return splits.stream().filter(split -> split.type().equals(splitType)).findFirst();
    }

    /** More values for the page of one activity. The start point is rounded to about 1 km. */
    public record Details(
            String location,
            Double elapsedSeconds,
            Double movingSeconds,
            Double elevationLossMeters,
            Double minElevationMeters,
            Double maxElevationMeters,
            Double averageSpeed,
            Double maxSpeed,
            Double steps,
            Double trainingLoad,
            List<Double> heartRateZoneSeconds,
            Double latitude,
            Double longitude) {

        public static final Details EMPTY =
                new Details(null, null, null, null, null, null, null, null, null, null, List.of(), null, null);
    }

    /** The total of all parts of one kind, for example all lift rides. */
    public record Split(
            String type,
            int count,
            Double durationSeconds,
            Double distanceMeters,
            Double ascentMeters,
            Double descentMeters,
            Double maxSpeed) {
    }
}
