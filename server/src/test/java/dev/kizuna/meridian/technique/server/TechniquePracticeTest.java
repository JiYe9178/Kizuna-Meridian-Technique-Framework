package dev.kizuna.meridian.technique.server;

import dev.kizuna.meridian.protocol.pb.ActivityMessages.ActivityEffort;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.*;
import dev.kizuna.meridian.technique.server.TechniquePractice.Fact;
import dev.kizuna.meridian.technique.server.TechniquePractice.Kind;
import dev.kizuna.meridian.technique.server.TechniquePractice.Observation;
import dev.kizuna.meridian.technique.server.TechniqueService.StrikeOutcome;
import dev.kizuna.meridian.technique.server.TechniqueService.StrikeReport;
import org.junit.Test;

import java.util.List;
import java.util.UUID;

import static dev.kizuna.meridian.technique.server.CombatTechniqueFixtures.CAST_END;
import static dev.kizuna.meridian.technique.server.CombatTechniqueFixtures.STRIKE_MULTIPLIER;
import static dev.kizuna.meridian.technique.server.CombatTechniqueFixtures.combatHost;
import static dev.kizuna.meridian.technique.server.CombatTechniqueFixtures.combatRegistry;
import static dev.kizuna.meridian.technique.server.CombatTechniqueFixtures.first;
import static dev.kizuna.meridian.technique.server.Fixtures.Shape;
import static dev.kizuna.meridian.technique.server.Fixtures.WARMUP;
import static dev.kizuna.meridian.technique.server.Fixtures.body;
import static dev.kizuna.meridian.technique.server.Fixtures.progress;
import static dev.kizuna.meridian.technique.server.Fixtures.quantity;
import static dev.kizuna.meridian.technique.server.Fixtures.request;
import static dev.kizuna.meridian.technique.server.Fixtures.withProgress;
import static dev.kizuna.meridian.technique.server.HeldTechniqueFixtures.ENTITY;
import static dev.kizuna.meridian.technique.server.HeldTechniqueFixtures.service;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class TechniquePracticeTest {
    private static final double EPSILON = 1e-9;
    private static final long FULL = 4_200;
    private static final int PROFILE_LEVEL = 3;
    private static final long PROFILE_EXPERIENCE = 900;
    private static final long HALF_PROFICIENCY_EXPERIENCE = 2_100;
    private static final double HALF = 0.5;
    private static final double MASTER_POWER = 1.22;
    private static final double GUARD_REMAINING = 0.7;
    private static final double LEVELED_REMAINING = 1 - 0.3 * MASTER_POWER;
    private static final double WIDE_REMAINING = 0.3;
    private static final double CAPPED_REMAINING = 0.2;
    private static final double SOLID_REMAINING = 0.1;
    private static final int LEG_MUSCLES = 6;
    private static final double LEG_WATTS = 100.0 / LEG_MUSCLES;
    private static final double STEP_SECONDS = 0.2;
    private static final double STEP_JOULES = 20;
    private static final long LATER = 1_000;
    private static final long BEYOND_BOUT = TechniquePractice.BOUT_GAP_MILLIS + 1;
    private static final int SIXTH = 6;
    private static final String CAST = "cast-1";
    private static final UUID OPPONENT = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID SECOND_OPPONENT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID PRACTITIONER = UUID.fromString("00000000-0000-0000-0000-00000000000c");

    @Test
    public void levelTableHasFiveTiersSharedByEveryone() {
        // 累计门槛与倍率照规划：0/300/900/2100/4200，×1.00/1.05/1.10/1.16/1.22。
        long[] thresholds = {0, 300, 900, 2_100, 4_200};
        double[] multipliers = {1.00, 1.05, 1.10, 1.16, 1.22};
        for (int level = 1; level <= TechniquePractice.MAX_LEVEL; level++) {
            assertEquals(thresholds[level - 1], TechniquePractice.threshold(level));
            assertEquals(multipliers[level - 1], TechniquePractice.multiplier(level), EPSILON);
            assertEquals(level, TechniquePractice.level(thresholds[level - 1]));
        }
        assertEquals(1, TechniquePractice.level(thresholds[1] - 1));
        assertEquals(TechniquePractice.MAX_LEVEL, TechniquePractice.level(Long.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> TechniquePractice.multiplier(0));
        assertThrows(IllegalArgumentException.class, () -> TechniquePractice.threshold(SIXTH));
    }

    @Test
    public void oldSaveMapsZeroToFirstLevelAndScalesNonZeroOnce() {
        // 旧档没有经验字段：零熟练度为一级，非零按满级门槛的比例折算；有经验字段时以它为准。
        assertEquals(0, TechniquePractice.experience(known(0)));
        assertEquals(HALF_PROFICIENCY_EXPERIENCE, TechniquePractice.experience(known(HALF)));
        assertEquals(4, TechniquePractice.level(TechniquePractice.experience(known(HALF))));
        assertEquals(FULL, TechniquePractice.experience(known(1)));
        KnownTechnique migrated = TechniquePractice.withExperience(known(HALF), HALF_PROFICIENCY_EXPERIENCE + 100);
        assertEquals(HALF_PROFICIENCY_EXPERIENCE + 100, TechniquePractice.experience(migrated));
        assertEquals((HALF_PROFICIENCY_EXPERIENCE + 100) / (double) FULL, migrated.getProficiency().getValue(),
                EPSILON);
        assertEquals(1, TechniquePractice.withExperience(known(0), FULL * 2).getProficiency().getValue(), EPSILON);
    }

    @Test
    public void onlyStrikesGuardsAndPureStepsCanLevel() {
        // 带伤人打击的是攻击式；有守无打击是守式；只有位移和表现、曲线、做功的是纯步法；其余不开放。
        TechniqueDefinition base = Fixtures.definition().toBuilder().clearEffects().build();
        TechniqueEffect strike = TechniqueEffect.newBuilder()
                .setAtMillis(WARMUP)
                .setWeaponStrike(CombatTechniqueFixtures.strike(CombatTechniqueFixtures.Hit.LAST))
                .build();
        TechniqueEffect pin = TechniqueEffect.newBuilder()
                .setAtMillis(0)
                .setWeaponStrike(CombatTechniqueFixtures.strike(CombatTechniqueFixtures.Hit.INTERMEDIATE).toBuilder()
                        .setPinTarget(true /* pinTarget */))
                .build();
        TechniqueEffect impulse = TechniqueEffect.newBuilder()
                .setAtMillis(0)
                .setImpulse(Impulse.getDefaultInstance())
                .build();
        TechniqueEffect benefit = TechniqueEffect.newBuilder()
                .setAtMillis(0)
                .setStatusBenefit(StatusBenefit.getDefaultInstance())
                .build();
        TechniqueDefinition steppingStrike = base.toBuilder().addEffects(impulse).addEffects(strike).build();
        assertEquals(Kind.ATTACK, TechniquePractice.kind(steppingStrike));
        assertEquals(Kind.NONE, TechniquePractice.kind(base.toBuilder().addEffects(pin).build()));
        assertEquals(Kind.GUARD, TechniquePractice.kind(GuardTechniqueFixtures.guard()));
        assertEquals(Kind.STEP, TechniquePractice.kind(base.toBuilder().addEffects(impulse).build()));
        TechniqueDefinition steppingBenefit = base.toBuilder().addEffects(impulse).addEffects(benefit).build();
        assertEquals(Kind.NONE, TechniquePractice.kind(steppingBenefit));
        assertEquals(Kind.NONE, TechniquePractice.kind(base));
    }

    @Test
    public void guardShareScalesWithLevelAndStopsAtEightyPercent() {
        // 挡掉三成的守式五级挡掉 36.6%；放大后过八成的封在八成；原值已过八成的不动；一级不改目录数。
        Guard guard = guard(GUARD_REMAINING);
        assertSame(guard, TechniquePractice.scaledGuard(guard, 1));
        assertEquals(LEVELED_REMAINING, remaining(TechniquePractice.scaledGuard(guard, MASTER_POWER)), EPSILON);
        assertEquals(CAPPED_REMAINING, remaining(TechniquePractice.scaledGuard(guard(WIDE_REMAINING), MASTER_POWER)),
                EPSILON);
        assertEquals(SOLID_REMAINING, remaining(TechniquePractice.scaledGuard(guard(SOLID_REMAINING), MASTER_POWER)),
                EPSILON);
    }

    @Test
    public void stepRefundShortensNextStartWithinWhatItPays() {
        // 返还按同一比例缩短各笔做功的时长；比当次所付还多时整笔免掉。
        List<ActivityEffort> efforts = legEfforts();
        assertEquals(STEP_JOULES, TechniquePractice.joules(efforts), EPSILON);
        double refund = STEP_JOULES * TechniquePractice.STEP_REFUND_SHARE * MASTER_POWER;
        List<ActivityEffort> refunded = TechniquePractice.refunded(efforts, refund);
        assertEquals(STEP_JOULES - refund, TechniquePractice.joules(refunded), EPSILON);
        assertEquals(LEG_MUSCLES, refunded.size());
        assertTrue(TechniquePractice.refunded(efforts, STEP_JOULES * 2).isEmpty());
    }

    @Test
    public void boutAdmitsFiveUsesPerOpponentThenRestartsAfterTheGap() {
        // 同一式同一对手一场五次；第六次零经验但延长这一场；隔够一场的间隔后重新计；有额度的第二位对手照计。
        var progress = progress(Fixtures.definition()).toBuilder();
        TechniqueReference technique = progress.getKnown(0).getTechnique();
        CastPractice practice = practice(OPPONENT);
        for (int use = 1; use <= SIXTH; use++) {
            TechniquePractice.settle(progress, practice, technique, use * LATER);
        }
        assertEquals(TechniquePractice.BOUT_LIMIT * TechniquePractice.EXPERIENCE_PER_USE, experience(progress));
        TechniquePractice.settle(progress, practice(OPPONENT, SECOND_OPPONENT), technique, SIXTH * LATER + 1);
        assertEquals(SIXTH * TechniquePractice.EXPERIENCE_PER_USE, experience(progress));
        TechniquePractice.settle(progress, practice, technique, SIXTH * LATER + 1 + BEYOND_BOUT);
        assertEquals((SIXTH + 1) * TechniquePractice.EXPERIENCE_PER_USE, experience(progress));
        CastPractice settled = TechniquePractice.settle(progress, practice, technique, SIXTH * LATER + 2 + BEYOND_BOUT);
        assertTrue(settled.getSettled());
        assertSame(settled, TechniquePractice.settle(progress, settled, technique, SIXTH * LATER + 3 + BEYOND_BOUT));
    }

    @Test
    public void factsOnlyCountForTheirOwnKindAndOncePerOpponent() {
        // 守式事实不给攻击式；同一对手重复报不再改；对手不能是自己。
        TechniqueProgress progress = activeProgress(CastPractice.newBuilder().setPowerMultiplier(1).build());
        var guarded = new Observation(PRACTITIONER, CAST, OPPONENT, Fact.GUARD_PREVENTED);
        assertTrue(TechniquePractice.observe(progress, Kind.ATTACK, guarded, 0).isEmpty());
        var landed = new Observation(PRACTITIONER, CAST, OPPONENT, Fact.STRIKE_LANDED);
        TechniqueProgress noted = TechniquePractice.observe(progress, Kind.ATTACK, landed, 0).orElseThrow();
        assertEquals(List.of(OPPONENT.toString()), noted.getActiveCast().getPractice().getOpponentUuidsList());
        assertTrue(TechniquePractice.observe(noted, Kind.ATTACK, landed, 0).isEmpty());
        assertFalse(noted.hasStepRefundJoules());
        assertThrows(IllegalArgumentException.class,
                () -> new Observation(PRACTITIONER, CAST, PRACTITIONER, Fact.STRIKE_LANDED));
    }

    @Test
    public void lateDodgeSettlesTheEndedStepAndLeavesRefundForTheNextOne() {
        // 收势后到的闪避当场入账一次，并按起手做功、首测比例和锁定倍率留下返还。
        CastPractice locked = CastPractice.newBuilder()
                .setPowerMultiplier(MASTER_POWER)
                .setStepStartJoules(STEP_JOULES)
                .build();
        TechniqueProgress base = progress(Fixtures.definition());
        LastCast last = LastCast.newBuilder()
                .setTechnique(base.getKnown(0).getTechnique())
                .setCastId(CAST)
                .setEnding(CastPhase.FINISHED)
                .setPractice(locked)
                .build();
        TechniqueProgress ended = base.toBuilder().setLastCast(last).build();
        var evaded = new Observation(PRACTITIONER, CAST, OPPONENT, Fact.STEP_EVADED);
        TechniqueProgress settled = TechniquePractice.observe(ended, Kind.STEP, evaded, LATER).orElseThrow();
        assertTrue(settled.getLastCast().getPractice().getSettled());
        assertEquals(TechniquePractice.EXPERIENCE_PER_USE, settled.getKnown(0).getExperience());
        double refund = STEP_JOULES * TechniquePractice.STEP_REFUND_SHARE * MASTER_POWER;
        assertEquals(refund, settled.getStepRefundJoules(), EPSILON);
        TechniqueState.validate(settled);
        var second = new Observation(PRACTITIONER, CAST, SECOND_OPPONENT, Fact.STEP_EVADED);
        assertTrue(TechniquePractice.observe(settled, Kind.STEP, second, LATER).isEmpty());
    }

    @Test
    public void masterStrikeCarriesLockedMultiplierAndHitIsBookedAtEnd() {
        // 五级起手的打击意图倍率乘 1.22；打中报回后收势入一次经验，挥空的一级起手不入账。
        MemoryHost master = practicedHost(FULL);
        TechniqueService service = service(master, combatRegistry());
        assertEquals(CastPhase.WARMUP, service.cast(ENTITY, request(master.current(), "master")).getPhase());
        master.nowMillis = WARMUP;
        service.tick();
        EffectIntent strike = master.effects.stream().filter(EffectIntent::hasWeaponStrike).findFirst().orElseThrow();
        assertEquals(STRIKE_MULTIPLIER * MASTER_POWER, strike.getWeaponStrike().getStrike().getMultiplier().getValue(),
                EPSILON);
        service.reportStrike(new StrikeReport("master", strike.getTechnique(), ENTITY, OPPONENT, StrikeOutcome.HIT));
        service.tick();
        master.nowMillis = CAST_END;
        service.tick();
        var known = TechniqueState.read(master.current()).getKnown(0);
        assertEquals(FULL + TechniquePractice.EXPERIENCE_PER_USE, known.getExperience());

        MemoryHost novice = practicedHost(0);
        TechniqueService noviceService = service(novice, combatRegistry());
        noviceService.cast(ENTITY, request(novice.current(), "novice"));
        novice.nowMillis = WARMUP;
        noviceService.tick();
        EffectIntent plain = novice.effects.stream().filter(EffectIntent::hasWeaponStrike).findFirst().orElseThrow();
        assertEquals(STRIKE_MULTIPLIER, plain.getWeaponStrike().getStrike().getMultiplier().getValue(), 0);
        novice.nowMillis = CAST_END;
        noviceService.tick();
        assertEquals(0, TechniqueState.read(novice.current()).getKnown(0).getExperience());
    }

    @Test
    public void profileLevelsOnlyRaiseWhileTestsSetExactly() {
        // 档案起点只往上补、没学的式跳过、没有要补的不写身体；测试与调试的定级可升可降。
        String id = first().getId();
        MemoryHost novice = practicedHost(0);
        TechniqueService service = service(novice, combatRegistry());
        service.raisePractice(ENTITY, List.of(id, "sample:unknown"), PROFILE_LEVEL);
        assertEquals(PROFILE_EXPERIENCE, TechniqueState.read(novice.current()).getKnown(0).getExperience());
        long revision = novice.current().revision();
        service.raisePractice(ENTITY, List.of(id), PROFILE_LEVEL);
        assertEquals(revision, novice.current().revision());

        MemoryHost master = practicedHost(FULL);
        TechniqueService masterService = service(master, combatRegistry());
        masterService.raisePractice(ENTITY, List.of(id), PROFILE_LEVEL);
        assertEquals(FULL, TechniqueState.read(master.current()).getKnown(0).getExperience());
        masterService.setPractice(ENTITY, id, 1);
        assertEquals(0, TechniqueState.read(master.current()).getKnown(0).getExperience());
        assertThrows(IllegalArgumentException.class,
                () -> masterService.setPractice(ENTITY, "sample:unknown", 1));

        TechniqueDefinition buff = Fixtures.definition();
        assertEquals(Kind.NONE, TechniquePractice.kind(buff));
        MemoryHost buffed = new MemoryHost(withProgress(body(Shape.TENDRIL), progress(buff)));
        service(buffed, Fixtures.registry(buff)).raisePractice(ENTITY, List.of(buff.getId()), PROFILE_LEVEL);
        assertFalse(TechniqueState.read(buffed.current()).getKnown(0).hasExperience());
    }

    private static MemoryHost practicedHost(long experience) {
        // 持斧的样例身体，第一式的学会记录带着给定经验。
        TechniqueProgress base = progress(first());
        KnownTechnique known = TechniquePractice.withExperience(base.getKnown(0), experience);
        TechniqueProgress practiced = base.toBuilder().setKnown(0, known).build();
        MemoryHost host = new MemoryHost(withProgress(body(Shape.TENDRIL), practiced));
        host.heldItems = combatHost().heldItems;
        return host;
    }

    private static TechniqueProgress activeProgress(CastPractice practice) {
        // 只为事实裁定准备一条进行中的施放记录。
        var request = CastRequest.newBuilder().setCastId(CAST).build();
        var active = ActiveCast.newBuilder().setRequest(request).setPractice(practice).build();
        return TechniqueState.empty().toBuilder().setActiveCast(active).build();
    }

    private static CastPractice practice(UUID... opponents) {
        var practice = CastPractice.newBuilder().setPowerMultiplier(1);
        for (UUID opponent : opponents) {
            practice.addOpponentUuids(opponent.toString());
        }
        return practice.build();
    }

    private static long experience(TechniqueProgress.Builder progress) {
        return TechniquePractice.experience(progress.getKnown(0));
    }

    private static KnownTechnique known(double proficiency) {
        // 旧档的学会记录只有熟练度。
        return KnownTechnique.newBuilder()
                .setTechnique(TechniqueRegistry.reference(Fixtures.definition()))
                .setProficiency(quantity(proficiency, Unit.RATIO))
                .setSource("sample:trusted")
                .setLearnedMillis(0)
                .build();
    }

    private static Guard guard(double remaining) {
        return GuardTechniqueFixtures.guard().getEffectsList().stream()
                .filter(TechniqueEffect::hasGuard)
                .findFirst()
                .orElseThrow()
                .getGuard()
                .toBuilder()
                .setDamageMultiplier(quantity(remaining, Unit.RATIO))
                .build();
    }

    private static double remaining(Guard guard) {
        return guard.getDamageMultiplier().getValue();
    }

    private static List<ActivityEffort> legEfforts() {
        // 错步避锋的形状：六块腿肌各付 100/6 W、0.2 s，共 20 J。
        var efforts = new java.util.ArrayList<ActivityEffort>();
        for (int muscle = 0; muscle < LEG_MUSCLES; muscle++) {
            efforts.add(ActivityEffort.newBuilder()
                    .setTissueId("leg_" + muscle)
                    .setWatts(LEG_WATTS)
                    .setSeconds(STEP_SECONDS)
                    .build());
        }
        return efforts;
    }
}
