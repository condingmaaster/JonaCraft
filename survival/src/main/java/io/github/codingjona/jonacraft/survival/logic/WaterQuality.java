package io.github.codingjona.jonacraft.survival.logic;

import java.util.Locale;

/** Quality of a water block or bottle. Deterministic: decided by biome tags, never by chance. */
public enum WaterQuality {
    FRESH, MURKY, SALTY;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** {@code null} for unknown text. */
    public static WaterQuality byId(String id) {
        if (id == null) {
            return null;
        }
        for (WaterQuality q : values()) {
            if (q.id().equals(id.trim().toLowerCase(Locale.ROOT))) {
                return q;
            }
        }
        return null;
    }

    /** Salty wins over murky when a biome is in both tags. */
    public static WaterQuality classify(boolean salty, boolean murky) {
        return salty ? SALTY : murky ? MURKY : FRESH;
    }
}
