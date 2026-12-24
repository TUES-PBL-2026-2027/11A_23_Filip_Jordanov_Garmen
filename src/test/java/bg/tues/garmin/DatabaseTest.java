package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.Activity.Split;
import bg.tues.garmin.GearService.Question;
import bg.tues.garmin.NoteRepository.Note;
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
@SpringBootTest(properties = "kinora.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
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

    @Autowired
    AccountRepository accounts;

    @Autowired
    GearService gear;

    @Autowired
    NoteRepository notes;

    @Autowired
    WeatherRepository weather;

    private long user;

    @BeforeEach
    void createUser() {
        jdbc.update("DELETE FROM users");
        user = newUser("test@example.com");
    }

    @Test
    void createsTablesOnStart() {
        assertThat(repository.findTables())
                .containsExactly("activities", "activity_gear", "activity_routes", "activity_splits", "activity_weather", "cards",
                        "daily_health", "data_connections", "failed_attempts", "gear", "goals", "race_groups", "race_members", "spring_session", "spring_session_attributes", "tabs", "user_credentials", "users");
    }

    @Test
    void hasNoActivitiesBeforeTheFirstSync() {
        assertThat(activities.findAll(user)).isEmpty();
        assertThat(activities.count(user)).isZero();
        assertThat(activities.findLastSync(user)).isEmpty();
    }

    @Test
    void savesNewestActivitiesFirst() {
        var full = new Activity("2", "Ski", "resort_skiing", TUESDAY, local(TUESDAY), 1800.0, 5000.5, 40.0, 350.0,
                150.0, 172.0,
                new Details("Borovets", 2000.0, 1500.0, 900.0, 1300.0, 2300.0, 3.2, 23.5, 10.0, 114.5,
                        List.of(1.0, 2.0, 3.0, 4.0, 5.0), 42.27, 23.61),
                List.of(new Split("SKI_LIFT_SPLIT", 11, 600.0, 2000.0, 880.0, 5.0, 5.5),
                        new Split("SKI_RUN_SPLIT", 11, 1200.0, 3000.5, 2.0, 895.0, 23.5)), null, null);
        activities.saveSync(user, List.of(activity("1", "Walk", MONDAY), full), TUESDAY);

        assertThat(activities.findAll(user)).containsExactly(full, activity("1", "Walk", MONDAY));
        assertThat(activities.count(user)).isEqualTo(2);
        assertThat(activities.findLastSync(user)).contains(TUESDAY);
    }

    @Test
    void updatesKnownActivityWithoutCopies() {
        activities.saveSync(user, List.of(activity("1", "Walk", MONDAY)), MONDAY);
        activities.saveSync(user, List.of(activity("1", "Long walk", MONDAY)), TUESDAY);

        assertThat(activities.findAll(user)).containsExactly(activity("1", "Long walk", MONDAY));
    }

    @Test
    void replacesOldSplits() {
        var ski = new Split("SKI_RUN_SPLIT", 11, null, null, null, null, null);
        activities.saveSync(user, List.of(withSplits(ski, new Split("SKI_LIFT_SPLIT", 11, null, null, null, null, null))), MONDAY);
        activities.saveSync(user, List.of(withSplits(ski)), TUESDAY);

        assertThat(activities.findAll(user)).singleElement()
                .satisfies(activity -> assertThat(activity.splits()).containsExactly(ski));
    }

    @Test
    void syncKeepsTheDayChoice() {
        activities.saveSync(user, List.of(activity("1", "Walk", MONDAY)), MONDAY);
        assertThat(activities.saveDayChoice(user, "1", false)).isTrue();
        activities.saveSync(user, List.of(activity("1", "Long walk", MONDAY)), TUESDAY);
        assertThat(activities.findAll(user)).singleElement().extracting(Activity::dayChoice).isEqualTo(false);

        assertThat(activities.saveDayChoice(user, "1", null)).isTrue();
        assertThat(activities.findAll(user)).singleElement().extracting(Activity::dayChoice).isNull();
        assertThat(activities.saveDayChoice(user, "unknown", true)).isFalse();
    }

    @Test
    void ownNameSurvivesSyncAndCanBeRemoved() {
        activities.saveSync(user, List.of(activity("1", "Walk", MONDAY)), MONDAY);
        assertThat(activities.saveOwnName(user, "1", "Race day")).isTrue();
        activities.saveSync(user, List.of(activity("1", "Long walk", MONDAY)), TUESDAY);
        assertThat(activities.findAll(user).getFirst().displayName()).isEqualTo("Race day");

        activities.saveOwnName(user, "1", null);
        assertThat(activities.findAll(user).getFirst().displayName()).isEqualTo("Long walk");
    }

    @Test
    void usersCannotSeeOrChangeOtherData() {
        activities.saveSync(user, List.of(activity("1", "Walk", MONDAY)), MONDAY);
        gear.save(user, null, "Boots", List.of(Category.OTHER));
        long boots = gear.totals(user).getFirst().gear().id();
        long stranger = newUser("stranger@example.com");

        assertThat(activities.findAll(stranger)).isEmpty();
        assertThat(activities.count(stranger)).isZero();
        assertThat(activities.saveDayChoice(stranger, "1", true)).isFalse();
        assertThat(activities.saveOwnName(stranger, "1", "Stolen")).isFalse();
        assertThat(gear.totals(stranger)).isEmpty();
        assertThat(gear.save(stranger, boots, "Stolen", List.of(Category.OTHER))).isFalse();
        assertThat(gear.answer(stranger, "1", boots, true)).isFalse();
        assertThat(gear.delete(stranger, boots)).isFalse();
        assertThat(activities.findAll(user)).containsExactly(activity("1", "Walk", MONDAY));
    }

    @Test
    void notesSurviveSyncAndBelongToOneUser() {
        activities.saveSync(user, List.of(activity("1", "Walk", MONDAY)), MONDAY);
        var note = new Note("My first race", "https://example.com/results");
        long stranger = newUser("stranger@example.com");

        assertThat(notes.find(user, "1")).contains(new Note(null, null));
        assertThat(notes.save(user, "1", note)).isTrue();
        activities.saveSync(user, List.of(activity("1", "Walk", MONDAY)), TUESDAY);

        assertThat(notes.find(user, "1")).contains(note);
        assertThat(notes.find(stranger, "1")).isEmpty();
        assertThat(notes.save(stranger, "1", note)).isFalse();
    }

    @Test
    void savesWeatherForItsOwner() {
        activities.saveSync(user, List.of(activity("1", "Walk", MONDAY)), MONDAY);
        var snow = new Weather(73, -5.5, -1.0, -11.0, 20.0, null, 0.0, 2.1);
        long stranger = newUser("stranger@example.com");
        weather.save(stranger, "1", snow);
        assertThat(weather.find(user, "1")).isEmpty();

        weather.save(user, "1", snow);

        assertThat(weather.find(user, "1")).contains(snow);
        assertThat(weather.find(stranger, "1")).isEmpty();
        assertThat(weather.isAllowed(user)).isFalse();
        weather.allow(user, true);
        assertThat(weather.isAllowed(user)).isTrue();
        assertThat(weather.isAllowed(stranger)).isFalse();
    }

    @Test
    void countsGearOnlyAfterTheUserConfirms() {
        activities.saveSync(user, List.of(activity("1", "Walk", MONDAY), activity("2", "Walk", TUESDAY)), TUESDAY);
        gear.save(user, null, "Boots", List.of(Category.OTHER));
        gear.save(user, null, "Skis", List.of(Category.ALPINE));
        long boots = gear.totals(user).getFirst().gear().id();

        assertThat(gear.questions(user, activity("1", "Walk", MONDAY))).containsExactly(new Question(boots, "Boots", null));
        assertThat(gear.totals(user).getFirst().days()).isZero();

        gear.answer(user, "1", boots, true);
        gear.answer(user, "2", boots, false);
        assertThat(gear.totals(user).getFirst().days()).isEqualTo(1);
        assertThat(gear.totals(user).getFirst().seconds()).isEqualTo(600);

        gear.answer(user, "1", boots, null);
        assertThat(gear.totals(user).getFirst().days()).isZero();
        assertThat(gear.save(user, null, " ", List.of(Category.ALPINE))).isFalse();
        assertThat(gear.save(user, null, "No sport", List.of())).isFalse();
    }

    private long newUser(String email) {
        long id = accounts.create(email, "Test", "hash");
        accounts.saveGarminKey(id, new byte[] {1});
        return id;
    }

    private static Activity withSplits(Split... splits) {
        return new Activity("1", "Ski", "resort_skiing", MONDAY, local(MONDAY), 600.0, null, null, null, null, null,
                Details.EMPTY, List.of(splits), null, null);
    }

    @Test
    void savesNothingWhenOneActivityFails() {
        var broken = new Activity("2", "Broken", "running", MONDAY, local(MONDAY), -5.0, null, null, null, null, null,
                Details.EMPTY, List.of(), null, null);

        assertThatThrownBy(() -> activities.saveSync(user, List.of(activity("1", "Walk", MONDAY), broken), MONDAY))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(activities.count(user)).isZero();
        assertThat(activities.findLastSync(user)).isEmpty();
    }

    private static Activity activity(String id, String name, Instant startedAt) {
        return new Activity(id, name, "walking", startedAt, local(startedAt), 600.0, null, null, null, null, null,
                Details.EMPTY, List.of(), null, null);
    }

    private static LocalDateTime local(Instant time) {
        return LocalDateTime.ofInstant(time, ZoneOffset.ofHours(2));
    }
}
