package bg.tues.garmin;

import bg.tues.garmin.ProtectionService.Recovery;
import bg.tues.garmin.ProtectionService.Result;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Each important change needs the password again, or a check from the last minutes. */
@RestController
public class ProtectionController {

    private final ProtectionService service;
    private final SignInSession signIns;

    public ProtectionController(ProtectionService service, SignInSession signIns) {
        this.service = service;
        this.signIns = signIns;
    }

    /** @param needsPassword false after a passkey sign-in, so a user can replace a forgotten password */
    public record State(boolean hasRecoveryCode, boolean needsPassword) {
    }

    public record Confirmation(String password) {
    }

    public record PasswordChange(String password, String newPassword) {
    }

    public record RecoveryRequest(String email, String code, String newPassword) {
    }

    /** @param recoveryCode shown once, or null */
    public record Answer(Result result, String recoveryCode) {
    }

    @GetMapping("/api/protection")
    public State state(@AuthenticationPrincipal SignedInUser user, HttpServletRequest request) {
        return new State(service.hasRecoveryCode(user.id()), !signIns.isConfirmed(request));
    }

    /** Adding a passkey needs this first. */
    @PostMapping("/api/protection/confirm")
    public Answer confirm(@AuthenticationPrincipal SignedInUser user, @RequestBody Confirmation body,
            HttpServletRequest request) {
        Result result = confirm(user, body.password(), request);
        if (result == Result.DONE) {
            signIns.confirm(request);
        }
        return new Answer(result, null);
    }

    @PostMapping("/api/protection/password")
    public Answer changePassword(@AuthenticationPrincipal SignedInUser user, @RequestBody PasswordChange body,
            HttpServletRequest request) {
        Result result = confirm(user, body.password(), request);
        if (result == Result.DONE) {
            result = service.changePassword(user.id(), body.newPassword());
        }
        if (result == Result.DONE) {
            signIns.endOthers(user.id(), request);
        }
        return new Answer(result, null);
    }

    @PostMapping("/api/protection/recovery-code")
    public Answer createRecoveryCode(@AuthenticationPrincipal SignedInUser user, @RequestBody Confirmation body,
            HttpServletRequest request) {
        Result result = confirm(user, body.password(), request);
        return new Answer(result, result == Result.DONE ? service.createRecoveryCode(user.id()) : null);
    }

    @PostMapping("/api/protection/delete-account")
    public Answer deleteAccount(@AuthenticationPrincipal SignedInUser user, @RequestBody Confirmation body,
            HttpServletRequest request) {
        Result result = confirm(user, body.password(), request);
        if (result == Result.DONE) {
            service.deleteAccount(user.id());
            signIns.endOthers(user.id(), request);
            request.getSession().invalidate();
        }
        return new Answer(result, null);
    }

    @PostMapping("/api/signin/recover")
    public Answer recover(@RequestBody RecoveryRequest body, HttpServletRequest request, HttpServletResponse response) {
        Recovery recovery = service.recover(body.email(), body.code(), body.newPassword());
        if (recovery.result() == Result.DONE) {
            signIns.endOthers(recovery.userId(), request);
            signIns.start(recovery.userId(), false, request, response);
        }
        return new Answer(recovery.result(), recovery.code());
    }

    private Result confirm(SignedInUser user, String password, HttpServletRequest request) {
        return signIns.isConfirmed(request) ? Result.DONE : service.confirm(user.id(), password);
    }
}
