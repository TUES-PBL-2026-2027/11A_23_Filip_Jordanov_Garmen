package bg.tues.garmin;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/** Sends requests to the Garmin Personal API. */
@Component
public class GarminClient {

    private static final String BASE_URL = "https://personal.connectapi.garmin.com";
    private static final String TOKEN_PATH = "/personalapitoken-service/personal-api/personal-api-key/token";
    private static final String ACTIVITIES_PATH = "/activitylist-service/activities/search/activities";

    private final RestClient http;

    @Autowired
    public GarminClient() {
        this(RestClient.builder().requestFactory(requestFactory()));
    }

    GarminClient(RestClient.Builder builder) {
        this.http = builder.baseUrl(BASE_URL).build();
    }

    /** Exchanges the API key for an access token. */
    public String requestToken(String apiKey) {
        String token = http.post()
                .uri(TOKEN_PATH)
                .header("Authorization", "ApiKey " + apiKey)
                .accept(MediaType.ALL)
                .retrieve()
                .body(String.class);
        return token == null ? "" : token.strip();
    }

    /** Reads one page of activities, newest first. "start" is the number of activities to skip. */
    public List<Activity> findActivities(String token, LocalDate from, LocalDate to, int start, int limit) {
        JsonNode body = http.get()
                .uri(uri -> uri.path(ACTIVITIES_PATH)
                        .queryParam("start", start)
                        .queryParam("limit", limit)
                        .queryParam("startDate", from)
                        .queryParam("endDate", to)
                        .build())
                .header("Authorization", "Bearer " + token)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JsonNode.class);

        List<Activity> activities = new ArrayList<>();
        for (JsonNode item : activityList(body)) {
            activities.add(toActivity(item));
        }
        return activities;
    }

    /** Garmin's example client accepts a plain list, "activities", and "activityList". */
    private static JsonNode activityList(JsonNode body) {
        if (body != null) {
            for (JsonNode list : List.of(body, body.path("activities"), body.path("activityList"))) {
                if (list.isArray()) {
                    return list;
                }
            }
        }
        throw new RestClientException("Garmin sent activities in an unknown format");
    }

    private static Activity toActivity(JsonNode item) {
        JsonNode type = item.path("activityType");
        return new Activity(
                text(item.path("activityId")),
                text(item.path("activityName")),
                text(type.isObject() ? type.path("typeKey") : type),
                utcTime(text(item.path("startTimeGMT"))),
                number(item.path("duration")),
                number(item.path("distance")),
                number(item.path("elevationGain")),
                number(item.path("calories")),
                number(item.path("averageHR")),
                number(item.path("maxHR")));
    }

    /** Garmin sends UTC times without a time zone, for example "2026-12-24 05:00:00". */
    private static Instant utcTime(String value) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.replace(' ', 'T').replace("Z", "")).toInstant(ZoneOffset.UTC);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String text(JsonNode value) {
        return value.isString() || value.isNumber() ? value.asString() : null;
    }

    private static Double number(JsonNode value) {
        return value.isNumber() ? value.doubleValue() : null;
    }

    private static JdkClientHttpRequestFactory requestFactory() {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        factory.setReadTimeout(Duration.ofSeconds(30));
        return factory;
    }
}
