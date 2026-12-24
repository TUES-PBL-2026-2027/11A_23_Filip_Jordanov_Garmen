package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Protects accounts: wrong passwords, new passwords, recovery codes, and deleting. Needs Docker. */
@SpringBootTest(properties = "kinora.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
@AutoConfigureMockMvc
@Testcontainers
class ProtectionTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

    @Autowired
    MockMvc web;

    @Autowired
    JdbcTemplate jdbc;

    private Browser anna;
    private String code;

    @BeforeEach
    void prepare() throws Exception {
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM failed_attempts");
        jdbc.update("DELETE FROM spring_session");
        anna = new Browser(web);
        code = signUp(anna, "anna@example.com");
    }

    @Test
    void stopsAfterFiveWrongPasswords() throws Exception {
        for (int i = 0; i < 5; i++) {
            signIn("anna@example.com", "wrong password").andExpect(status().isUnauthorized());
        }
        signIn("Anna@example.com ", "old password").andExpect(status().isTooManyRequests());
        signIn("boris@example.com", "old password").andExpect(status().isUnauthorized());

        jdbc.update("UPDATE failed_attempts SET failed_at = now() - interval '16 minutes'");
        signIn("anna@example.com", "old password").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM failed_attempts", Integer.class)).isZero();
    }

    @Test
    void aCorrectPasswordStartsTheCountAgain() throws Exception {
        for (int round = 0; round < 3; round++) {
            for (int i = 0; i < 4; i++) {
                signIn("anna@example.com", "wrong password").andExpect(status().isUnauthorized());
            }
            signIn("anna@example.com", "old password").andExpect(status().isNoContent());
        }
    }

    @Test
    void newPasswordEndsAllOtherSignIns() throws Exception {
        var phone = new Browser(web);
        signIn(phone, "anna@example.com", "old password").andExpect(status().isNoContent());

        changePassword("wrong password", "new password").andExpect(jsonPath("$.result").value("WRONG"));
        changePassword("old password", "short").andExpect(jsonPath("$.result").value("WRONG_LENGTH"));
        phone.read("/api/profile").andExpect(status().isOk());
        changePassword("old password", "new password").andExpect(jsonPath("$.result").value("DONE"));

        phone.read("/api/profile").andExpect(status().isUnauthorized());
        anna.read("/api/profile").andExpect(status().isOk());
        signIn("anna@example.com", "old password").andExpect(status().isUnauthorized());
        signIn("anna@example.com", "new password").andExpect(status().isNoContent());
    }

    @Test
    void recoveryCodeWorksOnce() throws Exception {
        assertThat(code).matches("([2-9A-Z]{4}-){3}[2-9A-Z]{4}");
        recover("anna@example.com", "AAAA-AAAA-AAAA-AAAA", "new password").andExpect(jsonPath("$.result").value("WRONG"));
        recover("boris@example.com", code, "new password").andExpect(jsonPath("$.result").value("WRONG"));

        String typed = code.toLowerCase().replace("-", " ");
        String next = JsonPath.read(recover("anna@example.com", typed, "new password")
                .andExpect(jsonPath("$.result").value("DONE")).andReturn().getResponse().getContentAsString(),
                "$.recoveryCode");

        anna.read("/api/profile").andExpect(status().isUnauthorized());
        signIn("anna@example.com", "new password").andExpect(status().isNoContent());
        recover("anna@example.com", code, "third password").andExpect(jsonPath("$.result").value("WRONG"));
        recover("anna@example.com", next, "third password").andExpect(jsonPath("$.result").value("DONE"));
        assertThat(jdbc.queryForObject("SELECT encode(recovery_hash, 'escape') FROM users", String.class))
                .doesNotContain(next);
    }

    @Test
    void recoveryHasALimitToo() throws Exception {
        for (int i = 0; i < 5; i++) {
            recover("anna@example.com", "wrong", "new password").andExpect(jsonPath("$.result").value("WRONG"));
        }
        recover("anna@example.com", code, "new password").andExpect(jsonPath("$.result").value("TOO_MANY"));
        signIn("anna@example.com", "old password").andExpect(status().isNoContent());
    }

    @Test
    void newRecoveryCodeNeedsThePassword() throws Exception {
        anna.read("/api/protection").andExpect(jsonPath("$.hasRecoveryCode").value(true))
                .andExpect(jsonPath("$.needsPassword").value(true));
        anna.send("/api/protection/recovery-code", "{\"password\": \"wrong password\"}")
                .andExpect(jsonPath("$.recoveryCode").isEmpty());
        anna.send("/api/protection/recovery-code", "{\"password\": \"old password\"}")
                .andExpect(jsonPath("$.recoveryCode").isNotEmpty());
        recover("anna@example.com", code, "new password").andExpect(jsonPath("$.result").value("WRONG"));
    }

    @Test
    void deletesEverythingOfOneUser() throws Exception {
        var boris = new Browser(web);
        signUp(boris, "boris@example.com");
        for (var browser : List.of(anna, boris)) {
            browser.upload("/api/import", ExampleFiles.fit(13, 37)).andExpect(jsonPath("$[0].status").value("ADDED"));
            browser.send("/api/cards/templates/START", "").andExpect(status().isNoContent());
        }

        anna.send("/api/protection/delete-account", "{}").andExpect(jsonPath("$.result").value("WRONG"));
        anna.send("/api/protection/delete-account", "{\"password\": \"old password\"}")
                .andExpect(jsonPath("$.result").value("DONE"));

        anna.read("/api/profile").andExpect(status().isUnauthorized());
        signIn("anna@example.com", "old password").andExpect(status().isUnauthorized());
        boris.read("/api/garmin/status").andExpect(jsonPath("$.total").value(1));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cards", Integer.class)).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Integer.class)).isEqualTo(1);
    }

    @Test
    void strangersCannotChangeAnything() throws Exception {
        for (String path : new String[] {"password", "recovery-code", "delete-account"}) {
            new Browser(web).send("/api/protection/" + path, "{\"password\": \"old password\"}")
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void refusedRequestsAreNotSaved() throws Exception {
        // Two saved requests at the same moment caused a server error.
        new Browser(web).read("/api/dashboard?sport=ALL").andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForList("SELECT attribute_name FROM spring_session_attributes", String.class))
                .doesNotContain("SPRING_SECURITY_SAVED_REQUEST");
    }

    private static String signUp(Browser browser, String email) throws Exception {
        browser.send("/api/signup/without-garmin", "");
        return JsonPath.read(browser.send("/api/signup/account",
                "{\"email\": \"" + email + "\", \"firstName\": \"Test\", \"password\": \"old password\"}")
                .andExpect(jsonPath("$.problem").isEmpty()).andReturn().getResponse().getContentAsString(),
                "$.recoveryCode");
    }

    private ResultActions signIn(String email, String password) throws Exception {
        return signIn(new Browser(web), email, password);
    }

    private static ResultActions signIn(Browser browser, String email, String password) throws Exception {
        return browser.send("/api/signin", "{\"email\": \"" + email + "\", \"password\": \"" + password + "\"}");
    }

    private ResultActions changePassword(String old, String next) throws Exception {
        return anna.send("/api/protection/password",
                "{\"password\": \"" + old + "\", \"newPassword\": \"" + next + "\"}");
    }

    private ResultActions recover(String email, String typedCode, String password) throws Exception {
        return new Browser(web).send("/api/signin/recover", "{\"email\": \"" + email + "\", \"code\": \"" + typedCode
                + "\", \"newPassword\": \"" + password + "\"}");
    }
}
