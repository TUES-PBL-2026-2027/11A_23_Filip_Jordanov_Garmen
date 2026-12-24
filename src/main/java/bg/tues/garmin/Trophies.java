package bg.tues.garmin;

import bg.tues.garmin.Dashboard.Trophy;
import bg.tues.garmin.Dashboard.TrophyCase;
import bg.tues.garmin.Dashboard.Unit;
import bg.tues.garmin.Dashboard.Winner;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;

/** Finds the three best activities for each trophy. Every kind of activity has its own trophies. */
final class Trophies {

    private static final int PLACES = 3;

    /** The choices in the trophy menu. */
    enum Kind { ALL, ALPINE, BACKCOUNTRY, CYCLING, FOOT, WATER, OTHER }

    static final Function<Activity, Double> TOP_SPEED = activity -> activity.details().maxSpeed();
    static final Function<Activity, Double> HIGHEST_POINT = activity -> activity.details().maxElevationMeters();
    static final Function<Activity, Double> RUNS = activity -> activity.category() == Category.ALPINE
            ? activity.runs().map(run -> (double) run.count()).orElse(null) : null;

    private Trophies() {
    }

    /** The first one is for the whole tab. Kinds without activities are missing. */
    static List<TrophyCase> of(Sport sport, List<Activity> counted) {
        Stream<Kind> kinds = switch (sport) {
            case SKIING -> Stream.of(Kind.ALL, Kind.ALPINE, Kind.BACKCOUNTRY);
            case CYCLING -> Stream.of(Kind.CYCLING);
            case ALL -> Arrays.stream(Kind.values());
        };
        return kinds
                .map(kind -> new TrophyCase(kind.name(), trophies(sport, kind,
                        kind == Kind.ALL ? counted : counted.stream().filter(activity -> kindOf(activity) == kind).toList())))
                .filter(trophyCase -> !trophyCase.trophies().isEmpty())
                .toList();
    }

    static Kind kindOf(Activity activity) {
        String type = activity.type();
        return switch (activity.category()) {
            case ALPINE -> Kind.ALPINE;
            case BACKCOUNTRY -> Kind.BACKCOUNTRY;
            case CYCLING -> Kind.CYCLING;
            case OTHER -> {
                if (containsOneOf(type, "running", "walking", "hiking", "rucking", "mountaineering")) {
                    yield Kind.FOOT;
                }
                yield !type.startsWith("indoor") && !type.startsWith("sky")
                        && containsOneOf(type, "boat", "kayak", "sail", "rowing", "surf", "swim", "paddl", "raft",
                                "snorkel", "diving", "kite", "wake")
                        ? Kind.WATER : Kind.OTHER;
            }
        };
    }

    private static List<Trophy> trophies(Sport sport, Kind kind, List<Activity> list) {
        Stream<Trophy> trophies = switch (kind) {
            case ALL -> sport == Sport.SKIING ? skiing(list) : everything(list);
            case ALPINE -> Stream.of(
                    best("Longest day", list, Activity::ownDistanceMeters, Unit.DISTANCE),
                    best("Most runs", list, RUNS, Unit.COUNT),
                    best("Top speed", list, TOP_SPEED, Unit.SPEED),
                    best("Most time", list, Activity::durationSeconds, Unit.TIME),
                    best("Biggest descent", list, Activity::ownDescentMeters, Unit.METERS),
                    best("Highest point", list, HIGHEST_POINT, Unit.METERS));
            case BACKCOUNTRY -> Stream.of(
                    best("Longest tour", list, Activity::distanceMeters, Unit.DISTANCE),
                    best("Most time", list, Activity::durationSeconds, Unit.TIME),
                    best("Biggest climb", list, Activity::ownAscentMeters, Unit.METERS),
                    best("Highest point", list, HIGHEST_POINT, Unit.METERS),
                    best("Top speed", list, TOP_SPEED, Unit.SPEED));
            case CYCLING -> Stream.of(
                    best("Longest ride", list, Activity::distanceMeters, Unit.DISTANCE),
                    best("Most time on the bike", list, Activity::durationSeconds, Unit.TIME),
                    best("Biggest climb", list, Activity::elevationGainMeters, Unit.METERS),
                    best("Biggest descent", list, Activity::ownDescentMeters, Unit.METERS),
                    best("Top speed", list, TOP_SPEED, Unit.SPEED),
                    best("Highest point", list, HIGHEST_POINT, Unit.METERS));
            case FOOT -> Stream.of(
                    best("Longest distance", list, Activity::distanceMeters, Unit.DISTANCE),
                    best("Longest time", list, Activity::durationSeconds, Unit.TIME),
                    best("Biggest climb", list, Activity::elevationGainMeters, Unit.METERS),
                    best("Highest point", list, HIGHEST_POINT, Unit.METERS));
            case WATER -> Stream.of(
                    best("Longest distance", list, Activity::distanceMeters, Unit.DISTANCE),
                    best("Longest time", list, Activity::durationSeconds, Unit.TIME),
                    best("Top speed", list, TOP_SPEED, Unit.SPEED));
            case OTHER -> Stream.of(
                    best("Longest distance", list, Activity::distanceMeters, Unit.DISTANCE),
                    best("Longest time", list, Activity::durationSeconds, Unit.TIME),
                    best("Highest point", list, HIGHEST_POINT, Unit.METERS));
        };
        return trophies.filter(trophy -> !trophy.best().isEmpty()).toList();
    }

