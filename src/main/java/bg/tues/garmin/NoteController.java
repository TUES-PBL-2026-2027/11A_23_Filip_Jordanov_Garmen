package bg.tues.garmin;

import bg.tues.garmin.NoteRepository.Note;
import java.net.URI;
import java.util.Optional;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class NoteController {

    private static final int LONGEST_NOTE = 5000;
    private static final int LONGEST_LINK = 2000;

    private final NoteRepository repository;

    public NoteController(NoteRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/api/activities/{id}/note")
    public ResponseEntity<Note> note(@AuthenticationPrincipal SignedInUser user, @PathVariable String id) {
        return ResponseEntity.of(repository.find(user.id(), id));
    }

    /** Returns the saved values, or 400 when the text is too long or the link is not a web address. */
    @PutMapping("/api/activities/{id}/note")
    public ResponseEntity<Note> save(@AuthenticationPrincipal SignedInUser user, @PathVariable String id,
            @RequestBody Note body) {
        String text = clean(body.note());
        String link = clean(body.link());
        Optional<String> address = link == null ? Optional.empty() : webAddress(link);
        if (text != null && text.length() > LONGEST_NOTE || link != null && address.isEmpty()) {
            return ResponseEntity.badRequest().build();
        }
        Note note = new Note(text, address.orElse(null));
        return repository.save(user.id(), id, note) ? ResponseEntity.ok(note) : ResponseEntity.notFound().build();
    }

    /** Only http and https, because other links, for example "javascript:", could run code in the page. */
    static Optional<String> webAddress(String link) {
        String full = link.matches("(?i)[a-z][a-z0-9+.-]*:(?!\\d).*") ? link : "https://" + link;
        try {
            URI address = URI.create(full);
            boolean web = "https".equalsIgnoreCase(address.getScheme()) || "http".equalsIgnoreCase(address.getScheme());
            boolean site = address.getHost() != null && address.getHost().contains(".");
            return web && site && full.length() <= LONGEST_LINK ? Optional.of(full) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static String clean(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
