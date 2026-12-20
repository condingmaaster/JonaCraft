package io.github.codingjona.jonacraft.building.logic;

import java.util.Properties;

/** Dependency-free rules of flush floor coverings ("covered blocks"). */
public final class FlushRules {
    private static final double EPS = 1.0E-6;
    /** Thickest covering accepted (a quarter block); anything thicker is not a floor covering. */
    public static final double MAX_THICKNESS = 0.25;

    private FlushRules() {
    }

    /** Covering families with their own config switch. */
    public enum Family {
        CARPET, MOSS, PANEL
    }

    /** Why a block can or can not be covered. */
    public enum Verdict {
        OK, AIR, ALREADY_COVERED, HAS_BLOCK_ENTITY, NOT_FULL_COLLISION, NOT_OCCLUDING, NEVER_COVER_TAG, FALLING,
        RANDOM_TICKS, UNBREAKABLE, BOSS_IMMUNE, TOO_BLAST_RESISTANT
    }

    /**
     * Highest explosion resistance an original may have: the covered block's own (stone, 6). Vanilla has no
     * position-aware explosion-resistance hook ({@code ExplosionDamageCalculator.getBlockExplosionResistance} asks
     * {@code Block.getExplosionResistance()} without a position), so the covered block can not delegate it; refusing
     * anything stronger guarantees a covering never weakens a floor against explosions.
     */
    public static final double MAX_BLAST_RESISTANCE = 6.0;

    /**
     * Eligibility of the block that would be covered, short form without blast, boss and tag-allow information (kept for
     * the simple cases of the self-test).
     */
    public static Verdict decide(boolean air, boolean alreadyCovered, boolean hasBlockEntity, boolean fullCollision,
            boolean occludes, boolean neverTag, boolean falling, boolean randomTicks) {
        return decide(air, alreadyCovered, hasBlockEntity, fullCollision, occludes, neverTag, falling, randomTicks,
                false, false, 0);
    }

    /** Full eligibility without an allow tag ({@code alwaysTag = false}). */
    public static Verdict decide(boolean air, boolean alreadyCovered, boolean hasBlockEntity, boolean fullCollision,
            boolean occludes, boolean neverTag, boolean falling, boolean randomTicks, boolean unbreakable,
            boolean bossImmune, double blastResistance) {
        return decide(air, alreadyCovered, hasBlockEntity, fullCollision, occludes, neverTag, false, falling,
                randomTicks, unbreakable, bossImmune, blastResistance);
    }

    /**
     * Eligibility of the block that would be covered. Two kinds of rules:
     * <ul>
     *   <li><b>hard physical rules</b>, never waived: not air, not already covered, no block entity, full collision
     *       cube, not unbreakable, not in {@code minecraft:dragon_immune} / {@code minecraft:wither_immune}, explosion
     *       resistance at most {@link #MAX_BLAST_RESISTANCE} (a covering must never strip protection), and not in the
     *       deny tag {@code jonacraft_building:never_cover} (deny wins over everything);</li>
     *   <li><b>soft rules</b>, waived only by the allow tag {@code jonacraft_building:always_cover}: occluding (a
     *       non-occluding original such as glass needs the see-through covered block), not falling, not randomly
     *       ticking (their behaviour lives in the original block, which the covered block replaces; the allow tag lists
     *       the blocks where pausing it while covered is acceptable).</li>
     * </ul>
     */
    public static Verdict decide(boolean air, boolean alreadyCovered, boolean hasBlockEntity, boolean fullCollision,
            boolean occludes, boolean neverTag, boolean alwaysTag, boolean falling, boolean randomTicks,
            boolean unbreakable, boolean bossImmune, double blastResistance) {
        if (air) {
            return Verdict.AIR;
        }
        if (alreadyCovered) {
            return Verdict.ALREADY_COVERED;
        }
        if (hasBlockEntity) {
            return Verdict.HAS_BLOCK_ENTITY;
        }
        if (!fullCollision) {
            return Verdict.NOT_FULL_COLLISION;
        }
        if (neverTag) {
            return Verdict.NEVER_COVER_TAG;
        }
        if (!occludes && !alwaysTag) {
            return Verdict.NOT_OCCLUDING;
        }
        if (falling && !alwaysTag) {
            return Verdict.FALLING;
        }
        if (randomTicks && !alwaysTag) {
            return Verdict.RANDOM_TICKS;
        }
        if (unbreakable) {
            return Verdict.UNBREAKABLE;
        }
        if (bossImmune) {
            return Verdict.BOSS_IMMUNE;
        }
        if (!(blastResistance <= MAX_BLAST_RESISTANCE + EPS)) {
            return Verdict.TOO_BLAST_RESISTANT;
        }
        return Verdict.OK;
    }