    private static Stream<Trophy> skiing(List<Activity> list) {
        List<Activity> alpine = list.stream().filter(activity -> activity.category() == Category.ALPINE).toList();
        List<Activity> tours = list.stream().filter(activity -> activity.category() == Category.BACKCOUNTRY).toList();
        return Stream.of(
                best("Top speed", list, TOP_SPEED, Unit.SPEED),
                best("Most runs", alpine, RUNS, Unit.COUNT),
                best("Longest alpine day", alpine, Activity::ownDistanceMeters, Unit.DISTANCE),
                best("Longest tour", tours, Activity::distanceMeters, Unit.DISTANCE),
                best("Biggest climb", tours, Activity::ownAscentMeters, Unit.METERS),
                best("Highest point", list, HIGHEST_POINT, Unit.METERS));
    }

    static boolean hasMotor(Activity activity) {
        return containsOneOf(activity.type(), "moto", "snowmobil", "driving", "atv", "flying");
    }

    /** A boat or a motor would win against real sport, so they do not compete for distance, speed and climb. */
    static List<Activity> onLand(List<Activity> list) {
        return list.stream()
                .filter(activity -> kindOf(activity) != Kind.WATER)
                .filter(activity -> !hasMotor(activity))
                .toList();
    }

    /** GPS errors give impossible speeds on foot, for example 140 km/h. So only skis and bikes compete. */
    static List<Activity> fast(List<Activity> list) {
        return onLand(list).stream().filter(activity -> activity.category() != Category.OTHER).toList();
    }

    private static Stream<Trophy> everything(List<Activity> list) {
        List<Activity> land = onLand(list);
        return Stream.of(
                best("Longest distance on land", land, Activity::ownDistanceMeters, Unit.DISTANCE),
                best("Longest time", list, Activity::durationSeconds, Unit.TIME),
                best("Highest point", list, HIGHEST_POINT, Unit.METERS),
                best("Biggest climb", land, Activity::ownAscentMeters, Unit.METERS),
                best("Top speed on skis or a bike", fast(list), TOP_SPEED, Unit.SPEED),
                best("Most calories", list, Activity::calories, Unit.COUNT));
    }

    static Trophy best(String title, List<Activity> activities, Function<Activity, Double> value, Unit unit) {
        return new Trophy(title, unit, activities.stream()
                .filter(activity -> Objects.requireNonNullElse(value.apply(activity), 0.0) > 0)
                .sorted(Comparator.comparing(value).reversed())
                .limit(PLACES)
                .map(activity -> new Winner(value.apply(activity), activity.id(), activity.displayName(),
                        activity.type(), activity.category(), activity.day()))
                .toList());
    }

    private static boolean containsOneOf(String type, String... words) {
        return Arrays.stream(words).anyMatch(type::contains);
    }
}
