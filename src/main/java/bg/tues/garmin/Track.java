package bg.tues.garmin;

import bg.tues.garmin.Activity.Split;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** The recorded points of one activity, in the order of time. It calculates what a file does not say. */
public record Track(List<Point> points) {

    static final Track EMPTY = new Track(List.of());

    private static final double EARTH_RADIUS_METERS = 6_371_000;
    /** A faster jump between two points is a GPS error. */
    private static final double FASTEST = 70;
    /** Slower than this is a break. */
    private static final double SLOWEST = 0.3;
    /** One GPS point can be wrong, so the top speed must last for some seconds. */
    private static final double TOP_SPEED_SECONDS = 5;
    private static final double LONGEST_WINDOW_SECONDS = 20;
    /** Smaller changes of the height are errors of the sensor. */
    private static final double CLIMB_METERS = 5;
    /** The least height of a ski run, a lift ride, or a climb on skins. */
    private static final double RUN_METERS = 50;
    private static final int SMOOTH = 2;

    /** @param startsPart true when the recording started again after a pause */
    public record Point(Instant time, Double latitude, Double longitude, Double height, Double heartRate,
            boolean startsPart) {
    }

    /** A part that goes only up or only down, apart from small changes. */
    private record Leg(int from, int to, double meters) {
    }

    Instant start() {
        return points.getFirst().time();
    }

    double elapsedSeconds() {
        return points.isEmpty() ? 0 : seconds(points.getFirst(), points.getLast());
    }

    /** The time without pauses. */
    double recordedSeconds() {
        double total = 0;
        for (int i = 1; i < points.size(); i++) {
            total += points.get(i).startsPart() ? 0 : seconds(i);
        }
        return total;
    }

    Double movingSeconds() {
        double total = 0;
        for (int i = 1; i < points.size(); i++) {
            total += meters(i) >= SLOWEST * seconds(i) ? seconds(i) : 0;
        }
        return hasPlaces() ? total : null;
    }

    Double distanceMeters() {
        return hasPlaces() ? distance(0, points.size() - 1) : null;
    }

    Double topSpeed() {
        double best = 0;
        int from = 0;
        double meters = 0;
        for (int to = 1; to < points.size(); to++) {
            meters += meters(to);
            while (from + 1 < to && seconds(points.get(from + 1), points.get(to)) >= TOP_SPEED_SECONDS) {
                from++;
                meters -= meters(from);
            }
            double seconds = seconds(points.get(from), points.get(to));
            if (seconds >= TOP_SPEED_SECONDS && seconds <= LONGEST_WINDOW_SECONDS) {
                best = Math.max(best, meters / seconds);
            }
        }
        return best > 0 ? best : null;
    }

    Double climbMeters() {
        return hasHeights() ? legs(CLIMB_METERS).stream().mapToDouble(leg -> Math.max(0, leg.meters())).sum() : null;
    }

    Double descentMeters() {
        return hasHeights() ? legs(CLIMB_METERS).stream().mapToDouble(leg -> Math.max(0, -leg.meters())).sum() : null;
    }

    Double lowestMeters() {
        return heights().stream().min(Double::compare).orElse(null);
    }

    Double highestMeters() {
        return heights().stream().max(Double::compare).orElse(null);
    }

    Double averageHeartRate() {
        var average = points.stream().map(Point::heartRate).filter(Objects::nonNull)
                .mapToDouble(Double::doubleValue).average();
        return average.isPresent() ? average.getAsDouble() : null;
    }

    Double highestHeartRate() {
        return points.stream().map(Point::heartRate).filter(Objects::nonNull).max(Double::compare).orElse(null);
    }

    Point firstPlace() {
        return points.stream().filter(point -> point.latitude() != null).findFirst().orElse(null);
    }

    /** The runs and lift rides of an alpine day, or the climbs and descents of a tour. Others have no parts. */
    List<Split> splits(Category category) {
        List<Leg> legs = legs(RUN_METERS);
        return switch (category) {
            case ALPINE -> splits(legs, "SKI_RUN_SPLIT", "SKI_LIFT_SPLIT");
            case BACKCOUNTRY -> splits(legs, "DESCENT_SPLIT", "ASCENT_SPLIT");
            case CYCLING, OTHER -> List.of();
        };
    }

