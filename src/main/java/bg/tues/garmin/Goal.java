package bg.tues.garmin;

import java.time.LocalDate;

/**
 * Climb a height on skis in less than a time, until a date.
 *
 * @param created the day the goal was saved. The training weeks are counted from it.
 */
public record Goal(int climbMeters, int minutes, LocalDate due, LocalDate created) {

    /** The same limits as in the database. */
    boolean isValid() {
        return climbMeters >= 100 && climbMeters <= 3000 && minutes >= 10 && minutes <= 600
                && due != null && due.isAfter(created);
    }

    /** Meters of climbing per hour that the goal needs. */
    double metersPerHour() {
        return climbMeters * 60.0 / minutes;
    }
}
