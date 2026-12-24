package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.Activity.Split;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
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
                .containsExactly("activities", "activity_splits", "daily_health", "data_connections", "users");
    }

    @Test
    void hasNoActivitiesBeforeTheFirstSync() {
        assertThat(activities.findAll()).isEmpty();
        assertThat(activities.count()).isZero();
        assertThat(activities.findLastSync()).isEmpty();
    }

    @Test
    void savesNewestActivitiesFirst() {
        var full = new Activity("2", "Ski", "resort_skiing", TUESDAY, local(TUESDAY), 1800.0, 5000.5, 40.0, 350.0,
                150.0, 172.0,
                new Details("Borovets", 2000.0, 1500.0, 900.0, 1300.0, 2300.0, 3.2, 23.5, 10.0, 114.5,
                        List.of(1.0, 2.0, 3.0, 4.0, 5.0)),
                List.of(new Split("SKI_LIFT_SPLIT", 11, 600.0, 2000.0, 880.0, 5.0, 5.5),
                        new Split("SKI_RUN_SPLIT", 11, 1200.0, 3000.5, 2.0, 895.0, 23.5)), null);
        activities.saveSync(List.of(activity("1", "Walk", MONDAY), full), TUESDAY);

        assertThat(activities.findAll()).containsExactly(full, activity("1", "Walk", MONDAY));
        assertThat(activities.count()).isEqualTo(2);
        assertThat(activities.findLastSync()).contains(TUESDAY);
    }

    @Test
    void updatesKnownActivityWithoutCopies() {
        activities.saveSync(List.of(activity("1", "Walk", MONDAY)), MONDAY);
        activities.saveSync(List.of(activity("1", "Long walk", MONDAY)), TUESDAY);

        assertThat(activities.findAll()).containsExactly(activity("1", "Long walk", MONDAY));
    }

    @Test
    void replacesOldSplits() {
        var ski = new Split("SKI_RUN_SPLIT", 11, null, null, null, null, null);
        activities.saveSync(List.of(withSplits(ski, new Split("SKI_LIFT_SPLIT", 11, null, null, null, null, null))), MONDAY);
        activities.saveSync(List.of(withSplits(ski)), TUESDAY);

        assertThat(activities.findAll()).singleElement()
                .satisfies(activity -> assertThat(activity.splits()).containsExactly(ski));
    }

    @Test
    void syncKeepsTheDayChoice() {
        activities.saveSync(List.of(activity("1", "Walk", MONDAY)), MONDAY);
        assertThat(activities.saveDayChoice("1", false)).isTrue();
        activities.saveSync(List.of(activity("1", "Long walk", MONDAY)), TUESDAY);
        assertThat(activities.findAll()).singleElement().extracting(Activity::dayChoice).isEqualTo(false);

        assertThat(activities.saveDayChoice("1", null)).isTrue();
        assertThat(activities.findAll()).singleElement().extracting(Activity::dayChoice).isNull();
        assertThat(activities.saveDayChoice("unknown", true)).isFalse();
    }

    @Test
    void savesFirstName() {
        assertThat(activities.findFirstName()).isEmpty();
        activities.saveSync(List.of(), MONDAY);
        activities.saveFirstName("Test");
        assertThat(activities.findFirstName()).contains("Test");
    }

    private static Activity withSplits(Split... splits) {
        return new Activity("1", "Ski", "resort_skiing", MONDAY, local(MONDAY), 600.0, null, null, null, null, null,
                Details.EMPTY, List.of(splits), null);
    }

    @Test
    void savesNothingWhenOneActivityFails() {
        var broken = new Activity("2", "Broken", "running", MONDAY, local(MONDAY), -5.0, null, null, null, null, null,
                Details.EMPTY, List.of(), null);

        assertThatThrownBy(() -> activities.saveSync(List.of(activity("1", "Walk", MONDAY), broken), MONDAY))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(activities.count()).isZero();
        assertThat(activities.findLastSync()).isEmpty();
    }

    private static Activity activity(String id, String name, Instant startedAt) {
        return new Activity(id, name, "walking", startedAt, local(startedAt), 600.0, null, null, null, null, null,
                Details.EMPTY, List.of(), null);
    }

    private static LocalDateTime local(Instant time) {
        return LocalDateTime.ofInstant(time, ZoneOffset.ofHours(2));
    }
}
