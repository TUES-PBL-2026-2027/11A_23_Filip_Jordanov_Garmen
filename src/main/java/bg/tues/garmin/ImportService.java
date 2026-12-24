package bg.tues.garmin;

import bg.tues.garmin.Duplicates.Answer;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.springframework.stereotype.Service;

/** Adds activities from GPX and FIT files. The files themselves are not saved, only the totals and the route. */
@Service
public class ImportService {

    static final int LARGEST_FILE = 20 * 1024 * 1024;
    /** A small ZIP file can become huge, so all its files together have a limit too. */
    static final int LARGEST_CONTENT = 60 * 1024 * 1024;
    /** Each activity costs database work, so one upload cannot have any number of them. */
    static final int MOST_ACTIVITIES = 200;

    /** The page asks for the kind when it sees this. */
    static final String UNKNOWN_TYPE = "unknown";

    private static final Instant EARLIEST = Instant.parse("1980-01-01T00:00:00Z");
    private static final double LONGEST_SECONDS = Duration.ofDays(60).toSeconds();

    private final ActivityRepository repository;

    private final RouteRepository routes;

    public ImportService(ActivityRepository repository, RouteRepository routes) {
        this.repository = repository;
        this.routes = routes;
    }

    public enum Status { ADDED, KNOWN, MAYBE_KNOWN, NEEDS_TYPE, NO_ACTIVITY, UNREADABLE }

    /**
     * What happened to one activity, or to a file without one.
     *
     * @param part the page sends it back with the user's answer to a question
     * @param activity the one from the file
     * @param known the one that the user already has, or maybe has
     */
    public record Result(Status status, String part, ActivityRow activity, ActivityRow known) {

        static Result of(Status status) {
            return new Result(status, null, null, null);
        }
    }

    /**
     * The user's answers to the questions of the page.
     *
     * @param type the kind of activity, or null to use the kind from the file
     * @param part only this activity of the file, or null for all
     * @param isDifferent true when the user said that a similar activity is not the same one
     */
    public record Answers(String type, String part, boolean isDifferent) {
    }

    public List<Result> add(long userId, byte[] file, Answers answers, ZoneId zone) {
        List<Result> results = new ArrayList<>();
        int[] activitiesLeft = {MOST_ACTIVITIES};
        try {
            open(file, new int[] {LARGEST_CONTENT}, content -> {
                List<FileActivity> found = read(content);
                activitiesLeft[0] -= found.size();
                if (activitiesLeft[0] < 0) {
                    throw new UnreadableFileException("The file has too many activities");
                }
                if (found.isEmpty()) {
                    results.add(Result.of(Status.NO_ACTIVITY));
                }
                for (int i = 0; i < found.size(); i++) {
                    String id = id(content, i);
                    if (answers.part() == null || answers.part().equals(id)) {
                        results.add(add(userId, id, found.get(i), answers, zone));
                    }
                }
            });
        } catch (IOException | UnreadableFileException e) {
            results.add(Result.of(Status.UNREADABLE)); // the activities before the problem stay
        }
        return results.isEmpty() ? List.of(Result.of(Status.NO_ACTIVITY)) : results;
    }

    private Result add(long userId, String id, FileActivity found, Answers answers, ZoneId zone) {
        String type = answers.type() != null ? answers.type() : found.type();
        Activity activity = found.toActivity(id, type == null ? UNKNOWN_TYPE : type, zone);
        if (activity.startedAt().isBefore(EARLIEST) || activity.startedAt().isAfter(Instant.now().plusSeconds(86_400))
                || activity.durationSeconds() < 1 || activity.details().elapsedSeconds() > LONGEST_SECONDS) {
            return Result.of(Status.UNREADABLE);
        }
        ActivityRow row = ActivityRow.of(activity, true);
        if (type == null) {
            // Without a kind, only a sure match helps. The others wait for the answer.
            var same = Duplicates.find(activity, repository.findAll(userId))
                    .filter(match -> match.answer() == Answer.SAME);
            same.ifPresent(match -> addRoute(userId, match.activity(), found));
            return same.map(match -> new Result(Status.KNOWN, id, row, ActivityRow.of(match.activity(), true)))
                    .orElse(new Result(Status.NEEDS_TYPE, id, row, null));
        }
        var known = repository.saveFromFile(userId, activity, answers.isDifferent());
        if (known.isEmpty()) {
            routes.save(userId, id, Route.of(found.track(), activity.category()));
            return new Result(Status.ADDED, id, row, null);
        }
        boolean isSame = known.get().answer() == Answer.SAME;
        if (isSame) {
            addRoute(userId, known.get().activity(), found);
        }
        return new Result(isSame ? Status.KNOWN : Status.MAYBE_KNOWN, id, row,
                ActivityRow.of(known.get().activity(), true));
    }

