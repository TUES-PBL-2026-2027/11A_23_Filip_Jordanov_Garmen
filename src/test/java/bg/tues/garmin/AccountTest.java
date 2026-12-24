package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.GarminClient.Page;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Signs up and signs in through the web address, with a fake Garmin. Needs Docker. */
@SpringBootTest(properties = {
        "kinora.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "garmin.api-key=saved-key"})
@AutoConfigureMockMvc
@Testcontainers
class AccountTest {

    private static final Instant MONDAY = Instant.parse("2026-12-21T05:00:00Z");
    private static final String ACCOUNT =
            "{\"email\": \"Test@example.com\", \"firstName\": \"Test\", \"password\": \"long enough\"}";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

    @Autowired
    MockMvc web;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    GarminClient garmin;

    @BeforeEach
    void prepare() {
        jdbc.update("DELETE FROM users");
        var walk = new Activity("1", "Walk", "walking", MONDAY, LocalDateTime.ofInstant(MONDAY, ZoneOffset.UTC), 600.0,
                null, null, null, null, null, Details.EMPTY, List.of(), null, null);
        when(garmin.requestToken(anyString())).thenReturn("token");
        when(garmin.findActivities(anyString(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new Page(List.of(walk), "Test Person"));
    }

    @Test
    void dataNeedsSignIn() throws Exception {
        for (String path : List.of("/api/garmin/status", "/api/activities?sport=ALL", "/api/gear", "/api/profile")) {
            web.perform(get(path)).andExpect(status().isUnauthorized());
        }
        web.perform(get("/index.html")).andExpect(status().isOk());
    }

    @Test
    void changesNeedTheSecretToken() throws Exception {
        web.perform(post("/api/signin").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void signsUpWithNameFromGarmin() throws Exception {
        var session = new Browser(web);
        session.send("/api/signup/key", "{\"key\": \"my-key\"}").andExpect(jsonPath("$.firstName").value("Test"));
        session.send("/api/signup/account", ACCOUNT).andExpect(jsonPath("$.problem").isEmpty());

        session.read("/api/profile").andExpect(jsonPath("$.email").value("Test@example.com"));
        session.send("/api/garmin/sync", "{}").andExpect(jsonPath("$.total").value(1));
        assertThat(jdbc.queryForObject("SELECT password_hash FROM users", String.class)).doesNotContain("long enough");

        session.send("/api/signout", "{}").andExpect(status().isNoContent());
        new Browser(web).read("/api/profile").andExpect(status().isUnauthorized());
    }

    @Test
    void signsInOnlyWithTheRightPassword() throws Exception {
        signUp("{\"key\": \"my-key\"}");

        new Browser(web).send("/api/signin", "{\"email\": \"test@example.com\", \"password\": \"wrong password\"}")
                .andExpect(status().isUnauthorized());
        new Browser(web).send("/api/signin", "{\"email\": \"other@example.com\", \"password\": \"long enough\"}")
                .andExpect(status().isUnauthorized());
        var session = new Browser(web);
        session.send("/api/signin", "{\"email\": \"test@example.com\", \"password\": \"long enough\"}")
                .andExpect(status().isNoContent());
        session.read("/api/profile").andExpect(status().isOk());
    }

    @Test
    void remembersOnlyWhenTheUserWantsIt() throws Exception {
        signUp("{\"key\": \"my-key\"}");
        String signIn = "{\"email\": \"test@example.com\", \"password\": \"long enough\"}";

        checkSignIn("/api/signin?remember=true", signIn, 30 * 24 * 3600, true);
        checkSignIn("/api/signin?remember=false", signIn, 2 * 3600, false);
        checkSignIn("/api/signin", signIn, 2 * 3600, false);
    }

    /** The server and the browser must both remember. A cookie without an age ends with the browser. */
    private void checkSignIn(String path, String signIn, int seconds, boolean cookieStays) throws Exception {
        jdbc.update("DELETE FROM spring_session");
        var cookie = new Browser(web).send(path, signIn).andExpect(status().isNoContent())
                .andReturn().getResponse().getCookie("SESSION");
        assertThat(cookie.getMaxAge() > 0).isEqualTo(cookieStays);
        assertThat(jdbc.queryForObject("SELECT max_inactive_interval FROM spring_session", Integer.class))
                .isEqualTo(seconds);
    }

    @Test
    void signInGetsNewSessionId() throws Exception {
        signUp("{\"key\": \"my-key\"}");
        var browser = new Browser(web);
        browser.send("/api/signup/key", "{\"key\": \"my-key\"}");
        String before = browser.sessionId();

        browser.send("/api/signin", "{\"email\": \"test@example.com\", \"password\": \"long enough\"}");

        assertThat(browser.sessionId()).isNotEqualTo(before);
    }

    @Test
    void reportsHealth() throws Exception {
        web.perform(get("/actuator/health/readiness")).andExpect(jsonPath("$.status").value("UP"));
        web.perform(get("/actuator/env")).andExpect(status().isNotFound());
    }

    @Test
    void refusesWrongValuesAndKnownEmail() throws Exception {
        signUp("{\"key\": \"my-key\"}");
        var session = new Browser(web);
        session.send("/api/signup/account", ACCOUNT).andExpect(status().isConflict());
        session.send("/api/signup/key", "{\"key\": \"my-key\"}");

        session.send("/api/signup/account", ACCOUNT).andExpect(jsonPath("$.problem").value("EMAIL_TAKEN"));
        session.send("/api/signup/account", ACCOUNT.replace("@", "")).andExpect(jsonPath("$.problem").value("EMAIL_WRONG"));
        session.send("/api/signup/account", ACCOUNT.replace("long enough", "short"))
                .andExpect(jsonPath("$.problem").value("PASSWORD_WRONG_LENGTH"));
    }

    @Test
    void firstUserKeepsTheActivitiesFromBeforeAccounts() throws Exception {
        saveLocalActivity("1");
        web.perform(get("/api/signup/options")).andExpect(jsonPath("$.savedKey").value(true));

        var session = signUp("{\"useSavedKey\": true}");

        session.read("/api/garmin/status").andExpect(jsonPath("$.total").value(1));
        web.perform(get("/api/signup/options")).andExpect(jsonPath("$.savedKey").value(false));
    }

    @Test
    void otherPersonDoesNotGetTheOldActivities() throws Exception {
        saveLocalActivity("from another Garmin account");

        var session = signUp("{\"key\": \"my-key\"}");

        session.read("/api/garmin/status").andExpect(jsonPath("$.total").value(0));
        session.read("/api/activities?sport=ALL").andExpect(content().json("[]"));
    }

    private void saveLocalActivity(String id) {
        jdbc.update("INSERT INTO users (email, password_hash) VALUES ('local@localhost', '!')");
        jdbc.update("INSERT INTO data_connections (user_id, source) SELECT id, 'GARMIN' FROM users");
        jdbc.update("""
                INSERT INTO activities (connection_id, external_id, activity_type, started_at, duration_seconds)
                SELECT id, ?, 'walking', now(), 60 FROM data_connections
                """, id);
    }

    private Browser signUp(String key) throws Exception {
        var session = new Browser(web);
        session.send("/api/signup/key", key).andExpect(jsonPath("$.state").value("READY"));
        session.send("/api/signup/account", ACCOUNT).andExpect(jsonPath("$.problem").isEmpty());
        return session;
    }
}
