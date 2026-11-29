package dev.kizuna.meridian.technique.server;

import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.*;
import org.junit.Test;

import static dev.kizuna.meridian.technique.server.Fixtures.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/** 选式距离和判定一致：持兵器打人的式，最远距离加上手上兵器的长度；空手的式和空手的宿主不变。 */
public class TechniqueSelectorReachTest {
    private static final double HINT_DISTANCE = 3;
    private static final double SWORD = 1.0;
    private static final double EXACT = 1e-9;

    @Test
    public void weaponFormsReachFurtherByTheHeldWeaponLength() {
        AiHints hints = AiHints.newBuilder().setMaximumDistance(quantity(HINT_DISTANCE, Unit.METER)).build();
        TechniqueDefinition armed = definition().toBuilder()
                .setAiHints(hints)
                .addEffects(TechniqueEffect.newBuilder().setAtMillis(0)
                        .setWeaponStrike(WeaponStrike.getDefaultInstance()))
                .build();
        TechniqueDefinition bare = definition().toBuilder().setAiHints(hints).build();
        var holding = new TechniqueSelector.Situation(0, 1, 1, 0, TechniqueSelector.TargetState.ENGAGED, 0, SWORD);
        var emptyHanded = new TechniqueSelector.Situation(0, 1, 1, 0, TechniqueSelector.TargetState.ENGAGED);
        assertEquals(HINT_DISTANCE + SWORD, TechniqueSelector.maximumDistance(holding, armed, hints), EXACT);
        assertEquals(HINT_DISTANCE, TechniqueSelector.maximumDistance(holding, bare, hints), EXACT);
        assertEquals(HINT_DISTANCE, TechniqueSelector.maximumDistance(emptyHanded, armed, hints), EXACT);
    }

    @Test
    public void negativeWeaponLengthIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new TechniqueSelector.Situation(0, 1, 1, 0,
                TechniqueSelector.TargetState.ENGAGED, 0, -SWORD));
    }
}
