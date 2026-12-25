package bg.tues.garmin;

import bg.tues.garmin.DashboardService.ActivityPage;
import java.util.List;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DashboardController {

    private static final int LONGEST_NAME = 120;
    private static final int LONGEST_RESORT = 60;

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping("/api/dashboard")
    public Dashboard dashboard(@AuthenticationPrincipal SignedInUser user, @RequestParam Sport sport,
            @RequestParam(required = false) Integer period, @RequestParam(required = false) Source source,
            @RequestParam(required = false) Long tab, @RequestParam(required = false) String resort) {
        return service.dashboard(user.id(), sport, period, source, tab, resort);
    }

    @GetMapping("/api/timeline")
    public Timeline timeline(@AuthenticationPrincipal SignedInUser user, @RequestParam Sport sport,
            @RequestParam(required = false) Integer period, @RequestParam(required = false) Timeline.Step step,
            @RequestParam(required = false) Source source, @RequestParam(required = false) Long tab,
            @RequestParam(required = false) String resort) {
        return service.timeline(user.id(), sport, period, step, source, tab, resort);
    }

    @GetMapping("/api/activities")
    public List<ActivityRow> activities(
            @AuthenticationPrincipal SignedInUser user,
            @RequestParam Sport sport,
            @RequestParam(required = false) Integer period,
            @RequestParam(defaultValue = "") Set<Category> category,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "false") boolean countedOnly,
            @RequestParam(required = false) Source source,
            @RequestParam(defaultValue = "DATE") ActivityRow.Sort sort,
            @RequestParam(defaultValue = "true") boolean descending,
            @RequestParam(required = false) Long tab,
            @RequestParam(required = false) String resort) {
        return service.activities(user.id(), sport, period, category, search, countedOnly, source, sort, descending,
                tab, resort);
    }

    @GetMapping("/api/activities/{id}")
    public ResponseEntity<ActivityPage> activity(@AuthenticationPrincipal SignedInUser user, @PathVariable String id,
            @RequestParam(defaultValue = "ALL") Sport sport, @RequestParam(required = false) Long tab) {
        return ResponseEntity.of(service.activity(user.id(), id, sport, tab));
    }

    @PutMapping(path = "/api/activities/{id}/day", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ActivityPage> chooseDay(@AuthenticationPrincipal SignedInUser user, @PathVariable String id,
            @RequestBody DayChoice choice) {
        return ResponseEntity.of(service.chooseDay(user.id(), id, choice.counts()));
    }

    @PutMapping(path = "/api/activities/{id}/name", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ActivityPage> rename(@AuthenticationPrincipal SignedInUser user, @PathVariable String id,
            @RequestBody OwnName body) {
        if (body.name() != null && body.name().length() > LONGEST_NAME) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.of(service.rename(user.id(), id, body.name()));
    }

    @PutMapping(path = "/api/activities/{id}/resort", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ActivityPage> chooseResort(@AuthenticationPrincipal SignedInUser user,
            @PathVariable String id, @RequestBody OwnResort body) {
        if (body.name() != null && body.name().length() > LONGEST_RESORT) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.of(service.chooseResort(user.id(), id, body.name()));
    }

    /** @param name an empty name lets the app find the resort again */
    public record OwnResort(String name) {
    }

    /** @param name an empty name brings back the name from Garmin */
    public record OwnName(String name) {
    }

    /** @param counts null lets the app decide */
    public record DayChoice(Boolean counts) {
    }
}
