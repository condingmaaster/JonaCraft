package io.github.codingjona.jonacraft.furniture;

import io.github.codingjona.jonacraft.furniture.logic.FurnitureConfig;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Publishes the handheld lamp light mode and the shelf item draw distance to the JonaCraft settings screen (object
 * share {@code jonacraft_core:settings}, plain JDK maps, no compile dependency on Core). Both are read once (startup,
 * respectively when the renderer is built), so both need a restart; the screen edits only the one line in
 * {@code jonacraft_furniture.properties}. The distance is whole blocks 8 to 128 or {@code auto}, which follows the
 * performance profile (its reader also treats blank and {@code profile} as auto).
 */
final class FurnitureSettings {
    private static final String SHARE_KEY = "jonacraft_core:settings";
    private static final String MODULE = "jonacraft_furniture";
    private static final Logger LOG = LoggerFactory.getLogger(MODULE);

    private FurnitureSettings() {}

    static void publish() {
        List<Map<String, Object>> maps = new ArrayList<>();
        Map<String, Object> light = entry("furniture.handheld_light", FurnitureConfig.SERVER_LIGHT, "choice", "auto");
        light.put("choices", List.of("auto", "on", "off"));
        maps.add(light);
        Map<String, Object> distance = entry("furniture.shelf_item_distance", FurnitureConfig.SHELF_ITEM_DISTANCE, "int", "auto");
        distance.put("min", FurnitureConfig.MIN_DISTANCE);
        distance.put("max", FurnitureConfig.MAX_DISTANCE);
        distance.put("auto", true);
        maps.add(distance);
        add(maps);
    }

    @SuppressWarnings("unchecked")
    private static void add(List<Map<String, Object>> maps) {
        try {
            var share = FabricLoader.getInstance().getObjectShare();
            Object existing = share.get(SHARE_KEY);
            List<Object> list;
            if (existing == null) {
                list = new CopyOnWriteArrayList<>();
                share.put(SHARE_KEY, list);
            } else if (existing instanceof List<?> l) {
                list = (List<Object>) l;
            } else {
                LOG.warn("settings screen: object share key {} holds a {}, not a list; Furniture settings not published",
                        SHARE_KEY, existing.getClass().getName());
                return;
            }
            list.addAll(maps);
        } catch (RuntimeException e) {
            LOG.warn("settings screen: could not publish Furniture settings: {}", e.toString());
        }
    }

    private static Map<String, Object> entry(String id, String key, String type, String def) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("module", MODULE);
        m.put("label", MODULE + ".setting." + key);
        m.put("type", type);
        m.put("default", def);
        m.put("restart", true);
        m.put("file", FurnitureConfig.FILE);
        m.put("key", key);
        return m;
    }
}
