package bg.tues.garmin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * How the start page is arranged.
 *
 * @param order every part once, the top one first
 */
public record Layout(List<Section> order, List<Section> hidden) {

    /** The parts below the numbers at the top. Their order here is the order of a new account. */
    public enum Section { WEEK, CHART, TYPES, TROPHIES, ACTIVITIES }

    /** A part that the list does not name goes to the end, so a new part of the app shows for everybody. */
    public Layout {
        var all = new LinkedHashSet<Section>(order == null ? List.of() : order);
        all.addAll(Arrays.asList(Section.values()));
        all.removeIf(Objects::isNull);
        order = new ArrayList<>(all);
        hidden = hidden == null ? List.of() : hidden.stream().filter(Objects::nonNull).distinct().toList();
    }
}
