package bg.tues.garmin;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Saves the weather of activities, and whether the user allows the app to ask for it. */
@Repository
public class WeatherRepository {

    private final JdbcClient jdbc;

    public WeatherRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isAllowed(long userId) {
        return jdbc.sql("SELECT weather_allowed FROM users WHERE id = ?").param(userId).query(Boolean.class).single();
    }

    public void allow(long userId, boolean allowed) {
        jdbc.sql("UPDATE users SET weather_allowed = ? WHERE id = ?").params(allowed, userId).update();
    }

    public Optional<Weather> find(long userId, String activityId) {
        return jdbc.sql("""
                SELECT w.* FROM activity_weather w JOIN activities a ON a.id = w.activity_id
                JOIN data_connections c ON c.id = a.connection_id WHERE c.user_id = ? AND a.external_id = ?
                """).params(userId, activityId).query(Weather.class).optional();
    }

    public void save(long userId, String activityId, Weather weather) {
        jdbc.sql("""
                INSERT INTO activity_weather (activity_id, code, min_temperature, max_temperature, feels_like,
                    max_wind_kmh, max_gusts_kmh, rain_mm, snowfall_cm)
                SELECT a.id, :code, :min, :max, :feels, :wind, :gusts, :rain, :snow
                FROM activities a JOIN data_connections c ON c.id = a.connection_id
                WHERE c.user_id = :user AND a.external_id = :activity
                ON CONFLICT (activity_id) DO NOTHING
                """)
                .param("code", weather.code())
                .param("min", weather.minTemperature())
                .param("max", weather.maxTemperature())
                .param("feels", weather.feelsLike())
                .param("wind", weather.maxWindKmh())
                .param("gusts", weather.maxGustsKmh())
                .param("rain", weather.rainMm())
                .param("snow", weather.snowfallCm())
                .param("user", userId)
                .param("activity", activityId)
                .update();
    }
}
