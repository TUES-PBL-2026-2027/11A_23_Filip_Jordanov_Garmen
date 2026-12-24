package bg.tues.garmin;

import java.time.Instant;

/** One Garmin activity. A value is null when Garmin does not send it. */
public record Activity(
        String id,
        String name,
        String type,
        Instant startedAt,
        Double durationSeconds,
        Double distanceMeters,
        Double elevationGainMeters,
        Double calories,
        Double averageHeartRate,
        Double maxHeartRate) {

    /** The database needs these values for every activity. */
    public boolean isComplete() {
        return id != null && type != null && startedAt != null && durationSeconds != null;
    }
}
