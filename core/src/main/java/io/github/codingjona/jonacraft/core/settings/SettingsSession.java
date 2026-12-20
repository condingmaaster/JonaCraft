package io.github.codingjona.jonacraft.core.settings;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * State of one open settings screen (pure Java, so it is self-tested without a client): the values as they were
 * when the screen opened, the edits since, and the write on Done.
 *
 * <p>Live settings (with a setter) apply at once. File-backed ones are only remembered until {@link #commit()}, which
 * writes one edit per file. {@link #cancel()} puts live settings back to their values at opening and forgets the rest.
 * A commit that fails part-way keeps what failed as still changed, so the next {@code commit()} retries only that.
 */
public final class SettingsSession {
    /** What one {@link #commit()} did: names of what was saved and what failed (with the reason). */
    public record CommitResult(List<String> saved, List<String> failed) {
        public boolean ok() { return failed.isEmpty(); }
    }

    private final SettingsRegistry registry;
    private final Path configDir;
    private final Map<String, String> initial = new LinkedHashMap<>();
    private final Map<String, String> current = new LinkedHashMap<>();
    private final Set<String> unreadable = new HashSet<>();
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

    /** True when the stored value was not one the module understands, so its default is in use (and shown). */
    public boolean unreadable(SettingDescriptor d) { return unreadable.contains(d.id()); }

    /** True when {@code d} depends on a switch that is currently off, so changing it has no effect. */
    public boolean inactive(SettingDescriptor d) {
        if (d.dependsOn() == null) return false;
        SettingDescriptor master = registry.get(d.dependsOn());
        return master != null && "false".equals(current.get(master.id()));
    }

    /** Applies {@code raw} (normalised). Returns an error text, or null on success. A throwing setter is an error, not a crash. */
    public String set(SettingDescriptor d, String raw) {
        String value;
        try {
            value = d.normalize(raw);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
        if (d.setter() != null) {
            String error;
            try {
                error = d.setter().apply(value);
            } catch (RuntimeException e) {
                error = String.valueOf(e.getMessage() != null ? e.getMessage() : e.toString());
            }
            if (error != null) {
                errors.add(d.id() + ": " + error);
                return error;
            }
        }
        current.put(d.id(), value);
        return null;
    }

    /** Sets every setting to its default; returns the errors of settings that refused it. */
    public List<String> resetAll() {
        List<String> problems = new ArrayList<>();
        for (SettingDescriptor d : registry.all()) {
            String error = set(d, d.defaultValue());
            if (error != null) problems.add(d.id() + ": " + error);
        }
        return problems;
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
     * Cancel: live settings go back to the values they had when the screen opened (or were last committed), file
     * settings are simply forgotten. Returns errors of setters that refused to go back.
     */
    public List<String> cancel() {
        List<String> problems = new ArrayList<>();
        for (SettingDescriptor d : registry.all()) {
            if (!changed(d)) continue;
            String back = initial.get(d.id());
            if (d.setter() != null) {
                try {
                    String error = d.setter().apply(back);
                    if (error != null) problems.add(d.id() + ": " + error);
                } catch (RuntimeException e) {
                    problems.add(d.id() + ": " + e);
                }
            }
            current.put(d.id(), back);
        }
        return problems;
    }

    /**
     * Done: one {@link PropertiesEditor#edit} per file for file-backed settings, and each distinct persist callback of
     * a changed live setting exactly once. A failure on one file does not stop the others; what saved is remembered as
     * saved, what failed stays changed for a retry.
     */
    public CommitResult commit() {
        List<String> saved = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        Map<String, Map<String, String>> perFile = new TreeMap<>();
        Map<String, List<SettingDescriptor>> perFileDescriptors = new LinkedHashMap<>();
        Set<Runnable> persists = Collections.newSetFromMap(new IdentityHashMap<>());
        List<Runnable> persistOrder = new ArrayList<>();
        List<SettingDescriptor> liveChanged = new ArrayList<>();
        for (SettingDescriptor d : registry.all()) {
            if (!changed(d)) continue;
            if (d.setter() != null) {
                liveChanged.add(d);
                if (d.persist() != null && persists.add(d.persist())) persistOrder.add(d.persist());
            } else {
                perFile.computeIfAbsent(d.file(), f -> new LinkedHashMap<>()).put(d.key(), current.get(d.id()));
                perFileDescriptors.computeIfAbsent(d.file(), f -> new ArrayList<>()).add(d);
            }
        }
        boolean persistFailed = false;
        Set<String> modulesSaved = new LinkedHashSet<>();
        for (Runnable persist : persistOrder) {
            try {
                persist.run();
            } catch (RuntimeException e) {
                persistFailed = true;
                failed.add("module settings: " + (e.getMessage() != null ? e.getMessage() : e.toString()));
            }
        }
        if (!persistFailed) {
            for (SettingDescriptor d : liveChanged) {
                initial.put(d.id(), current.get(d.id()));
                modulesSaved.add(d.module());
            }
            saved.addAll(modulesSaved);
        }
        for (Map.Entry<String, Map<String, String>> e : perFile.entrySet()) {
            try {
                PropertiesEditor.edit(resolveInside(e.getKey()), e.getValue());
                for (SettingDescriptor d : perFileDescriptors.get(e.getKey())) initial.put(d.id(), current.get(d.id()));
                saved.add(e.getKey());
            } catch (IOException | RuntimeException ex) {
                failed.add(e.getKey() + ": " + ex.getMessage());
            }
        }
        return new CommitResult(List.copyOf(saved), List.copyOf(failed));
    }

    private Path resolveInside(String file) throws IOException {
        return PropertiesEditor.resolveInside(configDir, file);
    }

    private String readStored(SettingDescriptor d) {
        try {
            String raw;
            if (d.getter() != null) {
                raw = d.getter().get();
            } else if (d.file() == null) {
                return d.defaultValue();
            } else {
                raw = PropertiesEditor.read(resolveInside(d.file()), d.key()).orElse(null);
            }
            if (d.unreadable(raw)) unreadable.add(d.id());
            return d.valueOrDefault(raw);
        } catch (IOException | RuntimeException e) {
            errors.add(d.id() + ": " + e.getMessage());
            return d.defaultValue();
        }
    }
}
