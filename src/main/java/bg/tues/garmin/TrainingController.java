package bg.tues.garmin;

import java.time.LocalDate;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TrainingController {

    private final ActivityRepository activities;
    private final GoalRepository goals;

    public TrainingController(ActivityRepository activities, GoalRepository goals) {
        this.activities = activities;
        this.goals = goals;
    }

    /**
     * @param today the date where the user is. The server can be in another time zone.
     * @param open false in the evening, so that today gets no suggestion
     */
    @GetMapping("/api/training")
    public ResponseEntity<Training> training(@AuthenticationPrincipal SignedInUser user, @RequestParam LocalDate today,
            @RequestParam(defaultValue = "true") boolean open) {
        // Java's dates go to a billion years, and the week around such a date does not exist.
        if (today.getYear() < 1980 || today.getYear() > 2200) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(Training.of(activities.findAll(user.id()), goals.find(user.id()), today, open));
    }

    @PutMapping(path = "/api/training/goal", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> save(@AuthenticationPrincipal SignedInUser user, @RequestBody Goal goal) {
        if (goal.created() == null || !goal.isValid()) {
            return ResponseEntity.badRequest().build();
        }
        goals.save(user.id(), goal);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/training/goal")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal SignedInUser user) {
        goals.delete(user.id());
        return ResponseEntity.noContent().build();
    }
}
