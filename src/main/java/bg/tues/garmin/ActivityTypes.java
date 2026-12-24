package bg.tues.garmin;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Translates the kinds of activities in files to the names that Garmin Connect uses. */
final class ActivityTypes {

    /** The user can choose one of these when the file does not say what it is. */
    static final List<String> CHOICES = List.of("resort_skiing", "backcountry_skiing", "resort_snowboarding",
            "backcountry_snowboarding", "cross_country_skiing", "road_biking", "mountain_biking", "gravel_cycling",
            "running", "hiking", "walking", "open_water_swimming", "kayaking", "other");

    /** Numbers from the official FIT profile. Zero has no name: the watch does not know the sport. */
    private static final Map<Integer, String> SPORTS = Map.ofEntries(
            Map.entry(1, "running"), Map.entry(2, "cycling"), Map.entry(4, "fitness_equipment"),
            Map.entry(5, "swimming"), Map.entry(10, "training"), Map.entry(11, "walking"),
            Map.entry(12, "cross_country_skiing"), Map.entry(15, "rowing"), Map.entry(16, "mountaineering"),
            Map.entry(17, "hiking"), Map.entry(19, "paddling"), Map.entry(20, "flying"),
            Map.entry(21, "e_bike_fitness"), Map.entry(22, "motorcycling"), Map.entry(23, "boating"),
            Map.entry(24, "driving"), Map.entry(30, "inline_skating"), Map.entry(31, "rock_climbing"),
            Map.entry(32, "sailing"), Map.entry(33, "ice_skating"), Map.entry(35, "snowshoeing"),
            Map.entry(36, "snowmobiling"), Map.entry(37, "stand_up_paddleboarding"), Map.entry(38, "surfing"),
            Map.entry(39, "wakeboarding"), Map.entry(41, "kayaking"), Map.entry(42, "rafting"),
            Map.entry(43, "windsurfing"), Map.entry(44, "kitesurfing"));

    private static final Map<Integer, String> RIDES = Map.ofEntries(
            Map.entry(5, "indoor_cycling"), Map.entry(6, "indoor_cycling"), Map.entry(7, "road_biking"),
            Map.entry(8, "mountain_biking"), Map.entry(9, "downhill_biking"), Map.entry(10, "recumbent_cycling"),
            Map.entry(11, "cyclocross"), Map.entry(13, "track_cycling"), Map.entry(28, "e_bike_fitness"),
            Map.entry(29, "bmx"), Map.entry(46, "gravel_cycling"), Map.entry(47, "e_bike_mountain"),
            Map.entry(58, "virtual_ride"), Map.entry(123, "enduro_mtb"), Map.entry(127, "e_bike_enduro"));

    private static final Map<Integer, String> RUNS = Map.of(1, "treadmill_running", 3, "trail_running",
            4, "track_running", 45, "indoor_running");

    private static final int ALPINE_SKIING = 13;
    private static final int SNOWBOARDING = 14;
    private static final int BACKCOUNTRY = 37;
    private static final int RESORT = 38;

    private ActivityTypes() {
    }

    /** Returns null when the user must choose, for example when skiing can be a resort or a tour. */
    static String ofFit(int sport, int subSport) {
        if (sport == ALPINE_SKIING || sport == SNOWBOARDING) {
            String end = sport == ALPINE_SKIING ? "_skiing" : "_snowboarding";
            return subSport == BACKCOUNTRY ? "backcountry" + end : subSport == RESORT ? "resort" + end : null;
        }
        if (sport == 0) {
            return null;
        }
        if (subSport == 43) {
            return "yoga";
        }
        return switch (sport) {
            case 1 -> RUNS.getOrDefault(subSport, "running");
            case 2 -> RIDES.getOrDefault(subSport, "cycling");
            case 5 -> subSport == 17 ? "lap_swimming" : subSport == 18 ? "open_water_swimming" : "swimming";
            case 11, 17 -> subSport == 124 ? "rucking" : SPORTS.get(sport);
            default -> SPORTS.getOrDefault(sport, "other");
        };
    }

    /** GPX has no fixed names, so each app writes its own, for example "BackcountrySki" or "cycling". */
    static String ofText(String text) {
        if (text == null) {
            return null;
        }
        String type = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        String board = type.contains("snowboard") ? "_snowboarding" : "_skiing";
        if (type.contains("crosscountry") || type.contains("nordic")) {
            return "cross_country_skiing";
        }
        if (type.contains("ski") || type.contains("snowboard")) {
            return type.contains("backcountry") || type.contains("touring") ? "backcountry" + board
                    : type.contains("resort") ? "resort" + board : null;
        }
        if (type.startsWith("moto")) {
            return "motorcycling";
        }
        if (type.contains("bik") || type.contains("cycl") || type.contains("ride") || type.contains("mtb")) {
            return type.contains("mountain") || type.contains("mtb") ? "mountain_biking"
                    : type.contains("gravel") ? "gravel_cycling"
                    : type.contains("road") ? "road_biking"
                    : type.contains("virtual") ? "virtual_ride" : "cycling";
        }
        if (type.contains("run")) {
            return type.contains("trail") ? "trail_running" : "running";
        }
        for (String[] pair : new String[][] {{"hik", "hiking"}, {"walk", "walking"}, {"swim", "open_water_swimming"},
                {"kayak", "kayaking"}, {"row", "rowing"}, {"sail", "sailing"}, {"mountaineer", "mountaineering"},
                {"snowshoe", "snowshoeing"}, {"windsurf", "windsurfing"}, {"paddle", "stand_up_paddleboarding"}}) {
            if (type.contains(pair[0])) {
                return pair[1];
            }
        }
        return null;
    }
}