    private List<Split> splits(List<Leg> legs, String down, String up) {
        List<Split> splits = new ArrayList<>();
        for (boolean goesUp : List.of(false, true)) {
            List<Leg> same = legs.stream().filter(leg -> leg.meters() > 0 == goesUp).toList();
            if (!same.isEmpty()) {
                double meters = same.stream().mapToDouble(leg -> Math.abs(leg.meters())).sum();
                splits.add(new Split(goesUp ? up : down, same.size(),
                        same.stream().mapToDouble(leg -> seconds(points.get(leg.from()), points.get(leg.to()))).sum(),
                        same.stream().mapToDouble(leg -> distance(leg.from(), leg.to())).sum(),
                        goesUp ? meters : 0, goesUp ? 0 : meters,
                        same.stream().map(leg -> new Track(points.subList(leg.from(), leg.to() + 1)).topSpeed())
                                .filter(Objects::nonNull).max(Double::compare).orElse(null)));
            }
        }
        return splits;
    }

    /** For each point, whether the activity went up or down on the way to it. Only skiing has these two. */
    Route.Direction[] directions(Category category) {
        var directions = new Route.Direction[points.size()];
        Arrays.fill(directions, Route.Direction.NONE);
        if (category == Category.ALPINE || category == Category.BACKCOUNTRY) {
            for (Leg leg : legs(RUN_METERS)) {
                Arrays.fill(directions, leg.from() + 1, leg.to() + 1,
                        leg.meters() > 0 ? Route.Direction.UP : Route.Direction.DOWN);
            }
        }
        return directions;
    }

    /** Finds the turning points of the height. A change of direction needs at least the given height. */
    private List<Leg> legs(double least) {
        List<Integer> places = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            if (points.get(i).height() != null) {
                places.add(i);
            }
        }
        double[] height = smooth(places);
        List<Leg> legs = new ArrayList<>();
        int start = 0;
        int low = 0;
        int high = 0;
        int direction = 0;
        for (int i = 1; i < height.length; i++) {
            low = height[i] < height[low] ? i : low;
            high = height[i] > height[high] ? i : high;
            if (direction >= 0 && height[high] - height[i] >= least) {
                if (direction > 0) {
                    legs.add(new Leg(places.get(start), places.get(high), height[high] - height[start]));
                }
                start = high;
                low = i;
                direction = -1;
            } else if (direction <= 0 && height[i] - height[low] >= least) {
                if (direction < 0) {
                    legs.add(new Leg(places.get(start), places.get(low), height[low] - height[start]));
                }
                start = low;
                high = i;
                direction = 1;
            }
        }
        if (direction != 0) {
            int end = direction > 0 ? high : low;
            legs.add(new Leg(places.get(start), places.get(end), height[end] - height[start]));
        }
        return legs;
    }

    /** The average with the neighbours removes single wrong heights. */
    private double[] smooth(List<Integer> places) {
        double[] smooth = new double[places.size()];
        for (int i = 0; i < smooth.length; i++) {
            int reach = Math.min(SMOOTH, Math.min(i, smooth.length - 1 - i)); // the first and last height stay
            double sum = 0;
            for (int j = i - reach; j <= i + reach; j++) {
                sum += points.get(places.get(j)).height();
            }
            smooth[i] = sum / (2 * reach + 1);
        }
        return smooth;
    }

    private boolean hasPlaces() {
        return points.stream().filter(point -> point.latitude() != null).limit(2).count() == 2;
    }

    private boolean hasHeights() {
        return heights().size() > 1;
    }

    private List<Double> heights() {
        return points.stream().map(Point::height).filter(Objects::nonNull).toList();
    }

    private double distance(int from, int to) {
        double total = 0;
        for (int i = from + 1; i <= to; i++) {
            total += meters(i);
        }
        return total;
    }

    /** From the point before to this one. A pause and a GPS error have no distance. */
    private double meters(int index) {
        Point a = points.get(index - 1);
        Point b = points.get(index);
        if (b.startsPart() || a.latitude() == null || b.latitude() == null) {
            return 0;
        }
        double meters = between(a, b);
        return meters > FASTEST * Math.max(1, seconds(index)) ? 0 : meters;
    }

    /** The straight distance between two points that both have a place. */
    static double between(Point a, Point b) {
        double height = Math.toRadians(b.latitude() - a.latitude()) / 2;
        double width = Math.toRadians(b.longitude() - a.longitude()) / 2;
        double h = Math.pow(Math.sin(height), 2) + Math.cos(Math.toRadians(a.latitude()))
                * Math.cos(Math.toRadians(b.latitude())) * Math.pow(Math.sin(width), 2);
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    private double seconds(int index) {
        return seconds(points.get(index - 1), points.get(index));
    }

    private static double seconds(Point from, Point to) {
        return Duration.between(from.time(), to.time()).toMillis() / 1000.0;
    }
}
