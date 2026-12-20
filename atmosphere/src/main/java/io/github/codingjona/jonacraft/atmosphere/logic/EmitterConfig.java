package io.github.codingjona.jonacraft.atmosphere.logic;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Client settings of the soundscape, stored as a plain {@code key=value} text file: on/off switches of the
 * positional emitters and volume sliders in percent. Immutable; parsing never throws: unknown keys, malformed
 * lines and unreadable values fall back to the defaults, out-of-range volumes are clamped to 0..100.
 * <p>
 * Emitter switches have three states: {@code true}, {@code false} or {@code auto} (also: key absent). An
 * explicit {@code true}/{@code false} always wins; {@code auto} follows {@link #defaultEnabled}, which hands a
 * voice over to the Wildlife mod once that mod plays it from a real animal.
 */
public final class EmitterConfig {
    public static final String FILE_NAME = "jonacraft_atmosphere.properties";
    public static final String KEY_MASTER = "enabled";
    public static final String KEY_PARTICLES = "woodpecker_particles";
    /** Feature switches of the Highlands nature sounds (plain true/false, default true). */
    public static final String KEY_STREAMS = "streams";
    public static final String KEY_MOUNTAIN_WIND = "mountain_wind";
    public static final String KEY_MEADOW_LIFE = "meadow_life";
    public static final String KEY_EMITTER_PREFIX = "emitter.";
    public static final String KEY_VOLUME_PREFIX = "volume.";
    public static final String KEY_FORMAT = "format";
    public static final String VALUE_AUTO = "auto";
    /** Files without {@code format=2} were written before {@code auto} existed, see {@link #parse(String, boolean)}. */
    public static final int FORMAT = 2;
    public static final int MAX_TEXT_LENGTH = 16_384;
    /** Optional mod whose animals sing with this module's voice sound events from their own position. */
    public static final String WILDLIFE_MOD_ID = "jonacraft_wildlife";
    /**
     * Voices that Wildlife plays from a real entity. Only the songbird exists as an animal so far; add
     * OWL, RAVEN or WOODPECKER here when Wildlife ships them and their block-anchored emitter goes to "off
     * unless explicitly enabled" without any other change.
     */
    public static final Set<EmitterType> WILDLIFE_BIRD_KINDS = Collections.unmodifiableSet(EnumSet.of(EmitterType.SONGBIRD));

    private static final VolumeGroup[] GROUPS = VolumeGroup.values();

    private final boolean master;
    private final boolean particles;
    private final boolean streams;
    private final boolean mountainWind;
    private final boolean meadowLife;
    /** Explicit switches only; a missing entry means "auto". Never modified after construction. */
    private final Map<EmitterType, Boolean> explicit;
    private final int[] volumes;
    private final boolean wildlifePresent;
    private final boolean legacyFormat;

    private EmitterConfig(boolean master, boolean particles, boolean streams, boolean mountainWind, boolean meadowLife,
                          Map<EmitterType, Boolean> explicit, int[] volumes, boolean wildlifePresent, boolean legacyFormat) {
        this.master = master;
        this.particles = particles;
        this.streams = streams;
        this.mountainWind = mountainWind;
        this.meadowLife = meadowLife;
        this.explicit = explicit;
        this.volumes = volumes;
        this.wildlifePresent = wildlifePresent;
        this.legacyFormat = legacyFormat;
    }

    /**
     * Whether an emitter without an explicit switch plays: always, except for voices that a present Wildlife
     * mod plays itself from a real animal (otherwise the voice would be heard twice).
     */
    public static boolean defaultEnabled(EmitterType type, boolean wildlifePresent, Set<EmitterType> wildlifeBirdKinds) {
        return !(wildlifePresent && wildlifeBirdKinds.contains(type));
    }

    /** Defaults without the Wildlife mod. */
    public static EmitterConfig defaults() {
        return defaults(false);
    }

    public static EmitterConfig defaults(boolean wildlifePresent) {
        return new EmitterConfig(true, true, true, true, true, new EnumMap<>(EmitterType.class), defaultVolumes(),
                wildlifePresent, false);
    }

    private static int[] defaultVolumes() {
        int[] volumes = new int[GROUPS.length];
        for (VolumeGroup group : GROUPS) volumes[group.ordinal()] = group.defaultPercent();
        return volumes;
    }

    /** Parses without the Wildlife mod. */
    public static EmitterConfig parse(String text) {
        return parse(text, false);
    }

    /**
     * Parses the settings file. Files without {@code format=2} come from versions that wrote
     * {@code emitter.<name>=true} for every emitter as the default; there {@code true} cannot be told apart
     * from "never touched" and is read as {@code auto}, while {@code false} stays an explicit choice.
     */
    public static EmitterConfig parse(String text, boolean wildlifePresent) {
        boolean master = true;
        boolean particles = true;
        boolean streams = true;
        boolean mountainWind = true;
        boolean meadowLife = true;
        int format = 1;
        EnumMap<EmitterType, Boolean> explicit = new EnumMap<>(EmitterType.class);
        int[] volumes = defaultVolumes();
        if (text == null || text.length() > MAX_TEXT_LENGTH) return defaults(wildlifePresent);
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
            if (key.equals(KEY_FORMAT)) {
                Integer number = percent(rawValue);          // small whole number, same tolerant reader
                if (number != null) format = number;
                continue;
            }
            boolean auto = rawValue.trim().equalsIgnoreCase(VALUE_AUTO);
            Boolean value = bool(rawValue);
            if (key.startsWith(KEY_EMITTER_PREFIX)) {
                if (value == null && !auto) continue;
                String name = key.substring(KEY_EMITTER_PREFIX.length());
                for (EmitterType type : EmitterType.values()) {
                    if (type.key().equals(name)) {
                        if (auto) explicit.remove(type); else explicit.put(type, value);
                    }
                }
                continue;
            }
            if (value == null) continue;
            if (key.equals(KEY_MASTER)) {
                master = value;
            } else if (key.equals(KEY_PARTICLES)) {
                particles = value;
            } else if (key.equals(KEY_STREAMS)) {
                streams = value;
            } else if (key.equals(KEY_MOUNTAIN_WIND)) {
                mountainWind = value;
            } else if (key.equals(KEY_MEADOW_LIFE)) {
                meadowLife = value;
            }
        }
        boolean legacy = format < FORMAT;
        if (legacy) explicit.values().removeIf(Boolean.TRUE::equals);
        return new EmitterConfig(master, particles, streams, mountainWind, meadowLife, explicit, volumes, wildlifePresent, legacy);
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
    /** Stream babble and waterfall rush near moving water (the master switch also applies). */
    public boolean streamsEnabled() { return streams; }
    /** Wind bed on ridges and peaks (the master switch also applies). */
    public boolean mountainWindEnabled() { return mountainWind; }
    /** Grasshoppers and crickets in sheltered grass (the master switch also applies). */
    public boolean meadowLifeEnabled() { return meadowLife; }

    /** Effective switch: the explicit setting if there is one, otherwise {@link #defaultEnabled}. */
    public boolean enabled(EmitterType type) {
        Boolean choice = explicit.get(type);
        return choice != null ? choice : defaultEnabled(type, wildlifePresent, WILDLIFE_BIRD_KINDS);
    }

    /** The explicit switch from the file, or null for "auto" (absent or {@code auto}). */
    public Boolean explicit(EmitterType type) { return explicit.get(type); }

    public int enabledCount() {
        int count = 0;
        for (EmitterType type : EmitterType.values()) if (enabled(type)) count++;
        return count;
    }

    /** True when the Wildlife mod was present when these settings were read. */
    public boolean wildlifePresent() { return wildlifePresent; }

    /** True when the parsed file had no {@code format=2} line; the client then rewrites it once. */
    public boolean legacyFormat() { return legacyFormat; }

    /** Slider position of a group, 0..100. */
    public int volumePercent(VolumeGroup group) {
        return volumes[group.ordinal()];
    }

    /** Copy with one slider changed (clamped to 0..100). */
    public EmitterConfig withVolume(VolumeGroup group, int percent) {
        int[] copy = volumes.clone();
        copy[group.ordinal()] = VolumeGroup.clampPercent(percent);
        return new EmitterConfig(master, particles, streams, mountainWind, meadowLife, explicit, copy, wildlifePresent,
                legacyFormat);
    }

    /** Value of one of the five plain switches by its file key, or null for an unknown key. */
    public Boolean flag(String key) {
        return switch (key) {
            case KEY_MASTER -> master;
            case KEY_PARTICLES -> particles;
            case KEY_STREAMS -> streams;
            case KEY_MOUNTAIN_WIND -> mountainWind;
            case KEY_MEADOW_LIFE -> meadowLife;
            default -> null;
        };
    }

    /** Copy with one of the five plain switches changed (settings screen); unknown key: this configuration. */
    public EmitterConfig withFlag(String key, boolean value) {
        return switch (key) {
            case KEY_MASTER -> new EmitterConfig(value, particles, streams, mountainWind, meadowLife, explicit, volumes,
                    wildlifePresent, legacyFormat);
            case KEY_PARTICLES -> new EmitterConfig(master, value, streams, mountainWind, meadowLife, explicit, volumes,
                    wildlifePresent, legacyFormat);
            case KEY_STREAMS -> new EmitterConfig(master, particles, value, mountainWind, meadowLife, explicit, volumes,
                    wildlifePresent, legacyFormat);
            case KEY_MOUNTAIN_WIND -> new EmitterConfig(master, particles, streams, value, meadowLife, explicit, volumes,
                    wildlifePresent, legacyFormat);
            case KEY_MEADOW_LIFE -> new EmitterConfig(master, particles, streams, mountainWind, value, explicit, volumes,
                    wildlifePresent, legacyFormat);
            default -> this;
        };
    }

    /** Copy with every slider back at its default; switches are kept. */
    public EmitterConfig withDefaultVolumes() {
        return new EmitterConfig(master, particles, streams, mountainWind, meadowLife, explicit, defaultVolumes(),
                wildlifePresent, legacyFormat);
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
        out.append("# Switches: true/false. Emitters also take auto (the default): on, except for animal voices\n");
        out.append("# that the JonaCraft Wildlife mod plays from a real animal when it is installed (currently: songbird).\n");
        out.append("# true or false always wins over auto.\n");
        out.append(KEY_FORMAT).append('=').append(FORMAT).append('\n');
        out.append(KEY_MASTER).append('=').append(master).append('\n');
        out.append(KEY_PARTICLES).append('=').append(particles).append('\n');
        out.append("# Highlands nature sounds: streams and waterfalls, wind on ridges and peaks, meadow insects.\n");
        out.append(KEY_STREAMS).append('=').append(streams).append('\n');
        out.append(KEY_MOUNTAIN_WIND).append('=').append(mountainWind).append('\n');
        out.append(KEY_MEADOW_LIFE).append('=').append(meadowLife).append('\n');
        for (EmitterType type : EmitterType.values()) {
            out.append(KEY_EMITTER_PREFIX).append(type.key()).append('=')
                    .append(explicit.containsKey(type) ? explicit.get(type).toString() : VALUE_AUTO).append('\n');
        }
        out.append("# Volumes: 0-100 percent. They scale down on top of the vanilla Ambient/Environment and Blocks sliders.\n");
        for (VolumeGroup group : GROUPS) {
            out.append(KEY_VOLUME_PREFIX).append(group.key()).append('=').append(volumes[group.ordinal()]).append('\n');
        }
        return out.toString();
    }
}
