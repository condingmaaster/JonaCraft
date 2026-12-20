package io.github.codingjona.jonacraft.visuals.client;

import io.github.codingjona.jonacraft.visuals.logic.VisualsConfig;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Publishes the main switches to the JonaCraft settings screen (object share {@code jonacraft_core:settings}, plain
 * JDK maps, no compile dependency on Core). The file is read once at client start, so every entry needs a restart;
 * the screen edits only the one line in {@code jonacraft_visuals.properties}. Its reader also takes
 * on/off/yes/no/1/0, hence {@code lenient}. The three section switches have no effect while the master is off.
 */
final class VisualsSettings {
    private static final String SHARE_KEY = "jonacraft_core:settings";
    private static final String MODULE = "jonacraft_visuals";
    private static final Logger LOG = LoggerFactory.getLogger(MODULE);

    private VisualsSettings() {}

    static void publish() {
        List<Map<String, Object>> maps = new ArrayList<>();
        maps.add(entry(VisualsConfig.KEY_ENABLED, false));
        for (String key : List.of(VisualsConfig.KEY_HELD_ENABLED, VisualsConfig.KEY_FIRE_ENABLED,
                VisualsConfig.KEY_PASS_THROUGH_PLANTS)) {
            maps.add(entry(key, true));
        }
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
                LOG.warn("settings screen: object share key {} holds a {}, not a list; Visuals settings not published",
                        SHARE_KEY, existing.getClass().getName());
                return;
            }
            list.addAll(maps);
        } catch (RuntimeException e) {
            LOG.warn("settings screen: could not publish Visuals settings: {}", e.toString());
        }
    }

    private static Map<String, Object> entry(String key, boolean dependsOnMaster) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", "visuals." + key);
        m.put("module", MODULE);
        m.put("label", MODULE + ".setting." + key);
        m.put("type", "boolean");
        m.put("default", "true");
        m.put("restart", true);
        m.put("lenient", true);
        if (dependsOnMaster) m.put("dependsOn", "visuals." + VisualsConfig.KEY_ENABLED);
        m.put("file", VisualsConfig.FILE_NAME);
        m.put("key", key);
        return m;
    }
}
