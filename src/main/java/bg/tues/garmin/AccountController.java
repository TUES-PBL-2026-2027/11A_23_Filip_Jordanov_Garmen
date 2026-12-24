package bg.tues.garmin;

import bg.tues.garmin.AccountRepository.Account;
import bg.tues.garmin.AccountService.KeyStep;
import bg.tues.garmin.AccountService.NewUser;
import bg.tues.garmin.AccountService.Problem;
import bg.tues.garmin.AccountService.SignUp;
import bg.tues.garmin.GarminService.State;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Sign-up has two steps: first the API key, then the email and the password. */
@RestController
public class AccountController {

    private static final String NEW_USER = "newUser";

    private final AccountService service;
    private final AccountRepository accounts;
    private final SignInSession signIns;

    public AccountController(AccountService service, AccountRepository accounts, SignInSession signIns) {
        this.service = service;
        this.accounts = accounts;
        this.signIns = signIns;
    }

    public record Options(boolean savedKey) {
    }

    public record KeyRequest(String key, Boolean useSavedKey) {
    }

    /** @param firstName the name from Garmin, or null when Garmin did not accept the key */
    public record KeyResult(State state, String firstName) {
    }

    public record SignUpRequest(String email, String firstName, String password) {
    }

    public record SignInRequest(String email, String password) {
    }

    public record NameRequest(String firstName) {
    }

    /** @param problem null when everything worked */
    public record Result(Problem problem) {
    }

    public record Profile(String email, String firstName) {
    }

    @GetMapping("/api/signup/options")
    public Options options() {
        return new Options(service.canUseSavedKey());
    }

    @PostMapping("/api/signup/key")
    public KeyResult key(@RequestBody KeyRequest body, HttpServletRequest request) {
        KeyStep step = service.startSignUp(body.key(), Boolean.TRUE.equals(body.useSavedKey()));
        if (step.newUser() == null) {
            return new KeyResult(step.state(), null);
        }
        request.getSession().setAttribute(NEW_USER, step.newUser());
        return new KeyResult(step.state(), step.newUser().firstName());
    }

    /** A user without a Garmin watch adds activities from files. */
    @PostMapping("/api/signup/without-garmin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withoutGarmin(HttpServletRequest request) {
        request.getSession().setAttribute(NEW_USER, NewUser.WITHOUT_GARMIN);
    }

    @PostMapping("/api/signup/account")
    public ResponseEntity<Result> signUp(@RequestBody SignUpRequest body, HttpServletRequest request,
            HttpServletResponse response) {
        if (!(request.getSession().getAttribute(NEW_USER) instanceof NewUser newUser)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build(); // the key step is missing or too old
        }
        SignUp result = service.finishSignUp(newUser, body.email(), body.firstName(), body.password());
        if (result.userId() != null) {
            request.getSession().removeAttribute(NEW_USER);
            signIns.start(result.userId(), true, request, response);
        }
        return ResponseEntity.ok(new Result(result.problem()));
    }

    @PostMapping("/api/signin")
    public ResponseEntity<Void> signIn(@RequestBody SignInRequest body,
            @RequestParam(defaultValue = "false") boolean remember, HttpServletRequest request,
            HttpServletResponse response) {
        return service.signIn(body.email(), body.password())
                .map(account -> {
                    signIns.start(account.id(), remember, request, response);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }

    @GetMapping("/api/profile")
    public Profile profile(@AuthenticationPrincipal SignedInUser user) {
        Account account = accounts.find(user.id());
        return new Profile(account.email(), account.firstName());
    }

    @PutMapping("/api/profile/name")
    public ResponseEntity<Void> rename(@AuthenticationPrincipal SignedInUser user, @RequestBody NameRequest body) {
        return service.rename(user.id(), body.firstName())
                ? ResponseEntity.noContent().build()
                : ResponseEntity.badRequest().build();
    }
}
