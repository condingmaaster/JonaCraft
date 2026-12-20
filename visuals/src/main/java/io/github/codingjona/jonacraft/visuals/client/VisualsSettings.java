package io.github.codingjona.jonacraft.visuals.client;

import io.github.codingjona.jonacraft.visuals.logic.VisualsConfig;
import net.fabricmc.loader.api.FabricLoader;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Publishes the main switches to the JonaCraft settings screen (object share {@code jonacraft_core:settings}, plain
 * JDK maps, no compile dependency on Core). The file is read once at client start, so every entry needs a restart;
 * the screen edits only the one line in {@code jonacraft_visuals.properties}.
 */
final class VisualsSettings {
    private static final String SHARE_KEY = "jonacraft_core:settings";
    private static final String MODULE = "jonacraft_visuals";

    private VisualsSettings() {}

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
        for (String key : List.of(VisualsConfig.KEY_ENABLED, VisualsConfig.KEY_HELD_ENABLED,
                VisualsConfig.KEY_FIRE_ENABLED, VisualsConfig.KEY_PASS_THROUGH_PLANTS)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", "visuals." + key);
            m.put("module", MODULE);
            m.put("label", MODULE + ".setting." + key);
            m.put("type", "boolean");
            m.put("default", "true");
            m.put("restart", true);
            m.put("file", VisualsConfig.FILE_NAME);
            m.put("key", key);
            list.add(m);
        }
    }
}
