package dev.kizuna.meridian.technique.fabric.world;

import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.WeaponStrike;
import java.io.IOException;
import java.io.Reader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 持兵器的打击判定距离 = 目录里的出手距离（手臂加身体送得到的距离）+ 选定那只手上兵器的长度。
 * 长度来自数据包 {@code data/<命名空间>/meridian_weapon_length/*.json}，见 {@link WeaponLengthTable}；
 * 空手和表里没有的物品长度为 0，拳脚的式不经过这里。
 */
public final class TechniqueWeaponLengths {
    public static final String DIRECTORY = "meridian_weapon_length";
    private static final Logger LOGGER = LoggerFactory.getLogger("meridian_technique");
    private static final String JSON_SUFFIX = ".json";
    private static volatile WeaponLengthTable table = WeaponLengthTable.EMPTY;

    private TechniqueWeaponLengths() {
        // 表随数据包重载整体替换，读取方只拿当前这一份。
    }

    public static void register() {
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(
                Identifier.fromNamespaceAndPath("meridian_technique", "weapon_length"), new Listener());
    }

    /** 物品的兵器长度（米）；空手、空气和表里没有的物品是 0。 */
    public static double of(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        List<String> tags = stack.typeHolder().tags().map(tag -> tag.location().toString()).toList();
        return table.lengthOf(id, tags);
    }

    /** 这一击实际的判定：出手距离加上选定手上兵器的长度；扇形角度、目标上限和钉住漂移都不变。 */
    public static WeaponStrike extend(WeaponStrike strike, ItemStack selected) {
        double length = of(selected);
        if (length == 0) {
            return strike;
        }
        var distance = strike.getDistance().toBuilder().setValue(strike.getDistance().getValue() + length);
        return strike.toBuilder().setDistance(distance).build();
    }

    /** 当前生效的整张表，供报告和测试读取。 */
    public static WeaponLengthTable table() {
        return table;
    }

    private static final class Listener implements ResourceManagerReloadListener {
        @Override
        public void onResourceManagerReload(ResourceManager manager) {
            // 一份文件不合格就保留上一张表并报错，不让一处笔误把所有兵器都缩回空手长度。
            var files = new HashMap<String, String>();
            var resources = manager.listResources(DIRECTORY, path -> path.getPath().endsWith(JSON_SUFFIX));
            for (var entry : resources.entrySet()) {
                try (Reader reader = entry.getValue().openAsReader()) {
                    files.put(entry.getKey().toString(), readAll(reader));
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            }
            try {
                table = WeaponLengthTable.parse(Map.copyOf(files));
            } catch (IllegalArgumentException failure) {
                LOGGER.error("兵器长度表没有更新，沿用上一张：{}", failure.getMessage());
            }
        }

        private static String readAll(Reader reader) throws IOException {
            var text = new StringWriter();
            reader.transferTo(text);
            return text.toString();
        }
    }
}
