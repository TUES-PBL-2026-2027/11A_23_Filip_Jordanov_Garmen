package bg.tues.garmin;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates, joins, and leaves race groups. */
@Service
public class RaceService {

    static final int MOST_MEMBERS = 30;
    /** Without 0, O, 1, I, and L, because friends type the code by hand. */
    private static final String LETTERS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final int CODE_LENGTH = 8;
    private static final Pattern NICKNAME = Pattern.compile("[\\p{L}\\p{N} _-]{2,20}");

    private final RaceRepository groups;
    private final ActivityRepository activities;
    private final AttemptLimit limit;
    private final boolean countsFiles;
    private final SecureRandom random = new SecureRandom();

    /** @param countsFiles only for a demonstration with made-up accounts, because files are easy to fake */
    public RaceService(RaceRepository groups, ActivityRepository activities, AttemptLimit limit,
            @Value("${kinora.race-counts-files:false}") boolean countsFiles) {
        this.groups = groups;
        this.activities = activities;
        this.limit = limit;
        this.countsFiles = countsFiles;
    }

    public enum Result { DONE, WRONG_NICKNAME, NICKNAME_TAKEN, WRONG_CODE, ALREADY_MEMBER, FULL, TOO_MANY }

    /** Empty when the user is in no group. */
    public Optional<Race> race(long userId, LocalDate today) {
        return groups.find(userId).map(me -> Race.of(me.code(), groups.findGroup(me.groupId()).stream()
                .map(member -> new Race.Runner(member.nickname(), member.userId() == userId, member.joined(),
                        activities.findAll(member.userId()).stream()
                                .filter(activity -> Race.counts(activity, countsFiles)).toList()))
                .toList(), today, countsFiles));
    }

    @Transactional
    public Result create(long userId, String nickname, LocalDate today) {
        String name = nickname == null ? "" : nickname.strip();
        if (!NICKNAME.matcher(name).matches()) {
            return Result.WRONG_NICKNAME;
        }
        if (groups.find(userId).isPresent()) {
            return Result.ALREADY_MEMBER;
        }
        groups.deleteEmptyGroups();
        groups.add(userId, groups.createGroup(newCode()), name, today);
        return Result.DONE;
    }

    /** Not one transaction: a wrong code must stay counted. */
    public Result join(long userId, String code, String nickname, LocalDate today) {
        String name = nickname == null ? "" : nickname.strip();
        if (!NICKNAME.matcher(name).matches()) {
            return Result.WRONG_NICKNAME;
        }
        if (groups.find(userId).isPresent()) {
            return Result.ALREADY_MEMBER;
        }
        String who = "race:" + userId;
        if (!limit.start(who)) {
            return Result.TOO_MANY;
        }
        groups.deleteEmptyGroups();
        Optional<Long> group = groups.findGroupByCode(code == null ? "" : code.strip().toUpperCase(Locale.ROOT));
        if (group.isEmpty()) {
            return Result.WRONG_CODE;
        }
        // The count stays. Otherwise the code of an own group would reset it between guesses.
        if (groups.findGroup(group.get()).size() >= MOST_MEMBERS) {
            return Result.FULL;
        }
        return groups.add(userId, group.get(), name, today) ? Result.DONE : Result.NICKNAME_TAKEN;
    }

    @Transactional
    public void leave(long userId) {
        groups.remove(userId);
        groups.deleteEmptyGroups();
    }

    private String newCode() {
        var code = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
        }
        return code.toString();
    }
}
