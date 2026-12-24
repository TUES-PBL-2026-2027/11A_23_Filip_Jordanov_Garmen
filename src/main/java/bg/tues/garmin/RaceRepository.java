package bg.tues.garmin;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class RaceRepository {

    private final JdbcClient jdbc;

    public RaceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Member(long userId, long groupId, String code, String nickname, LocalDate joined) {
    }

    private static final String MEMBERS = """
            SELECT m.user_id, m.group_id, g.code, m.nickname, m.joined
            FROM race_members m JOIN race_groups g ON g.id = m.group_id
            """;

    public Optional<Member> find(long userId) {
        return query(MEMBERS + "WHERE m.user_id = ?", userId).stream().findFirst();
    }

    public List<Member> findGroup(long groupId) {
        return query(MEMBERS + "WHERE m.group_id = ? ORDER BY lower(m.nickname)", groupId);
    }

    public Optional<Long> findGroupByCode(String code) {
        return jdbc.sql("SELECT id FROM race_groups WHERE code = ?").param(code).query(Long.class).optional();
    }

    public long createGroup(String code) {
        return jdbc.sql("INSERT INTO race_groups (code) VALUES (?) RETURNING id").param(code).query(Long.class).single();
    }

    /** Returns false when somebody in the group has this nickname. */
    public boolean add(long userId, long groupId, String nickname, LocalDate joined) {
        return jdbc.sql("""
                INSERT INTO race_members (user_id, group_id, nickname, joined) VALUES (?, ?, ?, ?)
                ON CONFLICT DO NOTHING
                """).params(userId, groupId, nickname, joined).update() > 0;
    }

    public void remove(long userId) {
        jdbc.sql("DELETE FROM race_members WHERE user_id = ?").param(userId).update();
    }

    /** A group without members has no use, and its code must stop working. */
    public void deleteEmptyGroups() {
        jdbc.sql("DELETE FROM race_groups g WHERE NOT EXISTS (SELECT 1 FROM race_members m WHERE m.group_id = g.id)")
                .update();
    }

    private List<Member> query(String sql, long id) {
        return jdbc.sql(sql).param(id)
                .query((row, number) -> new Member(row.getLong("user_id"), row.getLong("group_id"),
                        row.getString("code"), row.getString("nickname"), row.getObject("joined", LocalDate.class)))
                .list();
    }
}
