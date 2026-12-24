package bg.tues.garmin;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Finds the route of an activity. A file gives it at the import. For Garmin, the app asks when the user opens
 * the activity for the first time.
 */
@Service
public class RouteService {

    private static final Logger log = LoggerFactory.getLogger(RouteService.class);

    private final RouteRepository repository;
    private final ActivityRepository activities;
    private final GarminService garmin;

    public RouteService(RouteRepository repository, ActivityRepository activities, GarminService garmin) {
        this.repository = repository;
        this.activities = activities;
        this.garmin = garmin;
    }

    /** NONE: nothing was recorded, for example indoors. NOT_SAVED: a file from before the map. */
    public enum State { READY, NONE, NOT_SAVED, UNAVAILABLE }

    /** @param background true when the user allows map pictures from other services */
    public record Answer(State state, List<Route.Part> parts, boolean background) {

        private static Answer without(State state) {
            return new Answer(state, List.of(), false);
        }
    }

    /** Empty when the user has no such activity. */
    public Optional<Answer> route(long userId, String activityId) {
        return activities.findAll(userId).stream()
                .filter(activity -> activity.id().equals(activityId))
                .findFirst()
                .map(activity -> answer(userId, activity));
    }

    private Answer answer(long userId, Activity activity) {
        Optional<Route> route = repository.find(userId, activity.id());
        if (route.isEmpty() && activity.source() == Source.GARMIN) {
            route = download(userId, activity);
        }
        if (route.isEmpty()) {
            return Answer.without(activity.source() == Source.FILE ? State.NOT_SAVED : State.UNAVAILABLE);
        }
        if (route.get().parts().isEmpty()) {
            return Answer.without(State.NONE);
        }
        return new Answer(State.READY, route.get().parts(), repository.isMapAllowed(userId));
    }

    private Optional<Route> download(long userId, Activity activity) {
        Optional<byte[]> file = garmin.activityFile(userId, activity.id());
        if (file.isEmpty()) {
            return Optional.empty();
        }
        try {
            Route route = file.get().length == 0 ? Route.EMPTY
                    : Route.of(ImportService.recordedTrack(file.get()), activity.category());
            repository.save(userId, activity.id(), route);
            return Optional.of(route);
        } catch (IOException | UnreadableFileException e) {
            log.warn("Could not read an activity file from Garmin: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }
}
