package bg.tues.garmin;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Saves and reads activities. Until sign-in exists, they all belong to one local user. */
@Repository
public class ActivityRepository {

    private static final String LOCAL_USER = "local@localhost";
    private static final String LOCAL_CONNECTION = """
            SELECT c.id FROM data_connections c JOIN users u ON u.id = c.user_id
            WHERE u.email = 'local@localhost' AND c.source = 'GARMIN'
            """;

    private final JdbcTemplate jdbc;

    public ActivityRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Adds new activities, updates known ones, and remembers the sync time. All or nothing. */
    @Transactional
    public void saveSync(List<Activity> activities, Instant syncedAt) {
        long connectionId = createLocalConnection();
        jdbc.batchUpdate("""
                INSERT INTO activities (connection_id, external_id, name, activity_type, started_at,
                    duration_seconds, distance_meters, elevation_gain_meters, calories,
                    avg_heart_rate, max_heart_rate)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (connection_id, external_id) DO UPDATE SET
                    name = EXCLUDED.name,
                    activity_type = EXCLUDED.activity_type,
                    started_at = EXCLUDED.started_at,
                    duration_seconds = EXCLUDED.duration_seconds,
                    distance_meters = EXCLUDED.distance_meters,
                    elevation_gain_meters = EXCLUDED.elevation_gain_meters,
                    calories = EXCLUDED.calories,
                    avg_heart_rate = EXCLUDED.avg_heart_rate,
                    max_heart_rate = EXCLUDED.max_heart_rate
                """, activities, 100, (statement, activity) -> fill(statement, connectionId, activity));
        jdbc.update("UPDATE data_connections SET last_synced_at = ? WHERE id = ?", utc(syncedAt), connectionId);
    }

    public List<Activity> findNewest(int limit) {
        return jdbc.query("SELECT * FROM activities WHERE connection_id = (" + LOCAL_CONNECTION
                + ") ORDER BY started_at DESC, id DESC LIMIT ?", (row, number) -> toActivity(row), limit);
    }

    public int count() {
        return jdbc.queryForObject("SELECT count(*) FROM activities WHERE connection_id = ("
                + LOCAL_CONNECTION + ")", Integer.class);
    }

    public Optional<Instant> findLastSync() {
        return jdbc.query("SELECT last_synced_at FROM data_connections WHERE last_synced_at IS NOT NULL AND id = ("
                + LOCAL_CONNECTION + ")", (row, number) -> instant(row, "last_synced_at")).stream().findFirst();
    }

    private long createLocalConnection() {
        // "!" is not a valid password hash, so nobody can sign in as this user.
        jdbc.update("INSERT INTO users (email, password_hash) VALUES (?, '!') ON CONFLICT (lower(email)) DO NOTHING",
                LOCAL_USER);
        jdbc.update("""
                INSERT INTO data_connections (user_id, source)
                SELECT id, 'GARMIN' FROM users WHERE email = ?
                ON CONFLICT (user_id, source) DO NOTHING
                """, LOCAL_USER);
        return jdbc.queryForObject(LOCAL_CONNECTION, Long.class);
    }

    private static void fill(PreparedStatement statement, long connectionId, Activity activity) throws SQLException {
        statement.setLong(1, connectionId);
        statement.setString(2, activity.id());
        statement.setString(3, activity.name());
        statement.setString(4, activity.type());
        statement.setObject(5, utc(activity.startedAt()));
        statement.setLong(6, Math.round(activity.durationSeconds()));
        statement.setObject(7, activity.distanceMeters(), Types.DOUBLE);
        statement.setObject(8, activity.elevationGainMeters(), Types.DOUBLE);
        statement.setObject(9, rounded(activity.calories()), Types.INTEGER);
        statement.setObject(10, heartRate(activity.averageHeartRate()), Types.INTEGER);
        statement.setObject(11, heartRate(activity.maxHeartRate()), Types.INTEGER);
    }

    private static Activity toActivity(ResultSet row) throws SQLException {
        return new Activity(
                row.getString("external_id"),
                row.getString("name"),
                row.getString("activity_type"),
                instant(row, "started_at"),
                number(row, "duration_seconds"),
                number(row, "distance_meters"),
                number(row, "elevation_gain_meters"),
                number(row, "calories"),
                number(row, "avg_heart_rate"),
                number(row, "max_heart_rate"));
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
