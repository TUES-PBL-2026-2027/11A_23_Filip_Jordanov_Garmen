package bg.tues.garmin;

import java.util.Arrays;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class LayoutController {

    private final JdbcClient jdbc;

    public LayoutController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/layout")
    public Layout layout(@AuthenticationPrincipal SignedInUser user) {
        return jdbc.sql("SELECT section_order, hidden_sections FROM users WHERE id = ?").param(user.id())
                .query((row, number) -> new Layout(sections((String[]) row.getArray("section_order").getArray()),
                        sections((String[]) row.getArray("hidden_sections").getArray())))
                .single();
    }

    @PutMapping(path = "/api/layout", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> save(@AuthenticationPrincipal SignedInUser user, @RequestBody Layout layout) {
        jdbc.sql("UPDATE users SET section_order = ?, hidden_sections = ? WHERE id = ?")
                .params(names(layout.order()), names(layout.hidden()), user.id()).update();
        return ResponseEntity.noContent().build();
    }

    private static List<Layout.Section> sections(String[] names) {
        return Arrays.stream(names).map(Layout.Section::valueOf).toList();
    }

    private static String[] names(List<Layout.Section> sections) {
        return sections.stream().map(Enum::name).toArray(String[]::new);
    }
}
