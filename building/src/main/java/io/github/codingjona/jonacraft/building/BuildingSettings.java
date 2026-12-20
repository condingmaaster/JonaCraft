package io.github.codingjona.jonacraft.building;

import net.fabricmc.loader.api.FabricLoader;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Publishes the flush floor family switches and the low support switches to the JonaCraft settings screen (object
 * share {@code jonacraft_core:settings}, plain JDK maps, no compile dependency on Core). The file is read once at
 * startup, so every entry needs a restart; the screen edits only the one line in {@code jonacraft_building.properties}.
 */
final class BuildingSettings {
    private static final String SHARE_KEY = "jonacraft_core:settings";
    private static final String FILE = JonaCraftBuilding.MOD_ID + ".properties";

    private BuildingSettings() {}

    @SuppressWarnings("unchecked")
    static void publish() {
        var share = FabricLoader.getInstance().getObjectShare();
        Object existing = share.get(SHARE_KEY);
        List<Object> list;
        if (existing instanceof List<?> l) {
            list = (List<Object>) l;
        } else {
            list = new CopyOnWriteArrayList<>();
            share.put(SHARE_KEY, list);
        }
        for (String key : List.of("flush_floor.enabled", "flush_floor.carpet", "flush_floor.moss_carpet",
                "flush_floor.laminate_panel", "low_support.enabled", "low_support.seating", "low_support.lantern",
                "low_support.torch", "low_support.candle", "low_support.flower_pot", "low_support.head",
                "low_support.other")) {
            list.add(entry("building." + key, key, "boolean", "true"));
        }
        Map<String, Object> coverage = entry("building.low_support.min_top_coverage", "low_support.min_top_coverage",
                "decimal", "0.5");
        coverage.put("min", 0.1);
        coverage.put("max", 1.0);
        list.add(coverage);
    }

    private static Map<String, Object> entry(String id, String key, String type, String def) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("module", JonaCraftBuilding.MOD_ID);
        m.put("label", JonaCraftBuilding.MOD_ID + ".setting." + key);
        m.put("type", type);
        m.put("default", def);
        m.put("restart", true);
        m.put("file", FILE);
        m.put("key", key);
        return m;
    }
}
