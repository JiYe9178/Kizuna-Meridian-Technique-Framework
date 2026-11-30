package dev.kizuna.meridian.technique.server;

import dev.kizuna.meridian.protocol.pb.ActivityMessages.ActivityEffort;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * 逐式五级：累计经验定等级，等级定这一式的威力倍率，玩家和 NPC 共用一张表。
 * 倍率在起手时锁定；经验只认服务端裁定的有效使用，收势时入账，一个施放号至多一次。
 * 耗费、前摇、范围和判定都按目录原值，不随等级变。
 */
public final class TechniquePractice {
    public static final int MAX_LEVEL = 5;
    /** 各级的累计经验门槛，下标为等级减一。 */
    private static final List<Long> THRESHOLDS = List.of(0L, 300L, 900L, 2_100L, 4_200L);
    /** 各级的威力倍率，下标为等级减一。 */
    private static final List<Double> MULTIPLIERS = List.of(1.00, 1.05, 1.10, 1.16, 1.22);
    /** 每次有效使用的经验：五十加资质；资质还没接进来，按中间档五十算。 */
    public static final long EXPERIENCE_PER_USE = 100;
    /** 同一场、同一式、同一对手最多计这么多次。 */
    public static final int BOUT_LIMIT = 5;
    /** 同一式对同一对手两次有效使用相隔超过五分钟（施放者身体时钟），就算新的一场。 */
    public static final long BOUT_GAP_MILLIS = 300_000;
    /** 守式练级后挡掉的份额不超过这个比例；目录原值已经更高的守式保持原值。 */
    public static final double GUARD_SHARE_CAP = 0.8;
    /** 纯步法有效闪避后，按该步起手做功的这个比例乘等级倍率返还给下一次起步。 */
    public static final double STEP_REFUND_SHARE = 0.05;
    static final int MAX_BOUTS = 64;
    static final int MAX_OPPONENTS = 8;
    static final long MAX_EXPERIENCE = 1_000_000_000;
    static final double MAX_POWER = 2;
    private static final int FIRST_LEVEL = 1;

    private TechniquePractice() {
        // 规则只读写调用方给出的进度消息，不持有身体或世界。
    }

    /** 能练级的三类：打击剂量、守式挡掉的份额、纯步法闪避后的体力返还；其余辅助式不开放。 */
    public enum Kind { NONE, ATTACK, GUARD, STEP }

    /** 宿主交回的一次事实；各类式只认自己那一种。 */
    public enum Fact { STRIKE_LANDED, STRIKE_CAUGHT, GUARD_PREVENTED, STEP_EVADED }

    /** 一式此刻的练招读数；满级时没有下一档。 */
    public record Standing(int level, long experience, OptionalLong nextExperience,
                           double multiplier, OptionalDouble nextMultiplier) {
    }

    public static int level(long experience) {
        // 取门槛不超过累计经验的最高一级；负数按零算。
        int level = FIRST_LEVEL;
        for (int index = 1; index < THRESHOLDS.size(); index++) {
            if (experience >= THRESHOLDS.get(index)) {
                level = index + 1;
            }
        }
        return level;
    }

    public static long threshold(int level) {
        // 等级越界属于调用方错误，不能悄悄截成一级或五级。
        validateLevel(level);
        return THRESHOLDS.get(level - 1);
    }

    public static double multiplier(int level) {
        validateLevel(level);
        return MULTIPLIERS.get(level - 1);
    }

    private static void validateLevel(int level) {
        // 等级只有一到五。
        if (level < FIRST_LEVEL || level > MAX_LEVEL) {
            throw new IllegalArgumentException("练招等级只有一到五级：" + level);
        }
    }

