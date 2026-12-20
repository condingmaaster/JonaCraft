package io.github.codingjona.jonacraft.core.settings;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * State of one open settings screen (pure Java, so it is self-tested without a client): the values as they were
 * when the screen opened, the edits since, and the write on close. Live settings are applied through their setter
 * as soon as they change; file-backed ones are written on {@link #commit()} in one edit per file.
 */
public final class SettingsSession {
    private final SettingsRegistry registry;
    private final Path configDir;
    private final Map<String, String> initial = new LinkedHashMap<>();
    private final Map<String, String> current = new LinkedHashMap<>();
    private final List<String> errors = new ArrayList<>();

    public SettingsSession(SettingsRegistry registry, Path configDir) {
        this.registry = registry;
        this.configDir = configDir;
        for (SettingDescriptor d : registry.all()) {
            String value = readStored(d);
            initial.put(d.id(), value);
            current.put(d.id(), value);
        }
    }

    public SettingsRegistry registry() { return registry; }

    /** Messages about unreadable files and refused values since opening. */
    public List<String> errors() { return List.copyOf(errors); }

    public String value(SettingDescriptor d) { return current.get(d.id()); }

    /** Applies {@code raw} (normalised). Returns an error text, or null on success. */
    public String set(SettingDescriptor d, String raw) {
        String value;
        try {
            value = d.normalize(raw);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
        if (d.setter() != null) {
            String error = d.setter().apply(value);
            if (error != null) {
                errors.add(d.id() + ": " + error);
                return error;
            }
        }
        current.put(d.id(), value);
        return null;
    }

    public void resetAll() {
        for (SettingDescriptor d : registry.all()) set(d, d.defaultValue());
    }

    public boolean changed(SettingDescriptor d) {
        return !initial.get(d.id()).equals(current.get(d.id()));
    }

    /** True when a setting that is only read at startup differs from what it was on opening. */
    public boolean restartNeeded() {
        for (SettingDescriptor d : registry.all()) if (d.needsRestart() && changed(d)) return true;
        return false;
    }

    /**
     * Persists the changes: one {@link PropertiesEditor#edit} per file for file-backed settings and one persist
     * callback per live setting that changed. Returns the errors (empty on success); a failure on one file does
     * not stop the others, and a file that cannot be parsed is left as it is.
     */
    public List<String> commit() {
        List<String> problems = new ArrayList<>();
        Map<String, Map<String, String>> perFile = new TreeMap<>();
        for (SettingDescriptor d : registry.all()) {
            if (!changed(d)) continue;
            if (d.setter() != null) {
                if (d.persist() != null) {
                    try {
                        d.persist().run();
                    } catch (RuntimeException e) {
                        problems.add(d.id() + ": " + e);
                    }
                }
            } else {
                perFile.computeIfAbsent(d.file(), f -> new LinkedHashMap<>()).put(d.key(), current.get(d.id()));
            }
        }
        for (Map.Entry<String, Map<String, String>> e : perFile.entrySet()) {
            try {
                PropertiesEditor.edit(configDir.resolve(e.getKey()), e.getValue());
            } catch (IOException | RuntimeException ex) {
                problems.add(e.getKey() + ": " + ex.getMessage());
            }
        }
        for (SettingDescriptor d : registry.all()) if (changed(d) && problems.isEmpty()) initial.put(d.id(), current.get(d.id()));
        return problems;
    }

    private String readStored(SettingDescriptor d) {
        try {
            if (d.getter() != null) return d.valueOrDefault(d.getter().get());
            if (d.file() == null) return d.defaultValue();
            return d.valueOrDefault(PropertiesEditor.read(configDir.resolve(d.file()), d.key()).orElse(null));
        } catch (IOException | RuntimeException e) {
            errors.add(d.id() + ": " + e.getMessage());
            return d.defaultValue();
        }
    }
}
