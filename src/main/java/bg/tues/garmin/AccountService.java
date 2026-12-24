package bg.tues.garmin;

import bg.tues.garmin.AccountRepository.Account;
import bg.tues.garmin.GarminService.CheckedKey;
import bg.tues.garmin.GarminService.State;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates accounts and checks passwords. */
@Service
public class AccountService {

    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static final int SHORTEST_PASSWORD = 8;
    /** No real address is longer. The check also keeps the pattern fast. */
    private static final int LONGEST_EMAIL = 254;
    private static final int LONGEST_NAME = 100;
    /** BCrypt cannot use more. */
    private static final int LONGEST_PASSWORD_BYTES = 72;

    private final AccountRepository accounts;
    private final GarminService garmin;
    private final KeyVault vault;
    private final PasswordEncoder passwords;
    private final String savedKey;
    private final WebAddresses addresses;
    private final String unusedHash;

    public AccountService(AccountRepository accounts, GarminService garmin, KeyVault vault, PasswordEncoder passwords,
            @Value("${garmin.api-key}") String savedKey, WebAddresses addresses) {
        this.addresses = addresses;
        this.accounts = accounts;
        this.garmin = garmin;
        this.vault = vault;
        this.passwords = passwords;
        this.savedKey = savedKey.strip();
        this.unusedHash = passwords.encode("no account");
    }

    /**
     * A new user between the key step and the password step. It waits in the session, so the key is encrypted.
     *
     * @param encryptedKey null for a user without Garmin
     */
    public record NewUser(byte[] encryptedKey, String firstName, boolean ownsLocalData) implements Serializable {

        static final NewUser WITHOUT_GARMIN = new NewUser(null, null, false);
    }

    /** @param newUser null when Garmin did not accept the key */
    public record KeyStep(State state, NewUser newUser) {
    }

    public enum Problem { EMAIL_WRONG, EMAIL_TAKEN, NAME_MISSING, PASSWORD_WRONG_LENGTH }

    /** Either the id of the new user or a problem. */
    public record SignUp(Long userId, Problem problem) {
    }

    /**
     * The key from .env can be used once, by the person who used this computer before accounts existed.
     * Never on a copy that is open to the internet, because any visitor could take it.
     */
    public boolean canUseSavedKey() {
        return addresses.onlyThisComputer() && !savedKey.isEmpty() && accounts.hasLocalUser();
    }

    /** Checks the key with Garmin and reads the name. */
    public KeyStep startSignUp(String key, boolean useSavedKey) {
        String chosen = useSavedKey && canUseSavedKey() ? savedKey : key;
        CheckedKey checked = garmin.check(chosen);
        if (checked.state() != State.READY) {
            return new KeyStep(checked.state(), null);
        }
        return new KeyStep(State.READY, new NewUser(vault.encrypt(checked.key()), firstWord(checked.ownerName()),
                accounts.localUserHasOneOf(checked.recentActivityIds())));
    }

    @Transactional
    public SignUp finishSignUp(NewUser newUser, String email, String firstName, String password) {
        String cleanEmail = clean(email);
        String cleanName = shortName(firstName);
        Problem problem = problem(cleanEmail, cleanName, password);
        if (problem != null) {
            return new SignUp(null, problem);
        }
        String hash = passwords.encode(password);
        Optional<Long> claimed = newUser.ownsLocalData()
                ? accounts.claimLocalUser(cleanEmail, cleanName, hash)
                : Optional.empty();
        long userId = claimed.orElseGet(() -> accounts.create(cleanEmail, cleanName, hash));
        if (newUser.encryptedKey() != null) {
            accounts.saveGarminKey(userId, newUser.encryptedKey());
        }
        return new SignUp(userId, null);
    }

    /** Takes the same time for an unknown email, so nobody can find out who has an account. */
    public Optional<Account> signIn(String email, String password) {
        Optional<Account> account = accounts.findByEmail(clean(email));
        String hash = account.map(Account::passwordHash).filter(saved -> saved.startsWith("$")).orElse(unusedHash);
        boolean correct = isPasswordLength(password) && passwords.matches(password, hash);
        return account.filter(found -> correct && hash.equals(found.passwordHash()));
    }

    public boolean rename(long userId, String firstName) {
        if (clean(firstName).isEmpty()) {
            return false;
        }
        accounts.saveFirstName(userId, shortName(firstName));
        return true;
    }

    private Problem problem(String email, String firstName, String password) {
        if (email.length() > LONGEST_EMAIL || !EMAIL.matcher(email).matches()) {
            return Problem.EMAIL_WRONG;
        }
        if (firstName.isEmpty()) {
            return Problem.NAME_MISSING;
        }
        if (!isPasswordLength(password)) {
            return Problem.PASSWORD_WRONG_LENGTH;
        }
        return accounts.findByEmail(email).isPresent() ? Problem.EMAIL_TAKEN : null;
    }

    static boolean isPasswordLength(String password) {
        return password != null && password.length() >= SHORTEST_PASSWORD
                && password.getBytes(StandardCharsets.UTF_8).length <= LONGEST_PASSWORD_BYTES;
    }

    private static String shortName(String text) {
        String name = clean(text);
        return name.length() <= LONGEST_NAME ? name : name.substring(0, LONGEST_NAME).strip();
    }

    private static String clean(String text) {
        return text == null ? "" : text.strip();
    }

    private static String firstWord(String name) {
        return clean(name).split("\\s+")[0];
    }
}
