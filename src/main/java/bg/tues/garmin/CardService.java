package bg.tues.garmin;

import bg.tues.garmin.Card.Group;
import bg.tues.garmin.Card.Kind;
import bg.tues.garmin.Card.Measure;
import bg.tues.garmin.Card.Period;
import bg.tues.garmin.Card.Size;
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

    /** Ready sets of cards. The user can change every card of them. */
    public enum Template { START, TRAINING, SKI }

    private static final Map<Template, List<Card>> TEMPLATES = Map.of(
            Template.START, List.of(
                    card(Kind.NUMBER, Group.SKIING, Measure.DAYS, Period.CURRENT, Size.SMALL),
                    card(Kind.CHART, Group.ALL, Measure.TIME, Period.CURRENT, Size.MEDIUM),
                    card(Kind.TOP, Group.BACKCOUNTRY, Measure.CLIMB, Period.ALL, Size.SMALL),
                    card(Kind.TOP, Group.CYCLING, Measure.DISTANCE, Period.ALL, Size.SMALL),
                    card(Kind.NUMBER, Group.ALL, Measure.HIGHEST_POINT, Period.ALL, Size.SMALL)),
            Template.TRAINING, List.of(
                    card(Kind.WEEK, Group.ALL, Measure.TIME, Period.CURRENT, Size.MEDIUM),
                    card(Kind.GOAL, Group.ALL, Measure.TIME, Period.CURRENT, Size.SMALL),
                    card(Kind.PLAN, Group.ALL, Measure.TIME, Period.CURRENT, Size.SMALL),
                    card(Kind.CHART, Group.ALL, Measure.TRAINING_LOAD, Period.LAST_30_DAYS, Size.LARGE),
                    card(Kind.ZONES, Group.ALL, Measure.TIME, Period.LAST_30_DAYS, Size.MEDIUM),
                    card(Kind.LAST, Group.ALL, Measure.TIME, Period.ALL, Size.SMALL)),
            Template.SKI, List.of(
                    card(Kind.NUMBER, Group.SKIING, Measure.DAYS, Period.CURRENT, Size.SMALL),
                    card(Kind.NUMBER, Group.BACKCOUNTRY, Measure.CLIMB, Period.CURRENT, Size.SMALL),
                    card(Kind.NUMBER, Group.ALPINE, Measure.RUNS, Period.CURRENT, Size.SMALL),
                    card(Kind.LAST, Group.SKIING, Measure.TIME, Period.ALL, Size.SMALL),
                    card(Kind.CHART, Group.SKIING, Measure.DISTANCE, Period.CURRENT, Size.LARGE),
                    card(Kind.TOP, Group.SKIING, Measure.TOP_SPEED, Period.ALL, Size.SMALL)));

    private static Card card(Kind kind, Group activities, Measure measure, Period period, Size size) {
        return new Card(kind, activities, measure, period, size, null, null);
    }

    private final CardRepository cards;
    private final ActivityRepository activities;

    private final TabRepository tabs;

    public CardService(CardRepository cards, ActivityRepository activities, TabRepository tabs) {
        this.tabs = tabs;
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
        List<Tab> own = tabs.findAll(userId);
        return saved.stream().map(card -> CardView.of(card.id(), card.card(), ofTab(counted, own, card.card().tab()),
                today)).toList();
    }

    private static List<Activity> ofTab(List<Activity> activities, List<Tab> tabs, Long id) {
        return id == null ? activities : tabs.stream().filter(tab -> id.equals(tab.id())).findFirst()
                .map(tab -> activities.stream().filter(tab::includes).toList())
                .orElse(List.of());
    }

    /** A card cannot use somebody else's category. */
    private boolean isValid(long userId, Card card) {
        return card.isValid() && (card.tab() == null || tabs.find(userId, card.tab()).isPresent());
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
        if (!isValid(userId, card)) {
            return Result.WRONG;
        }
        if (cards.findAll(userId).size() >= MOST_CARDS) {
            return Result.TOO_MANY;
        }
        cards.create(userId, card);
        return Result.SAVED;
    }

    public Result change(long userId, long id, Card card) {
        if (!isValid(userId, card)) {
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

    /** Adds a ready set of cards after the others, as far as there is space. */
    @Transactional
    public void addTemplate(long userId, Template template) {
        List<Card> ready = TEMPLATES.get(template);
        int space = MOST_CARDS - cards.findAll(userId).size();
        ready.stream().limit(Math.max(0, space)).forEach(card -> cards.create(userId, card));
    }
}
