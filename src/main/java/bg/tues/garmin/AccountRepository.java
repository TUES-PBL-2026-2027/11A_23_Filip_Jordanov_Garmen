package bg.tues.garmin;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Saves users and their encrypted API keys. Each user has one key per service. */
@Repository
public class AccountRepository {

    /** Before accounts existed, all activities belonged to this user. Nobody can sign in with it. */
    private static final String LOCAL_USER = "local@localhost";

    private final JdbcClient jdbc;

    public AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Account(long id, String email, String firstName, String passwordHash) {
    }

    public Optional<Account> findByEmail(String email) {
        return jdbc.sql("SELECT id, email, first_name, password_hash FROM users WHERE lower(email) = lower(?)")
                .param(email).query(Account.class).optional();
    }

    public Account find(long userId) {
        return jdbc.sql("SELECT id, email, first_name, password_hash FROM users WHERE id = ?")
                .param(userId).query(Account.class).single();
    }

    public long create(String email, String firstName, String passwordHash) {
        return jdbc.sql("INSERT INTO users (email, first_name, password_hash) VALUES (?, ?, ?) RETURNING id")
                .params(email, firstName, passwordHash).query(Long.class).single();
    }

    public void saveFirstName(long userId, String firstName) {
        jdbc.sql("UPDATE users SET first_name = ? WHERE id = ?").params(firstName, userId).update();
    }

    public void savePassword(long userId, String passwordHash) {
        jdbc.sql("UPDATE users SET password_hash = ? WHERE id = ?").params(passwordHash, userId).update();
    }

    public void saveRecoveryHash(long userId, byte[] hash) {
        jdbc.sql("UPDATE users SET recovery_hash = ? WHERE id = ?").params(hash, userId).update();
    }

    public Optional<byte[]> findRecoveryHash(long userId) {
        return jdbc.sql("SELECT recovery_hash FROM users WHERE id = ? AND recovery_hash IS NOT NULL")
                .param(userId).query((row, number) -> row.getBytes(1)).optional();
    }

    /** The database deletes everything else that belongs to the user. */
    public void delete(long userId) {
        jdbc.sql("DELETE FROM users WHERE id = ?").param(userId).update();
    }

    public void saveGarminKey(long userId, byte[] encryptedKey) {
        jdbc.sql("""
                INSERT INTO data_connections (user_id, source, encrypted_api_key) VALUES (?, 'GARMIN', ?)
                ON CONFLICT (user_id, source) DO UPDATE SET encrypted_api_key = EXCLUDED.encrypted_api_key
                """).params(userId, encryptedKey).update();
    }

    public Optional<byte[]> findGarminKey(long userId) {
        return jdbc.sql("SELECT encrypted_api_key FROM data_connections WHERE user_id = ? AND source = 'GARMIN'"
                        + " AND encrypted_api_key IS NOT NULL")
                .param(userId).query((row, number) -> row.getBytes(1)).optional();
    }

    public boolean hasLocalUser() {
        return findByEmail(LOCAL_USER).isPresent();
    }

    /** True when the activities from before accounts came from the Garmin account with these activities. */
    public boolean localUserHasOneOf(Collection<String> activityIds) {
        return !activityIds.isEmpty() && jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM activities a
                    JOIN data_connections c ON c.id = a.connection_id JOIN users u ON u.id = c.user_id
                    WHERE u.email = :email AND a.external_id IN (:ids))
                """).param("email", LOCAL_USER).param("ids", List.copyOf(activityIds)).query(Boolean.class).single();
    }

    /** Turns the local user into a real account, so the activities and choices stay. */
    public Optional<Long> claimLocalUser(String email, String firstName, String passwordHash) {
        return jdbc.sql("UPDATE users SET email = ?, first_name = ?, password_hash = ? WHERE email = ? RETURNING id")
                .params(email, firstName, passwordHash, LOCAL_USER).query(Long.class).optional();
    }
}
