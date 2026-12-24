package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bg.tues.garmin.Activity.Details;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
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

/** Ranks made-up runners, and joins and leaves groups through the web address. Needs Docker. */
@SpringBootTest(properties = "kinora.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
@AutoConfigureMockMvc
@Testcontainers
class RaceTest {

    /** A Thursday. */
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 14);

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
    private Browser boris;

    @BeforeEach
    void prepare() throws Exception {
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM race_groups");
        jdbc.update("DELETE FROM failed_attempts");
        anna = signedIn("anna@example.com");
        boris = signedIn("boris@example.com");
    }

    private static Activity activity(LocalDate day, int minutes, double climb, Source source) {
        LocalDateTime start = day.atTime(9, 0);
        return new Activity(day + "-" + minutes, "Secret hill", "running", start.toInstant(ZoneOffset.UTC), start,
                minutes * 60.0, 5000.0, climb, null, null, null, Details.EMPTY, List.of(), null, null, source);
    }

    @Test
    void ranksTheWeekAndGivesMedalsForFinishedWeeks() {
        LocalDate lastWeek = TODAY.minusWeeks(1);
        var anne = new Race.Runner("Anne", true, lastWeek, List.of(
                activity(lastWeek, 60, 100, Source.GARMIN), activity(TODAY, 30, 500, Source.GARMIN)));
        var ben = new Race.Runner("Ben", false, lastWeek, List.of(
                activity(lastWeek, 90, 100, Source.GARMIN), activity(TODAY, 40, 0, Source.GARMIN)));

        var race = Race.of("CODE", List.of(anne, ben), TODAY, false);

        assertThat(race.thisWeek().time()).extracting(Race.Place::nickname).containsExactly("Ben", "Anne");
        assertThat(race.thisWeek().climb()).extracting(Race.Place::place).containsExactly(1, 0);
        assertThat(race.lastWeek().climb()).extracting(Race.Place::place).containsExactly(1, 1);
        assertThat(race.profiles().get(0)).satisfies(profile -> {
            assertThat(profile.gold()).isEqualTo(1); // the climb, shared
            assertThat(profile.silver()).isEqualTo(1); // the time
            assertThat(profile.bestClimbMeters()).isEqualTo(500);
        });
    }

    @Test
    void filesCountOnlyInADemonstration() {
        var imported = activity(TODAY, 60, 100, Source.FILE);

        assertThat(Race.counts(imported, false)).isFalse();
        assertThat(Race.counts(imported, true)).isTrue();
    }

    @Test
    void onlyPeopleWithTheCodeJoinAndSeeOnlyNicknamesAndTotals() throws Exception {
        anna.read("/api/race").andExpect(status().isNoContent());
        anna.send("/api/race/group", "{\"nickname\": \"Anne\"}").andExpect(jsonPath("$.result").value("DONE"));
        String code = jdbc.queryForObject("SELECT code FROM race_groups", String.class);

        join(boris, "WRONGONE", "Ben", "WRONG_CODE");
        join(boris, code, "anne", "NICKNAME_TAKEN");
        join(boris, code, "<b>", "WRONG_NICKNAME");
        join(boris, code.toLowerCase(), "Ben", "DONE");

        String seen = boris.read("/api/race").andExpect(jsonPath("$.profiles.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        assertThat(seen).doesNotContain("anna@example.com", "userId");

        anna.remove("/api/race").andExpect(status().isNoContent());
        boris.read("/api/race").andExpect(jsonPath("$.profiles.length()").value(1));
        boris.remove("/api/race");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM race_groups", Integer.class)).isZero();
    }

    @Test
    void stopsGuessingCodes() throws Exception {
        for (int i = 0; i < AttemptLimit.MOST_ATTEMPTS; i++) {
            join(anna, "WRONGONE", "Anne", "WRONG_CODE");
        }
        join(anna, "WRONGONE", "Anne", "TOO_MANY");
    }

    private void join(Browser who, String code, String nickname, String result) throws Exception {
        who.send("/api/race/join", "{\"code\": \"" + code + "\", \"nickname\": \"" + nickname + "\"}")
                .andExpect(jsonPath("$.result").value(result));
    }

    private Browser signedIn(String email) throws Exception {
        accounts.create(email, "Test", passwords.encode("long enough"));
        var browser = new Browser(web);
        browser.send("/api/signin", "{\"email\": \"" + email + "\", \"password\": \"long enough\"}")
                .andExpect(status().isNoContent());
        return browser;
    }
}
