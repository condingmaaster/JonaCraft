package io.github.codingjona.jonacraft.atmosphere.logic;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Client settings of the soundscape, stored as a plain {@code key=value} text file: on/off switches of the
 * positional emitters and volume sliders in percent. Immutable; parsing never throws: unknown keys, malformed
 * lines and unreadable values fall back to the defaults, out-of-range volumes are clamped to 0..100.
 */
public final class EmitterConfig {
    public static final String FILE_NAME = "jonacraft_atmosphere.properties";
    public static final String KEY_MASTER = "enabled";
    public static final String KEY_PARTICLES = "woodpecker_particles";
    public static final String KEY_EMITTER_PREFIX = "emitter.";
    public static final String KEY_VOLUME_PREFIX = "volume.";
    public static final int MAX_TEXT_LENGTH = 16_384;

    private static final VolumeGroup[] GROUPS = VolumeGroup.values();

    private final boolean master;
    private final boolean particles;
    private final Set<EmitterType> enabled;
    private final int[] volumes;

    private EmitterConfig(boolean master, boolean particles, Set<EmitterType> enabled, int[] volumes) {
        this.master = master;
        this.particles = particles;
        this.enabled = enabled;
        this.volumes = volumes;
    }

    public static EmitterConfig defaults() {
        return new EmitterConfig(true, true, EnumSet.allOf(EmitterType.class), defaultVolumes());
    }

    private static int[] defaultVolumes() {
        int[] volumes = new int[GROUPS.length];
        for (VolumeGroup group : GROUPS) volumes[group.ordinal()] = group.defaultPercent();
        return volumes;
    }

    public static EmitterConfig parse(String text) {
        boolean master = true;
        boolean particles = true;
        EnumSet<EmitterType> enabled = EnumSet.allOf(EmitterType.class);
        int[] volumes = defaultVolumes();
        if (text == null || text.length() > MAX_TEXT_LENGTH) return defaults();
        for (String raw : text.split("\\R")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("!")) continue;
            int split = line.indexOf('=');
            if (split <= 0) continue;
            String key = line.substring(0, split).trim().toLowerCase(Locale.ROOT);
            String rawValue = line.substring(split + 1);
            if (key.startsWith(KEY_VOLUME_PREFIX)) {
                String name = key.substring(KEY_VOLUME_PREFIX.length());
                Integer percent = percent(rawValue);
                if (percent == null) continue;
                for (VolumeGroup group : GROUPS) {
                    if (group.key().equals(name)) volumes[group.ordinal()] = percent;
                }
                continue;
            }
            Boolean value = bool(rawValue);
            if (value == null) continue;
            if (key.equals(KEY_MASTER)) {
                master = value;
            } else if (key.equals(KEY_PARTICLES)) {
                particles = value;
            } else if (key.startsWith(KEY_EMITTER_PREFIX)) {
                String name = key.substring(KEY_EMITTER_PREFIX.length());
                for (EmitterType type : EmitterType.values()) {
                    if (type.key().equals(name)) {
                        if (value) enabled.add(type); else enabled.remove(type);
                    }
                }
            }
        }
        return new EmitterConfig(master, particles, enabled, volumes);
    }

    private static Boolean bool(String raw) {
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "true", "on", "yes", "1" -> Boolean.TRUE;
            case "false", "off", "no", "0" -> Boolean.FALSE;
            default -> null;
        };
    }

    /** Whole or decimal percent with an optional {@code %}; null when unreadable. Clamped to 0..100. */
    private static Integer percent(String raw) {
        String text = raw.trim();
        if (text.endsWith("%")) text = text.substring(0, text.length() - 1).trim();
        if (text.isEmpty() || text.length() > 12) return null;
        try {
            double value = Double.parseDouble(text);
            if (Double.isNaN(value) || Double.isInfinite(value)) return null;
            return VolumeGroup.clampPercent((int) Math.round(Math.max(-1000.0, Math.min(1000.0, value))));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    public boolean masterEnabled() { return master; }
    public boolean particlesEnabled() { return particles; }
    public boolean enabled(EmitterType type) { return enabled.contains(type); }
    public int enabledCount() { return enabled.size(); }

    /** Slider position of a group, 0..100. */
    public int volumePercent(VolumeGroup group) {
        return volumes[group.ordinal()];
    }

    /** Copy with one slider changed (clamped to 0..100). */
    public EmitterConfig withVolume(VolumeGroup group, int percent) {
        int[] copy = volumes.clone();
        copy[group.ordinal()] = VolumeGroup.clampPercent(percent);
        return new EmitterConfig(master, particles, enabled, copy);
    }

    /** Copy with every slider back at its default; switches are kept. */
    public EmitterConfig withDefaultVolumes() {
        return new EmitterConfig(master, particles, enabled, defaultVolumes());
    }

    /** Slider factor of a group including the master slider, 0..1. */
    public float gain(VolumeGroup group) {
        float own = group == VolumeGroup.MASTER ? 1.0f : volumes[group.ordinal()] / 100.0f;
        return own * volumes[VolumeGroup.MASTER.ordinal()] / 100.0f;
    }

    /**
     * Volume to play with: base x group slider x master slider, clamped to 0..1. The sliders only ever
     * scale down (Minecraft clamps volumes above 1), so base volumes stay authoritative at 100 %.
     */
    public float effectiveVolume(float base, VolumeGroup group) {
        if (!(base > 0.0f)) return 0.0f;                 // also NaN
        return Math.max(0.0f, Math.min(1.0f, Math.min(1.0f, base) * gain(group)));
    }

    /** Text form that {@link #parse} reads back to an equal configuration. */
    public String toText() {
        StringBuilder out = new StringBuilder();
        out.append("# JonaCraft Atmosphere - soundscape settings (client only).\n");
        out.append("# In game: Options > Music & Sounds > JonaCraft Sounds.\n");
        out.append("# Switches: true/false.\n");
        out.append(KEY_MASTER).append('=').append(master).append('\n');
        out.append(KEY_PARTICLES).append('=').append(particles).append('\n');
        for (EmitterType type : EmitterType.values()) {
            out.append(KEY_EMITTER_PREFIX).append(type.key()).append('=').append(enabled(type)).append('\n');
        }
        out.append("# Volumes: 0-100 percent. They scale down on top of the vanilla Ambient/Environment and Blocks sliders.\n");
        for (VolumeGroup group : GROUPS) {
            out.append(KEY_VOLUME_PREFIX).append(group.key()).append('=').append(volumes[group.ordinal()]).append('\n');
        }
        return out.toString();
    }
}
