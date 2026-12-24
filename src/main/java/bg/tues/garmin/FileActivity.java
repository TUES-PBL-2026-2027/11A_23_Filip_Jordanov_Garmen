package bg.tues.garmin;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.Activity.Split;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

/**
 * One activity from a file. A value is null when the file does not have it. Then the track gives it.
 *
 * @param type null when the file does not say what kind of activity it is
 * @param offset the difference between local time and UTC, or null when the file does not have it
 * @param splits empty when the file does not have them
 */
public record FileActivity(String name, String type, Instant start, ZoneOffset offset, Totals totals,
        List<Split> splits, Track track) {

    private static final int LONGEST_NAME = 120;

    /** The totals that the watch calculated. */
    public record Totals(Double seconds, Double elapsedSeconds, Double movingSeconds, Double distance, Double climb,
            Double descent, Double lowest, Double highest, Double averageSpeed, Double topSpeed, Double calories,
            Double averageHeartRate, Double highestHeartRate, Double latitude, Double longitude) {

        static final Totals NONE = new Totals(null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null);
    }

    /** @param zone the time zone of the user, for files without a local time */
    Activity toActivity(String id, String chosenType, ZoneId zone) {
        double seconds = or(totals.seconds(), track.recordedSeconds());
        Double distance = or(totals.distance(), track.distanceMeters());
        Track.Point place = track.firstPlace();
        Double averageSpeed = distance == null || seconds == 0 ? null : distance / seconds;
        Details details = new Details(null,
                or(totals.elapsedSeconds(), Math.max(seconds, track.elapsedSeconds())),
                or(totals.movingSeconds(), track.movingSeconds()),
                or(totals.descent(), track.descentMeters()),
                or(totals.lowest(), track.lowestMeters()),
                or(totals.highest(), track.highestMeters()),
                or(totals.averageSpeed(), averageSpeed),
                or(totals.topSpeed(), track.topSpeed()),
                null, null, List.of(),
                rounded(or(totals.latitude(), place == null ? null : place.latitude())),
                rounded(or(totals.longitude(), place == null ? null : place.longitude())));
        String cleanName = name == null || name.isBlank() ? null : name.strip();
        return new Activity(id,
                cleanName == null || cleanName.length() <= LONGEST_NAME ? cleanName : cleanName.substring(0, LONGEST_NAME),
                chosenType, start, LocalDateTime.ofInstant(start, offset != null ? offset : zone), seconds, distance,
                or(totals.climb(), track.climbMeters()), totals.calories(),
                or(totals.averageHeartRate(), track.averageHeartRate()),
                or(totals.highestHeartRate(), track.highestHeartRate()),
                details, splits.isEmpty() ? track.splits(Category.of(chosenType)) : splits, null, null,
                Source.FILE);
    }

    private static Double or(Double value, Double other) {
        return value != null ? value : other;
    }

    /** Two decimals are about 1 km. The app never keeps the exact start. */
    private static Double rounded(Double degrees) {
        return degrees == null ? null : Math.round(degrees * 100) / 100.0;
    }
}
