package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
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

/** Adds, changes, moves, and deletes cards through the web address. Needs Docker. */
@SpringBootTest(properties = "kinora.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
@AutoConfigureMockMvc
@Testcontainers
class CardTest {

    private static final String CARDS = "/api/cards?today=2026-12-24";
    private static final String CLIMB = card("NUMBER", "BACKCOUNTRY", "CLIMB");
    private static final String RIDES = card("TOP", "CYCLING", "DISTANCE");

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
    void savesChangesAndDeletesCards() throws Exception {
        anna.read(CARDS).andExpect(jsonPath("$.length()").value(0));
        anna.send("/api/cards", CLIMB).andExpect(status().isNoContent());
        anna.send("/api/cards", RIDES).andExpect(status().isNoContent());
        anna.read(CARDS).andExpect(jsonPath("$[0].card.measure").value("CLIMB"))
                .andExpect(jsonPath("$[0].periodLabel").value("2026/27"))
                .andExpect(jsonPath("$[1].card.kind").value("TOP"));

        long first = ids().getFirst();
        anna.change("/api/cards/" + first, card("CHART", "SKIING", "RUNS")).andExpect(status().isNoContent());
        anna.read(CARDS).andExpect(jsonPath("$[0].bars.length()").value(12));

        anna.remove("/api/cards/" + first).andExpect(status().isNoContent());
        anna.remove("/api/cards/" + first).andExpect(status().isNotFound());
        anna.read(CARDS).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void keepsTheNewOrder() throws Exception {
        anna.send("/api/cards/templates/START", "").andExpect(status().isNoContent());
        List<Long> before = ids();
        assertThat(before).hasSize(5);

        anna.change("/api/cards/order", before.reversed().toString()).andExpect(status().isNoContent());

        assertThat(ids()).isEqualTo(before.reversed());
    }

    @Test
    void addsReadySetsAndKeepsTheSize() throws Exception {
        anna.send("/api/cards/templates/TRAINING", "").andExpect(status().isNoContent());
        anna.read(CARDS).andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$[0].card.kind").value("WEEK"))
                .andExpect(jsonPath("$[0].card.size").value("MEDIUM"));

        anna.change("/api/cards/" + ids().getFirst(),
                CLIMB.replace("}", ", \"size\": \"LARGE\", \"look\": \"LINE\"}")).andExpect(status().isNoContent());
        anna.read(CARDS).andExpect(jsonPath("$[0].card.size").value("LARGE"))
                .andExpect(jsonPath("$[0].card.look").value("LINE"));
    }

    @Test
    void everybodyChangesOnlyTheirOwnCards() throws Exception {
        anna.send("/api/cards", CLIMB);
        anna.send("/api/cards", RIDES);
        List<Long> before = ids();
        var boris = signedIn("boris@example.com");

        boris.read(CARDS).andExpect(jsonPath("$.length()").value(0));
        boris.change("/api/cards/" + before.getFirst(), RIDES).andExpect(status().isNotFound());
        boris.remove("/api/cards/" + before.getFirst()).andExpect(status().isNotFound());
        boris.change("/api/cards/order", before.reversed().toString());

        assertThat(ids()).isEqualTo(before);
        new Browser(web).read(CARDS).andExpect(status().isUnauthorized());
    }

    @Test
    void refusesWrongAndTooManyCards() throws Exception {
        anna.send("/api/cards", card("TOP", "ALL", "DAYS")).andExpect(status().isBadRequest());
        anna.send("/api/cards", card("NUMBER", "ALL", "SECRET")).andExpect(status().isBadRequest());
        anna.send("/api/cards", "{}").andExpect(status().isBadRequest());
        for (int i = 0; i < CardService.MOST_CARDS; i++) {
            anna.send("/api/cards", CLIMB).andExpect(status().isNoContent());
        }
        anna.send("/api/cards", CLIMB).andExpect(status().isConflict());
    }

    private List<Long> ids() {
        return jdbc.queryForList("SELECT id FROM cards ORDER BY position, id", Long.class);
    }

    private static String card(String kind, String activities, String measure) {
        return "{\"kind\": \"%s\", \"activities\": \"%s\", \"measure\": \"%s\", \"period\": \"CURRENT\"}"
                .formatted(kind, activities, measure);
    }

    private Browser signedIn(String email) throws Exception {
        accounts.create(email, "Test", passwords.encode("long enough"));
        var browser = new Browser(web);
        browser.send("/api/signin", "{\"email\": \"" + email + "\", \"password\": \"long enough\"}")
                .andExpect(status().isNoContent());
        return browser;
    }
}
