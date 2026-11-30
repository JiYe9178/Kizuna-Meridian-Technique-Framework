package dev.kizuna.meridian.technique.fabric.world;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** 格斗特效总开关：只有出招的就是看的人自己时才放；NPC、怪、别的玩家出招都不放。 */
public final class FightVfxTest {
    private static final int LOCAL_PLAYER = 41;
    private static final int OTHER_PLAYER = 42;
    private static final int NPC = 77;

    @Test
    public void ownStrikeShowsEffects() {
        assertTrue(FightVfx.shows(LOCAL_PLAYER, LOCAL_PLAYER));
    }

    @Test
    public void npcStrikeShowsNothingToAnyone() {
        // NPC 打谁都一样：打本机玩家、打别的 NPC，本机都不放。
        assertFalse(FightVfx.shows(NPC, LOCAL_PLAYER));
        assertFalse(FightVfx.shows(NPC, OTHER_PLAYER));
    }

    @Test
    public void otherPlayersStrikeShowsNothingLocally() {
        // 联机时别人出招，本机不放；他自己那边照放。
        assertFalse(FightVfx.shows(OTHER_PLAYER, LOCAL_PLAYER));
        assertTrue(FightVfx.shows(OTHER_PLAYER, OTHER_PLAYER));
    }

    @Test
    public void missingAttackerOrViewerShowsNothing() {
        assertFalse(FightVfx.shows(null, null));
    }
}
