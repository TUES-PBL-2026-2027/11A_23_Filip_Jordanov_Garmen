package bg.tues.garmin;

import java.time.LocalDate;
import java.util.List;

/**
 * All numbers of one tab. The page only draws them.
 *
 * @param sources all sources of the user, also when the tab shows only one of them
 */
public record Dashboard(
        List<SourceCount> sources,
        List<PeriodDays> periods,
        int days,
        int activitiesNotCounted,
        List<Group> groups,
        List<TrophyCase> trophies,
        List<TypeTime> timePerType,
        List<ResortDays> resorts) {

    public enum Unit { COUNT, METERS, DISTANCE, SPEED, TIME, HEART_RATE }

    /** One choice in the source menu, with the activities of this tab. */
    public record SourceCount(Source source, int activities) {
    }

    public record Group(Category category, List<Figure> figures) {
    }

    public record Figure(String label, double value, Unit unit) {
    }

    /** One choice in the season menu, with its number of real days. */
    public record PeriodDays(int startYear, String label, int days) {
    }

    /** The trophies for one kind of activity. */
    public record TrophyCase(String kind, List<Trophy> trophies) {
    }

    /** @param best up to three activities, the best one first */
    public record Trophy(String title, Unit unit, List<Winner> best) {
    }

    public record Winner(double value, String activityId, String activityName, String type, Category category,
            LocalDate day) {
    }

    /** One resort filter, with its number of real alpine days. */
    public record ResortDays(String name, int days) {
    }

    public record TypeTime(String type, Category category, double seconds) {
    }
}
