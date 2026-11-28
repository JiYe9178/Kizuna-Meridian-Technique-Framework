package dev.kizuna.meridian.technique.fabric.client;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/** 打击反馈配置：缺的键用默认值，写错了报错。 */
public final class TechniqueFeelSettingsTest {
    private static final TechniqueFeelSettings ALL_ON = new TechniqueFeelSettings(true, true, true, true, true, true);

    @Test
    public void missingKeysDefaultToOn() {
        assertEquals(ALL_ON, TechniqueFeelSettings.parse(""));
    }

    @Test
    public void bloodCanBeTurnedOffAlone() {
        // 只关血：粒子还出，换成不带血的。
        assertEquals(new TechniqueFeelSettings(true, false, true, true, true, true),
                TechniqueFeelSettings.parse("blood = false\n"));
        assertEquals(new TechniqueFeelSettings(false, true, true, true, true, true),
                TechniqueFeelSettings.parse("hit_particles = false\n"));
    }

    @Test
    public void cameraEffectsTurnOffOneByOne() {
        // 震动、视角冲击、慢动作、闪光各有一个开关，互不牵连。
        assertEquals(new TechniqueFeelSettings(true, true, false, true, true, true),
                TechniqueFeelSettings.parse("camera_shake = false\n"));
        assertEquals(new TechniqueFeelSettings(true, true, true, false, true, true),
                TechniqueFeelSettings.parse("view_punch = false\n"));
        assertEquals(new TechniqueFeelSettings(true, true, true, true, false, true),
                TechniqueFeelSettings.parse("slow_motion = false\n"));
        assertEquals(new TechniqueFeelSettings(true, true, true, true, true, false),
                TechniqueFeelSettings.parse("flash = false\n"));
    }

    @Test
    public void allVisualEffectsCanBeTurnedOffTogether() {
        // 设置全关时，客户端四类表现门禁同时关闭，不影响粒子与血液选项。
        String text = "camera_shake = false\nview_punch = false\n"
                + "slow_motion = false\nflash = false\n";
        assertEquals(new TechniqueFeelSettings(true, true, false, false, false, false),
                TechniqueFeelSettings.parse(text));
    }

    @Test
    public void wrongTypeOrBrokenFileIsRejected() {
        // 写成字符串或者语法坏了都不悄悄当默认值。
        assertThrows(RuntimeException.class, () -> TechniqueFeelSettings.parse("blood = \"no\"\n"));
        assertThrows(IllegalArgumentException.class, () -> TechniqueFeelSettings.parse("blood = \n"));
    }
}
