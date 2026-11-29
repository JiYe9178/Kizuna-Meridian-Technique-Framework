package dev.kizuna.meridian.technique.fabric.world;

import java.util.List;
import java.util.Map;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/** 兵器长度表：标签与物品 ID 的取值、多文件合并，以及写错时整体拒绝。 */
public class WeaponLengthTableTest {
    private static final double EXACT = 1e-9;
    private static final String SWORDS = """
            {"entries": [{"item": "#minecraft:swords", "length": 1.0},
                         {"item": "#meridian:long_blades", "length": 1.4},
                         {"item": "minecraft:trident", "length": 1.6}]}
            """;

    @Test
    public void tagEntryGivesTheLengthToEveryTaggedItem() {
        var table = WeaponLengthTable.parse(Map.of("a.json", SWORDS));
        assertEquals(1.0, table.lengthOf("minecraft:iron_sword", List.of("minecraft:swords")), EXACT);
    }

    @Test
    public void itemEntryWinsOverItsTags() {
        var table = WeaponLengthTable.parse(Map.of("a.json", SWORDS));
        assertEquals(1.6, table.lengthOf("minecraft:trident", List.of("minecraft:swords")), EXACT);
    }

    @Test
    public void longestMatchingTagWins() {
        var table = WeaponLengthTable.parse(Map.of("a.json", SWORDS));
        assertEquals(1.4, table.lengthOf("meridian:jian", List.of("minecraft:swords", "meridian:long_blades")), EXACT);
    }

    @Test
    public void unlistedItemsAndEmptyHandsHaveNoLength() {
        var table = WeaponLengthTable.parse(Map.of("a.json", SWORDS));
        assertEquals(0, table.lengthOf("minecraft:air", List.of()), EXACT);
        assertEquals(0, table.lengthOf("minecraft:stick", List.of("minecraft:sticks")), EXACT);
        assertEquals(0, WeaponLengthTable.EMPTY.lengthOf("minecraft:iron_sword", List.of("minecraft:swords")), EXACT);
    }

    @Test
    public void sameKeyInTwoFilesTakesTheLongerRegardlessOfOrder() {
        String shorter = "{\"entries\": [{\"item\": \"#minecraft:swords\", \"length\": 0.8}]}";
        var table = WeaponLengthTable.parse(Map.of("a.json", SWORDS, "b.json", shorter));
        assertEquals(1.0, table.lengthOf("minecraft:iron_sword", List.of("minecraft:swords")), EXACT);
    }

    @Test
    public void outOfRangeLengthOrBrokenFileRejectsTheWholeTable() {
        String tooLong = "{\"entries\": [{\"item\": \"#minecraft:swords\", \"length\": 5}]}";
        String zero = "{\"entries\": [{\"item\": \"#minecraft:swords\", \"length\": 0}]}";
        String broken = "{\"entries\": [{\"item\": \"#minecraft:swords\"}]}";
        for (String text : List.of(tooLong, zero, broken, "not json")) {
            assertThrows(IllegalArgumentException.class, () -> WeaponLengthTable.parse(Map.of("bad.json", text)));
        }
    }
}
