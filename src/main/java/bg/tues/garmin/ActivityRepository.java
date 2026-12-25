package bg.tues.garmin;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.Activity.Split;
import bg.tues.garmin.Duplicates.Answer;
import bg.tues.garmin.Duplicates.Match;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Saves and reads activities. Every method needs the id of the user who owns them. */
@Repository
public class ActivityRepository {

    private static final String OF_USER =
            " connection_id IN (SELECT id FROM data_connections WHERE user_id = :user) ";

    /** The columns that a sync writes. Each one has a value with the same name in {@link #values}. */
    private static final List<String> COLUMNS = List.of(
            "name", "activity_type", "started_at", "started_local", "duration_seconds", "distance_meters",
            "elevation_gain_meters", "calories", "avg_heart_rate", "max_heart_rate", "location",
            "elapsed_seconds", "moving_seconds", "elevation_loss_meters", "min_elevation_meters",
            "max_elevation_meters", "avg_speed_mps", "max_speed_mps", "steps", "training_load",
            "hr_zone_1_seconds", "hr_zone_2_seconds", "hr_zone_3_seconds", "hr_zone_4_seconds",
            "hr_zone_5_seconds", "latitude", "longitude");

    private static final String SAVE_ACTIVITY = "INSERT INTO activities (connection_id, external_id, "
            + String.join(", ", COLUMNS) + ") VALUES (:connection_id, :external_id, "
            + COLUMNS.stream().map(column -> ":" + column).collect(Collectors.joining(", "))
            + ") ON CONFLICT (connection_id, external_id) DO UPDATE SET "
            + COLUMNS.stream().map(column -> column + " = EXCLUDED." + column).collect(Collectors.joining(", "));

    private static final String DELETE_SPLITS = """
            DELETE FROM activity_splits WHERE activity_id =
                (SELECT id FROM activities WHERE connection_id = :connection_id AND external_id = :external_id)
            """;

    private static final String SAVE_SPLIT = """
            INSERT INTO activity_splits (activity_id, split_type, split_count, duration_seconds,
                distance_meters, ascent_meters, descent_meters, max_speed_mps)
            SELECT id, :split_type, :split_count, :duration, :distance, :ascent, :descent, :max_speed
            FROM activities WHERE connection_id = :connection_id AND external_id = :external_id
            ON CONFLICT (activity_id, split_type) DO NOTHING
            """;

