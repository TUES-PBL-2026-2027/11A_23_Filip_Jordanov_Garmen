package bg.tues.garmin;

import java.time.LocalDate;
import java.util.List;

/** All numbers of one tab. The page only draws them. */
public record Dashboard(
        List<PeriodDays> periods,
        int days,
        int activitiesNotCounted,
        List<Group> groups,
        List<Trophy> trophies,
        List<TypeTime> timePerType) {

    public enum Unit { COUNT, METERS, DISTANCE, SPEED, TIME }

    public record Group(Category category, List<Figure> figures) {
    }

    public record Figure(String label, double value, Unit unit) {
    }

    /** One choice in the season menu, with its number of real days. */
    public record PeriodDays(int startYear, String label, int days) {
    }

    /** A best value, and the activity that has it. */
    public record Trophy(String title, double value, Unit unit, String activityId, String activityName, LocalDate day) {
    }

    public record TypeTime(String type, Category category, double seconds) {
    }
}
