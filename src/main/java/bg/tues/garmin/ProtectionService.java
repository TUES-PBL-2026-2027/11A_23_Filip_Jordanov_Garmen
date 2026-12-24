package bg.tues.garmin;

import bg.tues.garmin.AccountRepository.Account;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Changes passwords, creates recovery codes, and deletes accounts. */
@Service
public class ProtectionService {

    /** Without 0, O, 1, I, and L, because they look the same on paper. */
    private static final String LETTERS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final int CODE_LENGTH = 16;
    private static final int GROUP = 4;

    private final AccountRepository accounts;
    private final GarminService garmin;
    private final PasswordEncoder passwords;
    private final AttemptLimit limit;
    private final SecureRandom random = new SecureRandom();

    public ProtectionService(AccountRepository accounts, GarminService garmin, PasswordEncoder passwords,
            AttemptLimit limit) {
        this.accounts = accounts;
        this.garmin = garmin;
        this.passwords = passwords;
        this.limit = limit;
    }

    public enum Result { DONE, WRONG, WRONG_LENGTH, TOO_MANY }

    /** @param code the new recovery code, only when the result is DONE */
    public record Recovery(Result result, Long userId, String code) {
    }

    /** Asks for the password again before an important change. Somebody else can sit at an open computer. */
    public Result confirm(long userId, String password) {
        String who = "confirm:" + userId;
        if (!limit.start(who)) {
            return Result.TOO_MANY;
        }
        if (!AccountService.isPasswordLength(password)
                || !passwords.matches(password, accounts.find(userId).passwordHash())) {
            return Result.WRONG;
        }
        limit.clear(who);
        return Result.DONE;
    }

    public Result changePassword(long userId, String newPassword) {
        if (!AccountService.isPasswordLength(newPassword)) {
            return Result.WRONG_LENGTH;
        }
        accounts.savePassword(userId, passwords.encode(newPassword));
        return Result.DONE;
    }

    public boolean hasRecoveryCode(long userId) {
        return accounts.findRecoveryHash(userId).isPresent();
    }

    /** The user sees the code only now. The database has only its hash. An older code stops working. */
    public String createRecoveryCode(long userId) {
        var code = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(i > 0 && i % GROUP == 0 ? "-" : "").append(LETTERS.charAt(random.nextInt(LETTERS.length())));
        }
        accounts.saveRecoveryHash(userId, hash(code.toString()));
        return code.toString();
    }

    /**
     * Sets a new password with the recovery code. A code works once, so the user gets a new one.
     * Not one transaction: parallel attempts must see each other's count at once.
     */
    public Recovery recover(String email, String code, String newPassword) {
        String cleanEmail = email == null ? "" : email.strip();
        String who = "recover:" + cleanEmail.toLowerCase(Locale.ROOT);
        if (!limit.start(who)) {
            return new Recovery(Result.TOO_MANY, null, null);
        }
        Optional<Long> user = accounts.findByEmail(cleanEmail).map(Account::id)
                .filter(id -> accounts.findRecoveryHash(id)
                        .filter(saved -> MessageDigest.isEqual(saved, hash(code == null ? "" : code))).isPresent());
        if (user.isEmpty()) {
            return new Recovery(Result.WRONG, null, null);
        }
        limit.clear(who);
        if (changePassword(user.get(), newPassword) != Result.DONE) {
            return new Recovery(Result.WRONG_LENGTH, null, null);
        }
        return new Recovery(Result.DONE, user.get(), createRecoveryCode(user.get()));
    }

    /** Deletes the user with all activities, keys, gear, cards, and passkeys. Nothing stays. */
    public void deleteAccount(long userId) {
        accounts.delete(userId);
        garmin.forget(userId);
    }

    /** Small letters, spaces, and missing dashes are fine. */
    private static byte[] hash(String code) {
        return Hashes.sha256(code.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", ""));
    }
}
