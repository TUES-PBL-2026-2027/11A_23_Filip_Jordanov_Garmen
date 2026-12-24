package bg.tues.garmin;

import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

/** Keeps the Garmin access token and reads recent activities with it. */
@Service
public class GarminService {

    private static final Logger log = LoggerFactory.getLogger(GarminService.class);
    private static final int DAYS = 30;
    private static final int LIMIT = 20;
    private static final Pattern KEY_FORMAT = Pattern.compile("[A-Za-z0-9._~+/=:-]{1,4096}");

    private final GarminClient client;
    private final ApiKeyFile keyFile;
    private String apiKey;
    private String token;

    public GarminService(GarminClient client, ApiKeyFile keyFile, @Value("${garmin.api-key}") String apiKey) {
        this.client = client;
        this.keyFile = keyFile;
        this.apiKey = apiKey.strip();
    }

    public synchronized Result recentActivities() {
        if (apiKey.isEmpty()) {
            return Result.failed(State.NO_KEY);
        }
        return handleErrors(() -> new Result(State.CONNECTED, load()));
    }

    /** Checks a new key with Garmin and saves it only if Garmin accepts it. */
    public synchronized Result changeKey(String newKey) {
        String key = newKey == null ? "" : newKey.strip();
        if (!KEY_FORMAT.matcher(key).matches()) {
            return Result.failed(State.KEY_REJECTED);
        }
        return handleErrors(() -> {
            String newToken = client.requestToken(key);
            keyFile.save(key);
            apiKey = key;
            token = newToken;
            return recentActivities();
        });
    }

    private static Result handleErrors(Supplier<Result> action) {
        try {
            return action.get();
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
            return Result.failed(State.KEY_REJECTED);
        } catch (HttpClientErrorException.TooManyRequests e) {
            return Result.failed(State.RATE_LIMITED);
        } catch (RestClientException e) {
            log.warn("Garmin request failed: {}", e.getClass().getSimpleName());
            return Result.failed(State.UNAVAILABLE);
        }
    }

    private List<Activity> load() {
        if (token != null) {
            try {
                return request();
            } catch (HttpClientErrorException.Unauthorized e) {
                log.info("The Garmin access token expired. Requesting a new one.");
            }
        }
        token = client.requestToken(apiKey);
        return request();
    }

    private List<Activity> request() {
        LocalDate today = LocalDate.now();
        return client.findActivities(token, today.minusDays(DAYS), today, LIMIT);
    }

    public enum State { NO_KEY, CONNECTED, KEY_REJECTED, RATE_LIMITED, UNAVAILABLE }

    public record Result(State state, List<Activity> activities) {
        static Result failed(State state) {
            return new Result(state, List.of());
        }
    }
}
