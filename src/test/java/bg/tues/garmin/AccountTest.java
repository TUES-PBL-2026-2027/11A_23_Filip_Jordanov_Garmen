package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.GarminClient.Page;
import jakarta.servlet.http.Cookie;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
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
        var session = new Browser();
        send(session, "/api/signup/key", "{\"key\": \"my-key\"}").andExpect(jsonPath("$.firstName").value("Test"));
        send(session, "/api/signup/account", ACCOUNT).andExpect(jsonPath("$.problem").isEmpty());

        read(session, "/api/profile").andExpect(jsonPath("$.email").value("Test@example.com"));
        send(session, "/api/garmin/sync", "{}").andExpect(jsonPath("$.total").value(1));
        assertThat(jdbc.queryForObject("SELECT password_hash FROM users", String.class)).doesNotContain("long enough");

        send(session, "/api/signout", "{}").andExpect(status().isNoContent());
        read(new Browser(), "/api/profile").andExpect(status().isUnauthorized());
    }

    @Test
    void signsInOnlyWithTheRightPassword() throws Exception {
        signUp("{\"key\": \"my-key\"}");

        send(new Browser(), "/api/signin", "{\"email\": \"test@example.com\", \"password\": \"wrong password\"}")
                .andExpect(status().isUnauthorized());
        send(new Browser(), "/api/signin", "{\"email\": \"other@example.com\", \"password\": \"long enough\"}")
                .andExpect(status().isUnauthorized());
        var session = new Browser();
        send(session, "/api/signin", "{\"email\": \"test@example.com\", \"password\": \"long enough\"}")
                .andExpect(status().isNoContent());
        read(session, "/api/profile").andExpect(status().isOk());
    }

    @Test
    void signInGetsNewSessionId() throws Exception {
        signUp("{\"key\": \"my-key\"}");
        var browser = new Browser();
        send(browser, "/api/signup/key", "{\"key\": \"my-key\"}");
        String before = browser.session.getValue();

        send(browser, "/api/signin", "{\"email\": \"test@example.com\", \"password\": \"long enough\"}");

        assertThat(browser.session.getValue()).isNotEqualTo(before);
    }

    @Test
    void reportsHealth() throws Exception {
        web.perform(get("/actuator/health/readiness")).andExpect(jsonPath("$.status").value("UP"));
        web.perform(get("/actuator/env")).andExpect(status().isNotFound());
    }

    @Test
    void refusesWrongValuesAndKnownEmail() throws Exception {
        signUp("{\"key\": \"my-key\"}");
        var session = new Browser();
        send(session, "/api/signup/account", ACCOUNT).andExpect(status().isConflict());
        send(session, "/api/signup/key", "{\"key\": \"my-key\"}");

        send(session, "/api/signup/account", ACCOUNT).andExpect(jsonPath("$.problem").value("EMAIL_TAKEN"));
        send(session, "/api/signup/account", ACCOUNT.replace("@", "")).andExpect(jsonPath("$.problem").value("EMAIL_WRONG"));
        send(session, "/api/signup/account", ACCOUNT.replace("long enough", "short"))
                .andExpect(jsonPath("$.problem").value("PASSWORD_WRONG_LENGTH"));
    }

    @Test
    void firstUserKeepsTheActivitiesFromBeforeAccounts() throws Exception {
        saveLocalActivity("1");
        web.perform(get("/api/signup/options")).andExpect(jsonPath("$.savedKey").value(true));

        var session = signUp("{\"useSavedKey\": true}");

        read(session, "/api/garmin/status").andExpect(jsonPath("$.total").value(1));
        web.perform(get("/api/signup/options")).andExpect(jsonPath("$.savedKey").value(false));
    }

    @Test
    void otherPersonDoesNotGetTheOldActivities() throws Exception {
        saveLocalActivity("from another Garmin account");

        var session = signUp("{\"key\": \"my-key\"}");

        read(session, "/api/garmin/status").andExpect(jsonPath("$.total").value(0));
        read(session, "/api/activities?sport=ALL").andExpect(content().json("[]"));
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
        var session = new Browser();
        send(session, "/api/signup/key", key).andExpect(jsonPath("$.state").value("READY"));
        send(session, "/api/signup/account", ACCOUNT).andExpect(jsonPath("$.problem").isEmpty());
        return session;
    }

    private ResultActions send(Browser browser, String path, String json) throws Exception {
        return perform(browser, post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions read(Browser browser, String path) throws Exception {
        return perform(browser, get(path));
    }

    /** Sends the session cookie and keeps the new one, like a real browser. */
    private ResultActions perform(Browser browser, MockHttpServletRequestBuilder request) throws Exception {
        if (browser.session != null) {
            request.cookie(browser.session);
        }
        ResultActions result = web.perform(request);
        Cookie changed = result.andReturn().getResponse().getCookie("SESSION");
        browser.session = changed != null ? changed : browser.session;
        return result;
    }

    private static class Browser {
        private Cookie session;
    }
}
