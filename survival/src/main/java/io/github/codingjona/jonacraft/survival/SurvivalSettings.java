package io.github.codingjona.jonacraft.survival;

import net.fabricmc.loader.api.FabricLoader;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Publishes the master switch, the preset and the four mechanic switches to the JonaCraft settings screen (object
 * share {@code jonacraft_core:settings}, plain JDK maps, no compile dependency on Core). The file is read once at
 * startup, so every entry needs a restart; the screen edits only the one line in {@code jonacraft_survival.properties}.
 */
final class SurvivalSettings {
    private static final String SHARE_KEY = "jonacraft_core:settings";

    private SurvivalSettings() {}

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
        list.add(entry("survival.enabled", "enabled", "boolean", "true"));
        Map<String, Object> preset = entry("survival.preset", "preset", "choice", "gentle");
        preset.put("choices", List.of("gentle", "standard", "harsh"));
        list.add(preset);
        for (String mechanic : List.of("thirst", "temperature", "food_variety", "rest")) {
            list.add(entry("survival." + mechanic, mechanic + ".enabled", "boolean", "true"));
        }
    }

    private static Map<String, Object> entry(String id, String key, String type, String def) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("module", JonaCraftSurvival.MOD_ID);
        m.put("label", JonaCraftSurvival.MOD_ID + ".setting." + key);
        m.put("type", type);
        m.put("default", def);
        m.put("restart", true);
        m.put("file", JonaCraftSurvival.FILE);
        m.put("key", key);
        return m;
    }
}
