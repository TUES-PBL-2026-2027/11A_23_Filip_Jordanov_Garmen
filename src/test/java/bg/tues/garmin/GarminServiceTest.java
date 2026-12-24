package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.Activity.Split;
import bg.tues.garmin.GarminService.State;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Uses a fake Garmin server, so it needs no key and no internet. */
class GarminServiceTest {

    private static final String ACTIVITIES = """
            [{"activityId": 7, "activityName": "Morning run", "activityType": {"typeKey": "running"},
              "startTimeGMT": "2026-12-24 05:00:00", "startTimeLocal": "2026-12-24 07:00:00",
              "distance": 5000.5, "duration": 1800.0, "locationName": "Sofia", "ownerFullName": "Test Person",
              "splitSummaries": [{"splitType": "SKI_RUN_SPLIT", "noOfSplits": 11, "elevationLoss": 900.0}]}]
            """;

    @TempDir
    Path folder;

    private final ActivityRepository repository = mock(ActivityRepository.class);
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer garmin = MockRestServiceServer.bindTo(builder).build();

    @Test
    void asksForKeyWhenItIsMissing() {
        assertThat(service(" ").sync().state()).isEqualTo(State.NO_KEY);
    }

    @Test
    void readsActivitiesWithTheAccessToken() {
        expectToken("token-1");
        expectActivities("token-1");

        var result = service("test-key").sync();

        verify(repository).saveFirstName("Test");
        assertThat(result.state()).isEqualTo(State.READY);
        assertThat(savedActivities()).containsExactly(
                new Activity("7", "Morning run", "running", Instant.parse("2026-12-24T05:00:00Z"),
                        LocalDateTime.parse("2026-12-24T07:00:00"), 1800.0, 5000.5, null, null, null, null,
                        new Details("Sofia", null, null, null, null, null, null, null, null, null, List.of()),
                        List.of(new Split("SKI_RUN_SPLIT", 11, null, null, null, 900.0, null)), null));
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
        service.sync();

        assertThat(service.sync().state()).isEqualTo(State.READY);
        garmin.verify();
    }

    @Test
    void reportsRejectedKey() {
        garmin.expect(header("Authorization", "ApiKey test-key")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThat(service("test-key").sync().state()).isEqualTo(State.KEY_REJECTED);
    }

    @Test
    void reportsRateLimit() {
        expectToken("token-1");
        garmin.expect(header("Authorization", "Bearer token-1")).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThat(service("test-key").sync().state()).isEqualTo(State.RATE_LIMITED);
    }

    @Test
    void reportsUnknownFormat() {
        expectToken("token-1");
        garmin.expect(header("Authorization", "Bearer token-1"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThat(service("test-key").sync().state()).isEqualTo(State.UNAVAILABLE);
    }

    @Test
    void savesAcceptedKeyAndKeepsOtherLines() throws IOException {
        Path file = folder.resolve(".env");
        Files.writeString(file, "DB_PASSWORD=secret\nGARMIN_API_KEY=\n");
        expectToken("token-1");
        expectActivities("token-1");

        var result = service("").changeKey(" test-key\n");

        assertThat(result.state()).isEqualTo(State.READY);
        assertThat(savedActivities()).hasSize(1);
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

    @Test
    void readsAllPagesOnce() {
        expectToken("token-1");
        expectPage("token-1", 0, ACTIVITIES);
        expectPage("token-1", 1, ACTIVITIES.replace("7,", "8,"));
        expectPage("token-1", 2, ACTIVITIES);

        service("test-key").sync();

        assertThat(savedActivities()).extracting(Activity::id).containsExactly("7", "8");
        garmin.verify();
    }

    @Test
    void firstSyncReadsFullHistory() {
        expectFirstDay(LocalDate.of(2000, 1, 1));
        service("test-key").sync();
        garmin.verify();
    }

    @Test
    void laterSyncReadsThirtyDays() {
        when(repository.findLastSync()).thenReturn(Optional.of(Instant.now()));
        expectFirstDay(LocalDate.now().minusDays(30));
        service("test-key").sync();
        garmin.verify();
    }

    @Test
    void syncAfterLongBreakLeavesNoGap() {
        when(repository.findLastSync()).thenReturn(Optional.of(Instant.now().minus(Duration.ofDays(90))));
        expectFirstDay(LocalDate.ofInstant(Instant.now().minus(Duration.ofDays(90)), ZoneId.systemDefault()).minusDays(1));
        service("test-key").sync();
        garmin.verify();
    }

    @Test
    void savesNothingWhenGarminFails() {
        expectToken("token-1");
        expectPage("token-1", 0, ACTIVITIES);
        garmin.expect(header("Authorization", "Bearer token-1")).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThat(service("test-key").sync().state()).isEqualTo(State.RATE_LIMITED);
        verify(repository, never()).saveSync(any(), any());
    }

    private void expectFirstDay(LocalDate day) {
        expectToken("token-1");
        garmin.expect(requestTo(Matchers.containsString("&startDate=" + day + "&")))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
    }

    private GarminService service(String key) {
        return new GarminService(new GarminClient(builder), new ApiKeyFile(folder.resolve(".env")),
                repository, key);
    }

    private void expectToken(String token) {
        garmin.expect(requestTo(Matchers.endsWith("/personal-api-key/token")))
                .andExpect(header("Authorization", "ApiKey test-key"))
                .andRespond(withSuccess(token, MediaType.TEXT_PLAIN));
    }

    /** One page with an activity, then an empty page that ends the sync. */
    private void expectActivities(String token) {
        expectPage(token, 0, ACTIVITIES);
        expectPage(token, 1, "[]");
    }

    private void expectPage(String token, int start, String json) {
        garmin.expect(requestTo(Matchers.containsString("/activities/search/activities?start=" + start + "&limit=50&")))
                .andExpect(header("Authorization", "Bearer " + token))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
    }

    @SuppressWarnings("unchecked")
    private List<Activity> savedActivities() {
        ArgumentCaptor<List<Activity>> saved = ArgumentCaptor.forClass(List.class);
        verify(repository).saveSync(saved.capture(), any());
        return saved.getValue();
    }
}
