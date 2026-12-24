package bg.tues.garmin;

import bg.tues.garmin.Dashboard.Unit;
import java.util.function.Function;

/** The user's choices for one card of "My dashboard". */
public record Card(Kind kind, Group activities, Measure measure, Period period) {

    public enum Kind { NUMBER, CHART, TOP }

    public enum Period { CURRENT, PREVIOUS, LAST_30_DAYS, ALL }

    /** The activities that a card can use. */
    public enum Group {
        ALL, SKIING, ALPINE, BACKCOUNTRY, CYCLING, FOOT, WATER, OTHER;

        boolean includes(Activity activity) {
            return switch (this) {
                case ALL -> true;
                case SKIING -> Sport.SKIING.includes(activity);
                default -> Trophies.kindOf(activity).name().equals(name());
            };
        }

        /** Skiing has seasons. All others have calendar years. */
        Sport calendar() {
            return switch (this) {
                case SKIING, ALPINE, BACKCOUNTRY -> Sport.SKIING;
                default -> Sport.ALL;
            };
        }
    }

    public enum Measure {
        DAYS(Unit.COUNT, activity -> null),
        ACTIVITIES(Unit.COUNT, activity -> 1.0),
        DISTANCE(Unit.DISTANCE, Activity::ownDistanceMeters),
        TIME(Unit.TIME, Activity::durationSeconds),
        CLIMB(Unit.METERS, Activity::ownAscentMeters),
        DESCENT(Unit.METERS, Activity::ownDescentMeters),
        RUNS(Unit.COUNT, Trophies.RUNS),
        CALORIES(Unit.COUNT, Activity::calories),
        TOP_SPEED(Unit.SPEED, Trophies.TOP_SPEED),
        HIGHEST_POINT(Unit.METERS, Trophies.HIGHEST_POINT);

        final Unit unit;
        final Function<Activity, Double> value;

        Measure(Unit unit, Function<Activity, Double> value) {
            this.unit = unit;
            this.value = value;
        }

        /** Speeds and heights have a highest value. Adding them together makes no sense. */
        boolean isRecord() {
            return this == TOP_SPEED || this == HIGHEST_POINT;
        }
    }

    /** Some choices do not work together, for example the climb of a boat or the top 3 of days. */
    static boolean fits(Kind kind, Group activities, Measure measure) {
        boolean fitsKind = switch (kind) {
            case NUMBER -> true;
            case CHART -> !measure.isRecord();
            case TOP -> measure != Measure.DAYS && measure != Measure.ACTIVITIES;
        };
        return fitsKind && switch (measure) {
            case RUNS -> activities == Group.SKIING || activities == Group.ALPINE;
            case CLIMB -> activities != Group.ALPINE && activities != Group.WATER; // lifts are not climbing
            case DESCENT, HIGHEST_POINT -> activities != Group.WATER;
            case TOP_SPEED -> activities != Group.FOOT && activities != Group.OTHER; // GPS errors are too common there
            default -> true;
        };
    }

    boolean isValid() {
        return kind != null && activities != null && measure != null && period != null
                && fits(kind, activities, measure);
    }
}
