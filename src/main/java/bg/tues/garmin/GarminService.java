package bg.tues.garmin;

import bg.tues.garmin.GarminClient.Page;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

/** Copies activities from Garmin to the database. */
@Service
public class GarminService {

    private static final Logger log = LoggerFactory.getLogger(GarminService.class);
    private static final int RECENT_DAYS = 30;
    private static final int PAGE_SIZE = 50;
    private static final LocalDate FULL_HISTORY = LocalDate.of(2000, 1, 1);
    private static final Pattern KEY_FORMAT = Pattern.compile("[A-Za-z0-9._~+/=:-]{1,4096}");

    private final GarminClient client;
    private final AccountRepository accounts;
    private final ActivityRepository repository;
    private final KeyVault vault;
    /** Access tokens by user id. They work for one day, so they are not saved. */
    private final Map<Long, String> tokens = new ConcurrentHashMap<>();

    public GarminService(GarminClient client, AccountRepository accounts, ActivityRepository repository, KeyVault vault) {
        this.client = client;
        this.accounts = accounts;
        this.repository = repository;
        this.vault = vault;
    }

    /** Reads only the database, so it is fast and works without internet. */
    public Status status(long userId) {
        return status(userId, accounts.findGarminKey(userId).isEmpty() ? State.NO_KEY : State.READY);
    }

    /** Copies new and changed activities from Garmin to the database. */
    public synchronized Status sync(long userId) {
        Optional<String> key = accounts.findGarminKey(userId).map(vault::decrypt);
        if (key.isEmpty()) {
            return status(userId, State.NO_KEY);
        }
        State state = handleErrors(() -> {
            Instant now = Instant.now();
            LocalDate today = LocalDate.now();
            LocalDate firstDay = firstDay(repository.findLastSync(userId), today);
            repository.saveSync(userId, download(userId, key.get(), firstDay, today), now);
        });
        return status(userId, state);
    }

    /** Checks a new key with Garmin, saves it only if Garmin accepts it, and starts a sync. */
    public synchronized Status changeKey(long userId, String newKey) {
        String key = newKey == null ? "" : newKey.strip();
        if (!KEY_FORMAT.matcher(key).matches()) {
            return status(userId, State.KEY_REJECTED);
        }
        State state = handleErrors(() -> {
            tokens.put(userId, client.requestToken(key));
            accounts.saveGarminKey(userId, vault.encrypt(key));
        });
        return state == State.READY ? sync(userId) : status(userId, state);
    }

    /** Checks the key of a person without an account and reads who it belongs to. */
    public CheckedKey check(String newKey) {
        String key = newKey == null ? "" : newKey.strip();
        if (!KEY_FORMAT.matcher(key).matches()) {
            return new CheckedKey(State.KEY_REJECTED, null, null, List.of());
        }
        AtomicReference<Page> page = new AtomicReference<>();
        State state = handleErrors(() ->
                page.set(client.findActivities(client.requestToken(key), FULL_HISTORY, LocalDate.now(), 0, PAGE_SIZE)));
        return state != State.READY ? new CheckedKey(state, null, null, List.of())
                : new CheckedKey(state, key, page.get().ownerName(),
                        page.get().activities().stream().map(Activity::id).filter(Objects::nonNull).toList());
    }

    /**
     * The recorded file of one activity.
     *
     * @return no value when Garmin cannot send it now, and an empty array when Garmin has no file for it
     */
    public Optional<byte[]> activityFile(long userId, String activityId) {
        Optional<String> key = accounts.findGarminKey(userId).map(vault::decrypt);
        if (key.isEmpty()) {
            return Optional.empty();
        }
        AtomicReference<byte[]> file = new AtomicReference<>();
        State state = handleErrors(() ->
                file.set(withToken(userId, key.get(), token -> client.downloadActivity(token, activityId))));
        return state == State.READY ? Optional.of(file.get()) : Optional.empty();
    }

    /** Removes the access token of a deleted user. */
    public void forget(long userId) {
        tokens.remove(userId);
    }

    private Status status(long userId, State state) {
        return new Status(state, accounts.find(userId).firstName(), repository.count(userId),
                repository.findLastSync(userId).orElse(null));
    }

    private static State handleErrors(Runnable action) {
        try {
            action.run();
            return State.READY;
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
            return State.KEY_REJECTED;
        } catch (HttpClientErrorException.TooManyRequests e) {
            return State.RATE_LIMITED;
        } catch (RestClientException e) {
            log.warn("Garmin request failed: {}", e.getClass().getSimpleName());
            return State.UNAVAILABLE;
        }
    }

    /** The first sync reads everything. Later syncs read 30 days, or more after a long break. */
    private static LocalDate firstDay(Optional<Instant> lastSync, LocalDate today) {
        if (lastSync.isEmpty()) {
            return FULL_HISTORY;
        }
        LocalDate dayBeforeLastSync = LocalDate.ofInstant(lastSync.get(), ZoneId.systemDefault()).minusDays(1);
        LocalDate recent = today.minusDays(RECENT_DAYS);
        return dayBeforeLastSync.isBefore(recent) ? dayBeforeLastSync : recent;
    }

    /** Reads page after page until a page has nothing new. */
    private List<Activity> download(long userId, String key, LocalDate from, LocalDate to) {
        Map<String, Activity> found = new LinkedHashMap<>();
        int received = 0;
        boolean foundNew = true;
        while (foundNew) {
            List<Activity> page = requestPage(userId, key, from, to, received);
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

    private List<Activity> requestPage(long userId, String key, LocalDate from, LocalDate to, int start) {
        return withToken(userId, key, token -> client.findActivities(token, from, to, start, PAGE_SIZE).activities());
    }

    /** Uses the saved access token, and asks for a new one when it expired. */
    private <T> T withToken(long userId, String key, Function<String, T> request) {
        String token = tokens.get(userId);
        if (token != null) {
            try {
                return request.apply(token);
            } catch (HttpClientErrorException.Unauthorized e) {
                log.info("The Garmin access token expired. Requesting a new one.");
            }
        }
        String newToken = client.requestToken(key);
        tokens.put(userId, newToken);
        return request.apply(newToken);
    }

    /** @param key the clean key, or null when Garmin did not accept it */
    public record CheckedKey(State state, String key, String ownerName, List<String> recentActivityIds) {
    }

    public enum State { NO_KEY, READY, KEY_REJECTED, RATE_LIMITED, UNAVAILABLE }

    public record Status(State state, String firstName, int total, Instant lastSyncedAt) {
    }
}
