package bg.tues.garmin;

import bg.tues.garmin.Activity.Details;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

/** Finds the weather of an activity. It asks the weather service only when the user allows it. */
@Service
public class WeatherService {

    private static final Logger log = LoggerFactory.getLogger(WeatherService.class);

    private final WeatherClient client;
    private final WeatherRepository repository;
    private final ActivityRepository activities;

    public WeatherService(WeatherClient client, WeatherRepository repository, ActivityRepository activities) {
        this.client = client;
        this.repository = repository;
        this.activities = activities;
    }

    /** NO_PLACE: Garmin sent no start point, for example for indoor sport. */
    public enum State { OFF, NO_PLACE, UNAVAILABLE, READY }

    /**
     * @param weather null when the state is not READY
     * @param elevationMeters the height that the weather is for, or null for the ground at the start
     */
    public record Answer(State state, Weather weather, Double elevationMeters) {
    }

    /** Empty when the user has no such activity. */
    public Optional<Answer> weather(long userId, String activityId) {
        return activities.findAll(userId).stream()
                .filter(activity -> activity.id().equals(activityId))
                .findFirst()
                .map(activity -> answer(userId, activity));
    }

    private Answer answer(long userId, Activity activity) {
        if (!repository.isAllowed(userId)) {
            return new Answer(State.OFF, null, null);
        }
        Details details = activity.details();
        Double elevation = details.maxElevationMeters();
        Optional<Weather> saved = repository.find(userId, activity.id());
        if (saved.isPresent()) {
            return new Answer(State.READY, saved.get(), elevation);
        }
        if (details.latitude() == null || details.longitude() == null) {
            return new Answer(State.NO_PLACE, null, null);
        }
        double seconds = details.elapsedSeconds() != null ? details.elapsedSeconds() : activity.durationSeconds();
        Instant end = activity.startedAt().plusSeconds(Math.round(seconds));
        try {
            Optional<Weather> found = client.find(details.latitude(), details.longitude(), elevation,
                    activity.startedAt(), end);
            found.ifPresent(weather -> repository.save(userId, activity.id(), weather));
            return found.map(weather -> new Answer(State.READY, weather, elevation))
                    .orElse(new Answer(State.UNAVAILABLE, null, null));
        } catch (RestClientException e) {
            log.warn("Weather request failed: {}", e.getClass().getSimpleName());
            return new Answer(State.UNAVAILABLE, null, null);
        }
    }
}
