package bg.tues.garmin;

import java.time.LocalDate;
import java.time.Month;

/** A ski season runs from 1 September to 31 August. */
public record Season(int startYear) {

    public static Season of(LocalDate day) {
        return new Season(day.getMonthValue() >= Month.SEPTEMBER.getValue() ? day.getYear() : day.getYear() - 1);
    }

    /** For example "2026/27". */
    public String label() {
        return "%d/%02d".formatted(startYear, (startYear + 1) % 100);
    }
}
