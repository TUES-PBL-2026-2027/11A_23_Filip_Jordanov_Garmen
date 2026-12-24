package bg.tues.garmin;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class YearController {

    private final ActivityRepository activities;

    public YearController(ActivityRepository activities) {
        this.activities = activities;
    }

    @GetMapping("/api/year")
    public YearReview year(@AuthenticationPrincipal SignedInUser user, @RequestParam(required = false) Integer year) {
        return YearReview.of(activities.findAll(user.id()), year);
    }
}
