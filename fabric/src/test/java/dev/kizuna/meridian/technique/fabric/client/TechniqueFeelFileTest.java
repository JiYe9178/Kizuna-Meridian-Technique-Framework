package dev.kizuna.meridian.technique.fabric.client;

import org.junit.Test;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** 手感配置只改给定的键：服务端读的几项、注释和别的键保存后原样留着。 */
public final class TechniqueFeelFileTest {
    private static final String CUSTOMIZED = """
            # 自己写的注释
            hit_particles = true
            blood = true
            camera_shake = true
            view_punch = true
            slow_motion = true
            flash = true
            input_buffer_millis = 250
            aim_assist_extra_angle_degrees = 20
            aim_assist_extra_distance_meters = 1.25
            aim_assist = false
            """;

    @Test
    public void savingFeelSettingsKeepsServerKeysAndComments() {
        // 设置页保存只动六个开关：输入缓冲、辅助瞄准放宽数值、辅助瞄准偏好和注释都不变。
        var settings = new TechniqueFeelSettings(true, true, false, true, true, false);
        String merged = TechniqueFeelFile.merge(CUSTOMIZED, TechniqueFeelSettings.values(settings));
        assertEquals(settings, TechniqueFeelSettings.parse(merged));
        assertTrue(merged.contains("# 自己写的注释\n"));
        assertTrue(merged.contains("input_buffer_millis = 250\n"));
        assertTrue(merged.contains("aim_assist_extra_angle_degrees = 20\n"));
        assertTrue(merged.contains("aim_assist_extra_distance_meters = 1.25\n"));
        assertFalse(TechniqueAimAssistClient.parse(merged));
    }

    @Test
    public void aimAssistKeyDoesNotTouchItsLongerNamedNeighbours() {
        // aim_assist 和 aim_assist_extra_* 前缀相同，只替换完全同名的那一行。
        String merged = TechniqueFeelFile.merge(CUSTOMIZED, Map.of("aim_assist", "true"));
        assertTrue(TechniqueAimAssistClient.parse(merged));
        assertTrue(merged.contains("aim_assist_extra_angle_degrees = 20\n"));
        assertTrue(merged.contains("aim_assist_extra_distance_meters = 1.25\n"));
        assertEquals(CUSTOMIZED.replace("aim_assist = false", "aim_assist = true"), merged);
    }

    @Test
    public void missingKeysAreAppendedInOrder() {
        // 老文件里没有的键接在末尾；末尾缺换行先补上。
        String merged = TechniqueFeelFile.merge("input_buffer_millis = 300", Map.of("aim_assist", "false"));
        assertEquals("input_buffer_millis = 300\naim_assist = false\n", merged);
        String fresh = TechniqueFeelFile.merge("", TechniqueFeelSettings.values(
                new TechniqueFeelSettings(true, false, true, true, true, true)));
        assertEquals("hit_particles = true\nblood = false\ncamera_shake = true\nview_punch = true\n"
                + "slow_motion = true\nflash = true\n", fresh);
    }

    @Test
    public void aimAssistPreferenceDefaultsOnAndRejectsWrongType() {
        // 没写按开着算，默认文件里写的也是开；写成字符串不悄悄当默认。
        assertTrue(TechniqueAimAssistClient.parse(""));
        assertTrue(TechniqueAimAssistClient.parse(TechniqueFeelSettings.DEFAULTS));
        assertFalse(TechniqueAimAssistClient.parse("aim_assist = false\n"));
        assertThrows(RuntimeException.class, () -> TechniqueAimAssistClient.parse("aim_assist = \"off\"\n"));
    }
}
