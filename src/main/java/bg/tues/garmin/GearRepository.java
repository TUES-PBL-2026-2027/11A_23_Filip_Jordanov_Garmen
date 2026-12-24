package bg.tues.garmin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Saves gear and the user's answers. Every statement checks that the user owns the rows. */
@Repository
public class GearRepository {

    private final JdbcClient jdbc;

    public GearRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @param categories the app asks about the gear for these activities */
    public record Gear(long id, String name, List<Category> categories) {
    }

    /** The user confirmed this gear for this activity. */
    public record Use(long gearId, String activityId) {
    }

    public List<Gear> findAll(long userId) {
        return jdbc.sql("SELECT id, name, categories FROM gear WHERE user_id = ? ORDER BY lower(name), id")
                .param(userId)
                .query((row, number) -> new Gear(row.getLong("id"), row.getString("name"),
                        Stream.of((String[]) row.getArray("categories").getArray()).map(Category::valueOf).toList()))
                .list();
    }

    public void create(long userId, String name, List<Category> categories) {
        jdbc.sql("INSERT INTO gear (user_id, name, categories) VALUES (?, ?, ?)")
                .params(userId, name, names(categories)).update();
    }

    public boolean change(long userId, long gearId, String name, List<Category> categories) {
        return jdbc.sql("UPDATE gear SET name = ?, categories = ? WHERE id = ? AND user_id = ?")
                .params(name, names(categories), gearId, userId).update() > 0;
    }

    public boolean delete(long userId, long gearId) {
        return jdbc.sql("DELETE FROM gear WHERE id = ? AND user_id = ?").params(gearId, userId).update() > 0;
    }

    public List<Use> findUses(long userId) {
        return jdbc.sql("""
                SELECT g.id AS gear_id, a.external_id AS activity_id FROM activity_gear u
                JOIN gear g ON g.id = u.gear_id JOIN activities a ON a.id = u.activity_id
                WHERE u.used AND g.user_id = ?
                """).param(userId).query(Use.class).list();
    }

    /** The answers for one activity by gear id. Gear without an answer is missing. */
    public Map<Long, Boolean> findAnswers(long userId, String activityId) {
        Map<Long, Boolean> answers = new HashMap<>();
        jdbc.sql("""
                SELECT u.gear_id, u.used FROM activity_gear u
                JOIN gear g ON g.id = u.gear_id JOIN activities a ON a.id = u.activity_id
                WHERE g.user_id = ? AND a.external_id = ?
                """).params(userId, activityId)
                .query(row -> {
                    answers.put(row.getLong("gear_id"), row.getBoolean("used"));
                });
        return answers;
    }

    /** @param used empty removes the answer */
    public boolean saveAnswer(long userId, String activityId, long gearId, Optional<Boolean> used) {
        String owned = """
                FROM activities a JOIN data_connections c ON c.id = a.connection_id
                JOIN gear g ON g.user_id = c.user_id
                WHERE c.user_id = :user AND a.external_id = :activity AND g.id = :gear
                """;
        String sql = used.isPresent()
                ? "INSERT INTO activity_gear (activity_id, gear_id, used) SELECT a.id, g.id, :used " + owned
                        + " ON CONFLICT (activity_id, gear_id) DO UPDATE SET used = EXCLUDED.used"
                : "DELETE FROM activity_gear WHERE (activity_id, gear_id) IN (SELECT a.id, g.id " + owned + ")";
        return jdbc.sql(sql).param("user", userId).param("activity", activityId).param("gear", gearId)
                .param("used", used.orElse(false)).update() > 0;
    }

    private static String[] names(List<Category> categories) {
        return categories.stream().map(Category::name).toArray(String[]::new);
    }
}
