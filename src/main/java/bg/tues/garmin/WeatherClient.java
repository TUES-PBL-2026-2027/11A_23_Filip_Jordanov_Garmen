package bg.tues.garmin;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Reads past weather from Open-Meteo. It is free for non-commercial use and needs no key. */
@Component
public class WeatherClient {

    private static final String BASE_URL = "https://archive-api.open-meteo.com";

    private final RestClient http;

    @Autowired
    public WeatherClient() {
        this(RestClient.builder().requestFactory(requestFactory()));
    }

    WeatherClient(RestClient.Builder builder) {
        this.http = builder.baseUrl(BASE_URL).build();
    }

    /** @param elevation the height in meters, or null for the ground. Empty when the weather is not known yet. */
    public Optional<Weather> find(double latitude, double longitude, Double elevation, Instant start, Instant end) {
        LocalDateTime from = LocalDateTime.ofInstant(start, ZoneOffset.UTC).truncatedTo(ChronoUnit.HOURS);
        LocalDateTime to = LocalDateTime.ofInstant(end, ZoneOffset.UTC).truncatedTo(ChronoUnit.HOURS).plusHours(1);
        JsonNode body = http.get()
                .uri(uri -> {
                    uri.path("/v1/archive")
                            .queryParam("latitude", latitude)
                            .queryParam("longitude", longitude)
                            .queryParam("start_date", from.toLocalDate())
                            .queryParam("end_date", to.toLocalDate())
                            .queryParam("hourly", "temperature_2m,apparent_temperature,rain,snowfall,"
                                    + "wind_speed_10m,wind_gusts_10m,weather_code")
                            .queryParam("timezone", "GMT");
                    return elevation == null ? uri.build() : uri.queryParam("elevation", Math.round(elevation)).build();
                })
                .retrieve()
                .body(JsonNode.class);
        return body == null ? Optional.empty() : toWeather(body.path("hourly"), from, to);
    }

    private static Optional<Weather> toWeather(JsonNode hourly, LocalDateTime from, LocalDateTime to) {
        List<Double> temperatures = values(hourly, "temperature_2m", from, to);
        List<Double> codes = values(hourly, "weather_code", from, to);
        if (temperatures.isEmpty() || codes.isEmpty()) {
            return Optional.empty();
        }
        // Rain and snow are sums of the hour before, so the first full hour ends one hour later.
        LocalDateTime firstSum = from.plusHours(1);
        return Optional.of(new Weather(
                max(codes).intValue(), // a higher code is worse weather
                min(temperatures),
                max(temperatures),
                min(values(hourly, "apparent_temperature", from, to)),
                max(values(hourly, "wind_speed_10m", from, to)),
                max(values(hourly, "wind_gusts_10m", from, to)),
                sum(values(hourly, "rain", firstSum, to)),
                sum(values(hourly, "snowfall", firstSum, to))));
    }

    /** The known values of these hours. */
    private static List<Double> values(JsonNode hourly, String name, LocalDateTime from, LocalDateTime to) {
        List<Double> values = new ArrayList<>();
        for (int i = 0; i < hourly.path("time").size(); i++) {
            LocalDateTime time = LocalDateTime.parse(hourly.path("time").path(i).asString());
            JsonNode value = hourly.path(name).path(i);
            if (!time.isBefore(from) && !time.isAfter(to) && value.isNumber()) {
                values.add(value.doubleValue());
            }
        }
        return values;
    }

    private static Double min(List<Double> values) {
        return values.stream().min(Double::compare).orElse(null);
    }

    private static Double max(List<Double> values) {
        return values.stream().max(Double::compare).orElse(null);
    }

    private static Double sum(List<Double> values) {
        return values.isEmpty() ? null
                : Math.round(values.stream().mapToDouble(Double::doubleValue).sum() * 100) / 100.0;
    }

    private static JdkClientHttpRequestFactory requestFactory() {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        return factory;
    }
}