    /** A file also gives the route of an activity that the user has already, if it is not saved yet. */
    private void addRoute(long userId, Activity known, FileActivity found) {
        Route route = Route.of(found.track(), known.category());
        if (!route.parts().isEmpty()) {
            routes.save(userId, known.id(), route);
        }
    }

    /** All recorded points of a file, for the map. A triathlon has several activities in one file. */
    static Track recordedTrack(byte[] file) throws IOException {
        List<Track.Point> points = new ArrayList<>();
        open(file, new int[] {LARGEST_CONTENT},
                content -> read(content).forEach(found -> points.addAll(found.track().points())));
        return new Track(points);
    }

    private interface Reader {
        void read(byte[] content);
    }

    /** Garmin puts a downloaded FIT file into a ZIP file. Strava sends .fit.gz and .gpx.gz files. */
    private static void open(byte[] content, int[] bytesLeft, Reader reader) throws IOException {
        if (startsWith(content, 0x1F, 0x8B)) {
            try (var gzip = new GZIPInputStream(new ByteArrayInputStream(content))) {
                reader.read(unpack(gzip, bytesLeft));
            }
        } else if (startsWith(content, 'P', 'K')) {
            try (var zip = new ZipInputStream(new ByteArrayInputStream(content))) {
                for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                    String name = entry.getName().toLowerCase(Locale.ROOT);
                    if (name.endsWith(".gz")) {
                        try (var gzip = new GZIPInputStream(new ByteArrayInputStream(unpack(zip, bytesLeft)))) {
                            reader.read(unpack(gzip, bytesLeft));
                        }
                    } else if (name.endsWith(".fit") || name.endsWith(".gpx")) {
                        reader.read(unpack(zip, bytesLeft));
                    } else {
                        discard(zip, bytesLeft);
                    }
                }
            }
        } else {
            reader.read(content);
        }
    }

    private static byte[] unpack(InputStream stream, int[] bytesLeft) throws IOException {
        byte[] content = stream.readNBytes(bytesLeft[0] + 1);
        bytesLeft[0] -= content.length;
        if (bytesLeft[0] < 0) {
            throw new UnreadableFileException("The unpacked file is too large");
        }
        return content;
    }

    /**
     * The app skips other files, but ZIP has to unpack them to reach the next one. So they count too, or a tiny
     * ZIP file could keep the server busy for a long time.
     */
    private static void discard(InputStream stream, int[] bytesLeft) throws IOException {
        byte[] buffer = new byte[8192];
        for (int read = stream.read(buffer); read >= 0; read = stream.read(buffer)) {
            bytesLeft[0] -= read;
            if (bytesLeft[0] < 0) {
                throw new UnreadableFileException("The unpacked file is too large");
            }
        }
    }

    private static List<FileActivity> read(byte[] content) {
        return FitMessages.isFit(content) ? FitFile.read(content) : GpxFile.read(content);
    }

    private static boolean startsWith(byte[] content, int first, int second) {
        return content.length > 1 && content[0] == (byte) first && content[1] == (byte) second;
    }

    private static String id(byte[] content, int index) {
        return "file-" + HexFormat.of().formatHex(Hashes.sha256(content), 0, 10) + (index == 0 ? "" : "-" + index);
    }
}
