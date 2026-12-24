package bg.tues.garmin;

import bg.tues.garmin.Sport.Period;
import java.time.LocalDate;
import java.util.List;

/** All numbers of one tab. The page only draws them. */
public record Dashboard(
        List<Period> periods,
        int days,
        int activitiesNotCounted,
        List<Group> groups,
        List<Peak> peaks,
        List<Trophy> trophies,
        List<Week> weeks,
        List<TypeTime> timePerType) {

    public enum Unit { COUNT, METERS, DISTANCE, SPEED, TIME }

    public record Group(Category category, List<Figure> figures) {
    }

    public record Figure(String label, double value, Unit unit) {
    }

    /** One day in the mountain picture. The height is the climb, or the descent of an alpine day. */
    public record Peak(LocalDate day, double meters, Category category, String activityId, String activityName) {
    }

    /** A best value, and the activity that has it. */
    public record Trophy(String title, double value, Unit unit, String activityId, String activityName, LocalDate day) {
    }

    public record Week(LocalDate monday, double alpineMeters, double backcountryMeters, double cyclingMeters,
            double otherMeters) {
    }

    public record TypeTime(String type, Category category, double seconds) {
    }
}
