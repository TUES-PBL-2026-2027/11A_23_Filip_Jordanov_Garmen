package bg.tues.garmin;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class TabRepository {

    private final JdbcClient jdbc;

    public TabRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Tab> findAll(long userId) {
        boolean own = jdbc.sql("SELECT own_tabs FROM users WHERE id = ?").param(userId).query(Boolean.class).single();
        return !own ? Tab.READY : jdbc.sql("SELECT id, name, preset, types FROM tabs WHERE user_id = ? ORDER BY position")
                .param(userId)
                .query((row, number) -> new Tab(row.getLong("id"), row.getString("name"),
                        row.getString("preset") == null ? null : Sport.valueOf(row.getString("preset")),
                        List.of((String[]) row.getArray("types").getArray())))
                .list();
    }

    public Optional<Tab> find(long userId, long id) {
        return findAll(userId).stream().filter(tab -> Objects.equals(tab.id(), id)).findFirst();
    }

    /** Keeps the number of a tab that stays, so its cards stay too. Tabs that are not in the list go away. */
    @Transactional
    public void save(long userId, List<Tab> tabs) {
        jdbc.sql("UPDATE users SET own_tabs = true WHERE id = ?").param(userId).update();
        Long[] kept = tabs.stream().map(Tab::id).filter(Objects::nonNull).toArray(Long[]::new);
        jdbc.sql("DELETE FROM tabs WHERE user_id = ? AND NOT id = ANY(?::bigint[])").params(userId, kept).update();
        for (int position = 0; position < tabs.size(); position++) {
            Tab tab = tabs.get(position);
            String preset = tab.preset() == null ? null : tab.preset().name();
            String[] types = tab.types().toArray(String[]::new);
            int changed = tab.id() == null ? 0 : jdbc.sql("""
                    UPDATE tabs SET position = ?, name = ?, preset = ?, types = ? WHERE id = ? AND user_id = ?
                    """).params(position, tab.name().strip(), preset, types, tab.id(), userId).update();
            if (changed == 0) {
                jdbc.sql("INSERT INTO tabs (user_id, position, name, preset, types) VALUES (?, ?, ?, ?, ?)")
                        .params(userId, position, tab.name().strip(), preset, types).update();
            }
        }
    }
}
