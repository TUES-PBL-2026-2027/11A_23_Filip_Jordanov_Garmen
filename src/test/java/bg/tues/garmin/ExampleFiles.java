package bg.tues.garmin;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

/** Invented activity files for the tests. */
final class ExampleFiles {

    static final Instant START = Instant.parse("2026-01-17T07:00:00Z");

    private static final long FIT_START = START.getEpochSecond() - Instant.parse("1989-12-31T00:00:00Z").getEpochSecond();

    private ExampleFiles() {
    }

    /** One point per 10 seconds. Each point is 0.0001 degrees, or 11.1 m, north of the point before. */
    static byte[] gpx(String type, Instant start, double... heights) {
        var points = new StringBuilder();
        for (int i = 0; i < heights.length; i++) {
            points.append("""
                    <trkpt lat="%s" lon="23.4"><ele>%s</ele><time>%s</time><extensions><x:TrackPointExtension>
                    <x:hr>%d</x:hr></x:TrackPointExtension></extensions></trkpt>
                    """.formatted(42.0 + i * 0.0001, heights[i], start.plusSeconds(10L * i), 100 + i % 50));
        }
        return """
                <?xml version="1.0"?>
                <gpx xmlns="http://www.topografix.com/GPX/1/1" xmlns:x="http://example.com/x">
                <metadata><name>Not the name</name></metadata>
                <trk><name>Morning in the snow</name><link href="http://example.com"><type>text/html</type></link>
                %s<trkseg>%s</trkseg></trk></gpx>
                """.formatted(type == null ? "" : "<type>" + type + "</type>", points)
                .getBytes(StandardCharsets.UTF_8);
    }

    /** Goes up and down between the two heights, 10 m per point. Starts at the bottom. */
    static double[] laps(int laps, double low, double high) {
        int half = (int) ((high - low) / 10);
        double[] heights = new double[2 * half * laps + 1];
        for (int i = 0; i < heights.length; i++) {
            int step = i % (2 * half);
            heights[i] = low + 10 * (step <= half ? step : 2 * half - step);
        }
        return heights;
    }

    /** A tour of one hour and 10 km with one climb of 800 m. The watch is two hours ahead of UTC. */
    static byte[] fit(int sport, int subSport) {
        ByteBuffer data = ByteBuffer.allocate(2000).order(ByteOrder.LITTLE_ENDIAN);
        define(data, 0, 20, List.of(new int[] {253, 4, 0x86}, new int[] {0, 4, 0x85}, new int[] {1, 4, 0x85},
                new int[] {3, 1, 0x02}));
        data.put((byte) 0).putInt((int) FIT_START).putInt(semicircles(42.123456)).putInt(semicircles(-23.5))
                .put((byte) 120);
        // The second point has the time in its header: 5 bits of the seconds.
        define(data, 1, 20, List.of(new int[] {3, 1, 0x02}, new int[] {78, 4, 0x86}));
        data.put((byte) (0x80 | 1 << 5 | (int) (FIT_START + 20 & 0x1F))).put((byte) 0xFF).putInt((1900 + 500) * 5);

        define(data, 2, 18, List.of(new int[] {253, 4, 0x86}, new int[] {2, 4, 0x86}, new int[] {5, 1, 0x00},
                new int[] {6, 1, 0x00}, new int[] {7, 4, 0x86}, new int[] {8, 4, 0x86}, new int[] {9, 4, 0x86},
                new int[] {11, 2, 0x84}, new int[] {15, 2, 0x84}, new int[] {16, 1, 0x02}, new int[] {22, 2, 0x84},
                new int[] {23, 2, 0x84}, new int[] {110, 6, 0x07}));
        data.put((byte) 2).putInt((int) FIT_START + 4000).putInt((int) FIT_START).put((byte) sport).put((byte) subSport)
                .putInt(4_000_000).putInt(3_600_000).putInt(1_000_000).putShort((short) 900).putShort((short) 14_500)
                .put((byte) 140).putShort((short) 800).putShort((short) 0xFFFF)
                .put("Tour\0\0".getBytes(StandardCharsets.US_ASCII));

        define(data, 3, 313, List.of(new int[] {0, 1, 0x00}, new int[] {3, 2, 0x84}, new int[] {4, 4, 0x86},
                new int[] {5, 4, 0x86}, new int[] {9, 2, 0x84}));
        data.put((byte) 3).put((byte) 2).putShort((short) 3).putInt(600_000).putInt(400_000).putShort((short) 790);

        define(data, 4, 34, List.of(new int[] {253, 4, 0x86}, new int[] {5, 4, 0x86}));
        data.put((byte) 4).putInt((int) FIT_START + 4000).putInt((int) FIT_START + 4000 + 7200);

        int size = data.position();
        ByteBuffer file = ByteBuffer.allocate(14 + size + 2).order(ByteOrder.LITTLE_ENDIAN);
        file.put((byte) 14).put((byte) 0x20).putShort((short) 2100).putInt(size).put(".FIT".getBytes()).putShort((short) 0);
        return file.put(data.array(), 0, size).array();
    }

    /** @param fields the number, size, and type of each field */
    private static void define(ByteBuffer data, int slot, int message, List<int[]> fields) {
        data.put((byte) (0x40 | slot)).put((byte) 0).put((byte) 0).putShort((short) message).put((byte) fields.size());
        fields.forEach(field -> data.put((byte) field[0]).put((byte) field[1]).put((byte) field[2]));
    }

    private static int semicircles(double degrees) {
        return (int) Math.round(degrees * Math.pow(2, 31) / 180);
    }
}
