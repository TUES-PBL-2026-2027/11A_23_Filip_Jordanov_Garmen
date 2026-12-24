package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.WeatherService.State;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Uses a fake weather server, so it needs no internet. Also checks which links a note accepts. */
class WeatherTest {

    private static final long USER = 1;
    private static final String HOURS = """
            {"hourly": {
              "time": ["2026-12-19T06:00", "2026-12-19T07:00", "2026-12-19T08:00", "2026-12-19T09:00", "2026-12-19T10:00"],
              "temperature_2m": [-20.0, -4.0, -2.5, 1.0, 20.0],
              "apparent_temperature": [-30.0, -9.0, -7.0, -3.0, 20.0],
              "rain": [9.0, 9.0, 0.0, 0.5, 9.0],
              "snowfall": [9.0, 9.0, 1.4, 0.7, 9.0],
              "wind_speed_10m": [90.0, 12.0, 18.0, 15.0, 90.0],
              "wind_gusts_10m": [null, null, null, null, null],
              "weather_code": [99, 3, 73, 1, 99]}}
            """;

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final WeatherRepository repository = mock(WeatherRepository.class);
    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final WeatherService service = new WeatherService(new WeatherClient(builder), repository, activities);

    @BeforeEach
    void saveTour() {
        when(activities.findAll(USER)).thenReturn(List.of(tour(42.27, 23.61)));
        when(repository.isAllowed(USER)).thenReturn(true);
    }

    @Test
    void usesOnlyTheHoursOfTheActivity() {
        server.expect(queryParam("latitude", "42.27")).andExpect(queryParam("elevation", "2300"))
                .andExpect(queryParam("start_date", "2026-12-19"))
                .andRespond(withSuccess(HOURS, MediaType.APPLICATION_JSON));

        var answer = service.weather(USER, "1").orElseThrow();

        var expected = new Weather(73, -4.0, 1.0, -9.0, 18.0, null, 0.5, 2.1);
        assertThat(answer.state()).isEqualTo(State.READY);
        assertThat(answer.weather()).isEqualTo(expected);
        assertThat(answer.weather().getText()).isEqualTo("Snow");
        verify(repository).save(USER, "1", expected);
    }

    @Test
    void sendsNothingWithoutPermission() {
        when(repository.isAllowed(USER)).thenReturn(false);

        assertThat(service.weather(USER, "1").orElseThrow().state()).isEqualTo(State.OFF);
        server.verify(); // no request
    }

    @Test
    void reportsProblems() {
        server.expect(queryParam("latitude", "42.27")).andRespond(withServerError());
        assertThat(service.weather(USER, "1").orElseThrow().state()).isEqualTo(State.UNAVAILABLE);

        when(activities.findAll(USER)).thenReturn(List.of(tour(null, null)));
        assertThat(service.weather(USER, "1").orElseThrow().state()).isEqualTo(State.NO_PLACE);
        assertThat(service.weather(USER, "unknown")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"https://example.com/a?b=1, https://example.com/a?b=1", "example.com/results, https://example.com/results",
            "example.com:8080/x, https://example.com:8080/x"})
    void acceptsWebAddresses(String link, String saved) {
        assertThat(NoteController.webAddress(link)).contains(saved);
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "JavaScript:alert(1)//a.b", "data:text/html,x", "file:///etc/passwd", "two words", "word"})
    void refusesOtherLinks(String link) {
        assertThat(NoteController.webAddress(link)).isEmpty();
    }

    /** From 07:30 to 08:30 UTC. */
    private static Activity tour(Double latitude, Double longitude) {
        var details = new Details(null, 3600.0, null, null, null, 2300.0, null, null, null, null, List.of(), latitude, longitude);
        return new Activity("1", "Tour", "backcountry_skiing", Instant.parse("2026-12-19T07:30:00Z"),
                LocalDateTime.parse("2026-12-19T09:30:00"), 3000.0, null, null, null, null, null, details, List.of(), null, null);
    }
}
