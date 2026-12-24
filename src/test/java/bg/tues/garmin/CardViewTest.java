package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;

import bg.tues.garmin.Activity.Details;
import bg.tues.garmin.Activity.Split;
import bg.tues.garmin.Card.Group;
import bg.tues.garmin.Card.Kind;
import bg.tues.garmin.Card.Measure;
import bg.tues.garmin.Card.Period;
import bg.tues.garmin.CardView.Bar;
import bg.tues.garmin.Dashboard.Winner;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class CardViewTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-24");

    private final List<Activity> activities = List.of(
            activity("resort", "resort_skiing", "2026-12-19", 37000.0, 3600.0, 17.0,
                    new Split("SKI_RUN_SPLIT", 11, null, 23000.0, null, 4400.0, null)),
            activity("tour-1", "backcountry_skiing", "2026-12-19", 2500.0, 250.0, 8.0),
            activity("tour-2", "backcountry_skiing", "2026-12-01", 1500.0, 300.0, 9.0),
            activity("spring", "backcountry_skiing", "2026-03-01", 9000.0, 1000.0, 10.0),
            activity("ride", "road_biking", "2026-08-31", 60000.0, 700.0, 16.0),
            activity("run", "running", "2026-09-01", 5000.0, 20.0, 39.7),
            activity("boat", "boating_v2", "2026-07-01", 77000.0, 5.0, 30.0),
            activity("old", "backcountry_skiing", "2023-12-31", 8000.0, 900.0, 7.0));

    @Test
    void skiingUsesSeasonsAndTheRestUsesYears() {
        CardView skiing = view(Kind.NUMBER, Group.BACKCOUNTRY, Measure.CLIMB, Period.CURRENT);
        assertThat(skiing.periodLabel()).isEqualTo("2026/27");
        assertThat(skiing.value()).isEqualTo(550);

        CardView all = view(Kind.NUMBER, Group.ALL, Measure.CLIMB, Period.CURRENT);
        assertThat(all.periodLabel()).isEqualTo("2026");
        assertThat(all.value()).isEqualTo(550 + 1000 + 700 + 20 + 5);

        CardView before = view(Kind.NUMBER, Group.SKIING, Measure.CLIMB, Period.PREVIOUS);
        assertThat(before.periodLabel()).isEqualTo("2025/26");
        assertThat(before.value()).isEqualTo(1000);
    }

    @Test
    void addsTotalsButTakesTheHighestSpeed() {
        assertThat(view(Kind.NUMBER, Group.SKIING, Measure.DAYS, Period.CURRENT).value()).isEqualTo(2);
        assertThat(view(Kind.NUMBER, Group.SKIING, Measure.ACTIVITIES, Period.CURRENT).value()).isEqualTo(3);
        assertThat(view(Kind.NUMBER, Group.ALPINE, Measure.DISTANCE, Period.ALL).value()).isEqualTo(23000);
        assertThat(view(Kind.NUMBER, Group.ALPINE, Measure.DESCENT, Period.ALL).value()).isEqualTo(4400);
        assertThat(view(Kind.NUMBER, Group.SKIING, Measure.RUNS, Period.ALL).value()).isEqualTo(11);
        assertThat(view(Kind.NUMBER, Group.BACKCOUNTRY, Measure.TOP_SPEED, Period.ALL).value()).isEqualTo(10);
    }

    @Test
    void boatsAndRunnersDoNotWinAgainstSkisAndBikes() {
        assertThat(winners(Group.ALL, Measure.DISTANCE)).containsExactly("ride", "resort", "spring");
        assertThat(winners(Group.WATER, Measure.DISTANCE)).containsExactly("boat");
        assertThat(winners(Group.ALL, Measure.TOP_SPEED)).containsExactly("resort", "ride", "spring");
        assertThat(view(Kind.NUMBER, Group.ALL, Measure.TOP_SPEED, Period.ALL).value()).isEqualTo(17);
    }

    @Test
    void seasonChartHasEveryMonth() {
        List<Bar> bars = view(Kind.CHART, Group.SKIING, Measure.DAYS, Period.CURRENT).bars();

        assertThat(bars).extracting(Bar::label).startsWith("Sep", "Oct", "Nov", "Dec").hasSize(12).endsWith("Aug");
        assertThat(bars.get(3)).isEqualTo(new Bar("Dec", "December 2026", 2));
        assertThat(bars.get(2).value()).isZero();
    }

    @Test
    void chartOfEverythingHasEveryYear() {
        assertThat(view(Kind.CHART, Group.BACKCOUNTRY, Measure.CLIMB, Period.ALL).bars()).containsExactly(
                new Bar("2023/24", "2023/24", 900), new Bar("2024/25", "2024/25", 0),
                new Bar("2025/26", "2025/26", 1000), new Bar("2026/27", "2026/27", 550));
        assertThat(CardView.of(1, new Card(Kind.CHART, Group.ALL, Measure.TIME, Period.ALL), List.of(), TODAY).bars())
                .isEmpty();
    }

    @Test
    void lastThirtyDaysIncludeToday() {
        CardView card = view(Kind.CHART, Group.ALL, Measure.CLIMB, Period.LAST_30_DAYS);

        assertThat(card.bars()).hasSize(30);
        assertThat(card.bars().getLast()).isEqualTo(new Bar("", "24 Dec", 0));
        assertThat(card.bars()).extracting(Bar::label).filteredOn(label -> !label.isEmpty())
                .containsExactly("30 Nov", "7 Dec", "14 Dec", "21 Dec");
        assertThat(card.value()).isEqualTo(550);
    }

    @Test
    void refusesChoicesThatMakeNoSense() {
        assertThat(Card.fits(Kind.TOP, Group.ALL, Measure.DAYS)).isFalse();
        assertThat(Card.fits(Kind.CHART, Group.ALL, Measure.TOP_SPEED)).isFalse();
        assertThat(Card.fits(Kind.NUMBER, Group.WATER, Measure.CLIMB)).isFalse();
        assertThat(Card.fits(Kind.NUMBER, Group.CYCLING, Measure.RUNS)).isFalse();
        CardService.choices().forEach((kind, groups) -> groups.forEach((group, measures) ->
                assertThat(measures.isEmpty()).isEqualTo(kind.isTraining() && group != Group.ALL)));
    }

    private List<String> winners(Group group, Measure measure) {
        return view(Kind.TOP, group, measure, Period.ALL).best().stream().map(Winner::activityId).toList();
    }

    @Test
    void showsTheNewestActivityAndTheLastSevenDays() {
        assertThat(view(Kind.LAST, Group.SKIING, Measure.TIME, Period.ALL).last().id()).isEqualTo("resort");
        assertThat(view(Kind.CHART, Group.ALL, Measure.CLIMB, Period.LAST_7_DAYS).bars()).hasSize(7);
        assertThat(view(Kind.ZONES, Group.ALL, Measure.TIME, Period.ALL).bars()).hasSize(5);
    }

    private CardView view(Kind kind, Group group, Measure measure, Period period) {
        return CardView.of(1, new Card(kind, group, measure, period), activities, TODAY);
    }

    private static Activity activity(String id, String type, String day, Double distance, Double ascent, Double speed,
            Split... splits) {
        LocalDateTime start = LocalDate.parse(day).atTime(9, 0);
        var details = new Details(null, null, null, null, null, null, null, speed, null, null, List.of(), null, null);
        return new Activity(id, id, type, start.toInstant(ZoneOffset.ofHours(2)), start, 3600.0, distance, ascent,
                null, null, null, details, List.of(splits), null, null);
    }
}
