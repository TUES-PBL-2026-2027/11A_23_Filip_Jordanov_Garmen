package bg.tues.garmin;

import java.net.URI;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.web.webauthn.api.AuthenticatorSelectionCriteria;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialRpEntity;
import org.springframework.security.web.webauthn.api.ResidentKeyRequirement;
import org.springframework.security.web.webauthn.api.UserVerificationRequirement;
import org.springframework.security.web.webauthn.jackson.WebauthnJacksonModule;
import org.springframework.security.web.webauthn.management.JdbcUserCredentialRepository;
import org.springframework.security.web.webauthn.management.UserCredentialRepository;
import org.springframework.security.web.webauthn.management.WebAuthnRelyingPartyOperations;
import org.springframework.security.web.webauthn.management.Webauthn4JRelyingPartyOperations;

/** Sets up passkeys. Spring Security checks the signatures. */
@Configuration
public class PasskeyConfig {

    @Bean
    UserCredentialRepository passkeys(JdbcOperations jdbc) {
        return new JdbcUserCredentialRepository(jdbc);
    }

    /** @param addresses where people open Kinora. All have the same host, because a passkey belongs to one host. */
    @Bean
    WebAuthnRelyingPartyOperations passkeyOperations(PasskeyUsers users, UserCredentialRepository passkeys,
            @Value("${kinora.web-addresses}") Set<String> addresses) {
        String host = URI.create(addresses.iterator().next()).getHost();
        var kinora = PublicKeyCredentialRpEntity.builder().id(host).name("Kinora").build();
        var operations = new Webauthn4JRelyingPartyOperations(users, passkeys, kinora, addresses);
        // The passkey replaces the password, so the device must check the face, the fingerprint, or the PIN.
        operations.setCustomizeCreationOptions(options -> options.authenticatorSelection(
                AuthenticatorSelectionCriteria.builder()
                        .residentKey(ResidentKeyRequirement.REQUIRED)
                        .userVerification(UserVerificationRequirement.REQUIRED)
                        .build()));
        operations.setCustomizeRequestOptions(options ->
                options.userVerification(UserVerificationRequirement.REQUIRED));
        return operations;
    }

    /** Lets the controllers read and write passkeys as JSON. */
    @Bean
    WebauthnJacksonModule passkeyJson() {
        return new WebauthnJacksonModule();
    }
}
