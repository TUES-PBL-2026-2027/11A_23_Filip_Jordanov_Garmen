package bg.tues.garmin;

import org.springframework.boot.session.autoconfigure.DefaultCookieSerializerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/** Everybody can open the pages, but only a signed-in user gets data. */
@Configuration
public class SecurityConfig {

    /**
     * The browser runs only Kinora's own scripts, and loads pictures only from Kinora and the map services.
     * The hash is for the one script inside privacy.html. nginx.conf has the same policy for the pages.
     */
    static final String CONTENT_POLICY = "default-src 'self'; "
            + "script-src 'self' 'sha256-BYUntNvGg7z+fkpSBrlosRT1WZVAsbCeJ+uI0O9czCM='; "
            + "style-src 'self' 'unsafe-inline'; "
            + "img-src 'self' data: https://tiles.maps.eox.at https://*.tile.opentopomap.org "
            + "https://tile.openstreetmap.org https://tile.waymarkedtrails.org; "
            + "object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'";

    static final String PERMISSIONS = "camera=(), microphone=(), geolocation=(), payment=()";

    @Bean
    SecurityFilterChain security(HttpSecurity http, WebAddresses addresses) throws Exception {
        var csrfTokens = CookieCsrfTokenRepository.withHttpOnlyFalse();
        if (addresses.encrypted()) {
            // Behind nginx the app sees plain HTTP, so it cannot tell this from the request.
            csrfTokens.setCookieCustomizer(cookie -> cookie.secure(true));
        }
        return http
                .headers(headers -> headers
                        .contentSecurityPolicy(policy -> policy.policyDirectives(CONTENT_POLICY))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .permissionsPolicyHeader(permissions -> permissions.policy(PERMISSIONS)))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/api/signup/**", "/api/signin/**").permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                // The page sends a secret token with every change, so another website cannot do it.
                .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokens))
                // Spring would save each refused request in a new session, but the pages do not use this.
                .requestCache(cache -> cache.disable())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .logout(logout -> logout
                        .logoutUrl("/api/signout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                .build();
    }

    /** The same for the session cookie. */
    @Bean
    DefaultCookieSerializerCustomizer secureSessionCookie(WebAddresses addresses) {
        return serializer -> {
            if (addresses.encrypted()) {
                serializer.setUseSecureCookie(true);
            }
        };
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
