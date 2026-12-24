package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import bg.tues.garmin.AccountRepository.Account;
import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.Activity.Split;
import bg.tues.garmin.GarminService.CheckedKey;
import bg.tues.garmin.GarminService.State;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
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
              "distance": 5000.5, "duration": 1800.0, "locationName": "Sofia", "startLatitude": 42.69751, "startLongitude": 23.32415, "ownerFullName": "Test Person",
              "splitSummaries": [{"splitType": "SKI_RUN_SPLIT", "noOfSplits": 11, "elevationLoss": 900.0}]}]
            """;

    private static final long USER = 1;

    private final KeyVault vault = new KeyVault(Base64.getEncoder().encodeToString(new byte[32]));
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final ActivityRepository repository = mock(ActivityRepository.class);
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer garmin = MockRestServiceServer.bindTo(builder).build();

    @Test
    void asksForKeyWhenItIsMissing() {
        assertThat(service(" ").sync(USER).state()).isEqualTo(State.NO_KEY);
    }

    @Test
    void readsActivitiesWithTheAccessToken() {
        expectToken("token-1");
        expectActivities("token-1");

        var result = service("test-key").sync(USER);

        assertThat(result.state()).isEqualTo(State.READY);
        assertThat(savedActivities()).containsExactly(
                new Activity("7", "Morning run", "running", Instant.parse("2026-12-24T05:00:00Z"),
                        LocalDateTime.parse("2026-12-24T07:00:00"), 1800.0, 5000.5, null, null, null, null,
                        new Details("Sofia", null, null, null, null, null, null, null, null, null, List.of(), 42.7, 23.32),
                        List.of(new Split("SKI_RUN_SPLIT", 11, null, null, null, 900.0, null)), null, null));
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
        service.sync(USER);

        assertThat(service.sync(USER).state()).isEqualTo(State.READY);
        garmin.verify();
    }

    @Test
    void reportsRejectedKey() {
        garmin.expect(header("Authorization", "ApiKey test-key")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThat(service("test-key").sync(USER).state()).isEqualTo(State.KEY_REJECTED);
    }

    @Test
    void reportsRateLimit() {
        expectToken("token-1");
        garmin.expect(header("Authorization", "Bearer token-1")).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThat(service("test-key").sync(USER).state()).isEqualTo(State.RATE_LIMITED);
    }

    @Test
    void reportsUnknownFormat() {
        expectToken("token-1");
        garmin.expect(header("Authorization", "Bearer token-1"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThat(service("test-key").sync(USER).state()).isEqualTo(State.UNAVAILABLE);
    }

    @Test
    void savesAcceptedKeyEncrypted() {
        expectToken("token-1");
        expectActivities("token-1");
        var service = service("");
        doAnswer(call -> when(accounts.findGarminKey(USER)).thenReturn(Optional.of(call.getArgument(1))))
                .when(accounts).saveGarminKey(eq(USER), any());

        assertThat(service.changeKey(USER, " test-key\n").state()).isEqualTo(State.READY);

        assertThat(savedActivities()).hasSize(1);
        byte[] saved = accounts.findGarminKey(USER).orElseThrow();
        assertThat(new String(saved, StandardCharsets.ISO_8859_1)).doesNotContain("test-key");
        assertThat(vault.decrypt(saved)).isEqualTo("test-key");
        assertThat(vault.encrypt("test-key")).isNotEqualTo(saved);
        garmin.verify();
    }

    @Test
    void doesNotSaveRejectedKey() {
        garmin.expect(header("Authorization", "ApiKey wrong-key")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThat(service("").changeKey(USER, "wrong-key").state()).isEqualTo(State.KEY_REJECTED);
        assertThat(service("").changeKey(USER, "two\nlines").state()).isEqualTo(State.KEY_REJECTED);
        verify(accounts, never()).saveGarminKey(anyLong(), any());
    }

    @Test
    void readsTheOwnerOfNewKey() {
        expectToken("token-1");
        expectPage("token-1", 0, ACTIVITIES);

        assertThat(service("").check("test-key"))
                .isEqualTo(new CheckedKey(State.READY, "test-key", "Test Person", List.of("7")));
    }

    @Test
    void readsAllPagesOnce() {
        expectToken("token-1");
        expectPage("token-1", 0, ACTIVITIES);
        expectPage("token-1", 1, ACTIVITIES.replace("7,", "8,"));
        expectPage("token-1", 2, ACTIVITIES);

        service("test-key").sync(USER);

        assertThat(savedActivities()).extracting(Activity::id).containsExactly("7", "8");
        garmin.verify();
    }

    @Test
    void firstSyncReadsFullHistory() {
        expectFirstDay(LocalDate.of(2000, 1, 1));
        service("test-key").sync(USER);
        garmin.verify();
    }

    @Test
    void laterSyncReadsThirtyDays() {
        when(repository.findLastSync(USER)).thenReturn(Optional.of(Instant.now()));
        expectFirstDay(LocalDate.now().minusDays(30));
        service("test-key").sync(USER);
        garmin.verify();
    }

    @Test
    void syncAfterLongBreakLeavesNoGap() {
        when(repository.findLastSync(USER)).thenReturn(Optional.of(Instant.now().minus(Duration.ofDays(90))));
        expectFirstDay(LocalDate.ofInstant(Instant.now().minus(Duration.ofDays(90)), ZoneId.systemDefault()).minusDays(1));
        service("test-key").sync(USER);
        garmin.verify();
    }

    @Test
    void savesNothingWhenGarminFails() {
        expectToken("token-1");
        expectPage("token-1", 0, ACTIVITIES);
        garmin.expect(header("Authorization", "Bearer token-1")).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThat(service("test-key").sync(USER).state()).isEqualTo(State.RATE_LIMITED);
        verify(repository, never()).saveSync(anyLong(), any(), any());
    }

    private void expectFirstDay(LocalDate day) {
        expectToken("token-1");
        garmin.expect(requestTo(Matchers.containsString("&startDate=" + day + "&")))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
    }

    private GarminService service(String key) {
        when(accounts.find(USER)).thenReturn(new Account(USER, "test@example.com", "Test", "hash"));
        when(accounts.findGarminKey(USER)).thenReturn(key.isBlank() ? Optional.empty() : Optional.of(vault.encrypt(key)));
        return new GarminService(new GarminClient(builder), accounts, repository, vault);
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
        verify(repository).saveSync(eq(USER), saved.capture(), any());
        return saved.getValue();
    }
}
