package bg.tues.garmin;

import java.util.List;

/**
 * One tab of the start page, next to "All activities".
 *
 * @param id null for a tab that is not saved yet
 * @param preset SKIING or CYCLING for a ready tab, or null for the user's own category
 * @param types the activity types of the user's own category, for example "trail_running"
 */
public record Tab(Long id, String name, Sport preset, List<String> types) {

    static final int MOST_TABS = 8;
    static final int MOST_TYPES = 60;

    static final List<Tab> READY = List.of(
            new Tab(null, "Skiing", Sport.SKIING, List.of()),
            new Tab(null, "Cycling", Sport.CYCLING, List.of()));

    /** A category with only ski types has ski seasons and ski numbers, and one with only bike types bike numbers. */
    public Sport getBase() {
        if (preset != null) {
            return preset;
        }
        for (Sport sport : List.of(Sport.SKIING, Sport.CYCLING)) {
            if (types.stream().allMatch(type -> sport.includes(Category.of(type)))) {
                return sport;
            }
        }
        return Sport.ALL;
    }

    boolean includes(Activity activity) {
        return preset != null ? preset.includes(activity) : types.contains(activity.type());
    }

    boolean isValid() {
        if (name == null || name.isBlank() || name.length() > 20) {
            return false;
        }
        if (preset != null) {
            return preset != Sport.ALL && types.isEmpty();
        }
        return !types.isEmpty() && types.size() <= MOST_TYPES
                && types.stream().allMatch(type -> type != null && type.matches("[a-z0-9_]{1,60}"));
    }

    /** A tab without a list of types has an empty one. */
    public Tab {
        types = types == null ? List.of() : List.copyOf(types);
    }
}
