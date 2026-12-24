package bg.tues.garmin;

/** One Garmin activity. A value is null when Garmin does not send it. */
public record Activity(
        String id,
        String name,
        String type,
        String startedAt,
        Double distanceMeters,
        Double durationSeconds,
        Double averageHeartRate) {
}
