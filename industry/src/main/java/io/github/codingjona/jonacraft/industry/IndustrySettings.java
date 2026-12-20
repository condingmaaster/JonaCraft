package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import net.fabricmc.loader.api.FabricLoader;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Publishes belt carrying, the turntable and the belts-per-power number to the JonaCraft settings screen (object
 * share {@code jonacraft_core:settings}, plain JDK maps). {@link IndustryConfig} reads the file once at startup, so
 * every entry needs a restart; the screen edits only the one line in {@code jonacraft_industry.properties}.
 */
final class IndustrySettings {
    private static final String SHARE_KEY = "jonacraft_core:settings";
    private static final String MODULE = "jonacraft_industry";

    private IndustrySettings() {}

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
        list.add(entry("industry.belt_carry", "belt_carry.enabled", "boolean", "true"));
        list.add(entry("industry.turntable", "turntable.enabled", "boolean", "true"));
        Map<String, Object> belts = entry("industry.belts_per_power", "belt.belts_per_power", "int",
                Integer.toString(RotationNetwork.DEFAULT_BELTS_PER_POWER));
        belts.put("min", 1);
        belts.put("max", 64);
        list.add(belts);
        Map<String, Object> bypass = entry("industry.belt_bypass_items", "belt.bypass_items", "int", "4");
        bypass.put("min", 1);
        bypass.put("max", 4);
        list.add(bypass);
    }

    private static Map<String, Object> entry(String id, String key, String type, String def) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("module", MODULE);
        m.put("label", MODULE + ".setting." + key);
        m.put("type", type);
        m.put("default", def);
        m.put("restart", true);
        m.put("file", IndustryConfig.FILE);
        m.put("key", key);
        return m;
    }
}
