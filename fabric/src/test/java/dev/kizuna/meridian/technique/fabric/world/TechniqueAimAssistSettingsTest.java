package dev.kizuna.meridian.technique.fabric.world;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/** 辅助瞄准的配置：缺键用默认值，0 是不放宽，越界和写错类型报错。 */
public class TechniqueAimAssistSettingsTest {
    private static final double EXACT = 1e-9;

    @Test
    public void missingKeysUseDefaults() {
        var settings = TechniqueAimAssistSettings.parse("input_buffer_millis = 400\n");
        assertEquals(TechniqueAimAssistSettings.DEFAULTS, settings);
    }

    @Test
    public void explicitValuesAreReadAsWritten() {
        var settings = TechniqueAimAssistSettings.parse(
                "aim_assist_extra_angle_degrees = 20\naim_assist_extra_distance_meters = 0.5\n");
        assertEquals(20, settings.extraAngleDegrees(), EXACT);
        assertEquals(0.5, settings.extraDistanceMeters(), EXACT);
        var none = TechniqueAimAssistSettings.parse(
                "aim_assist_extra_angle_degrees = 0\naim_assist_extra_distance_meters = 0\n");
        assertEquals(0, none.extraAngleDegrees(), EXACT);
    }

    @Test
    public void outOfRangeOrWrongTypeIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> TechniqueAimAssistSettings.parse("aim_assist_extra_angle_degrees = 120\n"));
        assertThrows(IllegalArgumentException.class,
                () -> TechniqueAimAssistSettings.parse("aim_assist_extra_distance_meters = -1\n"));
        assertThrows(IllegalArgumentException.class,
                () -> TechniqueAimAssistSettings.parse("aim_assist_extra_angle_degrees = \"wide\"\n"));
    }
}
