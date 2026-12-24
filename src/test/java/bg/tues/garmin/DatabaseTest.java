package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Starts the app against a temporary PostgreSQL database. Needs Docker. */
@SpringBootTest
@Testcontainers
class DatabaseTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

    private static final Instant MONDAY = Instant.parse("2026-12-21T05:00:00Z");
    private static final Instant TUESDAY = Instant.parse("2026-12-22T05:00:00Z");

    @Autowired
    StatusRepository repository;

    @Autowired
    ActivityRepository activities;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void deleteUsers() {
        jdbc.update("DELETE FROM users");
    }

    @Test
    void createsTablesOnStart() {
        assertThat(repository.findTables())
                .containsExactly("activities", "daily_health", "data_connections", "users");
    }

    @Test
    void hasNoActivitiesBeforeTheFirstSync() {
        assertThat(activities.findNewest(10)).isEmpty();
        assertThat(activities.count()).isZero();
        assertThat(activities.findLastSync()).isEmpty();
    }

    @Test
    void savesNewestActivitiesFirst() {
        var full = new Activity("2", "Run", "running", TUESDAY, 1800.0, 5000.5, 40.0, 350.0, 150.0, 172.0);
        activities.saveSync(List.of(activity("1", "Walk", MONDAY), full), TUESDAY);

        assertThat(activities.findNewest(10)).containsExactly(full, activity("1", "Walk", MONDAY));
        assertThat(activities.findNewest(1)).containsExactly(full);
        assertThat(activities.count()).isEqualTo(2);
        assertThat(activities.findLastSync()).contains(TUESDAY);
    }

    @Test
    void updatesKnownActivityWithoutCopies() {
        activities.saveSync(List.of(activity("1", "Walk", MONDAY)), MONDAY);
        activities.saveSync(List.of(activity("1", "Long walk", MONDAY)), TUESDAY);

        assertThat(activities.findNewest(10)).containsExactly(activity("1", "Long walk", MONDAY));
    }

    @Test
    void savesNothingWhenOneActivityFails() {
        var broken = new Activity("2", "Broken", "running", MONDAY, -5.0, null, null, null, null, null);

        assertThatThrownBy(() -> activities.saveSync(List.of(activity("1", "Walk", MONDAY), broken), MONDAY))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(activities.count()).isZero();
        assertThat(activities.findLastSync()).isEmpty();
    }

    private static Activity activity(String id, String name, Instant startedAt) {
        return new Activity(id, name, "walking", startedAt, 600.0, null, null, null, null, null);
    }
}
