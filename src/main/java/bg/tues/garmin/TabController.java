package bg.tues.garmin;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TabController {

    private final TabRepository tabs;
    private final ActivityRepository activities;

    public TabController(TabRepository tabs, ActivityRepository activities) {
        this.tabs = tabs;
        this.activities = activities;
    }

    public record TypeCount(String type, Category category, long activities) {
    }

    /** @param types the activity types that the user has, the most frequent first */
    public record Tabs(List<Tab> tabs, List<TypeCount> types) {
    }

    @GetMapping("/api/tabs")
    public Tabs tabs(@AuthenticationPrincipal SignedInUser user) {
        List<TypeCount> types = activities.findAll(user.id()).stream()
                .collect(Collectors.groupingBy(Activity::type, Collectors.counting()))
                .entrySet().stream()
                .map(entry -> new TypeCount(entry.getKey(), Category.of(entry.getKey()), entry.getValue()))
                .sorted((first, second) -> Long.compare(second.activities(), first.activities()))
                .toList();
        return new Tabs(tabs.findAll(user.id()), types);
    }

    @PutMapping(path = "/api/tabs", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> save(@AuthenticationPrincipal SignedInUser user, @RequestBody List<Tab> list) {
        boolean valid = list.size() <= Tab.MOST_TABS && list.stream().allMatch(tab -> tab != null && tab.isValid())
                && list.stream().map(Tab::id).filter(java.util.Objects::nonNull).map(Function.identity()).distinct()
                        .count() == list.stream().map(Tab::id).filter(java.util.Objects::nonNull).count();
        if (!valid) {
            return ResponseEntity.badRequest().build();
        }
        tabs.save(user.id(), list);
        return ResponseEntity.noContent().build();
    }
}
