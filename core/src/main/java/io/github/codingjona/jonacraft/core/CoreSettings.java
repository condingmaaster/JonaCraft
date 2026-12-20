package io.github.codingjona.jonacraft.core;

import io.github.codingjona.jonacraft.core.settings.SettingsShare;
import net.fabricmc.loader.api.FabricLoader;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Publishes Core's own settings through the same object-share list the other modules use. Common side, no client
 * classes. Core is the consumer of the list, so if another mod left something that is not a usable list under the
 * key, Core replaces it (one log line) rather than failing in its initialiser.
 */
final class CoreSettings {
    private CoreSettings() {}

    @SuppressWarnings("unchecked")
    static void publish() {
        try {
            var share = FabricLoader.getInstance().getObjectShare();
            Object existing = share.get(SettingsShare.KEY);
            List<Object> list;
            if (existing instanceof List<?> l) {
                list = (List<Object>) l;
            } else {
                if (existing != null) {
                    JonaCraftCore.LOGGER.warn("JonaCraft settings: object share key {} held a {} instead of a list; replacing it",
                            SettingsShare.KEY, existing.getClass().getName());
                }
                list = new CopyOnWriteArrayList<>();
                share.put(SettingsShare.KEY, list);
            }
            Map<String, Object> profile = new LinkedHashMap<>();
            profile.put("id", "core.profile");
            profile.put("module", JonaCraftCore.MOD_ID);
            profile.put("label", "jonacraft_core.setting.profile");
            profile.put("type", "choice");
            profile.put("choices", List.of("performance", "balanced", "ultra"));
            // The spellings PerformanceProfile.parse also reads.
            profile.put("aliases", Map.of("low", "performance", "medium", "balanced", "default", "balanced", "high", "ultra"));
            profile.put("default", "balanced");
            profile.put("restart", true);
            profile.put("file", "jonacraft/core.properties");
            profile.put("key", PerformanceProfile.CONFIG_KEY);
            list.add(0, profile);                // Core's group comes first
        } catch (RuntimeException e) {
            JonaCraftCore.LOGGER.warn("JonaCraft settings: could not publish Core's settings: {}", e.toString());
        }
    }
}
