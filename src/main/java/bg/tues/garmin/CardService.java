package bg.tues.garmin;

import bg.tues.garmin.Card.Group;
import bg.tues.garmin.Card.Kind;
import bg.tues.garmin.Card.Measure;
import bg.tues.garmin.Card.Period;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Calculates and changes the cards of "My dashboard". */
@Service
public class CardService {

    static final int MOST_CARDS = 30;

    private static final List<Card> EXAMPLES = List.of(
            new Card(Kind.NUMBER, Group.SKIING, Measure.DAYS, Period.CURRENT),
            new Card(Kind.CHART, Group.ALL, Measure.TIME, Period.CURRENT),
            new Card(Kind.TOP, Group.BACKCOUNTRY, Measure.CLIMB, Period.ALL),
            new Card(Kind.TOP, Group.CYCLING, Measure.DISTANCE, Period.ALL),
            new Card(Kind.NUMBER, Group.ALL, Measure.HIGHEST_POINT, Period.ALL));

    private final CardRepository cards;
    private final ActivityRepository activities;

    public CardService(CardRepository cards, ActivityRepository activities) {
        this.cards = cards;
        this.activities = activities;
    }

    public enum Result { SAVED, WRONG, NOT_FOUND, TOO_MANY }

    public List<CardView> findAll(long userId, LocalDate today) {
        List<CardRepository.SavedCard> saved = cards.findAll(userId);
        if (saved.isEmpty()) {
            return List.of();
        }
        List<Activity> all = activities.findAll(userId);
        Set<String> countedIds = DayRules.counted(all);
        List<Activity> counted = all.stream().filter(activity -> countedIds.contains(activity.id())).toList();
        return saved.stream().map(card -> CardView.of(card.id(), card.card(), counted, today)).toList();
    }

    /** What can be measured for each kind of card and each group of activities. The page shows only these choices. */
    public static Map<Kind, Map<Group, List<Measure>>> choices() {
        Map<Kind, Map<Group, List<Measure>>> choices = new EnumMap<>(Kind.class);
        for (Kind kind : Kind.values()) {
            Map<Group, List<Measure>> ofKind = new EnumMap<>(Group.class);
            for (Group group : Group.values()) {
                ofKind.put(group, Arrays.stream(Measure.values())
                        .filter(measure -> Card.fits(kind, group, measure)).toList());
            }
            choices.put(kind, ofKind);
        }
        return choices;
    }

    public Result create(long userId, Card card) {
        if (!card.isValid()) {
            return Result.WRONG;
        }
        if (cards.findAll(userId).size() >= MOST_CARDS) {
            return Result.TOO_MANY;
        }
        cards.create(userId, card);
        return Result.SAVED;
    }

    public Result change(long userId, long id, Card card) {
        if (!card.isValid()) {
            return Result.WRONG;
        }
        return cards.change(userId, id, card) ? Result.SAVED : Result.NOT_FOUND;
    }

    public Result delete(long userId, long id) {
        return cards.delete(userId, id) ? Result.SAVED : Result.NOT_FOUND;
    }

    /** Cards that are missing in the list, for example from another device, keep their number. */
    public void order(long userId, List<Long> ids) {
        cards.saveOrder(userId, ids);
    }

    /** Adds the example cards, but only to an empty dashboard. */
    @Transactional
    public void addExamples(long userId) {
        if (cards.findAll(userId).isEmpty()) {
            EXAMPLES.forEach(card -> cards.create(userId, card));
        }
    }
}