    public static Kind kind(TechniqueDefinition definition) {
        // 带伤人打击的是攻击式；没有打击而有守的是守式；只有位移和身体曲线、做功、表现的是纯步法。
        boolean impulse = false;
        boolean guard = false;
        boolean other = false;
        for (TechniqueEffect effect : definition.getEffectsList()) {
            if (strikes(effect)) {
                return Kind.ATTACK;
            }
            switch (effect.getOperationCase()) {
                case IMPULSE -> impulse = true;
                case GUARD -> guard = true;
                case PRESENTATION, SOUND, TISSUE_MODIFIER, WORK -> { /* 不改变一式的主效果 */ }
                default -> other = true;
            }
        }
        if (guard) {
            return Kind.GUARD;
        }
        if (impulse && !other) {
            return Kind.STEP;
        }
        return Kind.NONE;
    }

    private static boolean strikes(TechniqueEffect effect) {
        // 只钉不打的一击不伤人，不算打击。
        if (effect.hasWeaponStrike()) {
            return !effect.getWeaponStrike().getPinTarget();
        }
        return effect.hasLimbStrike() || effect.hasLegStrike() || effect.hasBoundArmCut();
    }

    static boolean accepts(Kind kind, Fact fact) {
        // 打中或被守式接住只给攻击式，实际减伤只给守式，避开来击只给纯步法。
        return switch (fact) {
            case STRIKE_LANDED, STRIKE_CAUGHT -> kind == Kind.ATTACK;
            case GUARD_PREVENTED -> kind == Kind.GUARD;
            case STEP_EVADED -> kind == Kind.STEP;
        };
    }

    public static long experience(KnownTechnique known) {
        // 旧档没有经验字段：熟练度按满级门槛折算一次；零熟练度映为一级。
        if (known.hasExperience()) {
            return known.getExperience();
        }
        double proficiency = known.getProficiency().getValue();
        return Math.round(proficiency * THRESHOLDS.getLast());
    }

    static double proficiency(long experience) {
        // AI 选式继续读归一化熟练度：经验占满级门槛的比例，封顶为一。
        return Math.min(1, (double) experience / THRESHOLDS.getLast());
    }

    public static Optional<Standing> standing(TechniqueProgress progress, TechniqueDefinition definition) {
        // 不开放练级的式和没有学会记录的天生式没有读数。
        if (kind(definition) == Kind.NONE) {
            return Optional.empty();
        }
        TechniqueReference reference = TechniqueRegistry.reference(definition);
        return known(progress, reference).map(known -> standing(experience(known)));
    }

    static Standing standing(long experience) {
        // 满级没有下一档门槛和倍率。
        int level = level(experience);
        double multiplier = multiplier(level);
        if (level == MAX_LEVEL) {
            return new Standing(level, experience, OptionalLong.empty(), multiplier, OptionalDouble.empty());
        }
        long next = threshold(level + 1);
        double nextMultiplier = multiplier(level + 1);
        return new Standing(level, experience, OptionalLong.of(next), multiplier, OptionalDouble.of(nextMultiplier));
    }

    private static Optional<KnownTechnique> known(TechniqueProgress progress, TechniqueReference reference) {
        // 经验跟精确版本的学会记录走。
        return progress.getKnownList().stream()
                .filter(known -> known.getTechnique().equals(reference))
                .findFirst();
    }

    static Optional<CastPractice> lock(TechniqueDefinition definition, TechniqueProgress progress) {
        // 起手按此刻的等级锁定倍率；天生式没有学会记录，按一级。
        if (kind(definition) == Kind.NONE) {
            return Optional.empty();
        }
        long experience = known(progress, TechniqueRegistry.reference(definition))
                .map(TechniquePractice::experience)
                .orElse(0L);
        double power = multiplier(level(experience));
        return Optional.of(CastPractice.newBuilder().setPowerMultiplier(power).build());
    }

    static double power(ActiveCastOrBuilder active) {
        // 旧档和不开放练级的式按一级。
        if (!active.hasPractice()) {
            return MULTIPLIERS.getFirst();
        }
        return active.getPractice().getPowerMultiplier();
    }

