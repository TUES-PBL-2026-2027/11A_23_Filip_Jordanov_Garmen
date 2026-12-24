package bg.tues.garmin;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Saves the cards of "My dashboard". Every statement checks that the user owns the card. */
@Repository
public class CardRepository {

    private final JdbcClient jdbc;

    public CardRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record SavedCard(long id, Card card) {
    }

    public List<SavedCard> findAll(long userId) {
        return jdbc.sql("SELECT id, kind, activities, measure, period, size, look, tab_id FROM cards WHERE user_id = ? ORDER BY position, id")
                .param(userId)
                .query((row, number) -> new SavedCard(row.getLong("id"), new Card(
                        Card.Kind.valueOf(row.getString("kind")),
                        Card.Group.valueOf(row.getString("activities")),
                        Card.Measure.valueOf(row.getString("measure")),
                        Card.Period.valueOf(row.getString("period")),
                        Card.Size.valueOf(row.getString("size")),
                        Card.Look.valueOf(row.getString("look")), row.getObject("tab_id", Long.class))))
                .list();
    }

    /** The new card is the last one. */
    public void create(long userId, Card card) {
        jdbc.sql("""
                INSERT INTO cards (user_id, position, kind, activities, measure, period, size, look, tab_id)
                SELECT :user, coalesce(max(position), 0) + 1, :kind, :activities, :measure, :period, :size, :look, :tab
                FROM cards WHERE user_id = :user
                """).param("user", userId).param("kind", card.kind().name())
                .param("activities", card.activities().name()).param("measure", card.measure().name())
                .param("period", card.period().name()).param("size", card.size().name())
                .param("look", card.look().name()).param("tab", card.tab(), java.sql.Types.BIGINT).update();
    }

    public boolean change(long userId, long id, Card card) {
        return jdbc.sql("UPDATE cards SET kind = ?, activities = ?, measure = ?, period = ?, size = ?, look = ?, tab_id = ? "
                + "WHERE id = ? AND user_id = ?")
                .params(card.kind().name(), card.activities().name(), card.measure().name(), card.period().name(),
                        card.size().name(), card.look().name(), card.tab(), id, userId).update() > 0;
    }

    public boolean delete(long userId, long id) {
        return jdbc.sql("DELETE FROM cards WHERE id = ? AND user_id = ?").params(id, userId).update() > 0;
    }

    /** @param ids the cards in their new order */
    public void saveOrder(long userId, List<Long> ids) {
        jdbc.sql("""
                UPDATE cards SET position = place.position
                FROM unnest(?::bigint[]) WITH ORDINALITY AS place (id, position)
                WHERE cards.id = place.id AND cards.user_id = ?
                """).params(ids.toArray(Long[]::new), userId).update();
    }
}
