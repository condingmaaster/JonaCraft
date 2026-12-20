package io.github.codingjona.jonacraft.industry.logic;

import java.util.Map;

/**
 * Pure rules for sawdust piling up around a working saw bench.
 *
 * <p>Every {@code logsPerLayer} completed sawing operations one layer is added to one of the eight
 * horizontal neighbours of the bench, chosen round-robin from a cursor so the dust spreads evenly. A
 * neighbour is a candidate when it is free and can carry a pile ({@link #FREE}) or already holds a pile
 * below the cap. Blocked neighbours ({@link #BLOCKED}: any other block, liquids, unsupported air,
 * unloaded chunks) are never touched, so nothing is replaced and nothing spreads beyond the ring.
 */
public final class DebrisRule {
    /** Neighbour value: cannot take dust. Values above zero are the layers of an existing pile. */
    public static final int BLOCKED = -1;
    /** Neighbour value: empty and supported, a new pile of one layer may appear. */
    public static final int FREE = 0;
    public static final int NEIGHBOURS = 8;
    /** Horizontal offsets (x, z) in a fixed clockwise order starting north. */
    public static final int[][] OFFSETS = {{0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}};

    public static final boolean DEFAULT_ACCUMULATION = true;
    public static final int DEFAULT_MAX_LAYERS = 3;
    /** Upper bound of the cap: four layers are half a block, lower than the bench table. */
    public static final int MAX_LAYERS_LIMIT = 4;
    public static final int DEFAULT_LOGS_PER_LAYER = 4;
    public static final int MAX_LOGS_PER_LAYER = 64;
    /** Sawdust dropped per pile layer when a pile is broken (see the block's loot table). */
    public static final int SAWDUST_PER_LAYER = 1;

    /** Sanitized settings from the properties file. */
    public record Settings(boolean accumulation, int maxLayers, int logsPerLayer) {
        public static final Settings DEFAULTS = new Settings(DEFAULT_ACCUMULATION, DEFAULT_MAX_LAYERS, DEFAULT_LOGS_PER_LAYER);

        /** Reads {@code debris.accumulation}, {@code debris.max_layers}, {@code debris.logs_per_layer}; never throws. */
        public static Settings from(Map<String, String> values) {
            boolean accumulation = DEFAULT_ACCUMULATION;
            String flag = values.get("debris.accumulation");
            if (flag != null) {
                String text = flag.trim();
                if (text.equalsIgnoreCase("true")) accumulation = true;
                else if (text.equalsIgnoreCase("false")) accumulation = false;
            }
            return new Settings(accumulation,
                    clamp(number(values.get("debris.max_layers"), DEFAULT_MAX_LAYERS), 1, MAX_LAYERS_LIMIT),
                    clamp(number(values.get("debris.logs_per_layer"), DEFAULT_LOGS_PER_LAYER), 1, MAX_LOGS_PER_LAYER));
        }
    }

    /**
     * Index (0..7) of the neighbour that gets the next layer, searching from {@code cursor}; -1 when every
     * neighbour is blocked or at the cap. {@code neighbours} must hold eight values.
     */
    public static int choose(int[] neighbours, int cursor, int maxLayers) {
        if (neighbours == null || neighbours.length != NEIGHBOURS) return -1;
        int cap = clamp(maxLayers, 1, MAX_LAYERS_LIMIT);
        int start = Math.floorMod(cursor, NEIGHBOURS);
        for (int step = 0; step < NEIGHBOURS; step++) {
            int index = (start + step) % NEIGHBOURS;
            int value = neighbours[index];
            if (value == FREE || (value > 0 && value < cap)) return index;
        }
        return -1;
    }

    /** Layers after one more is added to a neighbour holding {@code value}. */
    public static int grown(int value) { return Math.max(0, value) + 1; }

    private static int number(String text, int fallback) {
        if (text == null) return fallback;
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    public static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }

    private DebrisRule() {}
}
