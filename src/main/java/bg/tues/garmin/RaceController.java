package bg.tues.garmin;

import java.time.LocalDate;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RaceController {

    private final RaceService service;

    public RaceController(RaceService service) {
        this.service = service;
    }

    /** @param code only for joining */
    public record Entry(String nickname, String code) {
    }

    public record Answer(RaceService.Result result) {
    }

    /** Without a group, the answer is empty. */
    @GetMapping("/api/race")
    public ResponseEntity<Race> race(@AuthenticationPrincipal SignedInUser user) {
        return service.race(user.id(), today()).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping(path = "/api/race/group", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Answer create(@AuthenticationPrincipal SignedInUser user, @RequestBody Entry entry) {
        return new Answer(service.create(user.id(), entry.nickname(), today()));
    }

    @PostMapping(path = "/api/race/join", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Answer join(@AuthenticationPrincipal SignedInUser user, @RequestBody Entry entry) {
        return new Answer(service.join(user.id(), entry.code(), entry.nickname(), today()));
    }

    @DeleteMapping("/api/race")
    public ResponseEntity<Void> leave(@AuthenticationPrincipal SignedInUser user) {
        service.leave(user.id());
        return ResponseEntity.noContent().build();
    }

    /** One clock for the whole group, so everybody sees the same week. */
    private static LocalDate today() {
        return LocalDate.now(java.time.ZoneId.of("Europe/Sofia"));
    }
}
