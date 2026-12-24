package bg.tues.garmin;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Decides which activities belong to a real ski or bike day. A few minutes in a city park do not.
 * Activities of the same kind on the same day are judged together, because a tour can have several parts.
 */
public final class DayRules {

    /** The least climb, or height difference, of a backcountry day. A city park has much less, a mountain more. */
    static final double TOUR_METERS = 100;
    /** The least distance of a bike day. */
    static final double RIDE_METERS = 5000;

    private DayRules() {
    }

    /** Returns the ids of all activities that count. */
    public static Set<String> counted(List<Activity> activities) {
        Set<String> counted = new HashSet<>();
        Map<Group, List<Activity>> groups = activities.stream()
                .filter(activity -> activity.dayChoice() == null)
                .collect(Collectors.groupingBy(activity -> new Group(activity.day(), activity.category())));
        groups.forEach((group, members) -> {
            if (isRealDay(group.category(), members)) {
                members.forEach(activity -> counted.add(activity.id()));
            }
        });
        activities.stream()
                .filter(activity -> Boolean.TRUE.equals(activity.dayChoice()))
                .forEach(activity -> counted.add(activity.id()));
        return counted;
    }

    private static boolean isRealDay(Category category, List<Activity> members) {
        return switch (category) {
            case BACKCOUNTRY -> Math.max(climb(members), heightDifference(members)) >= TOUR_METERS;
            case CYCLING -> sum(members, Activity::distanceMeters) >= RIDE_METERS;
            case ALPINE, OTHER -> true;
        };
    }

    private static double climb(List<Activity> members) {
        return sum(members, Activity::elevationGainMeters);
    }

    /** Garmin sometimes records too little climb, so the lowest and highest points count too. */
    private static double heightDifference(List<Activity> members) {
        var highest = members.stream().map(activity -> activity.details().maxElevationMeters())
                .filter(Objects::nonNull).mapToDouble(Double::doubleValue).max();
        var lowest = members.stream().map(activity -> activity.details().minElevationMeters())
                .filter(Objects::nonNull).mapToDouble(Double::doubleValue).min();
        return highest.isPresent() && lowest.isPresent() ? highest.getAsDouble() - lowest.getAsDouble() : 0;
    }

    private static double sum(List<Activity> members, Function<Activity, Double> value) {
        return members.stream().map(value).filter(Objects::nonNull).mapToDouble(Double::doubleValue).sum();
    }

    private record Group(LocalDate day, Category category) {
    }
}
