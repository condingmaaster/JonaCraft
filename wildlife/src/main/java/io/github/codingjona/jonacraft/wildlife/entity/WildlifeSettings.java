package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.ConfigLogic;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Publishes the per-species and per-feature switches to the JonaCraft settings screen (object share
 * {@code jonacraft_core:settings}, plain JDK maps, no compile dependency on Core). The file is read when a world
 * loads, so every entry is marked as needing a restart; the screen edits only the one line in
 * {@code jonacraft_wildlife.properties}. The reader ({@link ConfigLogic#flag}) also takes on/off/yes/no/1/0, hence
 * {@code lenient}. The dependencies mirror {@code ConfigLogic.monster/animal/water}: a group switch off makes the
 * switches under it ineffective. Deer and wolf switches read no group switch.
 */
final class WildlifeSettings {
    private static final String SHARE_KEY = "jonacraft_core:settings";
    private static final Logger LOG = LoggerFactory.getLogger(JonaCraftWildlife.MOD_ID);

    private WildlifeSettings() {}

    static void publish() {
        List<Map<String, Object>> maps = new ArrayList<>();
        maps.add(entry(ConfigLogic.MONSTERS, null));
        for (String key : List.of(ConfigLogic.ZOMBIE, ConfigLogic.SKELETON, ConfigLogic.HEARING, ConfigLogic.ROAM,
                ConfigLogic.TACTICS, ConfigLogic.ENDERMAN, ConfigLogic.DROWNED, ConfigLogic.GUARDIAN)) {
            maps.add(entry(key, ConfigLogic.MONSTERS));
        }
        maps.add(entry(ConfigLogic.VILLAGERS, null));
        maps.add(entry(ConfigLogic.ANIMALS, null));
        for (String key : List.of(ConfigLogic.ANIMAL_COW, ConfigLogic.ANIMAL_SHEEP, ConfigLogic.ANIMAL_PIG,
                ConfigLogic.ANIMAL_CHICKEN, ConfigLogic.ANIMAL_DRINK, ConfigLogic.ANIMAL_SLEEP)) {
            maps.add(entry(key, ConfigLogic.ANIMALS));
        }
        for (String key : List.of(ConfigLogic.DEER_WATER, ConfigLogic.DEER_SLEEP, ConfigLogic.DEER_HOME,
                ConfigLogic.WOLF_WATER, ConfigLogic.WOLF_SLEEP, ConfigLogic.WOLF_HOME)) {
            maps.add(entry(key, null));
        }
        maps.add(entry(ConfigLogic.WATER, null));
        for (String key : List.of(ConfigLogic.WATER_COD, ConfigLogic.WATER_SALMON, ConfigLogic.WATER_TROPICAL,
                ConfigLogic.WATER_PUFFER, ConfigLogic.WATER_DOLPHIN, ConfigLogic.WATER_SQUID, ConfigLogic.WATER_GLOW_SQUID)) {
            maps.add(entry(key, ConfigLogic.WATER));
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
                LOG.warn("settings screen: object share key {} holds a {}, not a list; Wildlife settings not published",
                        SHARE_KEY, existing.getClass().getName());
                return;
            }
            list.addAll(maps);
        } catch (RuntimeException e) {
            LOG.warn("settings screen: could not publish Wildlife settings: {}", e.toString());
        }
    }

    private static Map<String, Object> entry(String key, String masterKey) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", "wildlife." + key);
        m.put("module", JonaCraftWildlife.MOD_ID);
        m.put("label", JonaCraftWildlife.MOD_ID + ".setting." + key);
        m.put("type", "boolean");
        m.put("default", "true");
        m.put("restart", true);
        m.put("lenient", true);
        if (masterKey != null) m.put("dependsOn", "wildlife." + masterKey);
        m.put("file", JonaCraftWildlife.MOD_ID + ".properties");
        m.put("key", key);
        return m;
    }
}
