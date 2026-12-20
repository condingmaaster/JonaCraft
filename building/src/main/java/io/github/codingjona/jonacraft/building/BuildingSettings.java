package io.github.codingjona.jonacraft.building;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Publishes the flush floor family switches and the low support switches to the JonaCraft settings screen (object
 * share {@code jonacraft_core:settings}, plain JDK maps, no compile dependency on Core). The file is read once at
 * startup, so every entry needs a restart; the screen edits only the one line in {@code jonacraft_building.properties}.
 * The reader takes only {@code true} and {@code false}, and a decimal with a point, clamped to 0.1-1.
 */
final class BuildingSettings {
    private static final String SHARE_KEY = "jonacraft_core:settings";
    private static final String FILE = JonaCraftBuilding.MOD_ID + ".properties";
    private static final Logger LOG = LoggerFactory.getLogger(JonaCraftBuilding.MOD_ID);

    private BuildingSettings() {}

    static void publish() {
        List<Map<String, Object>> maps = new ArrayList<>();
        maps.add(entry("flush_floor.enabled", "boolean", "true", null));
        for (String key : List.of("flush_floor.carpet", "flush_floor.moss_carpet", "flush_floor.laminate_panel")) {
            maps.add(entry(key, "boolean", "true", "flush_floor.enabled"));
        }
        maps.add(entry("low_support.enabled", "boolean", "true", null));
        for (String key : List.of("low_support.seating", "low_support.lantern", "low_support.torch",
                "low_support.candle", "low_support.flower_pot", "low_support.head", "low_support.other")) {
            maps.add(entry(key, "boolean", "true", "low_support.enabled"));
        }
        Map<String, Object> coverage = entry("low_support.min_top_coverage", "decimal", "0.5", "low_support.enabled");
        coverage.put("min", 0.1);
        coverage.put("max", 1.0);
        maps.add(coverage);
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
                LOG.warn("settings screen: object share key {} holds a {}, not a list; Building settings not published",
                        SHARE_KEY, existing.getClass().getName());
                return;
            }
            list.addAll(maps);
        } catch (RuntimeException e) {
            LOG.warn("settings screen: could not publish Building settings: {}", e.toString());
        }
    }

    /** {@code key} is the config key; the id is {@code building.<key>} and a dependency names another key. */
    private static Map<String, Object> entry(String key, String type, String def, String dependsOnKey) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", "building." + key);
        m.put("module", JonaCraftBuilding.MOD_ID);
        m.put("label", JonaCraftBuilding.MOD_ID + ".setting." + key);
        m.put("type", type);
        m.put("default", def);
        m.put("restart", true);
        if (dependsOnKey != null) m.put("dependsOn", "building." + dependsOnKey);
        m.put("file", FILE);
        m.put("key", key);
        return m;
    }
}
