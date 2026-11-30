package dev.kizuna.meridian.technique.fabric.client;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** 镜头震动的脉冲按时间回落到零。只给本机玩家出的招，见 FightVfxTest。 */
public final class TechniqueImpactFeelTest {
    private static final long TOTAL = 200;
    private static final long HALF = 100;
    private static final float QUARTER = 0.25f;
    private static final float DELTA = 0.0001f;

    @Test
    public void pulseDecaysToZeroAtItsEnd() {
        assertEquals(1, TechniqueImpactFeel.envelope(TOTAL, 0), DELTA);
        assertEquals(QUARTER, TechniqueImpactFeel.envelope(TOTAL, HALF), DELTA);
        assertEquals(0, TechniqueImpactFeel.envelope(TOTAL, TOTAL), DELTA);
        assertEquals(0, TechniqueImpactFeel.envelope(0, 0), DELTA);
    }
}
