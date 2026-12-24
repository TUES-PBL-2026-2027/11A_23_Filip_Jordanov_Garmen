package bg.tues.garmin;

/** The groups that the ski dashboard compares. */
public enum Category {
    ALPINE, BACKCOUNTRY, OTHER;

    /** Garmin has several names for each kind, for example "resort_skiing" and "resort_snowboarding". */
    public static Category of(String garminType) {
        if (garminType.startsWith("resort_ski") || garminType.startsWith("resort_snowboard")) {
            return ALPINE;
        }
        if (garminType.startsWith("backcountry_ski") || garminType.startsWith("backcountry_snowboard")) {
            return BACKCOUNTRY;
        }
        return OTHER;
    }

    public boolean isSkiing() {
        return this != OTHER;
    }
}