    static Quantity scaled(Quantity multiplier, ActiveCast active) {
        // 等级倍率乘在目录的打击倍率上；增益倍率由宿主另乘，增益天花板不管这一乘。
        double power = power(active);
        if (power == MULTIPLIERS.getFirst()) {
            return multiplier;
        }
        double value = Math.min(TechniqueValues.MAX_PEAK, multiplier.getValue() * power);
        return multiplier.toBuilder().setValue(value).build();
    }

    static Guard scaledGuard(Guard guard, double power) {
        // 挡掉的份额乘倍率，封顶八成；目录原值已高于八成的守式保持原值，一级不改目录数。
        if (power == MULTIPLIERS.getFirst()) {
            return guard;
        }
        double share = 1 - guard.getDamageMultiplier().getValue();
        double cap = Math.max(share, GUARD_SHARE_CAP);
        double leveled = Math.min(cap, share * power);
        var remaining = guard.getDamageMultiplier().toBuilder().setValue(1 - leveled).build();
        return guard.toBuilder().setDamageMultiplier(remaining).build();
    }

    static double joules(List<ActivityEffort> efforts) {
        // 起手做功按功率乘时长计。
        double total = 0;
        for (ActivityEffort effort : efforts) {
            total += effort.getWatts() * effort.getSeconds();
        }
        return total;
    }

    static List<ActivityEffort> refunded(List<ActivityEffort> efforts, double refundJoules) {
        // 返还以当次所付为限，各笔做功按同一比例缩短时长；缩到零的一笔不再提交。
        double total = joules(efforts);
        double refund = Math.min(refundJoules, total);
        if (refund <= 0) {
            return efforts;
        }
        double factor = 1 - refund / total;
        var result = new ArrayList<ActivityEffort>();
        for (ActivityEffort effort : efforts) {
            double seconds = effort.getSeconds() * factor;
            if (seconds > 0) {
                result.add(effort.toBuilder().setSeconds(seconds).build());
            }
        }
        return List.copyOf(result);
    }

    /** 一条待裁定的事实：施放者的哪一次施放、对哪位对手、哪一种。 */
    public record Observation(UUID practitionerUuid, String castId, UUID opponentUuid, Fact fact) {
        public Observation {
            // 施放身份必须合法，对手不能是自己。
            TechniqueValues.castId(castId);
            Objects.requireNonNull(practitionerUuid);
            Objects.requireNonNull(opponentUuid);
            Objects.requireNonNull(fact);
            if (practitionerUuid.equals(opponentUuid)) {
                throw new IllegalArgumentException("练招对手不能是施放者自己");
            }
        }
    }

    static Optional<TechniqueProgress> observe(TechniqueProgress progress, Kind kind, Observation fact,
                                               long nowMillis) {
        // 施放中只记下对手，收势时入账；已收势的那一次（迟到的闪避）当场入账。
        if (!accepts(kind, fact.fact())) {
            return Optional.empty();
        }
        String opponent = fact.opponentUuid().toString();
        if (progress.hasActiveCast() && progress.getActiveCast().getRequest().getCastId().equals(fact.castId())) {
            return recordActive(progress, kind, opponent);
        }
        if (progress.hasLastCast() && progress.getLastCast().getCastId().equals(fact.castId())) {
            return recordEnded(progress, kind, opponent, nowMillis);
        }
        return Optional.empty();
    }

    private static Optional<TechniqueProgress> recordActive(TechniqueProgress progress, Kind kind, String opponent) {
        // 同一施放的同一对手只记一次；对手名单有上限。
        ActiveCast active = progress.getActiveCast();
        if (!active.hasPractice() || !admits(active.getPractice(), opponent)) {
            return Optional.empty();
        }
        CastPractice practice = active.getPractice().toBuilder().addOpponentUuids(opponent).build();
        var updated = progress.toBuilder().setActiveCast(active.toBuilder().setPractice(practice));
        if (kind == Kind.STEP && practice.getOpponentUuidsCount() == 1) {
            leaveRefund(updated, practice);
        }
        return Optional.of(updated.build());
    }

