package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import bg.tues.garmin.GarminService.State;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Uses a fake Garmin server, so it needs no key and no internet. */
class GarminServiceTest {

    private static final String ACTIVITIES = """
            [{"activityId": 7, "activityName": "Morning run", "activityType": {"typeKey": "running"},
              "startTimeGMT": "2026-12-24 05:00:00", "distance": 5000.5, "duration": 1800.0}]
            """;

    @TempDir
    Path folder;

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer garmin = MockRestServiceServer.bindTo(builder).build();

    @Test
    void asksForKeyWhenItIsMissing() {
        assertThat(service(" ").recentActivities().state()).isEqualTo(State.NO_KEY);
    }

    @Test
    void readsActivitiesWithTheAccessToken() {
        expectToken("token-1");
        expectActivities("token-1");

        var result = service("test-key").recentActivities();

        assertThat(result.state()).isEqualTo(State.CONNECTED);
        assertThat(result.activities()).containsExactly(
                new Activity("7", "Morning run", "running", Instant.parse("2026-12-24T05:00:00Z"),
                        1800.0, 5000.5, null, null, null, null));
        garmin.verify();
    }

    @Test
    void requestsNewTokenWhenTheOldOneExpires() {
        expectToken("token-1");
        expectActivities("token-1");
        garmin.expect(header("Authorization", "Bearer token-1")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        expectToken("token-2");
        expectActivities("token-2");

        var service = service("test-key");
        service.recentActivities();

        assertThat(service.recentActivities().state()).isEqualTo(State.CONNECTED);
        garmin.verify();
    }

    @Test
    void reportsRejectedKey() {
        garmin.expect(header("Authorization", "ApiKey test-key")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThat(service("test-key").recentActivities().state()).isEqualTo(State.KEY_REJECTED);
    }

    @Test
    void reportsRateLimit() {
        expectToken("token-1");
        garmin.expect(header("Authorization", "Bearer token-1")).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThat(service("test-key").recentActivities().state()).isEqualTo(State.RATE_LIMITED);
    }

    @Test
    void reportsUnknownFormat() {
        expectToken("token-1");
        garmin.expect(header("Authorization", "Bearer token-1"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThat(service("test-key").recentActivities().state()).isEqualTo(State.UNAVAILABLE);
    }

    @Test
    void savesAcceptedKeyAndKeepsOtherLines() throws IOException {
        Path file = folder.resolve(".env");
        Files.writeString(file, "DB_PASSWORD=secret\nGARMIN_API_KEY=\n");
        expectToken("token-1");
        expectActivities("token-1");

        var result = service("").changeKey(" test-key\n");

        assertThat(result.state()).isEqualTo(State.CONNECTED);
        assertThat(result.activities()).hasSize(1);
        assertThat(Files.readAllLines(file)).containsExactly("DB_PASSWORD=secret", "GARMIN_API_KEY=test-key");
        try (var files = Files.list(folder)) {
            assertThat(files).containsExactly(file);
        }
        garmin.verify();
    }

    @Test
    void doesNotSaveRejectedKey() {
        garmin.expect(header("Authorization", "ApiKey wrong-key")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThat(service("").changeKey("wrong-key").state()).isEqualTo(State.KEY_REJECTED);
        assertThat(folder.resolve(".env")).doesNotExist();
    }

    @Test
    void doesNotAcceptKeyWithSeveralLines() {
        assertThat(service("").changeKey("key\nDB_PASSWORD=other").state()).isEqualTo(State.KEY_REJECTED);
        assertThat(folder.resolve(".env")).doesNotExist();
    }

    private GarminService service(String key) {
        return new GarminService(new GarminClient(builder), new ApiKeyFile(folder.resolve(".env")), key);
    }

    private void expectToken(String token) {
        garmin.expect(requestTo(Matchers.endsWith("/personal-api-key/token")))
                .andExpect(header("Authorization", "ApiKey test-key"))
                .andRespond(withSuccess(token, MediaType.TEXT_PLAIN));
    }

    private void expectActivities(String token) {
        garmin.expect(requestTo(Matchers.containsString("/activities/search/activities?start=0&limit=20&startDate=")))
                .andExpect(header("Authorization", "Bearer " + token))
                .andRespond(withSuccess(ACTIVITIES, MediaType.APPLICATION_JSON));
    }
}
