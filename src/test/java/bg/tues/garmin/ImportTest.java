package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bg.tues.garmin.Activity.Details;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Uploads files as a user without Garmin. Needs Docker. */
@SpringBootTest(properties = "kinora.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
@AutoConfigureMockMvc
@Testcontainers
class ImportTest {

    private static final double[] LAPS = ExampleFiles.laps(3, 1500, 1900);
    private static final byte[] TOUR = ExampleFiles.fit(13, 37);

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

    @Autowired
    MockMvc web;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ActivityRepository repository;

    @Autowired
    AccountRepository accounts;

    private Browser anna;

    @BeforeEach
    void prepare() throws Exception {
        jdbc.update("DELETE FROM users");
        anna = signUp("anna@example.com");
    }

    @Test
    void savesTheRouteEncryptedForItsOwner() throws Exception {
        byte[] ride = ExampleFiles.gpx("cycling", ExampleFiles.START, LAPS);
        anna.upload("/api/import", ride);
        String id = id();

        anna.read("/api/activities/" + id + "/route").andExpect(jsonPath("$.state").value("READY"))
                .andExpect(jsonPath("$.parts[0].points[0][0]").isNumber())
                .andExpect(jsonPath("$.tiles").value(nullValue()));
        anna.change("/api/profile/map", "{\"allowed\": true}").andExpect(status().isNoContent());
        anna.read("/api/activities/" + id + "/route")
                .andExpect(jsonPath("$.tiles").value("https://tile.openstreetmap.org/{z}/{x}/{y}.png"));
        byte[] saved = jdbc.queryForObject("SELECT route FROM activity_routes", byte[].class);
        assertThat(new String(saved, StandardCharsets.ISO_8859_1)).doesNotContain("parts");

        Browser ben = signUp("ben@example.com");
        ben.read("/api/activities/" + id + "/route").andExpect(status().isNotFound());

        // A route that is missing comes back when the user imports the same file again.
        jdbc.update("DELETE FROM activity_routes");
        anna.read("/api/activities/" + id + "/route").andExpect(jsonPath("$.state").value("NOT_SAVED"));
        anna.upload("/api/import", ride).andExpect(jsonPath("$[0].status").value("KNOWN"));
        anna.read("/api/activities/" + id + "/route").andExpect(jsonPath("$.state").value("READY"));
    }

    @Test
    void addsAFileOnlyOnce() throws Exception {
        anna.read("/api/garmin/status").andExpect(jsonPath("$.state").value("NO_KEY"))
                .andExpect(jsonPath("$.total").value(0));
        anna.upload("/api/import", TOUR).andExpect(jsonPath("$[0].status").value("ADDED"))
                .andExpect(jsonPath("$[0].activity.type").value("backcountry_skiing"))
                .andExpect(jsonPath("$[0].activity.startedLocal").value("2026-01-17T09:00:00"));
        String id = id();

        anna.upload("/api/import", TOUR).andExpect(jsonPath("$[0].status").value("KNOWN"))
                .andExpect(jsonPath("$[0].known.id").value(id));
        // A short walk during the day is not the same activity.
        anna.upload("/api/import", ExampleFiles.gpx("Walk", ExampleFiles.START.plusSeconds(300), new double[30]))
                .andExpect(jsonPath("$[0].status").value("ADDED"));

        anna.read("/api/activities/" + id).andExpect(jsonPath("$.activity.distanceMeters").value(10000));
    }

    @Test
    void asksWhenItIsNotSure() throws Exception {
        anna.upload("/api/import", TOUR);
        // The same time, but 4 km and not 10 km. Maybe the battery of the phone was empty.
        byte[] phone = ExampleFiles.gpx("Hike", ExampleFiles.START.plusSeconds(300), new double[360]);
        anna.upload("/api/import", phone).andExpect(jsonPath("$[0].status").value("MAYBE_KNOWN"))
                .andExpect(jsonPath("$[0].activity.type").value("hiking"))
                .andExpect(jsonPath("$[0].known.source").value("FILE"))
                .andExpect(jsonPath("$[0].known.distanceMeters").value(10000));
        assertThat(repository.count(userId())).isEqualTo(1);

        anna.upload("/api/import?different=true", phone).andExpect(jsonPath("$[0].status").value("ADDED"));
        anna.upload("/api/import?different=true", phone).andExpect(jsonPath("$[0].status").value("KNOWN"));
        assertThat(repository.count(userId())).isEqualTo(2);
    }

    @Test
    void asksForTheKindAndUsesTheAnswer() throws Exception {
        byte[] file = ExampleFiles.gpx(null, ExampleFiles.START, LAPS);
        String answer = anna.upload("/api/import?zone=Europe/Sofia", file)
                .andExpect(jsonPath("$[0].status").value("NEEDS_TYPE")).andReturn().getResponse().getContentAsString();
        assertThat(repository.count(userId())).isZero();
        String part = answer.replaceAll(".*\"part\":\"([^\"]+)\".*", "$1");

        anna.upload("/api/import?type=resort_skiing&zone=Europe/Sofia&part=" + part, file)
                .andExpect(jsonPath("$[0].status").value("ADDED"));
        anna.read("/api/activities/" + id()).andExpect(jsonPath("$.summary.runs").value(3))
                .andExpect(jsonPath("$.activity.startedLocal").value("2026-01-17T09:00:00"));
        anna.upload("/api/import?type=nonsense", file).andExpect(status().isBadRequest());
    }

    @Test
    void readsPackedFiles() throws Exception {
        byte[] ride = ExampleFiles.gpx("cycling", ExampleFiles.START.plusSeconds(86_400), LAPS);
        var zip = new ByteArrayOutputStream();
        try (var stream = new ZipOutputStream(zip)) {
            for (var file : List.of(TOUR, gzip(ride), "photo".getBytes())) {
                stream.putNextEntry(new ZipEntry(file == TOUR ? "1.FIT" : file.length < 10 ? "a.jpg" : "2.gpx.gz"));
                stream.write(file);
            }
        }
        anna.upload("/api/import", zip.toByteArray()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].status").value("ADDED")).andExpect(jsonPath("$[1].activity.type").value("cycling"));
    }

    @Test
    void refusesWrongAndHugeFiles() throws Exception {
        anna.upload("/api/import", "hello".getBytes()).andExpect(jsonPath("$[0].status").value("UNREADABLE"));
        anna.upload("/api/import", "<gpx></gpx>".getBytes()).andExpect(jsonPath("$[0].status").value("NO_ACTIVITY"));
        byte[] future = ExampleFiles.gpx("Hike", Instant.now().plusSeconds(900_000), LAPS);
        anna.upload("/api/import", future).andExpect(jsonPath("$[0].status").value("UNREADABLE"));
        anna.upload("/api/import", gzip(new byte[ImportService.LARGEST_CONTENT + 1]))
                .andExpect(jsonPath("$[0].status").value("UNREADABLE"));
        anna.upload("/api/import", new byte[ImportService.LARGEST_FILE + 1])
                .andExpect(status().isContentTooLarge());
        new Browser(web).upload("/api/import", TOUR).andExpect(status().isUnauthorized());
        assertThat(repository.count(userId())).isZero();
    }

    @Test
    void onlyTheOwnerCanDelete() throws Exception {
        anna.upload("/api/import", TOUR);
        String path = "/api/import/" + id();
        var boris = signUp("boris@example.com");

        boris.remove(path).andExpect(status().isNotFound());
        boris.upload("/api/import", TOUR).andExpect(jsonPath("$[0].status").value("ADDED"));
        anna.remove(path).andExpect(status().isNoContent());
        anna.remove(path).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities", Integer.class)).isEqualTo(1);
    }

    @Test
    void garminReplacesTheFileAndKeepsTheNotes() throws Exception {
        anna.upload("/api/import", TOUR);
        anna.change("/api/activities/" + id() + "/name", "{\"name\": \"My tour\"}").andExpect(status().isOk());
        accounts.saveGarminKey(userId(), new byte[] {1});
        Instant start = ExampleFiles.START.plusSeconds(3);
        var tour = new Activity("77", "Borovets", "backcountry_skiing", start,
                LocalDateTime.ofInstant(start, ZoneOffset.ofHours(2)), 3590.0, 10100.0, 810.0, null, null, null,
                Details.EMPTY, List.of(), null, null);
        var ride = new Activity("78", "Ride", "cycling", start.plusSeconds(20_000),
                LocalDateTime.ofInstant(start, ZoneOffset.UTC), 3000.0, null, null, null, null, null, Details.EMPTY,
                List.of(), null, null);

        repository.saveSync(userId(), List.of(tour, ride), Instant.now());
        repository.saveSync(userId(), List.of(tour, ride), Instant.now());

        assertThat(repository.findAll(userId())).extracting(Activity::id, Activity::displayName)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("78", "Ride"),
                        org.assertj.core.groups.Tuple.tuple("77", "My tour"));
        anna.upload("/api/import", TOUR).andExpect(jsonPath("$[0].known.id").value("77"));
        anna.remove("/api/import/77").andExpect(status().isNotFound());
    }

    private Browser signUp(String email) throws Exception {
        var browser = new Browser(web);
        browser.send("/api/signup/without-garmin", "").andExpect(status().isNoContent());
        browser.send("/api/signup/account",
                "{\"email\": \"" + email + "\", \"firstName\": \"Test\", \"password\": \"long enough\"}")
                .andExpect(jsonPath("$.problem").isEmpty());
        return browser;
    }

    private long userId() {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = 'anna@example.com'", Long.class);
    }

    private String id() {
        return repository.findAll(userId()).getFirst().id();
    }

    private static byte[] gzip(byte[] content) throws IOException {
        var packed = new ByteArrayOutputStream();
        try (var stream = new GZIPOutputStream(packed)) {
            stream.write(content);
        }
        return packed.toByteArray();
    }
}
