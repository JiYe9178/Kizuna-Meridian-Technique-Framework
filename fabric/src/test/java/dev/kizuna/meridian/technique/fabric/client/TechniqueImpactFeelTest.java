package dev.kizuna.meridian.technique.fabric.client;

import dev.kizuna.meridian.technique.fabric.client.TechniqueImpactFeel.Impact;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.HitTier;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** 镜头震动的分量：当事人全额，旁观按距离衰减；脉冲按时间回落到零。 */
public final class TechniqueImpactFeelTest {
    private static final double NEAR = 1;
    private static final double MIDDLE = 7;
    private static final double FAR = 12;
    private static final long TOTAL = 200;
    private static final long HALF = 100;
    private static final float QUARTER = 0.25f;
    private static final float DELTA = 0.0001f;

    @Test
    public void involvedPlayersGetFullWeightRegardlessOfDistance() {
        assertEquals(1, TechniqueImpactFeel.weight(new Impact(HitTier.HEAVY, true, false, FAR)), DELTA);
        assertEquals(1, TechniqueImpactFeel.weight(new Impact(HitTier.HEAVY, false, true, FAR)), DELTA);
    }

    @Test
    public void bystandersFadeWithDistance() {
        // 近处旁观只有当事人的一半，越远越弱，到十二格没有。
        float near = TechniqueImpactFeel.weight(new Impact(HitTier.HEAVY, false, false, NEAR));
        float middle = TechniqueImpactFeel.weight(new Impact(HitTier.HEAVY, false, false, MIDDLE));
        float far = TechniqueImpactFeel.weight(new Impact(HitTier.HEAVY, false, false, FAR));
        assertEquals(QUARTER * 2, near, DELTA);
        assertTrue(middle > 0 && middle < near);
        assertEquals(0, far, DELTA);
    }

    @Test
    public void pulseDecaysToZeroAtItsEnd() {
        assertEquals(1, TechniqueImpactFeel.envelope(TOTAL, 0), DELTA);
        assertEquals(QUARTER, TechniqueImpactFeel.envelope(TOTAL, HALF), DELTA);
        assertEquals(0, TechniqueImpactFeel.envelope(TOTAL, TOTAL), DELTA);
        assertEquals(0, TechniqueImpactFeel.envelope(0, 0), DELTA);
    }
}
