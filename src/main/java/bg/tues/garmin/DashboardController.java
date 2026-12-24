package bg.tues.garmin;

import java.util.List;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping("/api/dashboard")
    public Dashboard dashboard(@RequestParam(required = false) Integer season) {
        return service.dashboard(season);
    }

    @GetMapping("/api/activities")
    public List<ActivityRow> activities(
            @RequestParam(required = false) Integer season,
            @RequestParam(defaultValue = "") Set<Category> category,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "DATE") ActivityRow.Sort sort,
            @RequestParam(defaultValue = "true") boolean descending) {
        return service.activities(season, category, search, sort, descending);
    }

    @GetMapping("/api/activities/{id}")
    public ResponseEntity<ActivityPage> activity(@PathVariable String id) {
        return ResponseEntity.of(service.activity(id).map(activity ->
                new ActivityPage(ActivityRow.of(activity), activity)));
    }

    /** The table values together with all details. */
    public record ActivityPage(ActivityRow summary, Activity activity) {
    }
}
