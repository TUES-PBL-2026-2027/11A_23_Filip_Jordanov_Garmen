package bg.tues.garmin;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class GoalRepository {

    private final JdbcClient jdbc;

    public GoalRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Goal> find(long userId) {
        return jdbc.sql("SELECT climb_meters, minutes, due, created FROM goals WHERE user_id = ?")
                .param(userId)
                .query((row, number) -> new Goal(row.getInt("climb_meters"), row.getInt("minutes"),
                        row.getObject("due", LocalDate.class), row.getObject("created", LocalDate.class)))
                .optional();
    }

    /** A changed goal keeps its first day, so the training weeks do not start again. */
    public void save(long userId, Goal goal) {
        jdbc.sql("""
                INSERT INTO goals (user_id, climb_meters, minutes, due, created) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE
                SET climb_meters = EXCLUDED.climb_meters, minutes = EXCLUDED.minutes, due = EXCLUDED.due
                """).params(userId, goal.climbMeters(), goal.minutes(), goal.due(), goal.created()).update();
    }

    public void delete(long userId) {
        jdbc.sql("DELETE FROM goals WHERE user_id = ?").param(userId).update();
    }
}
