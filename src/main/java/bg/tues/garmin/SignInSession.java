package bg.tues.garmin;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.session.security.web.authentication.SpringSessionRememberMeServices;
import org.springframework.stereotype.Component;

/** Remembers in the browser session who is signed in. */
@Component
public class SignInSession {

    private static final String CONFIRMED = "confirmedAt";
    private static final Duration FRESH = Duration.ofMinutes(10);

    private final HttpSessionSecurityContextRepository contexts = new HttpSessionSecurityContextRepository();
    private final Duration normalTime;
    private final Duration rememberedTime;
    private final FindByIndexNameSessionRepository<? extends Session> sessions;

    public SignInSession(@Value("${server.servlet.session.timeout}") Duration normalTime,
            @Value("${kinora.remember-me}") Duration rememberedTime,
            FindByIndexNameSessionRepository<? extends Session> sessions) {
        this.normalTime = normalTime;
        this.rememberedTime = rememberedTime;
        this.sessions = sessions;
    }

    /**
     * Gives a new session id, so an old one from before the sign-in is worthless.
     *
     * @param remember true when the sign-in stays after the browser closes
     */
    public void start(long userId, boolean remember, HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession();
        request.changeSessionId();
        session.setMaxInactiveInterval((int) (remember ? rememberedTime : normalTime).toSeconds());
        if (remember) {
            // Spring Session then writes a cookie that stays after the browser closes.
            request.setAttribute(SpringSessionRememberMeServices.REMEMBER_ME_LOGIN_ATTR, true);
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication(userId));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        session.removeAttribute(CONFIRMED);
    }

    /** Call this when the user just proved who they are, with a passkey or with the password again. */
    public void confirm(HttpServletRequest request) {
        request.getSession().setAttribute(CONFIRMED, Instant.now());
    }

    /** True for some minutes after {@link #confirm}, so the user does not enter the password for each change. */
    public boolean isConfirmed(HttpServletRequest request) {
        return request.getSession().getAttribute(CONFIRMED) instanceof Instant time
                && time.isAfter(Instant.now().minus(FRESH));
    }

    /** Signs the user out everywhere, but not in this browser. */
    public void endOthers(long userId, HttpServletRequest request) {
        String current = request.getSession().getId();
        sessions.findByPrincipalName(authentication(userId).getName()).keySet().stream()
                .filter(id -> !id.equals(current)).forEach(sessions::deleteById);
    }

    private static Authentication authentication(long userId) {
        return UsernamePasswordAuthenticationToken.authenticated(new SignedInUser(userId), null, List.of());
    }
}
