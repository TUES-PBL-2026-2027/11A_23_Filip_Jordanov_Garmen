package bg.tues.garmin;

import bg.tues.garmin.CardService.Result;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CardController {

    private final CardService service;

    public CardController(CardService service) {
        this.service = service;
    }

    /** @param today the date where the user is. The server can be in another time zone. */
    @GetMapping("/api/cards")
    public List<CardView> cards(@AuthenticationPrincipal SignedInUser user, @RequestParam LocalDate today) {
        return service.findAll(user.id(), today);
    }

    @GetMapping("/api/cards/choices")
    public Map<Card.Kind, Map<Card.Group, List<Card.Measure>>> choices() {
        return CardService.choices();
    }

    @PostMapping("/api/cards")
    public ResponseEntity<Void> create(@AuthenticationPrincipal SignedInUser user, @RequestBody Card card) {
        return answer(service.create(user.id(), card));
    }

    @PostMapping("/api/cards/templates/{template}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addTemplate(@AuthenticationPrincipal SignedInUser user, @PathVariable CardService.Template template) {
        service.addTemplate(user.id(), template);
    }

    @PutMapping("/api/cards/{id}")
    public ResponseEntity<Void> change(@AuthenticationPrincipal SignedInUser user, @PathVariable long id,
            @RequestBody Card card) {
        return answer(service.change(user.id(), id, card));
    }

    @PutMapping("/api/cards/order")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void order(@AuthenticationPrincipal SignedInUser user, @RequestBody List<Long> ids) {
        service.order(user.id(), ids);
    }

    @DeleteMapping("/api/cards/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal SignedInUser user, @PathVariable long id) {
        return answer(service.delete(user.id(), id));
    }

    private static ResponseEntity<Void> answer(Result result) {
        return ResponseEntity.status(switch (result) {
            case SAVED -> HttpStatus.NO_CONTENT;
            case WRONG -> HttpStatus.BAD_REQUEST;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case TOO_MANY -> HttpStatus.CONFLICT;
        }).build();
    }
}
