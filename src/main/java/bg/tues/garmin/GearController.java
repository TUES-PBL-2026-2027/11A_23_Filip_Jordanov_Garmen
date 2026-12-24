package bg.tues.garmin;

import bg.tues.garmin.GearService.GearTotals;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GearController {

    private final GearService service;

    public GearController(GearService service) {
        this.service = service;
    }

    public record GearRequest(String name, List<Category> categories) {
    }

    /** @param used null removes the answer */
    public record Answer(Boolean used) {
    }

    @GetMapping("/api/gear")
    public List<GearTotals> gear(@AuthenticationPrincipal SignedInUser user) {
        return service.totals(user.id());
    }

    @PostMapping("/api/gear")
    public ResponseEntity<Void> create(@AuthenticationPrincipal SignedInUser user, @RequestBody GearRequest body) {
        return result(service.save(user.id(), null, body.name(), body.categories()), HttpStatus.BAD_REQUEST);
    }

    @PutMapping("/api/gear/{gearId}")
    public ResponseEntity<Void> change(@AuthenticationPrincipal SignedInUser user, @PathVariable long gearId,
            @RequestBody GearRequest body) {
        return result(service.save(user.id(), gearId, body.name(), body.categories()), HttpStatus.BAD_REQUEST);
    }

    @DeleteMapping("/api/gear/{gearId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal SignedInUser user, @PathVariable long gearId) {
        return result(service.delete(user.id(), gearId), HttpStatus.NOT_FOUND);
    }

    @PutMapping("/api/activities/{activityId}/gear/{gearId}")
    public ResponseEntity<Void> answer(@AuthenticationPrincipal SignedInUser user, @PathVariable String activityId,
            @PathVariable long gearId, @RequestBody Answer body) {
        return result(service.answer(user.id(), activityId, gearId, body.used()), HttpStatus.NOT_FOUND);
    }

    private static ResponseEntity<Void> result(boolean worked, HttpStatus problem) {
        return ResponseEntity.status(worked ? HttpStatus.NO_CONTENT : problem).build();
    }
}
