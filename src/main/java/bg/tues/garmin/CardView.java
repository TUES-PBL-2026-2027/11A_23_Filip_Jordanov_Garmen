package bg.tues.garmin;

import bg.tues.garmin.Dashboard.Unit;
import bg.tues.garmin.Dashboard.Winner;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.IntStream;

/**
 * One card with its numbers.
 *
 * @param periodLabel for example "2026/27", or null for the last 30 days and for everything
 * @param value the total or the highest value
 * @param bars for a chart and for the heart rate zones
 * @param best only for a top 3
 * @param last only for the newest activity
 */
public record CardView(long id, Card card, String periodLabel, Unit unit, double value, List<Bar> bars,
        List<Winner> best, ActivityRow last) {

    private static final int DAYS = 30;
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH);
    private static final DateTimeFormatter LONG_MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);

    /** @param label the short text below the bar. It can be empty when there is no space. */
    public record Bar(String label, String name, double value) {
    }

    /** From the first day until the day before the end. */
    private record Range(LocalDate start, LocalDate end) {

        List<Activity> of(List<Activity> activities) {
            return activities.stream()
                    .filter(activity -> !activity.day().isBefore(start) && activity.day().isBefore(end)).toList();
        }
    }

    /** @param counted the activities that count as real days */
    static CardView of(long id, Card card, List<Activity> counted, LocalDate today) {
        if (card.kind().isTraining()) { // the page gets these from the training week
            return new CardView(id, card, null, card.measure().unit, 0, List.of(), List.of(), null);
        }
        List<Activity> ofGroup = counted.stream().filter(card.activities()::includes).toList();
        if (card.kind() == Card.Kind.LAST) {
            ActivityRow last = ofGroup.stream().filter(activity -> !activity.day().isAfter(today))
                    .max(Comparator.comparing(Activity::startedLocal))
                    .map(activity -> ActivityRow.of(activity, true)).orElse(null);
            return new CardView(id, card, null, card.measure().unit, 0, List.of(), List.of(), last);
        }
        if (card.activities() == Card.Group.ALL && card.kind() != Card.Kind.CHART) {
            ofGroup = fair(card, ofGroup);
        }
        int year = card.activities().calendar().periodOf(today).startYear();
        int chosenYear = card.period() == Card.Period.PREVIOUS ? year - 1 : year;
        Range range = switch (card.period()) {
            case CURRENT, PREVIOUS -> year(card, chosenYear);
            case LAST_30_DAYS -> new Range(today.minusDays(DAYS - 1), today.plusDays(1));
            case LAST_7_DAYS -> new Range(today.minusDays(6), today.plusDays(1));
            case ALL -> null;
        };
        List<Activity> chosen = range == null ? ofGroup : range.of(ofGroup);
        String label = range == null || isDays(card.period()) ? null
                : card.activities().calendar().periodOf(range.start()).label();
        return new CardView(id, card, label, card.measure().unit, value(card.measure(), chosen),
                switch (card.kind()) {
                    case CHART -> bars(card, chosen, range);
                    case ZONES -> zones(chosen);
                    default -> List.of();
                },
                card.kind() == Card.Kind.TOP
                        ? Trophies.best("", chosen, card.measure().value, card.measure().unit).best() : List.of(),
                null);
    }

    private static boolean isDays(Card.Period period) {
        return period == Card.Period.LAST_7_DAYS || period == Card.Period.LAST_30_DAYS;
    }

    /** The time in each of the five heart rate zones. */
    private static List<Bar> zones(List<Activity> activities) {
        return IntStream.range(0, 5).mapToObj(zone -> new Bar("Z" + (zone + 1), "Zone " + (zone + 1),
                activities.stream().map(activity -> activity.details().heartRateZoneSeconds())
                        .filter(seconds -> seconds.size() == 5).mapToDouble(seconds -> seconds.get(zone)).sum()))
                .toList();
    }

    /** Totals use everything. For records, a boat does not compete with sport on land. */
    private static List<Activity> fair(Card card, List<Activity> activities) {
        return switch (card.measure()) {
            case TOP_SPEED -> Trophies.fast(activities);
            case DISTANCE, CLIMB, DESCENT -> card.kind() == Card.Kind.TOP ? Trophies.onLand(activities) : activities;
            default -> activities;
        };
    }

    private static double value(Card.Measure measure, List<Activity> activities) {
        if (measure == Card.Measure.DAYS) {
            return activities.stream().map(Activity::day).distinct().count();
        }
        if (measure == Card.Measure.HEART_RATE) { // a long activity counts more than a short one
            var known = activities.stream().filter(activity -> activity.averageHeartRate() != null).toList();
            double seconds = known.stream().mapToDouble(Activity::durationSeconds).sum();
            return seconds == 0 ? 0 : known.stream()
                    .mapToDouble(activity -> activity.averageHeartRate() * activity.durationSeconds()).sum() / seconds;
        }
        var values = activities.stream().map(measure.value).filter(Objects::nonNull).mapToDouble(Double::doubleValue);
        return measure.isRecord() ? values.max().orElse(0) : values.sum();
    }

    private static Range year(Card card, int startYear) {
        LocalDate start = card.activities().calendar() == Sport.SKIING
                ? LocalDate.of(startYear, 9, 1) : LocalDate.of(startYear, 1, 1);
        return new Range(start, start.plusYears(1));
    }

    /** A year has a bar per month, 30 days have a bar per day, and everything has a bar per year. */
    private static List<Bar> bars(Card card, List<Activity> chosen, Range range) {
        List<Bar> bars = new ArrayList<>();
        if (range == null) {
            Sport calendar = card.activities().calendar();
            var years = chosen.stream().mapToInt(activity -> calendar.periodOf(activity.day()).startYear())
                    .summaryStatistics();
            for (int year = years.getMin(); year <= years.getMax(); year++) {
                Range part = year(card, year);
                String label = calendar.periodOf(part.start()).label();
                bars.add(new Bar(label, label, value(card.measure(), part.of(chosen))));
            }
        } else if (isDays(card.period())) {
            for (LocalDate day = range.start(); day.isBefore(range.end()); day = day.plusDays(1)) {
                String name = DAY.format(day);
                boolean monday = day.getDayOfWeek().getValue() == 1;
                bars.add(new Bar(monday || card.period() == Card.Period.LAST_7_DAYS ? name : "", name, value(card.measure(), new Range(day, day.plusDays(1)).of(chosen))));
            }
        } else {
            for (LocalDate month = range.start(); month.isBefore(range.end()); month = month.plusMonths(1)) {
                bars.add(new Bar(MONTH.format(month), LONG_MONTH.format(month),
                        value(card.measure(), new Range(month, month.plusMonths(1)).of(chosen))));
            }
        }
        return bars;
    }
}
