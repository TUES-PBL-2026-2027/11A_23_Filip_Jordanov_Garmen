package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.Route.Direction;
import bg.tues.garmin.RouteService.State;
import bg.tues.garmin.Track.Point;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

/** The line on the map, and where the app gets it. Needs no internet. */
class RouteTest {

    private static final long USER = 1;
    private static final String TILES = "https://tiles.example/{z}/{x}/{y}.png";

    private final RouteRepository repository = mock(RouteRepository.class);
    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final GarminService garmin = mock(GarminService.class);
    private final RouteService service = new RouteService(repository, activities, garmin, TILES);

    @Test
    void keepsOnlyThePointsThatChangeTheShape() {
        // North in a straight line, then a turn to the east.
        var points = new ArrayList<Point>();
        for (int i = 0; i <= 10; i++) {
            points.add(point(i, 42.0 + i * 0.0001, 23.0, 1000));
        }
        for (int i = 1; i <= 10; i++) {
            points.add(point(10 + i, 42.001, 23.0 + i * 0.0001, 1000));
        }

        var parts = Route.of(new Track(points), Category.CYCLING).parts();

        assertThat(parts).singleElement().satisfies(part -> assertThat(part.points())
                .containsExactly(new double[] {42.0, 23.0}, new double[] {42.001, 23.0}, new double[] {42.001, 23.001}));
    }

    @Test
    void drawsNoLineOverABreak() {
        var points = List.of(point(0, 42.0, 23.0, 1000), point(1, 42.0001, 23.0, 1000),
                point(2, 42.1, 23.0, 1000), point(3, 42.1001, 23.0, 1000), // 11 km away
                new Point(Instant.ofEpochSecond(4), 42.1002, 23.0, 1000.0, null, true), point(5, 42.1003, 23.0, 1000));

        assertThat(Route.of(new Track(points), Category.CYCLING).parts()).hasSize(3);
    }

    @Test
    void separatesLiftsAndRuns() {
        double[] heights = ExampleFiles.laps(2, 1500, 1900);
        var points = new ArrayList<Point>();
        for (int i = 0; i < heights.length; i++) {
            points.add(point(i, 42.0 + i * 0.0001, 23.0, heights[i]));
        }

        var parts = Route.of(new Track(points), Category.ALPINE).parts();

        assertThat(parts).extracting(Route.Part::direction)
                .containsExactly(Direction.UP, Direction.DOWN, Direction.UP, Direction.DOWN);
        // Each part starts where the one before ends.
        assertThat(parts.get(1).points().getFirst()).containsExactly(parts.get(0).points().getLast());
    }

    @Test
    void asksGarminOnceAndSavesTheRoute() throws IOException {
        have(activity(Source.GARMIN));
        when(repository.find(USER, "1")).thenReturn(Optional.empty());
        when(garmin.activityFile(USER, "1")).thenReturn(Optional.of(zip(ExampleFiles.gpx("cycling", ExampleFiles.START, ExampleFiles.laps(1, 1500, 1900)))));

        var answer = service.route(USER, "1").orElseThrow();

        assertThat(answer.state()).isEqualTo(State.READY);
        assertThat(answer.parts()).isNotEmpty();
        assertThat(answer.tiles()).isNull(); // the user did not allow the background
        verify(repository).save(USER, "1", new Route(answer.parts()));
    }

    @Test
    void givesTheBackgroundOnlyWithPermission() {
        have(activity(Source.GARMIN));
        var line = new Route.Part(Direction.NONE, List.of(new double[] {42, 23}, new double[] {42.1, 23}));
        when(repository.find(USER, "1")).thenReturn(Optional.of(new Route(List.of(line))));
        when(repository.isMapAllowed(USER)).thenReturn(true);

        assertThat(service.route(USER, "1").orElseThrow().tiles()).isEqualTo(TILES);
        verify(garmin, never()).activityFile(USER, "1");
    }

    @Test
    void reportsWhyThereIsNoRoute() {
        have(activity(Source.GARMIN));
        when(garmin.activityFile(USER, "1")).thenReturn(Optional.empty());
        assertThat(service.route(USER, "1").orElseThrow().state()).isEqualTo(State.UNAVAILABLE);
        verify(repository, never()).save(any(Long.class), any(), any());

        when(garmin.activityFile(USER, "1")).thenReturn(Optional.of(new byte[0]));
        assertThat(service.route(USER, "1").orElseThrow().state()).isEqualTo(State.NONE);
        verify(repository).save(USER, "1", Route.EMPTY); // so the app does not ask again

        have(activity(Source.FILE));
        assertThat(service.route(USER, "1").orElseThrow().state()).isEqualTo(State.NOT_SAVED);
        assertThat(service.route(USER, "unknown")).isEmpty();
    }

    private void have(Activity activity) {
        when(activities.findAll(USER)).thenReturn(List.of(activity));
    }

    private static Activity activity(Source source) {
        return new Activity("1", "Tour", "backcountry_skiing", Instant.parse("2026-01-17T07:00:00Z"),
                LocalDateTime.parse("2026-01-17T09:00:00"), 3000.0, null, null, null, null, null, Details.EMPTY,
                List.of(), null, null, source);
    }

    private static Point point(int second, double latitude, double longitude, double height) {
        return new Point(Instant.ofEpochSecond(second), latitude, longitude, height, null, false);
    }

    /** Garmin sends the file in a ZIP file. */
    private static byte[] zip(byte[] file) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("1_ACTIVITY.gpx"));
            zip.write(file);
        }
        return bytes.toByteArray();
    }
}
