package dev.kizuna.meridian.technique.fabric.world;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * 兵器长度表：物品 ID 或物品标签对应的兵器长度（米），由数据包 {@code meridian_weapon_length/*.json} 提供。
 * 物品 ID 的条目优先于标签；一件物品命中多个标签时取最长的。同一键出现在多个文件里时取最长的，结果与文件顺序无关。
 *
 * <p>文件格式：{@code {"entries": [{"item": "#minecraft:swords", "length": 1.0}, {"item": "minecraft:trident", ...}]}}，
 * 带 {@code #} 的是标签。长度须在 (0, 4] 米。</p>
 */
public final class WeaponLengthTable {
    public static final WeaponLengthTable EMPTY = new WeaponLengthTable(Map.of(), Map.of());
    public static final double MAX_LENGTH = 4;
    private static final String TAG_PREFIX = "#";
    private static final double NONE = 0;

    private final Map<String, Double> items;
    private final Map<String, Double> tags;

    private WeaponLengthTable(Map<String, Double> items, Map<String, Double> tags) {
        this.items = Map.copyOf(items);
        this.tags = Map.copyOf(tags);
    }

    /** 解析一组文件的原文；任何一份格式不对都整体拒绝，报出是哪一份。 */
    public static WeaponLengthTable parse(Map<String, String> files) {
        var items = new HashMap<String, Double>();
        var tags = new HashMap<String, Double>();
        for (var file : files.entrySet()) {
            try {
                JsonObject root = JsonParser.parseString(file.getValue()).getAsJsonObject();
                if (!root.has("entries")) {
                    throw new IllegalArgumentException("缺 entries");
                }
                for (JsonElement element : root.getAsJsonArray("entries")) {
                    JsonObject entry = element.getAsJsonObject();
                    if (!entry.has("item") || !entry.has("length")) {
                        throw new IllegalArgumentException("条目缺 item 或 length：" + entry);
                    }
                    String key = entry.get("item").getAsString();
                    double length = entry.get("length").getAsDouble();
                    if (!(length > 0 && length <= MAX_LENGTH)) {
                        throw new IllegalArgumentException(key + " 的长度 " + length + " 不在 (0, " + MAX_LENGTH + "] 米");
                    }
                    if (key.startsWith(TAG_PREFIX)) {
                        tags.merge(key.substring(TAG_PREFIX.length()), length, Math::max);
                    } else {
                        items.merge(key, length, Math::max);
                    }
                }
            } catch (JsonParseException | IllegalStateException | UnsupportedOperationException
                     | IllegalArgumentException failure) {
                throw new IllegalArgumentException("兵器长度表 " + file.getKey() + " 无效：" + failure.getMessage(),
                        failure);
            }
        }
        return new WeaponLengthTable(items, tags);
    }

    /** 物品的兵器长度；不在表里的物品是 0。 */
    public double lengthOf(String itemId, Collection<String> tagIds) {
        Double exact = items.get(itemId);
        if (exact != null) {
            return exact;
        }
        double longest = NONE;
        for (String tag : tagIds) {
            longest = Math.max(longest, tags.getOrDefault(tag, NONE));
        }
        return longest;
    }

    /** 按键列出全部条目（标签带 #），供报告与测试读取。 */
    public Map<String, Double> entries() {
        var all = new HashMap<String, Double>(items);
        tags.forEach((tag, length) -> all.put(TAG_PREFIX + tag, length));
        return Map.copyOf(all);
    }
}
