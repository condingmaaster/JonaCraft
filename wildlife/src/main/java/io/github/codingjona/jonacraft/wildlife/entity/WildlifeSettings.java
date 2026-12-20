package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.ConfigLogic;
import net.fabricmc.loader.api.FabricLoader;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Publishes the per-species and per-feature switches to the JonaCraft settings screen (object share
 * {@code jonacraft_core:settings}, plain JDK maps, no compile dependency on Core). The file is read when a world
 * loads, so every entry is marked as needing a restart; the screen edits only the one line in
 * {@code jonacraft_wildlife.properties}.
 */
final class WildlifeSettings {
    private static final String SHARE_KEY = "jonacraft_core:settings";

    private WildlifeSettings() {}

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
        for (String key : List.of(ConfigLogic.MONSTERS, ConfigLogic.ZOMBIE, ConfigLogic.SKELETON, ConfigLogic.HEARING,
                ConfigLogic.ROAM, ConfigLogic.TACTICS, ConfigLogic.ENDERMAN, ConfigLogic.DROWNED, ConfigLogic.GUARDIAN,
                ConfigLogic.VILLAGERS, ConfigLogic.ANIMALS, ConfigLogic.ANIMAL_COW, ConfigLogic.ANIMAL_SHEEP,
                ConfigLogic.ANIMAL_PIG, ConfigLogic.ANIMAL_CHICKEN, ConfigLogic.ANIMAL_DRINK, ConfigLogic.ANIMAL_SLEEP,
                ConfigLogic.DEER_WATER, ConfigLogic.DEER_SLEEP, ConfigLogic.DEER_HOME, ConfigLogic.WOLF_WATER,
                ConfigLogic.WOLF_SLEEP, ConfigLogic.WOLF_HOME, ConfigLogic.WATER, ConfigLogic.WATER_COD,
                ConfigLogic.WATER_SALMON, ConfigLogic.WATER_TROPICAL, ConfigLogic.WATER_PUFFER, ConfigLogic.WATER_DOLPHIN,
                ConfigLogic.WATER_SQUID, ConfigLogic.WATER_GLOW_SQUID)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", "wildlife." + key);
            m.put("module", JonaCraftWildlife.MOD_ID);
            m.put("label", JonaCraftWildlife.MOD_ID + ".setting." + key);
            m.put("type", "boolean");
            m.put("default", "true");
            m.put("restart", true);
            m.put("file", JonaCraftWildlife.MOD_ID + ".properties");
            m.put("key", key);
            list.add(m);
        }
    }
}