    private static Optional<TechniqueProgress> recordEnded(TechniqueProgress progress, Kind kind, String opponent,
                                                           long nowMillis) {
        // 收势后到的事实只剩纯步法会有：记下对手并当场入账。
        LastCast last = progress.getLastCast();
        if (!last.hasPractice() || !admits(last.getPractice(), opponent)) {
            return Optional.empty();
        }
        CastPractice noted = last.getPractice().toBuilder().addOpponentUuids(opponent).build();
        var updated = progress.toBuilder();
        CastPractice settled = settle(updated, noted, last.getTechnique(), nowMillis);
        updated.setLastCast(last.toBuilder().setPractice(settled));
        if (kind == Kind.STEP && noted.getOpponentUuidsCount() == 1) {
            leaveRefund(updated, noted);
        }
        return Optional.of(updated.build());
    }

    private static boolean admits(CastPractice practice, String opponent) {
        // 已入账、同一对手已记、名单已满都不再收。
        return !practice.getSettled() && !practice.getOpponentUuidsList().contains(opponent)
                && practice.getOpponentUuidsCount() < MAX_OPPONENTS;
    }

    private static void leaveRefund(TechniqueProgress.Builder progress, CastPractice practice) {
        // 返还量按该步起手做功、首测比例和起手锁定的倍率算；起手不做功的步没有可返的量。
        double refund = practice.getStepStartJoules() * STEP_REFUND_SHARE * practice.getPowerMultiplier();
        if (refund > 0) {
            progress.setStepRefundJoules(refund);
        }
    }

    static CastPractice settle(TechniqueProgress.Builder progress, CastPractice practice,
                               TechniqueReference technique, long nowMillis) {
        // 取第一位本场还有额度的对手入一次经验；额度都满时这次零入账，但仍延长这一场。
        if (practice.getSettled() || practice.getOpponentUuidsCount() == 0) {
            return practice;
        }
        var bouts = new ArrayList<PracticeBout>();
        for (PracticeBout bout : progress.getPracticeBoutsList()) {
            if (nowMillis - bout.getLastMillis() <= BOUT_GAP_MILLIS) {
                bouts.add(bout);
            }
        }
        String chosen = null;
        for (String opponent : practice.getOpponentUuidsList()) {
            int count = bout(bouts, technique.getId(), opponent).map(PracticeBout::getCount).orElse(0);
            if (count < BOUT_LIMIT) {
                chosen = opponent;
                break;
            }
        }
        if (chosen == null) {
            for (String opponent : practice.getOpponentUuidsList()) {
                extend(bouts, technique.getId(), opponent, nowMillis);
            }
        } else {
            extend(bouts, technique.getId(), chosen, nowMillis);
            grant(progress, technique);
        }
        bouts.sort(Comparator.comparingLong(PracticeBout::getLastMillis));
        while (bouts.size() > MAX_BOUTS) {
            bouts.removeFirst();
        }
        progress.clearPracticeBouts().addAllPracticeBouts(bouts);
        return practice.toBuilder().setSettled(true).build();
    }

    private static Optional<PracticeBout> bout(List<PracticeBout> bouts, String techniqueId, String opponent) {
        // 本场计次按式和对手区分。
        return bouts.stream()
                .filter(bout -> bout.getTechniqueId().equals(techniqueId) && bout.getOpponentUuid().equals(opponent))
                .findFirst();
    }

    private static void extend(List<PracticeBout> bouts, String techniqueId, String opponent, long nowMillis) {
        // 计次封顶在场上限；超额的有效使用只把这一场往后延。
        var previous = bout(bouts, techniqueId, opponent);
        previous.ifPresent(bouts::remove);
        int count = previous.map(PracticeBout::getCount).orElse(0);
        var updated = PracticeBout.newBuilder()
                .setTechniqueId(techniqueId)
                .setOpponentUuid(opponent)
                .setCount(Math.min(BOUT_LIMIT, count + 1))
                .setLastMillis(nowMillis)
                .build();
        bouts.add(updated);
    }

