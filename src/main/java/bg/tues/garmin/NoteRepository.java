package bg.tues.garmin;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Saves the user's own text and link for an activity. A sync never changes them. */
@Repository
public class NoteRepository {

    private final JdbcClient jdbc;

    public NoteRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Both values are null when the user wrote nothing. */
    public record Note(String note, String link) {
    }

    /** Empty when the user has no such activity. */
    public Optional<Note> find(long userId, String activityId) {
        return jdbc.sql("""
                SELECT note, link FROM activities WHERE external_id = ?
                AND connection_id IN (SELECT id FROM data_connections WHERE user_id = ?)
                """).params(activityId, userId).query(Note.class).optional();
    }

    public boolean save(long userId, String activityId, Note note) {
        return jdbc.sql("""
                UPDATE activities SET note = ?, link = ? WHERE external_id = ?
                AND connection_id IN (SELECT id FROM data_connections WHERE user_id = ?)
                """).params(note.note(), note.link(), activityId, userId).update() > 0;
    }
}
