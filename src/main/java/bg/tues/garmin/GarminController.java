package bg.tues.garmin;

import org.springframework.http.MediaType;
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

    @GetMapping("/api/garmin/activities")
    public GarminService.Result activities() {
        return service.savedActivities();
    }

    @PostMapping(path = "/api/garmin/sync", consumes = MediaType.APPLICATION_JSON_VALUE)
    public GarminService.Result sync() {
        return service.sync();
    }

    /** Accepts only JSON, so a form on another website cannot send a key here. */
    @PutMapping(path = "/api/garmin/key", consumes = MediaType.APPLICATION_JSON_VALUE)
    public GarminService.Result saveKey(@RequestBody KeyRequest request) {
        return service.changeKey(request.key());
    }

    public record KeyRequest(String key) {
    }
}
