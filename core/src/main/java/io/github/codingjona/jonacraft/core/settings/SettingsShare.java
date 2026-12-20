package io.github.codingjona.jonacraft.core.settings;

/**
 * The Fabric object-share contract for settings. Under {@link #KEY} lives a {@code java.util.List} (a
 * {@code CopyOnWriteArrayList}) of {@code Map<String, Object>} descriptors, see {@link SettingDescriptor#fromMap}.
 * A module appends its maps during initialisation: it reads the share, creates and stores the list if absent, then
 * adds. Only JDK types cross the module boundary. Core reads the list when the settings screen opens.
 */
public final class SettingsShare {
    public static final String KEY = "jonacraft_core:settings";

    private SettingsShare() {}
}
