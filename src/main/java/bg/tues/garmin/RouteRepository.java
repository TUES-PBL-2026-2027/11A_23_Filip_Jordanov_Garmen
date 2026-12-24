package bg.tues.garmin;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** Saves the routes of activities, and whether the user allows the map background. */
@Repository
public class RouteRepository {

    private final JdbcClient jdbc;
    private final KeyVault vault;
    private final JsonMapper json;

    public RouteRepository(JdbcClient jdbc, KeyVault vault, JsonMapper json) {
        this.jdbc = jdbc;
        this.vault = vault;
        this.json = json;
    }

    public boolean isMapAllowed(long userId) {
        return jdbc.sql("SELECT map_allowed FROM users WHERE id = ?").param(userId).query(Boolean.class).single();
    }

    public void allowMap(long userId, boolean allowed) {
        jdbc.sql("UPDATE users SET map_allowed = ? WHERE id = ?").params(allowed, userId).update();
    }

    public Optional<Route> find(long userId, String activityId) {
        return jdbc.sql("""
                SELECT r.route FROM activity_routes r JOIN activities a ON a.id = r.activity_id
                JOIN data_connections c ON c.id = a.connection_id WHERE c.user_id = ? AND a.external_id = ?
                """).params(userId, activityId).query(byte[].class).optional()
                .map(saved -> json.readValue(vault.decrypt(saved), Route.class));
    }

    /** A saved route stays. */
    public void save(long userId, String activityId, Route route) {
        jdbc.sql("""
                INSERT INTO activity_routes (activity_id, route)
                SELECT a.id, ? FROM activities a JOIN data_connections c ON c.id = a.connection_id
                WHERE c.user_id = ? AND a.external_id = ?
                ON CONFLICT (activity_id) DO NOTHING
                """).params(vault.encrypt(json.writeValueAsString(route)), userId, activityId).update();
    }
}
