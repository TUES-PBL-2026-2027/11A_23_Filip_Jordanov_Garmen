package bg.tues.garmin;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Stops programs that try many passwords. The attempts are in the database, so all copies of the app count together.
 */
@Component
public class AttemptLimit {

    static final int MOST_ATTEMPTS = 5;
    static final int WAIT_MINUTES = 15;

    private final JdbcClient jdbc;

    public AttemptLimit(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Call this before checking a password. It counts as wrong until {@link #clear} is called, so many attempts at
     * the same moment cannot pass.
     *
     * @return false when there were too many wrong attempts
     */
    public boolean start(String who) {
        byte[] hash = Hashes.sha256(who);
        jdbc.sql("DELETE FROM failed_attempts WHERE failed_at < now() - make_interval(mins => ?)")
                .param(WAIT_MINUTES).update();
        if (count(hash) >= MOST_ATTEMPTS) {
            return false; // it does not count, so the wait ends
        }
        jdbc.sql("INSERT INTO failed_attempts (who) VALUES (?)").param(hash).update();
        return count(hash) <= MOST_ATTEMPTS;
    }

    /** Call this after a correct password. */
    public void clear(String who) {
        jdbc.sql("DELETE FROM failed_attempts WHERE who = ?").param(Hashes.sha256(who)).update();
    }

    private int count(byte[] hash) {
        return jdbc.sql("SELECT count(*) FROM failed_attempts WHERE who = ?").param(hash).query(Integer.class).single();
    }
}
