package bg.tues.garmin;

/** The groups that the dashboards compare. */
public enum Category {
    ALPINE, BACKCOUNTRY, CYCLING, OTHER;

    /** Garmin has several names for each kind, for example "mountain_biking" and "enduro_mtb". */
    public static Category of(String garminType) {
        if (garminType.startsWith("resort_ski") || garminType.startsWith("resort_snowboard")) {
            return ALPINE;
        }
        if (garminType.startsWith("backcountry_ski") || garminType.startsWith("backcountry_snowboard")) {
            return BACKCOUNTRY;
        }
        return isCycling(garminType) ? CYCLING : OTHER;
    }

    private static boolean isCycling(String type) {
        return !type.startsWith("moto")
                && (type.contains("cycling") || type.contains("biking") || type.contains("bike")
                        || type.contains("mtb") || type.equals("cyclocross") || type.equals("bmx") || type.equals("virtual_ride"));
    }
}