    /**
     * Covering family from the covering block's id; {@code null} when it is not a covering. Carpets are recognised by
     * the {@code minecraft:wool_carpets} tag, the moss carpet by id, JonaCraft laminate panels by id pattern (no
     * compile dependency on the furniture module).
     */
    public static Family family(String namespace, String path, boolean inWoolCarpets) {
        if (inWoolCarpets) {
            return Family.CARPET;
        }
        if ("minecraft".equals(namespace) && "moss_carpet".equals(path)) {
            return Family.MOSS;
        }
        if ("jonacraft_furniture".equals(namespace) && path.endsWith("laminated_pressboard_panel")) {
            return Family.PANEL;
        }
        return null;
    }

    /**
     * One-time light correction: the light level a covered block's state must carry for an original that emits
     * {@code emission}, or -1 when {@code stateLight} is already right. Covered blocks saved before the {@code light}
     * property existed load with 0 and would stop glowing.
     */
    public static int correctedLight(int stateLight, int emission) {
        int wanted = Math.max(0, Math.min(15, emission));
        return wanted == stateLight ? -1 : wanted;
    }

    /**
     * Thickness of a floor covering from its shape boxes ({@code minX, minY, minZ, maxX, maxY, maxZ}, block units):
     * the boxes must start at the floor and together span the whole 1×1 footprint at their common height. Returns
     * {@code NaN} for anything that is not a flat full-footprint layer between 0 and {@link #MAX_THICKNESS}.
     */
    public static double thickness(double[][] boxes) {
        if (boxes.length == 0) {
            return Double.NaN;
        }
        double top = boxes[0][4];
        double area = 0;
        for (double[] b : boxes) {
            if (Math.abs(b[1]) > EPS || Math.abs(b[4] - top) > EPS) {
                return Double.NaN;
            }
            area += (b[3] - b[0]) * (b[5] - b[2]);
        }
        if (Math.abs(area - 1.0) > EPS || top <= EPS || top > MAX_THICKNESS + EPS) {
            return Double.NaN;
        }
        return top;
    }

    /**
     * Affine coefficients {a, b, c} with value = a·s + b·y + c through three non-collinear vertices of the quad,
     * {@code null} when all choices are degenerate.
     */
    public static float[] affineFit(float[] s, float[] y, float[] val) {
        int[][] triples = {{0, 1, 2}, {0, 1, 3}, {0, 2, 3}, {1, 2, 3}};
        for (int[] t : triples) {
            int i = t[0], j = t[1], k = t[2];
            float det = s[i] * (y[j] - y[k]) - y[i] * (s[j] - s[k]) + (s[j] * y[k] - s[k] * y[j]);
            if (Math.abs(det) < 1.0E-7f) {
                continue;
            }
            float a = (val[i] * (y[j] - y[k]) - y[i] * (val[j] - val[k]) + (val[j] * y[k] - val[k] * y[j])) / det;
            float b = (s[i] * (val[j] - val[k]) - val[i] * (s[j] - s[k]) + (s[j] * val[k] - s[k] * val[j])) / det;
            float c = (s[i] * (y[j] * val[k] - y[k] * val[j]) - y[i] * (s[j] * val[k] - s[k] * val[j])
                    + val[i] * (s[j] * y[k] - s[k] * y[j])) / det;
            return new float[] {a, b, c};
        }
        return null;
    }

    /** Settings under {@code flush_floor.*} in {@code config/jonacraft_building.properties}. */
    public record Config(boolean enabled, boolean carpet, boolean moss, boolean panel) {
        public static final Config DEFAULTS = new Config(true, true, true, true);

        public static Config parse(Properties p) {
            Config d = DEFAULTS;
            return new Config(
                    BuildingConfig.bool(p, "flush_floor.enabled", d.enabled),
                    BuildingConfig.bool(p, "flush_floor.carpet", d.carpet),
                    BuildingConfig.bool(p, "flush_floor.moss_carpet", d.moss),
                    BuildingConfig.bool(p, "flush_floor.laminate_panel", d.panel));
        }

        /** Whether NEW covered blocks of this family may be created. Existing ones always keep working. */
        public boolean allows(Family family) {
            if (!enabled || family == null) {
                return false;
            }
            return switch (family) {
                case CARPET -> carpet;
                case MOSS -> moss;
                case PANEL -> panel;
            };
        }

        public String toFileText() {
            return "# Flush floor coverings: a carpet or laminate panel placed on top of a full block becomes part of\n"
                    + "# that block (one full block high in total). Sneak while placing for the vanilla carpet on top.\n"
                    + "# false = no new covered blocks; existing ones keep working.\n"
                    + "flush_floor.enabled=" + enabled + "\n"
                    + "flush_floor.carpet=" + carpet + "\n"
                    + "flush_floor.moss_carpet=" + moss + "\n"
                    + "flush_floor.laminate_panel=" + panel + "\n";
        }
    }
}