    private static void grant(TechniqueProgress.Builder progress, TechniqueReference technique) {
        // 经验写回精确版本的学会记录，同时刷新供 AI 读取的归一化熟练度；天生式没有记录则不记。
        for (int index = 0; index < progress.getKnownCount(); index++) {
            KnownTechnique known = progress.getKnown(index);
            if (known.getTechnique().equals(technique)) {
                long experience = Math.min(MAX_EXPERIENCE, experience(known) + EXPERIENCE_PER_USE);
                progress.setKnown(index, withExperience(known, experience));
                return;
            }
        }
    }

    static KnownTechnique withExperience(KnownTechnique known, long experience) {
        // 经验与熟练度总是一起写，二者不会分叉。
        var proficiency = known.getProficiency().toBuilder()
                .setValue(proficiency(experience))
                .setUnit(Unit.RATIO)
                .build();
        return known.toBuilder()
                .setExperience(experience)
                .setProficiency(proficiency)
                .build();
    }

    static void validate(TechniqueProgress progress) {
        // 存档里的练招字段：倍率、焦耳、名单与计次都要在界内。
        if (progress.hasActiveCast() && progress.getActiveCast().hasPractice()) {
            validateCast(progress.getActiveCast().getPractice());
        }
        if (progress.hasLastCast() && progress.getLastCast().hasPractice()) {
            validateCast(progress.getLastCast().getPractice());
        }
        if (progress.getPracticeBoutsCount() > MAX_BOUTS) {
            throw TechniqueErrors.invalid("practice_bouts", "本场计次条数超限");
        }
        for (PracticeBout bout : progress.getPracticeBoutsList()) {
            TechniqueValues.id(bout.getTechniqueId(), "practice_bouts.technique_id");
            validateUuid(bout.getOpponentUuid(), "practice_bouts.opponent_uuid");
            if (bout.getCount() < 1 || bout.getCount() > BOUT_LIMIT || bout.getLastMillis() < 0) {
                throw TechniqueErrors.invalid("practice_bouts", "本场计次或时刻越界");
            }
        }
        if (progress.hasStepRefundJoules()) {
            double refund = progress.getStepRefundJoules();
            if (!Double.isFinite(refund) || refund <= 0 || refund > TechniqueValues.MAX_QUANTITY) {
                throw TechniqueErrors.invalid("step_refund_joules", "步法返还须为界内正数");
            }
        }
        for (KnownTechnique known : progress.getKnownList()) {
            if (known.hasExperience() && (known.getExperience() < 0 || known.getExperience() > MAX_EXPERIENCE)) {
                throw TechniqueErrors.invalid("known.experience", "练招经验越界");
            }
        }
    }

    private static void validateCast(CastPractice practice) {
        // 一次施放的倍率在一到二之间，对手名单不重复且有上限。
        double power = practice.getPowerMultiplier();
        double joules = practice.getStepStartJoules();
        if (!Double.isFinite(power) || power < MULTIPLIERS.getFirst() || power > MAX_POWER
                || !Double.isFinite(joules) || joules < 0 || joules > TechniqueValues.MAX_QUANTITY
                || practice.getOpponentUuidsCount() > MAX_OPPONENTS) {
            throw TechniqueErrors.invalid("practice", "施放的练招倍率、做功或对手数越界");
        }
        var seen = new HashSet<String>();
        for (String opponent : practice.getOpponentUuidsList()) {
            validateUuid(opponent, "practice.opponent_uuids");
            if (!seen.add(opponent)) {
                throw TechniqueErrors.invalid("practice.opponent_uuids", "对手重复");
            }
        }
    }

    private static void validateUuid(String value, String path) {
        // 对手身份只接受规范 UUID 字符串，大小写或缺位的写法都拒绝。
        UUID parsed;
        try {
            parsed = UUID.fromString(value);
        } catch (IllegalArgumentException malformed) {
            throw TechniqueErrors.invalid(path, "对手身份不是 UUID");
        }
        if (!parsed.toString().equals(value)) {
            throw TechniqueErrors.invalid(path, "对手身份不是规范 UUID");
        }
    }
}
