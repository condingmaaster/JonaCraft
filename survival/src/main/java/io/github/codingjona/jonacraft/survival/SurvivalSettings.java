package io.github.codingjona.jonacraft.survival;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Publishes the master switch, the preset and the four mechanic switches to the JonaCraft settings screen (object
 * share {@code jonacraft_core:settings}, plain JDK maps, no compile dependency on Core). The file is read once at
 * startup, so every entry needs a restart; the screen edits only the one line in {@code jonacraft_survival.properties}.
 * The reader takes only {@code true} and {@code false}, and for the preset the spellings of {@code Preset.byId}.
 */
final class SurvivalSettings {
    private static final String SHARE_KEY = "jonacraft_core:settings";
    private static final Logger LOG = LoggerFactory.getLogger("jonacraft_survival");

    private SurvivalSettings() {}

    static void publish() {
        List<Map<String, Object>> maps = new ArrayList<>();
        maps.add(entry("survival.enabled", "enabled", "boolean", "true", null));
        Map<String, Object> preset = entry("survival.preset", "preset", "choice", "gentle", "survival.enabled");
        preset.put("choices", List.of("gentle", "standard", "harsh"));
        // The spellings Preset.byId also reads.
        preset.put("aliases", Map.of("easy", "gentle", "normal", "standard", "default", "standard", "hard", "harsh"));
        maps.add(preset);
        for (String mechanic : List.of("thirst", "temperature", "food_variety", "rest")) {
            maps.add(entry("survival." + mechanic, mechanic + ".enabled", "boolean", "true", "survival.enabled"));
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
                LOG.warn("settings screen: object share key {} holds a {}, not a list; Survival settings not published",
                        SHARE_KEY, existing.getClass().getName());
                return;
            }
            list.addAll(maps);
        } catch (RuntimeException e) {
            LOG.warn("settings screen: could not publish Survival settings: {}", e.toString());
        }
    }

    private static Map<String, Object> entry(String id, String key, String type, String def, String dependsOn) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("module", JonaCraftSurvival.MOD_ID);
        m.put("label", JonaCraftSurvival.MOD_ID + ".setting." + key);
        m.put("type", type);
        m.put("default", def);
        m.put("restart", true);
        if (dependsOn != null) m.put("dependsOn", dependsOn);
        m.put("file", JonaCraftSurvival.FILE);
        m.put("key", key);
        return m;
    }
}
