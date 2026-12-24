package bg.tues.garmin;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.security.web.authentication.SpringSessionRememberMeServices;
import org.springframework.stereotype.Component;

/** Remembers in the browser session who is signed in. */
@Component
public class SignInSession {

    private final HttpSessionSecurityContextRepository contexts = new HttpSessionSecurityContextRepository();
    private final Duration normalTime;
    private final Duration rememberedTime;

    public SignInSession(@Value("${server.servlet.session.timeout}") Duration normalTime,
            @Value("${kinora.remember-me}") Duration rememberedTime) {
        this.normalTime = normalTime;
        this.rememberedTime = rememberedTime;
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
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new SignedInUser(userId), null, List.of()));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }
}
