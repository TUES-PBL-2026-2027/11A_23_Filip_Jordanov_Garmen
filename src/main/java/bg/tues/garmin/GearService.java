package bg.tues.garmin;

import bg.tues.garmin.GearRepository.Gear;
import bg.tues.garmin.GearRepository.Use;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Knows the user's gear. It never guesses: only the user's "yes" counts as used. */
@Service
public class GearService {

    private static final int LONGEST_NAME = 100;

    private final GearRepository repository;
    private final ActivityRepository activities;

    public GearService(GearRepository repository, ActivityRepository activities) {
        this.repository = repository;
        this.activities = activities;
    }

    /** @param used null when the user did not answer yet */
    public record Question(long id, String name, Boolean used) {
    }

    /** Gear with the totals of all activities where the user said "yes". */
    public record GearTotals(Gear gear, int days, double distanceMeters, double climbMeters, double seconds) {
    }

    /** All gear for this kind of activity, and gear that already has an answer. */
    public List<Question> questions(long userId, Activity activity) {
        Map<Long, Boolean> answers = repository.findAnswers(userId, activity.id());
        return repository.findAll(userId).stream()
                .filter(gear -> gear.categories().contains(activity.category()) || answers.containsKey(gear.id()))
                .map(gear -> new Question(gear.id(), gear.name(), answers.get(gear.id())))
                .toList();
    }

    public List<GearTotals> totals(long userId) {
        Map<String, Activity> byId = activities.findAll(userId).stream()
                .collect(Collectors.toMap(Activity::id, Function.identity()));
        Map<Long, List<Activity>> used = repository.findUses(userId).stream()
                .collect(Collectors.groupingBy(Use::gearId, Collectors.mapping(use -> byId.get(use.activityId()),
                        Collectors.toList())));
        return repository.findAll(userId).stream()
                .map(gear -> totals(gear, used.getOrDefault(gear.id(), List.of())))
                .toList();
    }

    /** @param gearId null for new gear. Returns false when the values are wrong or the gear is unknown. */
    public boolean save(long userId, Long gearId, String name, List<Category> categories) {
        if (name == null || name.isBlank() || name.length() > LONGEST_NAME || categories == null || categories.isEmpty()
                || categories.stream().anyMatch(Objects::isNull)) {
            return false;
        }
        List<Category> chosen = categories.stream().distinct().toList();
        if (gearId != null) {
            return repository.change(userId, gearId, name.strip(), chosen);
        }
        repository.create(userId, name.strip(), chosen);
        return true;
    }

    public boolean delete(long userId, long gearId) {
        return repository.delete(userId, gearId);
    }

    public boolean answer(long userId, String activityId, long gearId, Boolean used) {
        return repository.saveAnswer(userId, activityId, gearId, Optional.ofNullable(used));
    }

    private static GearTotals totals(Gear gear, List<Activity> used) {
        return new GearTotals(gear,
                (int) used.stream().map(Activity::day).distinct().count(),
                sum(used, Activity::ownDistanceMeters),
                sum(used, Activity::ownAscentMeters),
                sum(used, Activity::durationSeconds));
    }

    private static double sum(List<Activity> used, Function<Activity, Double> value) {
        return used.stream().map(value).filter(Objects::nonNull).mapToDouble(Double::doubleValue).sum();
    }
}
