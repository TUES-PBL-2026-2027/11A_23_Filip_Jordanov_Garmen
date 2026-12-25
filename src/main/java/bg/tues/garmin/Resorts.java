package bg.tues.garmin;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds the ski resort of each alpine day. It asks no other service: it compares the start point, which is rounded to
 * about 1 km, with the list below and with the resorts that the user named.
 */
final class Resorts {

    static final String UNKNOWN = "Unknown resort";

    /** Around one of the user's own days, the other days are in the same resort. */
    private static final double SAME_PLACE_KM = 4;

    private record Resort(String name, double latitude, double longitude, double radiusKm) {

        private Resort(String name, double latitude, double longitude) {
            this(name, latitude, longitude, 8);
        }
    }

    /** The middle of each resort, roughly. A resort that is missing gets the town name or the user's name. */
    private static final List<Resort> KNOWN = List.of(
            new Resort("Bansko", 41.80, 23.46, 9),
            new Resort("Bezbog", 41.77, 23.52, 4),
            new Resort("Borovets", 42.26, 23.60),
            new Resort("Pamporovo", 41.65, 24.69, 6),
            new Resort("Chepelare", 41.71, 24.69, 3),
            new Resort("Vitosha", 42.59, 23.29),
            new Resort("Popova Shapka", 42.01, 20.88),
            new Resort("Brezovica", 42.20, 21.01),
            new Resort("Kopaonik", 43.29, 20.81),
            new Resort("Jahorina", 43.73, 18.57),
            new Resort("Bjelašnica", 43.71, 18.26),
            new Resort("Poiana Brașov", 45.59, 25.55),
            new Resort("Sinaia", 45.35, 25.52),
            new Resort("Kaimaktsalan", 40.92, 21.80),
            new Resort("Parnassos", 38.55, 22.58),
            new Resort("Uludağ", 40.10, 29.13),
            new Resort("Jasná", 48.96, 19.59),
            new Resort("Kranjska Gora", 46.48, 13.78),
            new Resort("Vogel", 46.27, 13.84),
            new Resort("Schladming", 47.38, 13.69),
            new Resort("Saalbach", 47.39, 12.64),
            new Resort("Zell am See", 47.32, 12.74, 6),
            new Resort("Kitzbühel", 47.43, 12.38),
            new Resort("Sölden", 46.97, 11.00),
            new Resort("Ischgl", 46.99, 10.30),
            new Resort("St. Anton", 47.13, 10.25),
            new Resort("Laax", 46.83, 9.26),
            new Resort("Davos", 46.81, 9.83),
            new Resort("St. Moritz", 46.50, 9.83),
            new Resort("Zermatt", 46.01, 7.75),
            new Resort("Verbier", 46.09, 7.24),
            new Resort("Chamonix", 45.93, 6.87, 12),
            new Resort("Val d'Isère", 45.45, 6.98, 4),
            new Resort("Tignes", 45.47, 6.90, 4),
            new Resort("Les Arcs", 45.57, 6.81, 6),
            new Resort("La Plagne", 45.51, 6.68, 6),
            new Resort("Val Thorens", 45.30, 6.58, 6),
            new Resort("Cervinia", 45.93, 7.63, 6),
            new Resort("Livigno", 46.53, 10.13),
            new Resort("Madonna di Campiglio", 46.23, 10.82),
            new Resort("Val Gardena", 46.55, 11.72),
            new Resort("Kronplatz", 46.74, 11.96, 6),
            new Resort("Cortina d'Ampezzo", 46.54, 12.13));

    private Resorts() {
    }

    /**
     * @param chosen the user's own resort names, by activity id
     * @return the resort of each alpine activity, by activity id
     */
    static Map<String, String> of(List<Activity> activities, Map<String, String> chosen) {
        List<Activity> alpine = activities.stream().filter(activity -> activity.category() == Category.ALPINE).toList();
        List<Activity> named = alpine.stream().filter(activity -> chosen.containsKey(activity.id())).toList();
        Map<String, String> resorts = new HashMap<>();
        for (Activity activity : alpine) {
            resorts.put(activity.id(), name(activity, named, chosen));
        }
        return resorts;
    }

    private static String name(Activity activity, List<Activity> named, Map<String, String> chosen) {
        String own = chosen.get(activity.id());
        if (own != null) {
            return own;
        }
        Double latitude = activity.details().latitude();
        Double longitude = activity.details().longitude();
        if (latitude != null && longitude != null) {
            // The user's own name for this place wins over the list.
            var sameAsOwn = named.stream()
                    .filter(other -> other.details().latitude() != null && other.details().longitude() != null)
                    .filter(other -> km(latitude, longitude, other.details().latitude(), other.details().longitude())
                            <= SAME_PLACE_KM)
                    .findFirst();
            if (sameAsOwn.isPresent()) {
                return chosen.get(sameAsOwn.get().id());
            }
            var known = KNOWN.stream()
                    .filter(resort -> km(latitude, longitude, resort.latitude(), resort.longitude()) <= resort.radiusKm())
                    .min(Comparator.comparingDouble(
                            resort -> km(latitude, longitude, resort.latitude(), resort.longitude())));
            if (known.isPresent()) {
                return known.get().name();
            }
        }
        String town = activity.details().location();
        return town == null || town.isBlank() ? UNKNOWN : town;
    }

    /** Good enough for a few kilometers. */
    private static double km(double latitude, double longitude, double otherLatitude, double otherLongitude) {
        double north = (latitude - otherLatitude) * 111.32;
        double east = (longitude - otherLongitude) * 111.32 * Math.cos(Math.toRadians(latitude));
        return Math.hypot(north, east);
    }
}
