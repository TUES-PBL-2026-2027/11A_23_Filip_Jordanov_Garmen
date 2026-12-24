package bg.tues.garmin;

import bg.tues.garmin.ImportService.Answers;
import java.io.IOException;
import java.io.InputStream;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ImportController {

    private final ImportService service;
    private final ActivityRepository repository;

    public ImportController(ImportService service, ActivityRepository repository) {
        this.service = service;
        this.repository = repository;
    }

    /** The kinds that the user can choose. */
    @GetMapping("/api/import/types")
    public List<String> types() {
        return ActivityTypes.CHOICES;
    }

    /** The body is one file. The page sends several files one after the other. */
    @PostMapping(path = "/api/import", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public ResponseEntity<List<ImportService.Result>> add(@AuthenticationPrincipal SignedInUser user, InputStream body,
            @RequestParam(required = false) String type, @RequestParam(required = false) String part,
            @RequestParam(defaultValue = "false") boolean different,
            @RequestParam(defaultValue = "UTC") String zone) throws IOException {
        if (type != null && !ActivityTypes.CHOICES.contains(type)) {
            return ResponseEntity.badRequest().build();
        }
        byte[] file = body.readNBytes(ImportService.LARGEST_FILE + 1);
        if (file.length > ImportService.LARGEST_FILE) {
            return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).build();
        }
        return ResponseEntity.ok(service.add(user.id(), file, new Answers(type, part, different), zone(zone)));
    }

    /** Only for activities from files. Garmin would bring back its own with the next sync. */
    @DeleteMapping("/api/import/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal SignedInUser user, @PathVariable String id) {
        return repository.deleteFromFile(user.id(), id)
                ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    private static ZoneId zone(String name) {
        try {
            return ZoneId.of(name);
        } catch (DateTimeException e) {
            return ZoneOffset.UTC;
        }
    }
}
