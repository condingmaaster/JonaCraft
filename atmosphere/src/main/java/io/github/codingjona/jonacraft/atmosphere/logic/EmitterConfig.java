package io.github.codingjona.jonacraft.atmosphere.logic;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Client switches of the positional emitters, stored as a plain {@code key=value} text file.
 * Parsing never throws: unknown keys, malformed lines and unreadable values fall back to the safe default (on).
 */
public final class EmitterConfig {
    public static final String FILE_NAME = "jonacraft_atmosphere.properties";
    public static final String KEY_MASTER = "enabled";
    public static final String KEY_PARTICLES = "woodpecker_particles";
    public static final String KEY_EMITTER_PREFIX = "emitter.";
    private static final int MAX_TEXT_LENGTH = 16_384;

    private final boolean master;
    private final boolean particles;
    private final Set<EmitterType> enabled;

    private EmitterConfig(boolean master, boolean particles, Set<EmitterType> enabled) {
        this.master = master;
        this.particles = particles;
        this.enabled = enabled;
    }

    public static EmitterConfig defaults() {
        return new EmitterConfig(true, true, EnumSet.allOf(EmitterType.class));
    }

    public static EmitterConfig parse(String text) {
        boolean master = true;
        boolean particles = true;
        EnumSet<EmitterType> enabled = EnumSet.allOf(EmitterType.class);
        if (text == null || text.length() > MAX_TEXT_LENGTH) return defaults();
        for (String raw : text.split("\\R")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("!")) continue;
            int split = line.indexOf('=');
            if (split <= 0) continue;
            String key = line.substring(0, split).trim().toLowerCase(Locale.ROOT);
            Boolean value = bool(line.substring(split + 1));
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
        return new EmitterConfig(master, particles, enabled);
    }

    private static Boolean bool(String raw) {
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "true", "on", "yes", "1" -> Boolean.TRUE;
            case "false", "off", "no", "0" -> Boolean.FALSE;
            default -> null;
        };
    }

    public boolean masterEnabled() { return master; }
    public boolean particlesEnabled() { return particles; }
    public boolean enabled(EmitterType type) { return enabled.contains(type); }
    public int enabledCount() { return enabled.size(); }

    /** Text form that {@link #parse} reads back to an equal configuration. */
    public String toText() {
        StringBuilder out = new StringBuilder();
        out.append("# JonaCraft Atmosphere - positional nature sounds (client only).\n");
        out.append("# Values: true/false. Loudness follows the vanilla Ambient/Environment and Blocks sliders.\n");
        out.append(KEY_MASTER).append('=').append(master).append('\n');
        out.append(KEY_PARTICLES).append('=').append(particles).append('\n');
        for (EmitterType type : EmitterType.values()) {
            out.append(KEY_EMITTER_PREFIX).append(type.key()).append('=').append(enabled(type)).append('\n');
        }
        return out.toString();
    }
}
