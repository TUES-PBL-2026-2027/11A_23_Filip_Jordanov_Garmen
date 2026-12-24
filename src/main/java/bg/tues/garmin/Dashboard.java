package bg.tues.garmin;

import java.time.LocalDate;
import java.util.List;

/** All numbers for the top of the page. */
public record Dashboard(
        List<SeasonChoice> seasons,
        int skiDays,
        Alpine alpine,
        Backcountry backcountry,
        List<Week> weeks,
        List<TypeTime> timePerType) {

    public record SeasonChoice(int startYear, String label) {
    }

    /** The distance is only skiing, without lift rides. */
    public record Alpine(int days, int runs, double distanceMeters) {
    }

    /** The distance is the whole tour, up and down. */
    public record Backcountry(int days, double ascentMeters, double distanceMeters) {
    }

    public record Week(LocalDate monday, double alpineMeters, double backcountryMeters, double otherMeters) {
    }

    public record TypeTime(String type, Category category, double seconds) {
    }
}
