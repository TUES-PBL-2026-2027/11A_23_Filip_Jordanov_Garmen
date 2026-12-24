package bg.tues.garmin;

import bg.tues.garmin.WeatherService.Answer;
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
public class WeatherController {

    private final WeatherService service;
    private final WeatherRepository repository;

    public WeatherController(WeatherService service, WeatherRepository repository) {
        this.service = service;
        this.repository = repository;
    }

    public record Permission(boolean allowed) {
    }

    @GetMapping("/api/activities/{id}/weather")
    public ResponseEntity<Answer> weather(@AuthenticationPrincipal SignedInUser user, @PathVariable String id) {
        return ResponseEntity.of(service.weather(user.id(), id));
    }

    @GetMapping("/api/profile/weather")
    public Permission permission(@AuthenticationPrincipal SignedInUser user) {
        return new Permission(repository.isAllowed(user.id()));
    }

    @PutMapping("/api/profile/weather")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void allow(@AuthenticationPrincipal SignedInUser user, @RequestBody Permission body) {
        repository.allow(user.id(), body.allowed());
    }
}
