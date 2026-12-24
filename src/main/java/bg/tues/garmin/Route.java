package bg.tues.garmin;

import bg.tues.garmin.Track.Point;
import java.awt.geom.Line2D;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** The line of one activity on the map, in parts. A part has no breaks and only one direction. */
public record Route(List<Part> parts) {

    static final Route EMPTY = new Route(List.of());

    /** Only skiing has UP and DOWN: lifts or climbs, and runs or descents. */
    public enum Direction { UP, DOWN, NONE }

    /** @param points the latitude and longitude of each point */
    public record Part(Direction direction, List<double[]> points) {
    }

    /** A longer step between two points is a pause or a GPS error, so it gets no line. */
    private static final double LONGEST_STEP_METERS = 500;
    /** A point that is closer than this to the line does not change the picture. */
    private static final double TOLERANCE_METERS = 4;
    /** A longer recording uses only every second, third, or later point. */
    private static final int MOST_POINTS = 20_000;
    private static final double METERS_PER_DEGREE = 111_195;

    static Route of(Track track, Category category) {
        List<Point> points = track.points();
        Direction[] directions = track.directions(category);
        int step = points.size() / MOST_POINTS + 1;
        List<Part> parts = new ArrayList<>();
        List<Point> line = new ArrayList<>();
        Direction direction = Direction.NONE;
        Point last = null;
        boolean paused = false;
        for (int i = 0; i < points.size(); i++) {
            Point point = points.get(i);
            paused |= point.startsPart();
            if (point.latitude() == null || i % step != 0 && i != points.size() - 1) {
                continue;
            }
            boolean isBreak = paused || last != null && Track.between(last, point) > LONGEST_STEP_METERS * step;
            if (isBreak || directions[i] != direction) {
                add(parts, direction, line);
                line = new ArrayList<>();
                if (!isBreak && last != null) {
                    line.add(last); // the two parts stay connected
                }
                direction = directions[i];
            }
            line.add(point);
            last = point;
            paused = false;
        }
        add(parts, direction, line);
        return new Route(parts);
    }

    private static void add(List<Part> parts, Direction direction, List<Point> line) {
        if (line.size() > 1) {
            parts.add(new Part(direction, simplified(line)));
        }
    }

    /** The Douglas-Peucker method keeps only the points that change the shape of the line. */
    private static List<double[]> simplified(List<Point> line) {
        double metersEast = METERS_PER_DEGREE * Math.cos(Math.toRadians(line.getFirst().latitude()));
        double[] x = line.stream().mapToDouble(point -> point.longitude() * metersEast).toArray();
        double[] y = line.stream().mapToDouble(point -> point.latitude() * METERS_PER_DEGREE).toArray();
        boolean[] keep = new boolean[line.size()];
        keep[0] = keep[line.size() - 1] = true;
        Deque<int[]> open = new ArrayDeque<>();
        open.push(new int[] {0, line.size() - 1});
        while (!open.isEmpty()) {
            int[] ends = open.pop();
            int farthest = -1;
            double most = TOLERANCE_METERS;
            for (int i = ends[0] + 1; i < ends[1]; i++) {
                double distance = Line2D.ptSegDist(x[ends[0]], y[ends[0]], x[ends[1]], y[ends[1]], x[i], y[i]);
                if (distance > most) {
                    most = distance;
                    farthest = i;
                }
            }
            if (farthest >= 0) {
                keep[farthest] = true;
                open.push(new int[] {ends[0], farthest});
                open.push(new int[] {farthest, ends[1]});
            }
        }
        List<double[]> kept = new ArrayList<>();
        for (int i = 0; i < line.size(); i++) {
            if (keep[i]) {
                kept.add(new double[] {rounded(line.get(i).latitude()), rounded(line.get(i).longitude())});
            }
        }
        return kept;
    }

    /** Five decimals are about 1 m. */
    private static double rounded(double degrees) {
        return Math.round(degrees * 100_000) / 100_000.0;
    }
}
