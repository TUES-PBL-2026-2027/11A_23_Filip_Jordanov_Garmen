package bg.tues.garmin;

/** The weather during one activity, at its highest point. A value is null when it is not known. */
public record Weather(
        int code,
        double minTemperature,
        double maxTemperature,
        Double feelsLike,
        Double maxWindKmh,
        Double maxGustsKmh,
        Double rainMm,
        Double snowfallCm) {

    /** Words for the WMO weather code. */
    public String getText() {
        return switch (code) {
            case 0 -> "Clear sky";
            case 1 -> "Mostly clear";
            case 2 -> "Partly cloudy";
            case 3 -> "Cloudy";
            case 45, 48 -> "Fog";
            case 51, 53, 55 -> "Drizzle";
            case 56, 57, 66, 67 -> "Freezing rain";
            case 61, 80 -> "Light rain";
            case 63, 81 -> "Rain";
            case 65, 82 -> "Heavy rain";
            case 71, 85 -> "Light snow";
            case 73, 77 -> "Snow";
            case 75, 86 -> "Heavy snow";
            case 95, 96, 99 -> "Thunderstorm";
            default -> "Unknown";
        };
    }
}
