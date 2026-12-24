package bg.tues.garmin;

import java.time.LocalDate;
import java.time.Month;
import java.util.EnumSet;
import java.util.Set;

/** One tab of the dashboard. */
public enum Sport {
    SKIING(EnumSet.of(Category.ALPINE, Category.BACKCOUNTRY)),
    CYCLING(EnumSet.of(Category.CYCLING)),
    ALL(EnumSet.allOf(Category.class));

    private final Set<Category> categories;

    Sport(Set<Category> categories) {
        this.categories = categories;
    }

    public boolean includes(Activity activity) {
        return includes(activity.category());
    }

    boolean includes(Category category) {
        return categories.contains(category);
    }

    /** A ski season runs from 1 September to 31 August. The other tabs use calendar years. */
    public Period periodOf(LocalDate day) {
        if (this != SKIING) {
            return new Period(day.getYear(), String.valueOf(day.getYear()));
        }
        int start = day.getMonthValue() >= Month.SEPTEMBER.getValue() ? day.getYear() : day.getYear() - 1;
        return new Period(start, "%d/%02d".formatted(start, (start + 1) % 100));
    }

    /** A season or a year. The label is, for example, "2026/27" or "2026". */
    public record Period(int startYear, String label) {
    }
}
