package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The protections from the security review, on a copy with a public HTTPS address. Needs Docker. */
@SpringBootTest(properties = {
        "kinora.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "garmin.api-key=saved-key",
        "kinora.web-addresses=https://kinora.example"})
@AutoConfigureMockMvc
@Testcontainers
class SecurityTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

    @Autowired
    MockMvc web;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AccountRepository accounts;

    @Autowired
    AccountService accountService;

    @Autowired
    ProtectionService protection;

    @Autowired
    RaceService races;

    @Autowired
    PasswordEncoder passwords;

    @BeforeEach
    void prepare() {
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM race_groups");
        jdbc.update("DELETE FROM failed_attempts");
    }

    @Test
    void aPublicCopyNeverGivesAwayTheSavedKey() throws Exception {
        jdbc.update("INSERT INTO users (email, password_hash) VALUES ('local@localhost', '!')");

        web.perform(get("/api/signup/options")).andExpect(jsonPath("$.savedKey").value(false));
        new Browser(web).send("/api/signup/key", "{\"useSavedKey\": true}")
                .andExpect(jsonPath("$.state").value("KEY_REJECTED"));
    }

    @Test
    void theBrowserGetsTheProtectiveHeaders() throws Exception {
        for (String path : List.of("/index.html", "/api/signup/options")) {
            web.perform(get(path))
                    .andExpect(header().string("Content-Security-Policy", SecurityConfig.CONTENT_POLICY))
                    .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                    .andExpect(header().string("Permissions-Policy", SecurityConfig.PERMISSIONS))
                    .andExpect(header().string("X-Frame-Options", "DENY"))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        }
    }

    /** A page with a script of its own that the policy does not list would stop working. */
    @Test
    void thePolicyAllowsEveryScriptInsideThePages() throws Exception {
        var script = Pattern.compile("<script>(.*?)</script>", Pattern.DOTALL);
        try (var pages = Files.newDirectoryStream(Path.of("src/main/resources/static"), "*.html")) {
            for (Path page : pages) {
                var found = script.matcher(Files.readString(page));
                while (found.find()) {
                    String hash = Base64.getEncoder()
                            .encodeToString(Hashes.sha256(found.group(1).getBytes(StandardCharsets.UTF_8)));
                    assertThat(SecurityConfig.CONTENT_POLICY).as(page.toString()).contains("'sha256-" + hash + "'");
                }
            }
        }
    }

    @Test
    void nginxSendsTheSamePolicy() throws IOException {
        assertThat(Files.readString(Path.of("docker/frontend/nginx.conf")))
                .contains("add_header Content-Security-Policy \"" + SecurityConfig.CONTENT_POLICY + "\";")
                .contains("add_header Permissions-Policy \"" + SecurityConfig.PERMISSIONS + "\";");
    }

    @Test
    void parallelRecoveryAttemptsAllCount() throws Exception {
        accounts.create("anna@example.com", "Anna", passwords.encode("long enough"));
        int attempts = 40;
        var together = new CountDownLatch(1);
        var results = new ArrayList<Future<ProtectionService.Result>>();
        try (var threads = Executors.newFixedThreadPool(attempts)) {
            for (int i = 0; i < attempts; i++) {
                results.add(threads.submit(() -> {
                    together.await();
                    return protection.recover("anna@example.com", "wrong", "new password").result();
                }));
            }
            together.countDown();
        }

        long checked = 0;
        for (var result : results) {
            checked += result.get() == ProtectionService.Result.WRONG ? 1 : 0;
        }
        assertThat(checked).isLessThanOrEqualTo(AttemptLimit.MOST_ATTEMPTS);
    }

    @Test
    void anOwnGroupDoesNotResetTheCountOfWrongCodes() {
        long anna = accounts.create("anna@example.com", "Anna", passwords.encode("long enough"));
        long boris = accounts.create("boris@example.com", "Boris", passwords.encode("long enough"));
        LocalDate today = LocalDate.of(2027, 1, 14);
        races.create(boris, "Boris", today);
        String code = jdbc.queryForObject("SELECT code FROM race_groups", String.class);

        var last = RaceService.Result.DONE;
        for (int round = 0; round < AttemptLimit.MOST_ATTEMPTS; round++) {
            races.join(anna, "WRONGONE", "Anna", today);
            last = races.join(anna, code, "Anna", today);
            races.leave(anna);
        }

        assertThat(last).isEqualTo(RaceService.Result.TOO_MANY);
    }

    @Test
    void longTextsAreRefusedOrCut() {
        var newUser = AccountService.NewUser.WITHOUT_GARMIN;
        String endless = "a@" + "a.".repeat(100_000) + " ";

        assertThat(accountService.finishSignUp(newUser, endless, "Anna", "long enough").problem())
                .isEqualTo(AccountService.Problem.EMAIL_WRONG);
        long id = accountService.finishSignUp(newUser, "anna@example.com", "n".repeat(5000), "long enough").userId();
        assertThat(accounts.find(id).firstName()).hasSize(100);
        accountService.rename(id, "m".repeat(5000));
        assertThat(accounts.find(id).firstName()).hasSize(100);
    }

    @Test
    void theNewRequestsRefuseStrangeValues() throws Exception {
        var anna = signedIn("anna@example.com");

        anna.change("/api/tabs", "[null]").andExpect(status().isBadRequest());
        anna.change("/api/tabs", "[{\"name\": \"Run\", \"types\": [null]}]").andExpect(status().isBadRequest());
        anna.send("/api/gear", "{\"name\": \"Skis\", \"categories\": [null]}").andExpect(status().isBadRequest());
        anna.send("/api/gear", "{\"name\": \"" + "s".repeat(101) + "\", \"categories\": [\"ALPINE\"]}")
                .andExpect(status().isBadRequest());
        anna.change("/api/activities/1/name", "{\"name\": \"" + "n".repeat(121) + "\"}")
                .andExpect(status().isBadRequest());
    }

    private Browser signedIn(String email) throws Exception {
        accounts.create(email, "Test", passwords.encode("long enough"));
        var browser = new Browser(web);
        browser.send("/api/signin", "{\"email\": \"" + email + "\", \"password\": \"long enough\"}")
                .andExpect(status().isNoContent());
        return browser;
    }
}
