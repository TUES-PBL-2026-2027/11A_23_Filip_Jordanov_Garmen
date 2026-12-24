package bg.tues.garmin;

import bg.tues.garmin.RouteService.Answer;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RouteController {

    private final RouteService service;
    private final RouteRepository repository;

    public RouteController(RouteService service, RouteRepository repository) {
        this.service = service;
        this.repository = repository;
    }

    public record Background(boolean allowed) {
    }

    @GetMapping("/api/activities/{id}/route")
    public ResponseEntity<Answer> route(@AuthenticationPrincipal SignedInUser user, @PathVariable String id) {
        return ResponseEntity.of(service.route(user.id(), id));
    }

    @GetMapping("/api/profile/map")
    public Background background(@AuthenticationPrincipal SignedInUser user) {
        return new Background(repository.isMapAllowed(user.id()));
    }

    @PutMapping("/api/profile/map")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void allow(@AuthenticationPrincipal SignedInUser user, @RequestBody Background body) {
        repository.allowMap(user.id(), body.allowed());
    }
}
