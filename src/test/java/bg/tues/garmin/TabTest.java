package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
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

/** Arranges tabs and uses them, through the web address. Needs Docker. */
@SpringBootTest(properties = "kinora.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
@AutoConfigureMockMvc
@Testcontainers
class TabTest {

    private static final String RUNNING = "[{\"name\": \"Running\", \"types\": [\"running\", \"trail_running\"]}]";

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
    PasswordEncoder passwords;

    private Browser anna;

    @BeforeEach
    void prepare() throws Exception {
        jdbc.update("DELETE FROM users");
        anna = signedIn("anna@example.com");
    }

    @Test
    void choosesTheLayoutFromTheTypes() {
        assertThat(new Tab(null, "Tours", null, List.of("backcountry_skiing")).getBase()).isEqualTo(Sport.SKIING);
        assertThat(new Tab(null, "Gravel", null, List.of("gravel_cycling")).getBase()).isEqualTo(Sport.CYCLING);
        assertThat(new Tab(null, "Mixed", null, List.of("running", "gravel_cycling")).getBase()).isEqualTo(Sport.ALL);
    }

    @Test
    void savesOwnTabsAndTheirCardsGoWithThem() throws Exception {
        anna.read("/api/tabs").andExpect(jsonPath("$.tabs.length()").value(2))
                .andExpect(jsonPath("$.tabs[0].preset").value("SKIING"));
        anna.change("/api/tabs", RUNNING).andExpect(status().isNoContent());
        long id = jdbc.queryForObject("SELECT id FROM tabs", Long.class);

        anna.read("/api/dashboard?sport=ALL&tab=" + id).andExpect(status().isOk());
        anna.send("/api/cards", card(id)).andExpect(status().isNoContent());
        anna.change("/api/tabs", RUNNING.replace("{", "{\"id\": " + id + ", ")).andExpect(status().isNoContent());
        anna.read("/api/cards?today=2026-12-24").andExpect(jsonPath("$[0].card.tab").value(id));

        anna.change("/api/tabs", "[]").andExpect(status().isNoContent());
        anna.read("/api/tabs").andExpect(jsonPath("$.tabs.length()").value(0));
        anna.read("/api/cards?today=2026-12-24").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void keepsTheArrangementOfTheStartPage() throws Exception {
        anna.read("/api/layout").andExpect(jsonPath("$.order[0]").value("WEEK")).andExpect(jsonPath("$.hidden").isEmpty());

        anna.change("/api/layout", "{\"order\": [\"TROPHIES\", \"WEEK\"], \"hidden\": [\"CHART\"]}")
                .andExpect(status().isNoContent());

        anna.read("/api/layout").andExpect(jsonPath("$.order[0]").value("TROPHIES"))
                .andExpect(jsonPath("$.order.length()").value(5))
                .andExpect(jsonPath("$.hidden[0]").value("CHART"));
        anna.change("/api/layout", "{\"order\": [\"SECRET\"]}").andExpect(status().isBadRequest());
    }

    @Test
    void theInstallFilesNeedNoSignIn() throws Exception {
        for (String path : List.of("/manifest.json", "/icon.svg", "/icon-180.png", "/icon-192.png", "/icon-512.png")) {
            web.perform(get(path)).andExpect(status().isOk());
        }
    }

    @Test
    void refusesOddRequestsWithoutAServerError() throws Exception {
        anna.change("/api/tabs", "[null]").andExpect(status().isBadRequest());
        anna.read("/api/training?today=%2B999999999-12-31").andExpect(status().isBadRequest());
        anna.read("/api/training?today=-999999999-01-01").andExpect(status().isBadRequest());
    }

    @Test
    void refusesWrongTabsAndOtherPeoplesTabs() throws Exception {
        anna.change("/api/tabs", "[{\"name\": \"\", \"types\": [\"running\"]}]").andExpect(status().isBadRequest());
        anna.change("/api/tabs", "[{\"name\": \"Empty\", \"types\": []}]").andExpect(status().isBadRequest());
        anna.change("/api/tabs", RUNNING);
        long id = jdbc.queryForObject("SELECT id FROM tabs", Long.class);
        var boris = signedIn("boris@example.com");

        boris.send("/api/cards", card(id)).andExpect(status().isBadRequest());
        boris.change("/api/tabs", "[{\"id\": " + id + ", \"name\": \"Mine\", \"types\": [\"running\"]}]");

        assertThat(jdbc.queryForObject("SELECT name FROM tabs WHERE id = ?", String.class, id)).isEqualTo("Running");
    }

    private static String card(long tab) {
        return "{\"kind\": \"NUMBER\", \"activities\": \"ALL\", \"measure\": \"DISTANCE\", \"period\": \"ALL\", \"tab\": "
                + tab + "}";
    }

    private Browser signedIn(String email) throws Exception {
        accounts.create(email, "Test", passwords.encode("long enough"));
        var browser = new Browser(web);
        browser.send("/api/signin", "{\"email\": \"" + email + "\", \"password\": \"long enough\"}")
                .andExpect(status().isNoContent());
        return browser;
    }
}
