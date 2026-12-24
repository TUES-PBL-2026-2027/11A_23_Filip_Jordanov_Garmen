package bg.tues.garmin;

import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GarminController {

    private final GarminService service;

    public GarminController(GarminService service) {
        this.service = service;
    }

    @GetMapping("/api/garmin/status")
    public GarminService.Status status(@AuthenticationPrincipal SignedInUser user) {
        return service.status(user.id());
    }

    @PostMapping(path = "/api/garmin/sync", consumes = MediaType.APPLICATION_JSON_VALUE)
    public GarminService.Status sync(@AuthenticationPrincipal SignedInUser user) {
        return service.sync(user.id());
    }

    @PutMapping(path = "/api/garmin/key", consumes = MediaType.APPLICATION_JSON_VALUE)
    public GarminService.Status saveKey(@AuthenticationPrincipal SignedInUser user, @RequestBody KeyRequest request) {
        return service.changeKey(user.id(), request.key());
    }

    public record KeyRequest(String key) {
    }
}
