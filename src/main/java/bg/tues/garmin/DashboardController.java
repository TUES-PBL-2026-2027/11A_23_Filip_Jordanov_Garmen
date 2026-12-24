package bg.tues.garmin;

import bg.tues.garmin.DashboardService.ActivityPage;
import java.util.List;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping("/api/dashboard")
    public Dashboard dashboard(@RequestParam Sport sport, @RequestParam(required = false) Integer period) {
        return service.dashboard(sport, period);
    }

    @GetMapping("/api/timeline")
    public Timeline timeline(@RequestParam Sport sport, @RequestParam(required = false) Integer period,
            @RequestParam(required = false) Timeline.Step step) {
        return service.timeline(sport, period, step);
    }

    @GetMapping("/api/activities")
    public List<ActivityRow> activities(
            @RequestParam Sport sport,
            @RequestParam(required = false) Integer period,
            @RequestParam(defaultValue = "") Set<Category> category,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "false") boolean countedOnly,
            @RequestParam(defaultValue = "DATE") ActivityRow.Sort sort,
            @RequestParam(defaultValue = "true") boolean descending) {
        return service.activities(sport, period, category, search, countedOnly, sort, descending);
    }

    @GetMapping("/api/activities/{id}")
    public ResponseEntity<ActivityPage> activity(@PathVariable String id) {
        return ResponseEntity.of(service.activity(id));
    }

    @PutMapping(path = "/api/activities/{id}/day", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ActivityPage> chooseDay(@PathVariable String id, @RequestBody DayChoice choice) {
        return ResponseEntity.of(service.chooseDay(id, choice.counts()));
    }

    /** @param counts null lets the app decide */
    public record DayChoice(Boolean counts) {
    }
}