    /** The activity from the file becomes the one from Garmin, so its notes, gear, and own name stay. */
    private static final String REPLACE_FILE = """
            UPDATE activities SET connection_id = ?, external_id = ? WHERE external_id = ? AND connection_id =
                (SELECT id FROM data_connections WHERE user_id = ? AND source = 'FILE')
            """;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    public ActivityRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
    }

    /** Adds new activities, updates known ones, and remembers the sync time. All or nothing. */
    @Transactional
    public void saveSync(long userId, List<Activity> activities, Instant syncedAt) {
        long connectionId = jdbc.queryForObject(
                "SELECT id FROM data_connections WHERE user_id = ? AND source = 'GARMIN'", Long.class, userId);
        replaceFiles(userId, connectionId, activities);
        save(connectionId, activities);
        jdbc.update("UPDATE data_connections SET last_synced_at = ? WHERE id = ?", utc(syncedAt), connectionId);
    }

    private void replaceFiles(long userId, long connectionId, List<Activity> activities) {
        Map<Source, List<Activity>> known = findAll(userId).stream().collect(Collectors.groupingBy(Activity::source));
        List<Activity> files = new ArrayList<>(known.getOrDefault(Source.FILE, List.of()));
        Set<String> synced = known.getOrDefault(Source.GARMIN, List.of()).stream().map(Activity::id)
                .collect(Collectors.toSet());
        for (Activity activity : activities) {
            if (files.isEmpty()) {
                return;
            }
            if (!synced.contains(activity.id())) {
                Duplicates.find(activity, files).filter(match -> match.answer() == Answer.SAME).ifPresent(match -> {
                    jdbc.update(REPLACE_FILE, connectionId, activity.id(), match.activity().id(), userId);
                    files.remove(match.activity());
                });
            }
        }
    }

    /**
     * Saves an activity from a file. If the user has the same one, or maybe the same one, it returns that one and
     * saves nothing.
     *
     * @param isDifferent the user already said that it is not the same
     */
    @Transactional
    public Optional<Match> saveFromFile(long userId, Activity activity, boolean isDifferent) {
        // This also locks the row, so two uploads at the same time cannot add the same activity.
        long connectionId = jdbc.queryForObject("""
                INSERT INTO data_connections (user_id, source) VALUES (?, 'FILE')
                ON CONFLICT (user_id, source) DO UPDATE SET source = EXCLUDED.source RETURNING id
                """, Long.class, userId);
        List<Activity> known = findAll(userId);
        Optional<Match> match = known.stream().filter(other -> other.id().equals(activity.id())).findFirst()
                .map(sameFile -> new Match(Answer.SAME, sameFile))
                .or(() -> isDifferent ? Optional.empty() : Duplicates.find(activity, known));
        if (match.isEmpty()) {
            save(connectionId, List.of(activity));
        }
        return match;
    }

    /** Returns false when the user has no such activity from a file. */
    public boolean deleteFromFile(long userId, String activityId) {
        return jdbc.update("""
                DELETE FROM activities WHERE external_id = ? AND connection_id =
                    (SELECT id FROM data_connections WHERE user_id = ? AND source = 'FILE')
                """, activityId, userId) > 0;
    }

    private void save(long connectionId, List<Activity> activities) {
        var rows = new ArrayList<MapSqlParameterSource>();
        var splits = new ArrayList<MapSqlParameterSource>();
        for (Activity activity : activities) {
            rows.add(key(connectionId, activity).addValues(values(activity)));
            for (Split split : activity.splits()) {
                splits.add(key(connectionId, activity).addValues(values(split)));
            }
        }
        named.batchUpdate(SAVE_ACTIVITY, rows.toArray(MapSqlParameterSource[]::new));
        named.batchUpdate(DELETE_SPLITS, rows.toArray(MapSqlParameterSource[]::new));
        named.batchUpdate(SAVE_SPLIT, splits.toArray(MapSqlParameterSource[]::new));
    }

    /** Reads all activities, newest first. */
    public List<Activity> findAll(long userId) {
        var user = new MapSqlParameterSource("user", userId);
        Map<Long, List<Split>> splits = new HashMap<>();
        named.query("SELECT s.* FROM activity_splits s JOIN activities a ON a.id = s.activity_id WHERE a."
                + OF_USER.strip() + " ORDER BY s.split_type", user,
                row -> {
                    splits.computeIfAbsent(row.getLong("activity_id"), id -> new ArrayList<>()).add(toSplit(row));
                });
        return named.query("""
                SELECT a.*, c.source FROM activities a JOIN data_connections c ON c.id = a.connection_id
                WHERE c.user_id = :user ORDER BY a.started_at DESC, a.id DESC
                """, user,
                (row, number) -> toActivity(row, splits.getOrDefault(row.getLong("id"), List.of())));
    }

    public int count(long userId) {
        return named.queryForObject("SELECT count(*) FROM activities WHERE" + OF_USER,
                new MapSqlParameterSource("user", userId), Integer.class);
    }

    public Optional<Instant> findLastSync(long userId) {
        return jdbc.query("SELECT last_synced_at FROM data_connections WHERE last_synced_at IS NOT NULL"
                + " AND source = 'GARMIN' AND user_id = ?",
                (row, number) -> instant(row, "last_synced_at"), userId).stream().findFirst();
    }

    /** Saves the user's own choice. Returns false when the user has no such activity. */
    public boolean saveDayChoice(long userId, String activityId, Boolean choice) {
        return update("counts_as_day = :value::boolean", userId, activityId, choice);
    }

    /** @param name null brings back the name from Garmin */
    public boolean saveOwnName(long userId, String activityId, String name) {
        return update("own_name = :value::text", userId, activityId, name);
    }

    /** An empty value lets the app find the resort again. */
    public boolean saveOwnResort(long userId, String activityId, String name) {
        return update("own_resort = :value::text", userId, activityId, name);
    }

    /** The user's own resort names, by activity id. */
    public Map<String, String> resortChoices(long userId) {
        Map<String, String> choices = new HashMap<>();
        jdbc.query("""
                SELECT external_id, own_resort FROM activities WHERE own_resort IS NOT NULL AND connection_id IN
                    (SELECT id FROM data_connections WHERE user_id = ?)
                """, row -> {
            choices.put(row.getString("external_id"), row.getString("own_resort"));
        }, userId);
        return choices;
    }

    private boolean update(String change, long userId, String activityId, Object value) {
        return named.update("UPDATE activities SET " + change + " WHERE external_id = :id AND" + OF_USER,
                new MapSqlParameterSource("id", activityId).addValue("user", userId).addValue("value", value)) > 0;
    }

    private static MapSqlParameterSource key(long connectionId, Activity activity) {
        return new MapSqlParameterSource("connection_id", connectionId).addValue("external_id", activity.id());
    }

    private static Map<String, Object> values(Activity activity) {
        Details details = activity.details();
        Map<String, Object> values = new HashMap<>();
        values.put("name", activity.name());
        values.put("activity_type", activity.type());
        values.put("started_at", utc(activity.startedAt()));
        values.put("started_local", activity.startedLocal());
        values.put("duration_seconds", rounded(activity.durationSeconds()));
        values.put("distance_meters", activity.distanceMeters());
        values.put("elevation_gain_meters", activity.elevationGainMeters());
        values.put("calories", rounded(activity.calories()));
        values.put("avg_heart_rate", heartRate(activity.averageHeartRate()));
        values.put("max_heart_rate", heartRate(activity.maxHeartRate()));
        values.put("location", details.location());
        values.put("elapsed_seconds", rounded(details.elapsedSeconds()));
        values.put("moving_seconds", rounded(details.movingSeconds()));
        values.put("elevation_loss_meters", details.elevationLossMeters());
        values.put("min_elevation_meters", details.minElevationMeters());
        values.put("max_elevation_meters", details.maxElevationMeters());
        values.put("avg_speed_mps", details.averageSpeed());
        values.put("max_speed_mps", details.maxSpeed());
        values.put("steps", rounded(details.steps()));
        values.put("training_load", details.trainingLoad());
        for (int zone = 1; zone <= 5; zone++) {
            List<Double> zones = details.heartRateZoneSeconds();
            values.put("hr_zone_" + zone + "_seconds", zones.size() < zone ? null : rounded(zones.get(zone - 1)));
        }
        values.put("latitude", details.latitude());
        values.put("longitude", details.longitude());
        return values;
    }

    private static Map<String, Object> values(Split split) {
        Map<String, Object> values = new HashMap<>();
        values.put("split_type", split.type());
        values.put("split_count", split.count());
        values.put("duration", split.durationSeconds());
        values.put("distance", split.distanceMeters());
        values.put("ascent", split.ascentMeters());
        values.put("descent", split.descentMeters());
        values.put("max_speed", split.maxSpeed());
        return values;
    }

    private static Activity toActivity(ResultSet row, List<Split> splits) throws SQLException {
        Instant startedAt = instant(row, "started_at");
        LocalDateTime startedLocal = row.getObject("started_local", LocalDateTime.class);
        return new Activity(
                row.getString("external_id"),
                row.getString("name"),
                row.getString("activity_type"),
                startedAt,
                startedLocal != null ? startedLocal : LocalDateTime.ofInstant(startedAt, ZoneOffset.UTC),
                number(row, "duration_seconds"),
                number(row, "distance_meters"),
                number(row, "elevation_gain_meters"),
                number(row, "calories"),
                number(row, "avg_heart_rate"),
                number(row, "max_heart_rate"),
                toDetails(row),
                splits,
                row.getObject("counts_as_day", Boolean.class),
                row.getString("own_name"),
                Source.valueOf(row.getString("source")));
    }

    private static Details toDetails(ResultSet row) throws SQLException {
        List<Double> zones = new ArrayList<>();
        for (int zone = 1; zone <= 5; zone++) {
            zones.add(number(row, "hr_zone_" + zone + "_seconds"));
        }
        return new Details(
                row.getString("location"),
                number(row, "elapsed_seconds"),
                number(row, "moving_seconds"),
                number(row, "elevation_loss_meters"),
                number(row, "min_elevation_meters"),
                number(row, "max_elevation_meters"),
                number(row, "avg_speed_mps"),
                number(row, "max_speed_mps"),
                number(row, "steps"),
                number(row, "training_load"),
                zones.stream().anyMatch(Objects::isNull) ? List.of() : List.copyOf(zones),
                number(row, "latitude"),
                number(row, "longitude"));
    }

    private static Split toSplit(ResultSet row) throws SQLException {
        return new Split(
                row.getString("split_type"),
                row.getInt("split_count"),
                number(row, "duration_seconds"),
                number(row, "distance_meters"),
                number(row, "ascent_meters"),
                number(row, "descent_meters"),
                number(row, "max_speed_mps"));
    }

    private static Integer rounded(Double value) {
        return value == null ? null : (int) Math.round(value);
    }

    /** A heart rate of 0 means that the watch did not measure it. */
    private static Integer heartRate(Double value) {
        Integer rate = rounded(value);
        return rate == null || rate == 0 ? null : rate;
    }

    private static Double number(ResultSet row, String column) throws SQLException {
        double value = row.getDouble(column);
        return row.wasNull() ? null : value;
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        return row.getObject(column, OffsetDateTime.class).toInstant();
    }

    private static OffsetDateTime utc(Instant time) {
        return time.atOffset(ZoneOffset.UTC);
    }
}
