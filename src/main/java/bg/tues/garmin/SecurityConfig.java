package bg.tues.garmin;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;

/** Everybody can open the pages, but only a signed-in user gets data. */
@Configuration
public class SecurityConfig {

    /**
     * The pages run only their own scripts, so text that somebody slips into a page cannot run. The map pictures are
     * the only thing from other addresses. docker/frontend/nginx.conf has the same rule for the pages.
     */
    static final String CONTENT_POLICY = "default-src 'self'; img-src 'self' data: https://tiles.maps.eox.at "
            + "https://*.tile.opentopomap.org https://tile.openstreetmap.org https://tile.waymarkedtrails.org; "
            + "style-src 'self' 'unsafe-inline'; object-src 'none'; base-uri 'self'; form-action 'self'; "
            + "frame-ancestors 'none'";

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/api/signup/**", "/api/signin/**").permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .headers(headers -> headers.contentSecurityPolicy(policy -> policy.policyDirectives(CONTENT_POLICY)))
                // The page sends a secret token with every change, so another website cannot do it.
                .csrf(csrf -> csrf.spa())
                // Spring would save each refused request in a new session, but the pages do not use this.
                .requestCache(cache -> cache.disable())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .logout(logout -> logout
                        .logoutUrl("/api/signout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
