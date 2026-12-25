package bg.tues.garmin;

import bg.tues.garmin.Activity.Split;
import bg.tues.garmin.FileActivity.Totals;
import bg.tues.garmin.FitMessages.Message;
import bg.tues.garmin.Track.Point;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds the activities in a FIT file. The field numbers come from the official FIT profile. */
final class FitFile {

    private static final int SESSION = 18;
    private static final int RECORD = 20;
    private static final int ACTIVITY = 34;
    private static final int SPLIT_SUMMARY = 313;
    private static final int TRANSITION = 3;
    /** A triathlon has five. Each sport goes through all points again. */
    static final int MOST_SESSIONS = 20;

    /** FIT counts seconds from 31 December 1989. */
    private static final long FIRST_SECOND = Instant.parse("1989-12-31T00:00:00Z").getEpochSecond();
    private static final double DEGREES = Math.pow(2, 31) / 180;
    private static final int QUARTER = 15 * 60;
    private static final int LONGEST_OFFSET = 14 * 3600;

    private static final Map<Integer, String> PARTS = Map.of(
            1, "ASCENT_SPLIT", 2, "DESCENT_SPLIT", 28, "SKI_LIFT_SPLIT", 29, "SKI_RUN_SPLIT");

    private FitFile() {
    }

    /** Returns one activity per sport. A triathlon has several. */
    static List<FileActivity> read(byte[] content) {
        FitMessages file = FitMessages.read(content, Set.of(SESSION, RECORD, ACTIVITY, SPLIT_SUMMARY));
        List<Point> points = points(file.of(RECORD));
        List<Message> sessions = file.of(SESSION).stream().filter(session -> session.whole(5) != TRANSITION).toList();
        if (sessions.size() > MOST_SESSIONS) {
            throw new UnreadableFileException("The FIT file has too many sports");
        }
        List<FileActivity> activities = new ArrayList<>();
        for (Message session : sessions) {
            FileActivity activity = toActivity(session, points, offset(file.of(ACTIVITY)),
                    sessions.size() == 1 ? splits(file.of(SPLIT_SUMMARY)) : List.of());
            if (activity != null) {
                activities.add(activity);
            }
        }
        return activities;
    }

    private static FileActivity toActivity(Message session, List<Point> all, ZoneOffset offset, List<Split> splits) {
        Double startSecond = session.number(1, 2);
        if (startSecond == null && all.isEmpty()) {
            return null;
        }
        Instant start = startSecond == null ? all.getFirst().time() : time(startSecond.longValue());
        Double elapsed = session.number(1000, 7);
        Instant end = elapsed == null ? Instant.MAX : start.plusSeconds((long) Math.ceil(elapsed));
        var track = new Track(all.stream()
                .filter(point -> !point.time().isBefore(start) && !point.time().isAfter(end)).toList());
        var totals = new Totals(session.number(1000, 8), elapsed, session.number(1000, 59), session.number(100, 9),
                session.number(1, 22), session.number(1, 23),
                session.height(127, 71), session.height(128, 50),
                session.number(1000, 124, 14), session.number(1000, 125, 15), session.number(1, 11),
                session.number(1, 16), session.number(1, 17),
                session.number(DEGREES, 3), session.number(DEGREES, 4));
        return new FileActivity(null, ActivityTypes.ofFit(session.whole(5), session.whole(6)), start, offset, totals,
                splits, track);
    }

    private static List<Point> points(List<Message> records) {
        List<Point> points = new ArrayList<>();
        for (Message record : records) {
            Double second = record.number(1, FitMessages.TIMESTAMP);
            if (second != null && (points.isEmpty() || !time(second.longValue()).isBefore(points.getLast().time()))) {
                Double latitude = record.number(DEGREES, 0);
                Double longitude = record.number(DEGREES, 1);
                boolean isPlace = latitude != null && longitude != null && Math.abs(latitude) <= 90;
                points.add(new Point(time(second.longValue()), isPlace ? latitude : null, isPlace ? longitude : null,
                        record.height(78, 2), record.number(1, 3), false));
            }
        }
        return points;
    }

    /** The watch knows the local time, so the user's time zone is not needed. */
    private static ZoneOffset offset(List<Message> activities) {
        for (Message activity : activities) {
            Double utc = activity.number(1, FitMessages.TIMESTAMP);
            Double local = activity.number(1, 5);
            if (utc != null && local != null && Math.abs(local - utc) <= LONGEST_OFFSET) {
                return ZoneOffset.ofTotalSeconds((int) Math.round((local - utc) / QUARTER) * QUARTER);
            }
        }
        return null;
    }

    private static List<Split> splits(List<Message> summaries) {
        return summaries.stream()
                .filter(summary -> PARTS.containsKey(summary.whole(0)) && summary.whole(3) > 0)
                .map(summary -> new Split(PARTS.get(summary.whole(0)), summary.whole(3), summary.number(1000, 4),
                        summary.number(100, 5), summary.number(1, 8), summary.number(1, 9), summary.number(1000, 7)))
                .toList();
    }

    private static Instant time(long second) {
        return Instant.ofEpochSecond(FIRST_SECOND + second);
    }
}
