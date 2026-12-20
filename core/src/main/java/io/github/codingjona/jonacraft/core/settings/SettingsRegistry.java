package io.github.codingjona.jonacraft.core.settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Validated, de-duplicated collection of descriptors, grouped by module in order of first appearance. */
public final class SettingsRegistry {
    private final Map<String, SettingDescriptor> byId = new LinkedHashMap<>();
    private final List<String> warnings = new ArrayList<>();

    /** Adds one descriptor; a second one with the same id is rejected (the first stays). */
    public boolean register(SettingDescriptor descriptor) {
        if (byId.containsKey(descriptor.id())) {
            warnings.add("duplicate setting id " + descriptor.id());
            return false;
        }
        byId.put(descriptor.id(), descriptor);
        return true;
    }

    /** Reads the shared list; entries that are not valid maps are skipped and listed in {@link #warnings()}. */
    public static SettingsRegistry fromShared(Object shared) {
        SettingsRegistry registry = new SettingsRegistry();
        if (!(shared instanceof List<?> list)) return registry;
        for (Object entry : List.copyOf(list)) {
            if (!(entry instanceof Map<?, ?> map)) {
                registry.warnings.add("ignored a published setting that is not a map");
                continue;
            }
            try {
                registry.register(SettingDescriptor.fromMap(map));
            } catch (IllegalArgumentException e) {
                registry.warnings.add("ignored a published setting: " + e.getMessage());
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
