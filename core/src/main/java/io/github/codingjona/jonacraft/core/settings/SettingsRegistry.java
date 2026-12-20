package io.github.codingjona.jonacraft.core.settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Validated, de-duplicated collection of descriptors, grouped by module in order of first appearance. One bad
 * descriptor never affects the others; it is dropped and described in {@link #warnings()}, naming its module.
 */
public final class SettingsRegistry {
    private final Map<String, SettingDescriptor> byId = new LinkedHashMap<>();
    /** file#key of every file-backed setting, so two descriptors can never fight over one line. */
    private final Map<String, String> byFileKey = new HashMap<>();
    private final List<String> warnings = new ArrayList<>();

    /** Adds one descriptor; a second one with the same id, or the same file and key, is rejected (the first stays). */
    public boolean register(SettingDescriptor d) {
        if (byId.containsKey(d.id())) {
            warnings.add(d.module() + ": duplicate setting id " + d.id());
            return false;
        }
        if (d.setter() == null) {
            String fileKey = d.file() + "#" + d.key();
            String owner = byFileKey.get(fileKey);
            if (owner != null) {
                warnings.add(d.module() + ": setting " + d.id() + " uses " + fileKey + " which " + owner + " already uses");
                return false;
            }
            byFileKey.put(fileKey, d.id());
        }
        byId.put(d.id(), d);
        return true;
    }

    /** Reads the shared list; entries that are not valid maps are skipped and listed in {@link #warnings()}. */
    public static SettingsRegistry fromShared(Object shared) {
        SettingsRegistry registry = new SettingsRegistry();
        if (shared == null) return registry;
        if (!(shared instanceof List<?> list)) {
            registry.warnings.add("the shared settings value is not a list and was ignored");
            return registry;
        }
        List<Object> copy;
        try {
            copy = new ArrayList<>(list);
        } catch (RuntimeException e) {
            registry.warnings.add("the shared settings list could not be read: " + e);
            return registry;
        }
        for (Object entry : copy) {
            if (!(entry instanceof Map<?, ?> map)) {
                registry.warnings.add("ignored a published setting that is not a map");
                continue;
            }
            String owner = map.get("module") instanceof String s ? s : "unknown module";
            try {
                registry.register(SettingDescriptor.fromMap(map));
            } catch (RuntimeException e) {
                registry.warnings.add(owner + ": ignored a published setting: " + e.getMessage());
            }
        }
        return registry;
    }

    public List<SettingDescriptor> all() { return List.copyOf(byId.values()); }

    public SettingDescriptor get(String id) { return byId.get(id); }

    public List<String> warnings() { return Collections.unmodifiableList(warnings); }

    /** Descriptors per module, modules in order of first appearance, settings in registration order. */
    public Map<String, List<SettingDescriptor>> byModule() {
        Map<String, List<SettingDescriptor>> out = new LinkedHashMap<>();
        for (SettingDescriptor d : byId.values()) out.computeIfAbsent(d.module(), k -> new ArrayList<>()).add(d);
        return out;
    }
}
