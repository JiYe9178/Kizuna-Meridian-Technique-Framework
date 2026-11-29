package dev.kizuna.meridian.technique.fabric.world;

import org.junit.After;
import org.junit.Test;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

/** 客户端发来的辅助瞄准偏好只改发包那个人自己的，和 /meridian technique aim_assist 同一份。 */
public final class TechniqueAimAssistNetworkingTest {
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-00000000a1a1");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-00000000b2b2");

    @After
    public void forget() {
        TechniqueAimAssist.forget(PLAYER);
        TechniqueAimAssist.forget(OTHER);
    }

    @Test
    public void offThenOnFollowsTheClient() {
        assertEquals(TechniqueAimAssist.Preference.ON, TechniqueAimAssist.preference(PLAYER));
        TechniqueAimAssistNetworking.apply(PLAYER, new TechniqueAimAssistNetworking.Preference(false));
        assertEquals(TechniqueAimAssist.Preference.OFF, TechniqueAimAssist.preference(PLAYER));
        assertEquals(TechniqueAimAssist.Preference.ON, TechniqueAimAssist.preference(OTHER));
        TechniqueAimAssistNetworking.apply(PLAYER, new TechniqueAimAssistNetworking.Preference(true));
        assertEquals(TechniqueAimAssist.Preference.ON, TechniqueAimAssist.preference(PLAYER));
    }
}
