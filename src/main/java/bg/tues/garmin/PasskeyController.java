package bg.tues.garmin;

import bg.tues.garmin.PasskeyService.Passkey;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.webauthn.api.AuthenticatorAssertionResponse;
import org.springframework.security.web.webauthn.api.AuthenticatorAttestationResponse;
import org.springframework.security.web.webauthn.api.PublicKeyCredential;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialCreationOptions;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialRequestOptions;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Passkeys have two steps: the page gets options, then it sends the answer of the device. */
@RestController
public class PasskeyController {

    private static final String ADDING = "passkeyAdding";
    private static final String SIGN_IN = "passkeySignIn";

    private final PasskeyService service;
    private final SignInSession signIns;

    public PasskeyController(PasskeyService service, SignInSession signIns) {
        this.service = service;
        this.signIns = signIns;
    }

    @GetMapping("/api/passkeys")
    public List<Passkey> passkeys(@AuthenticationPrincipal SignedInUser user) {
        return service.find(user.id());
    }

    /** A passkey opens the account, so somebody at an open computer must not be able to add one. */
    @PostMapping("/api/passkeys/options")
    public ResponseEntity<PublicKeyCredentialCreationOptions> startAdding(@AuthenticationPrincipal SignedInUser user,
            HttpServletRequest request) {
        if (!signIns.isConfirmed(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        PublicKeyCredentialCreationOptions options = service.startAdding(user.id());
        request.getSession().setAttribute(ADDING, options);
        return ResponseEntity.ok(options);
    }

    @PostMapping("/api/passkeys")
    public ResponseEntity<Void> finishAdding(@AuthenticationPrincipal SignedInUser user,
            @RequestBody PublicKeyCredential<AuthenticatorAttestationResponse> answer,
            @RequestHeader(name = HttpHeaders.USER_AGENT, required = false) String userAgent, HttpSession session) {
        return takeOnce(session, ADDING) instanceof PublicKeyCredentialCreationOptions options
                && service.finishAdding(user.id(), options, answer, userAgent)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.badRequest().build();
    }

    @DeleteMapping("/api/passkeys/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal SignedInUser user, @PathVariable String id) {
        return service.delete(user.id(), id)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    @PostMapping("/api/signin/passkey/options")
    public PublicKeyCredentialRequestOptions startSignIn(HttpSession session) {
        PublicKeyCredentialRequestOptions options = service.startSignIn();
        session.setAttribute(SIGN_IN, options);
        return options;
    }

    @PostMapping("/api/signin/passkey")
    public ResponseEntity<Void> finishSignIn(@RequestBody PublicKeyCredential<AuthenticatorAssertionResponse> answer,
            @RequestParam(defaultValue = "false") boolean remember, HttpServletRequest request, HttpServletResponse response) {
        if (takeOnce(request.getSession(), SIGN_IN) instanceof PublicKeyCredentialRequestOptions options) {
            var account = service.finishSignIn(options, answer);
            if (account.isPresent()) {
                signIns.start(account.get().id(), remember, request, response);
                signIns.confirm(request);
                return ResponseEntity.noContent().build();
            }
        }
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }

    /** Each challenge works for one try. */
    private static Object takeOnce(HttpSession session, String name) {
        Object value = session.getAttribute(name);
        session.removeAttribute(name);
        return value;
    }
}
