package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import bg.tues.garmin.Activity.Split;
import bg.tues.garmin.Track.Point;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class FileReaderTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");

    @Test
    void calculatesWhatGpxDoesNotSay() {
        FileActivity file = GpxFile.read(ExampleFiles.gpx("resort_skiing_snowboarding_ws", ExampleFiles.START,
                ExampleFiles.laps(3, 1500, 1900))).getFirst();
        Activity activity = file.toActivity("1", file.type(), SOFIA);

        assertThat(activity.name()).isEqualTo("Morning in the snow");
        assertThat(activity.startedLocal()).isEqualTo(LocalDateTime.parse("2026-01-17T09:00"));
        assertThat(activity.durationSeconds()).isEqualTo(2400);
        assertThat(activity.distanceMeters()).isCloseTo(240 * 11.12, within(5.0));
        assertThat(activity.elevationGainMeters()).isCloseTo(1200, within(60.0));
        assertThat(activity.details().maxElevationMeters()).isEqualTo(1900);
        assertThat(activity.details().maxSpeed()).isCloseTo(1.11, within(0.01));
        assertThat(activity.details().latitude()).isEqualTo(42.0);
        assertThat(activity.maxHeartRate()).isEqualTo(149);
        Split runs = activity.runs().orElseThrow();
        assertThat(runs.count()).isEqualTo(3);
        assertThat(runs.descentMeters()).isCloseTo(1200, within(60.0));
        assertThat(activity.ownDistanceMeters()).isLessThan(activity.distanceMeters() * 0.6);
    }

    @Test
    void smallHeightErrorsAreNotClimbing() {
        double[] noise = new double[200];
        for (int i = 0; i < noise.length; i++) {
            noise[i] = 550 + (i % 2 == 0 ? 1.5 : -1.5);
        }
        assertThat(track(noise).climbMeters()).isZero();
    }

    @Test
    void pausesAndJumpsDoNotCount() {
        var track = new Track(List.of(point(0, 42.0, false), point(10, 42.0001, false),
                point(3600, 42.5, true), point(3610, 42.5001, false), point(3620, 43.5, false)));

        assertThat(track.recordedSeconds()).isEqualTo(30);
        assertThat(track.elapsedSeconds()).isEqualTo(3620);
        assertThat(track.distanceMeters()).isCloseTo(22.2, within(0.1));
    }

    @Test
    void refusesPlansAndDamagedFiles() {
        String plan = "<gpx><trk><trkseg><trkpt lat='1' lon='1'/><trkpt lat='2' lon='2'/></trkseg></trk></gpx>";
        assertThat(GpxFile.read(plan.getBytes(StandardCharsets.UTF_8))).isEmpty();

        byte[] fit = ExampleFiles.fit(13, 37);
        for (byte[] wrong : List.of("<gpx><trk>".getBytes(), "<html/>".getBytes(), "hello".getBytes(), new byte[0])) {
            assertThatThrownBy(() -> GpxFile.read(wrong)).isInstanceOf(UnreadableFileException.class);
        }
        assertThatThrownBy(() -> FitFile.read(Arrays.copyOf(fit, fit.length - 50)))
                .isInstanceOf(UnreadableFileException.class);
        fit[14 + 5] = (byte) 200; // too many fields
        assertThatThrownBy(() -> FitFile.read(fit)).isInstanceOf(UnreadableFileException.class);
    }

    @Test
    void gpxCannotReadFilesOnTheServer() {
        String attack = """
                <!DOCTYPE gpx [<!ENTITY secret SYSTEM "file:///etc/passwd">]>
                <gpx><trk><name>&secret;</name><trkseg>
                <trkpt lat="1" lon="1"><time>2026-01-01T10:00:00Z</time></trkpt>
                <trkpt lat="1" lon="1"><time>2026-01-01T10:01:00Z</time></trkpt></trkseg></trk></gpx>
                """;
        String name;
        try {
            name = GpxFile.read(attack.getBytes(StandardCharsets.UTF_8)).getFirst().name();
        } catch (UnreadableFileException e) {
            name = "";
        }
        assertThat(name).doesNotContain("root");
    }

    @Test
    void readsTheTotalsOfFit() {
        FileActivity file = FitFile.read(ExampleFiles.fit(13, 37)).getFirst();
        Activity activity = file.toActivity("1", file.type(), ZoneId.of("Asia/Tokyo"));

        assertThat(activity.type()).isEqualTo("backcountry_skiing");
        assertThat(activity.startedAt()).isEqualTo(ExampleFiles.START);
        assertThat(activity.startedLocal()).isEqualTo(LocalDateTime.parse("2026-01-17T09:00"));
        assertThat(activity.durationSeconds()).isEqualTo(3600);
        assertThat(activity.distanceMeters()).isEqualTo(10000);
        assertThat(activity.elevationGainMeters()).isEqualTo(800);
        assertThat(activity.calories()).isEqualTo(900);
        assertThat(activity.averageHeartRate()).isEqualTo(140);
        assertThat(activity.details().elapsedSeconds()).isEqualTo(4000);
        assertThat(activity.details().maxSpeed()).isEqualTo(14.5);
        assertThat(activity.details().latitude()).isEqualTo(42.12);
        assertThat(activity.details().longitude()).isEqualTo(-23.5);
        assertThat(activity.details().elevationLossMeters()).isNull();
        assertThat(activity.splits()).containsExactly(new Split("DESCENT_SPLIT", 3, 600.0, 4000.0, null, 790.0, null));
        assertThat(file.track().points()).extracting(Point::time)
                .containsExactly(ExampleFiles.START, ExampleFiles.START.plusSeconds(20));
        assertThat(file.track().highestMeters()).isEqualTo(1900);
    }

    @Test
    void asksWhenTheKindIsNotClear() {
        assertThat(ActivityTypes.ofFit(13, 0)).isNull();
        assertThat(ActivityTypes.ofFit(0, 0)).isNull();
        assertThat(ActivityTypes.ofFit(13, 38)).isEqualTo("resort_skiing");
        assertThat(ActivityTypes.ofFit(2, 8)).isEqualTo("mountain_biking");
        assertThat(ActivityTypes.ofFit(99, 0)).isEqualTo("other");
        assertThat(ActivityTypes.ofText("Alpine Skiing")).isNull();
        assertThat(ActivityTypes.ofText("BackcountrySki")).isEqualTo("backcountry_skiing");
        assertThat(ActivityTypes.ofText("MountainBikeRide")).isEqualTo("mountain_biking");
        assertThat(ActivityTypes.ofText("motorcycling")).isEqualTo("motorcycling");
        assertThat(ActivityTypes.ofText("9")).isNull();
        assertThat(Category.of("cyclocross")).isEqualTo(Category.CYCLING);
    }

    private static Track track(double... heights) {
        return GpxFile.read(ExampleFiles.gpx(null, ExampleFiles.START, heights)).getFirst().track();
    }

    private static Point point(long second, double latitude, boolean startsPart) {
        return new Point(ExampleFiles.START.plusSeconds(second), latitude, 23.0, null, null, startsPart);
    }
}
