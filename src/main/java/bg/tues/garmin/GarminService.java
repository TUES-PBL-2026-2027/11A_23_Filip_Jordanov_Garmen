package bg.tues.garmin;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

/** Copies activities from Garmin to the database and reads them from there. */
@Service
public class GarminService {

    private static final Logger log = LoggerFactory.getLogger(GarminService.class);
    private static final int RECENT_DAYS = 30;
    private static final int PAGE_SIZE = 50;
    private static final int SHOWN_ACTIVITIES = 100;
    private static final Pattern KEY_FORMAT = Pattern.compile("[A-Za-z0-9._~+/=:-]{1,4096}");

    private final GarminClient client;
    private final ApiKeyFile keyFile;
    private final ActivityRepository repository;
    private String apiKey;
    private String token;

    public GarminService(GarminClient client, ApiKeyFile keyFile, ActivityRepository repository,
            @Value("${garmin.api-key}") String apiKey) {
        this.client = client;
        this.keyFile = keyFile;
        this.repository = repository;
        this.apiKey = apiKey.strip();
    }

    /** Reads only the database, so it is fast and works without internet. */
    public synchronized Result savedActivities() {
        return result(apiKey.isEmpty() ? State.NO_KEY : State.READY);
    }

    /** Copies new and changed activities from Garmin to the database. */
    public synchronized Result sync() {
        if (apiKey.isEmpty()) {
            return result(State.NO_KEY);
        }
        return handleErrors(() -> {
            Instant now = Instant.now();
            LocalDate today = LocalDate.now();
            repository.saveSync(download(firstDay(repository.findLastSync(), today), today), now);
            return result(State.READY);
        });
    }

    /** Checks a new key with Garmin, saves it only if Garmin accepts it, and starts a sync. */
    public synchronized Result changeKey(String newKey) {
        String key = newKey == null ? "" : newKey.strip();
        if (!KEY_FORMAT.matcher(key).matches()) {
            return result(State.KEY_REJECTED);
        }
        return handleErrors(() -> {
            String newToken = client.requestToken(key);
            keyFile.save(key);
            apiKey = key;
            token = newToken;
            return sync();
        });
    }

    private Result result(State state) {
        return new Result(state, repository.findNewest(SHOWN_ACTIVITIES), repository.count(),
                repository.findLastSync().orElse(null));
    }

    private Result handleErrors(Supplier<Result> action) {
        try {
            return action.get();
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
            return result(State.KEY_REJECTED);
        } catch (HttpClientErrorException.TooManyRequests e) {
            return result(State.RATE_LIMITED);
        } catch (RestClientException e) {
            log.warn("Garmin request failed: {}", e.getClass().getSimpleName());
            return result(State.UNAVAILABLE);
        }
    }

    /** The first sync reads one year. Later syncs read 30 days, or more after a long break. */
    private static LocalDate firstDay(Optional<Instant> lastSync, LocalDate today) {
        if (lastSync.isEmpty()) {
            return today.minusYears(1);
        }
        LocalDate dayBeforeLastSync = LocalDate.ofInstant(lastSync.get(), ZoneId.systemDefault()).minusDays(1);
        LocalDate recent = today.minusDays(RECENT_DAYS);
        return dayBeforeLastSync.isBefore(recent) ? dayBeforeLastSync : recent;
    }

    /** Reads page after page until a page has nothing new. */
    private List<Activity> download(LocalDate from, LocalDate to) {
        Map<String, Activity> found = new LinkedHashMap<>();
        int received = 0;
        boolean foundNew = true;
        while (foundNew) {
            List<Activity> page = requestPage(from, to, received);
            received += page.size();
            foundNew = false;
            for (Activity activity : page) {
                if (activity.isComplete() && found.putIfAbsent(activity.id(), activity) == null) {
                    foundNew = true;
                }
            }
        }
        if (found.isEmpty() && received > 0) {
            throw new RestClientException("Garmin sent activities without the needed values");
        }
        return List.copyOf(found.values());
    }

    private List<Activity> requestPage(LocalDate from, LocalDate to, int start) {
        if (token != null) {
            try {
                return client.findActivities(token, from, to, start, PAGE_SIZE);
            } catch (HttpClientErrorException.Unauthorized e) {
                log.info("The Garmin access token expired. Requesting a new one.");
            }
        }
        token = client.requestToken(apiKey);
        return client.findActivities(token, from, to, start, PAGE_SIZE);
    }

    public enum State { NO_KEY, READY, KEY_REJECTED, RATE_LIMITED, UNAVAILABLE }

    /** The saved activities stay visible, also when Garmin does not answer. */
    public record Result(State state, List<Activity> activities, int total, Instant lastSyncedAt) {
    }
}
