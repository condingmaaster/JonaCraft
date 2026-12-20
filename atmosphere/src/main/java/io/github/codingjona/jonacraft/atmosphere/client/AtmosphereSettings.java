package io.github.codingjona.jonacraft.atmosphere.client;

import io.github.codingjona.jonacraft.atmosphere.logic.EmitterConfig;
import io.github.codingjona.jonacraft.atmosphere.logic.VolumeGroup;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Publishes this module's settings to the JonaCraft settings screen (object share
 * {@code jonacraft_core:settings}, plain JDK types, no compile dependency on Core). Everything here works on the live
 * {@link JonaCraftAtmosphereClient#config()}, so a change is heard at once and nothing is stored twice; the module
 * writes its own file when the screen is closed with Done. All entries share the one {@link #PERSIST} callback, so
 * the file is written once per Done.
 */
final class AtmosphereSettings {
    private static final String SHARE_KEY = "jonacraft_core:settings";
    private static final String MODULE = "jonacraft_atmosphere";
    private static final Logger LOG = LoggerFactory.getLogger(MODULE);
    private static final String MASTER_ID = "atmosphere.switch." + EmitterConfig.KEY_MASTER;
    /** One instance for every setting, so the screen runs it once however many settings changed. */
    private static final Runnable PERSIST = JonaCraftAtmosphereClient::saveConfig;

    private AtmosphereSettings() {}

    static void publish() {
        List<Map<String, Object>> maps = new ArrayList<>();
        for (String key : List.of(EmitterConfig.KEY_MASTER, EmitterConfig.KEY_PARTICLES, EmitterConfig.KEY_STREAMS,
                EmitterConfig.KEY_MOUNTAIN_WIND, EmitterConfig.KEY_MEADOW_LIFE)) {
            Map<String, Object> m = base("atmosphere.switch." + key, "jonacraft_atmosphere.setting.switch." + key, "boolean", "true");
            if (!key.equals(EmitterConfig.KEY_MASTER)) m.put("dependsOn", MASTER_ID);
            m.put("get", (Supplier<String>) () -> String.valueOf(JonaCraftAtmosphereClient.config().flag(key)));
            m.put("set", (Function<String, String>) value -> {
                JonaCraftAtmosphereClient.setConfig(JonaCraftAtmosphereClient.config().withFlag(key, Boolean.parseBoolean(value)));
                return null;
            });
            m.put("persist", PERSIST);
            maps.add(m);
        }
        for (VolumeGroup group : VolumeGroup.values()) {
            Map<String, Object> m = base("atmosphere.volume." + group.key(),
                    "jonacraft_atmosphere.options.volume." + group.key(), "int", Integer.toString(group.defaultPercent()));
            m.put("min", 0);
            m.put("max", VolumeGroup.MAX_PERCENT);
            m.put("get", (Supplier<String>) () -> Integer.toString(JonaCraftAtmosphereClient.config().volumePercent(group)));
            m.put("set", (Function<String, String>) value -> {
                JonaCraftAtmosphereClient.setConfig(JonaCraftAtmosphereClient.config().withVolume(group, Integer.parseInt(value)));
                return null;
            });
            m.put("persist", PERSIST);
            maps.add(m);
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
                LOG.warn("settings screen: object share key {} holds a {}, not a list; Atmosphere settings not published",
                        SHARE_KEY, existing.getClass().getName());
                return;
            }
            list.addAll(maps);
        } catch (RuntimeException e) {
            LOG.warn("settings screen: could not publish Atmosphere settings: {}", e.toString());
        }
    }

    private static Map<String, Object> base(String id, String label, String type, String def) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("module", MODULE);
        m.put("label", label);
        m.put("type", type);
        m.put("default", def);
        return m;
    }
}
