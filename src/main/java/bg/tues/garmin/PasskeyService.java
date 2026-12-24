package bg.tues.garmin;

import bg.tues.garmin.AccountRepository.Account;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.web.webauthn.api.AuthenticatorAssertionResponse;
import org.springframework.security.web.webauthn.api.AuthenticatorAttachment;
import org.springframework.security.web.webauthn.api.AuthenticatorAttestationResponse;
import org.springframework.security.web.webauthn.api.CredentialRecord;
import org.springframework.security.web.webauthn.api.PublicKeyCredential;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialCreationOptions;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialRequestOptions;
import org.springframework.security.web.webauthn.management.ImmutablePublicKeyCredentialCreationOptionsRequest;
import org.springframework.security.web.webauthn.management.ImmutablePublicKeyCredentialRequestOptionsRequest;
import org.springframework.security.web.webauthn.management.ImmutableRelyingPartyRegistrationRequest;
import org.springframework.security.web.webauthn.management.RelyingPartyAuthenticationRequest;
import org.springframework.security.web.webauthn.management.RelyingPartyPublicKey;
import org.springframework.security.web.webauthn.management.UserCredentialRepository;
import org.springframework.security.web.webauthn.management.WebAuthnRelyingPartyOperations;
import org.springframework.stereotype.Service;

/**
 * Adds, checks, and deletes passkeys. Each step starts with options that contain a random challenge.
 * The device signs it, so a copied old answer does not work.
 */
@Service
public class PasskeyService {

    private final WebAuthnRelyingPartyOperations operations;
    private final UserCredentialRepository passkeys;
    private final PasskeyUsers users;
    private final AccountRepository accounts;

    public PasskeyService(WebAuthnRelyingPartyOperations operations, UserCredentialRepository passkeys,
            PasskeyUsers users, AccountRepository accounts) {
        this.operations = operations;
        this.passkeys = passkeys;
        this.users = users;
        this.accounts = accounts;
    }

    public record Passkey(String id, String name, Instant createdAt, Instant lastUsedAt) {
    }

    public PublicKeyCredentialCreationOptions startAdding(long userId) {
        var user = UsernamePasswordAuthenticationToken.authenticated(accounts.find(userId).email(), null, List.of());
        return operations.createPublicKeyCredentialCreationOptions(
                new ImmutablePublicKeyCredentialCreationOptionsRequest(user));
    }

    /** @return false when the answer of the device is wrong */
    public boolean finishAdding(long userId, PublicKeyCredentialCreationOptions options,
            PublicKeyCredential<AuthenticatorAttestationResponse> answer, String userAgent) {
        if (!options.getUser().getName().equals(accounts.find(userId).email())) {
            return false; // another person signed in with the same browser after the first step
        }
        return check(() -> operations.registerCredential(new ImmutableRelyingPartyRegistrationRequest(options,
                new RelyingPartyPublicKey(answer, name(answer.getAuthenticatorAttachment(), userAgent))))).isPresent();
    }

    public PublicKeyCredentialRequestOptions startSignIn() {
        return operations.createCredentialRequestOptions(new ImmutablePublicKeyCredentialRequestOptionsRequest(null));
    }

    /** @return the account of the passkey, or nothing when the answer of the device is wrong */
    public Optional<Account> finishSignIn(PublicKeyCredentialRequestOptions options,
            PublicKeyCredential<AuthenticatorAssertionResponse> answer) {
        return check(() -> operations.authenticate(new RelyingPartyAuthenticationRequest(options, answer)))
                .flatMap(user -> accounts.findByEmail(user.getName()));
    }

    public List<Passkey> find(long userId) {
        return records(userId).stream()
                .map(passkey -> new Passkey(passkey.getCredentialId().toBase64UrlString(), passkey.getLabel(),
                        passkey.getCreated(), passkey.getLastUsed()))
                .sorted(Comparator.comparing(Passkey::createdAt))
                .toList();
    }

    /** Deletes only a passkey of this user. */
    public boolean delete(long userId, String id) {
        Optional<CredentialRecord> own = records(userId).stream()
                .filter(passkey -> passkey.getCredentialId().toBase64UrlString().equals(id)).findFirst();
        own.ifPresent(passkey -> passkeys.delete(passkey.getCredentialId()));
        return own.isPresent();
    }

    private List<CredentialRecord> records(long userId) {
        return passkeys.findByUserId(users.findByUsername(accounts.find(userId).email()).getId());
    }

    /** The library reports a wrong answer with many kinds of exceptions. A database problem is not a wrong answer. */
    private static <T> Optional<T> check(Supplier<T> step) {
        try {
            return Optional.of(step.get());
        } catch (DataAccessException problem) {
            throw problem;
        } catch (RuntimeException wrongAnswer) {
            return Optional.empty();
        }
    }

    /** A name for the list in the profile. It is only a hint, because devices can share passkeys. */
    static String name(AuthenticatorAttachment attachment, String userAgent) {
        if (AuthenticatorAttachment.CROSS_PLATFORM.equals(attachment)) {
            return "Phone or security key";
        }
        String text = userAgent == null ? "" : userAgent;
        for (String device : List.of("iPhone", "iPad", "Android", "Windows", "Macintosh", "Linux")) {
            if (text.contains(device)) {
                return device.equals("Macintosh") ? "Mac" : device;
            }
        }
        return "Device";
    }
}
