package io.github.codingjona.jonacraft.core;

import io.github.codingjona.jonacraft.core.settings.SettingsShare;
import net.fabricmc.loader.api.FabricLoader;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Publishes Core's own settings through the same object-share list the other modules use. Common side, no client classes. */
final class CoreSettings {
    private CoreSettings() {}

    @SuppressWarnings("unchecked")
    static void publish() {
        var share = FabricLoader.getInstance().getObjectShare();
        Object existing = share.get(SettingsShare.KEY);
        List<Object> list;
        if (existing instanceof List<?> l) {
            list = (List<Object>) l;
        } else {
            list = new CopyOnWriteArrayList<>();
            share.put(SettingsShare.KEY, list);
        }
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("id", "core.profile");
        profile.put("module", JonaCraftCore.MOD_ID);
        profile.put("label", "jonacraft_core.setting.profile");
        profile.put("type", "choice");
        profile.put("choices", List.of("performance", "balanced", "ultra"));
        profile.put("default", "balanced");
        profile.put("restart", true);
        profile.put("file", "jonacraft/core.properties");
        profile.put("key", PerformanceProfile.CONFIG_KEY);
        list.add(0, profile);                    // Core's group comes first
    }
}
