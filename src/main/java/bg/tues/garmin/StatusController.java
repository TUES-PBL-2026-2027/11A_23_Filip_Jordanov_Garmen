package bg.tues.garmin;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StatusController {

    private final StatusRepository repository;

    public StatusController(StatusRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/api/status")
    public Status status() {
        return new Status(repository.findTables());
    }

    public record Status(List<String> tables) {
    }
}
