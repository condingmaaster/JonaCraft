package io.github.codingjona.jonacraft.combat.logic;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/**
 * Move data: defaults from the bundled {@code jonacraft_combat/moves.properties}, then optional
 * {@code move.<id>.<field>} overrides from the config file. Parsing never throws; bad values keep the default,
 * numbers are clamped to sane ranges.
 */
public final class MoveCatalog {
    public static final String RESOURCE = "/jonacraft_combat/moves.properties";
    private final Map<Move, MoveSpec> specs;
    private final Map<Reaction, Integer> reactionTicks;
    private final Map<Reaction, Float> reactionSlow;
    private final Map<Reaction, Integer> reactionImmunity;

    private MoveCatalog(Map<Move, MoveSpec> specs, Map<Reaction, Integer> reactionTicks,
            Map<Reaction, Float> reactionSlow, Map<Reaction, Integer> reactionImmunity) {
        this.specs = specs;
        this.reactionTicks = reactionTicks;
        this.reactionSlow = reactionSlow;
        this.reactionImmunity = reactionImmunity;
    }

    /**
     * Ticks after the end of a reaction of this kind during which the same mob refuses a new stun or knockdown
     * ({@code reaction.<id>.immunity}, 0 = none); stops chains from locking a mob down for good.
     */
    public int reactionImmunity(Reaction r) {
        return reactionImmunity.getOrDefault(r, 0);
    }

    /** Default duration of a reaction in ticks ({@code reaction.<id>.ticks}). */
    public int reactionTicks(Reaction r) {
        return reactionTicks.getOrDefault(r, 0);
    }

    /** Movement speed removed while the reaction runs, as a fraction 0..1 ({@code reaction.<id>.slow}). */
    public float reactionSlow(Reaction r) {
        return reactionSlow.getOrDefault(r, 0f);
    }

    public MoveSpec get(Move move) {
        return specs.get(move);
    }

    /** Loads the bundled defaults from the classpath (empty properties if the resource is missing). */
    public static Properties bundledDefaults() {
        Properties p = new Properties();
        try (InputStream in = MoveCatalog.class.getResourceAsStream(RESOURCE)) {
            if (in != null) {
                try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    p.load(r);
                }
            }
        } catch (IOException ignored) {
            // fall back to built-in zero values
        }
        return p;
    }

    /**
     * @param defaults  data file keys {@code <id>.<field>}
     * @param overrides config keys {@code move.<id>.<field>} (may be null)
     */
    public static MoveCatalog parse(Properties defaults, Properties overrides) {
        Map<Move, MoveSpec> map = new EnumMap<>(Move.class);
        for (Move m : Move.values()) {
            String id = m.id();
            map.put(m, new MoveSpec(m,
                    integer(defaults, overrides, id, "windup", 0, 0, 200),
                    integer(defaults, overrides, id, "active", 0, 0, 200),
                    integer(defaults, overrides, id, "recovery", 0, 0, 200),
                    integer(defaults, overrides, id, "cooldown", 0, 0, 1200),
                    real(defaults, overrides, id, "cost", 0, 0, 1000),
                    real(defaults, overrides, id, "damage", 0, 0, 100),
                    real(defaults, overrides, id, "mult_min", 1, 0, 10),
                    real(defaults, overrides, id, "mult_max", 1, 0, 10),
                    real(defaults, overrides, id, "knockback", 0, 0, 5),
                    integer(defaults, overrides, id, "stagger", 0, 0, 400),
                    real(defaults, overrides, id, "reach", 3, 0.5f, 6),
                    real(defaults, overrides, id, "exhaustion", 0, 0, 10),
                    text(defaults, overrides, id, "group", id),
                    text(defaults, overrides, id, "react", ""),
                    real(defaults, overrides, id, "turn", 0, 0, 180),
                    real(defaults, overrides, id, "lift", 0, 0, 3),
                    extras(defaults, overrides, id)));
        }
        Map<Reaction, Integer> ticks = new EnumMap<>(Reaction.class);
        Map<Reaction, Float> slow = new EnumMap<>(Reaction.class);
        Map<Reaction, Integer> immunity = new EnumMap<>(Reaction.class);
        for (Reaction r : Reaction.values()) {
            if (r != Reaction.NONE) {
                ticks.put(r, integer(defaults, overrides, "reaction." + r.id(), "ticks", 0, 0, ReactionBook.MAX_TICKS));
                slow.put(r, real(defaults, overrides, "reaction." + r.id(), "slow", 0, 0, 1));
                immunity.put(r, integer(defaults, overrides, "reaction." + r.id(), "immunity", 0, 0, 1200));
            }
        }
        return new MoveCatalog(map, ticks, slow, immunity);
    }

    /** All {@code <id>.x_<name>} numbers (data file, then config overrides); bad numbers are skipped. */
    private static Map<String, Float> extras(Properties d, Properties o, String id) {
        Map<String, Float> out = new TreeMap<>();
        String prefix = id + ".x_";
        for (Properties src : new Properties[] {d, o}) {
            if (src == null) {
                continue;
            }
            String p = src == o ? "move." + prefix : prefix;
            for (String key : src.stringPropertyNames()) {
                if (key.startsWith(p) && key.length() > p.length()) {
                    Float f = parseFloat(src.getProperty(key).trim());
                    if (f != null) {
                        out.put(key.substring(p.length()), Math.max(-1000f, Math.min(100000f, f)));
                    }
                }
            }
        }
        return out;
    }

    private static String raw(Properties d, Properties o, String id, String field) {
        String key = id + "." + field;
        if (o != null) {
            String v = o.getProperty("move." + key);
            if (v != null) {
                return v.trim();
            }
        }
        String v = d.getProperty(key);
        return v == null ? null : v.trim();
    }

    private static int integer(Properties d, Properties o, String id, String field, int fallback, int min, int max) {
        String v = raw(d, o, id, field);
        if (v == null) {
            return fallback;
        }
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(v)));
        } catch (NumberFormatException e) {
            // a broken override falls back to the data-file value
            String dv = d.getProperty(id + "." + field);
            if (dv != null && !dv.trim().equals(v)) {
                try {
                    return Math.max(min, Math.min(max, Integer.parseInt(dv.trim())));
                } catch (NumberFormatException ignored) {
                    return fallback;
                }
            }
            return fallback;
        }
    }

    private static float real(Properties d, Properties o, String id, String field, float fallback, float min, float max) {
        String v = raw(d, o, id, field);
        if (v == null) {
            return fallback;
        }
        Float parsed = parseFloat(v);
        if (parsed == null) {
            String dv = d.getProperty(id + "." + field);
            parsed = dv == null ? null : parseFloat(dv.trim());
        }
        return parsed == null ? fallback : Math.max(min, Math.min(max, parsed));
    }

    private static Float parseFloat(String v) {
        try {
            float f = Float.parseFloat(v);
            return Float.isFinite(f) ? f : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String text(Properties d, Properties o, String id, String field, String fallback) {
        String v = raw(d, o, id, field);
        return v == null || v.isEmpty() ? fallback : v;
    }
}
