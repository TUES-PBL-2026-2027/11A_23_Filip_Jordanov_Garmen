package bg.tues.garmin;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.Activity.Split;
import java.net.http.HttpClient;
import java.time.Duration;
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
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/** Sends requests to the Garmin Personal API. */
@Component
public class GarminClient {

    private static final String BASE_URL = "https://personal.connectapi.garmin.com";
    private static final String TOKEN_PATH = "/personalapitoken-service/personal-api/personal-api-key/token";
    private static final String ACTIVITIES_PATH = "/activitylist-service/activities/search/activities";
    private static final String FILE_PATH = "/download-service/files/activity/{id}";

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
    public Page findActivities(String token, LocalDate from, LocalDate to, int start, int limit) {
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
        String ownerName = null;
        for (JsonNode item : activityList(body)) {
            activities.add(toActivity(item));
            ownerName = text(item.path("ownerFullName"));
        }
        return new Page(activities, ownerName);
    }

    /** The recorded file of one activity, in a ZIP file. Empty when Garmin has no file for it. */
    public byte[] downloadActivity(String token, String activityId) {
        try {
            byte[] file = http.get()
                    .uri(FILE_PATH, activityId)
                    .header("Authorization", "Bearer " + token)
                    .accept(MediaType.ALL)
                    .retrieve()
                    .body(byte[].class);
            return file == null ? new byte[0] : file;
        } catch (HttpClientErrorException.NotFound e) {
            return new byte[0]; // for example, an activity that the user typed in
        }
    }

    /** @param ownerName the full name in Garmin, or null when the page is empty */
    public record Page(List<Activity> activities, String ownerName) {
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
        LocalDateTime startedUtc = time(item.path("startTimeGMT"));
        LocalDateTime startedLocal = time(item.path("startTimeLocal"));
        return new Activity(
                text(item.path("activityId")),
                text(item.path("activityName")),
                text(type.isObject() ? type.path("typeKey") : type),
                startedUtc == null ? null : startedUtc.toInstant(ZoneOffset.UTC),
                startedLocal == null ? startedUtc : startedLocal,
                number(item.path("duration")),
                number(item.path("distance")),
                number(item.path("elevationGain")),
                number(item.path("calories")),
                number(item.path("averageHR")),
                number(item.path("maxHR")),
                toDetails(item),
                toSplits(item.path("splitSummaries")),
                null,
                null);
    }

    private static Details toDetails(JsonNode item) {
        List<Double> zones = new ArrayList<>();
        for (int zone = 1; zone <= 5; zone++) {
            Double seconds = number(item.path("hrTimeInZone_" + zone));
            if (seconds != null) {
                zones.add(seconds);
            }
        }
        return new Details(
                text(item.path("locationName")),
                number(item.path("elapsedDuration")),
                number(item.path("movingDuration")),
                number(item.path("elevationLoss")),
                number(item.path("minElevation")),
                number(item.path("maxElevation")),
                number(item.path("averageSpeed")),
                number(item.path("maxSpeed")),
                number(item.path("steps")),
                number(item.path("activityTrainingLoad")),
                zones.size() == 5 ? List.copyOf(zones) : List.of(),
                rounded(item.path("startLatitude")),
                rounded(item.path("startLongitude")));
    }

    private static List<Split> toSplits(JsonNode list) {
        List<Split> splits = new ArrayList<>();
        for (JsonNode item : list) {
            String type = text(item.path("splitType"));
            Double count = number(item.path("noOfSplits"));
            if (type != null && count != null) {
                splits.add(new Split(type, count.intValue(),
                        number(item.path("duration")),
                        number(item.path("distance")),
                        number(item.path("totalAscent")),
                        number(item.path("elevationLoss")),
                        number(item.path("maxSpeed"))));
            }
        }
        return List.copyOf(splits);
    }

    /** Garmin sends times without a time zone, for example "2026-12-24 05:00:00". */
    private static LocalDateTime time(JsonNode value) {
        String text = text(value);
        if (text == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(text.replace(' ', 'T').replace("Z", ""));
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String text(JsonNode value) {
        return value.isString() || value.isNumber() ? value.asString() : null;
    }

    /** Two decimals are about 1 km. The app never keeps the exact start. */
    private static Double rounded(JsonNode degrees) {
        return degrees.isNumber() ? Math.round(degrees.doubleValue() * 100) / 100.0 : null;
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
