package io.github.codingjona.jonacraft.terra;

import java.util.List;

/** Namespaced ids owned by the Terra module. Pure Java so tests can check resources against them. */
public final class TerraIds {
    public static final String MOD_ID = BiomeSelector.NAMESPACE;

    public static final String MAPLE_LOG = "maple_log";
    public static final String STRIPPED_MAPLE_LOG = "stripped_maple_log";
    public static final String MAPLE_WOOD = "maple_wood";
    public static final String MAPLE_PLANKS = "maple_planks";
    public static final String RED_MAPLE_LEAVES = "red_maple_leaves";
    public static final String ORANGE_MAPLE_LEAVES = "orange_maple_leaves";
    public static final String GOLDEN_MAPLE_LEAVES = "golden_maple_leaves";
    public static final String MAPLE_SAPLING = "maple_sapling";
    public static final String FALLEN_MAPLE_LEAVES = "fallen_maple_leaves";

    /** Blocks with an axis property (pillar block states). */
    public static final List<String> PILLARS = List.of(MAPLE_LOG, STRIPPED_MAPLE_LOG, MAPLE_WOOD);
    /** Leaf blocks, one per autumn tone. */
    public static final List<String> LEAVES = List.of(RED_MAPLE_LEAVES, ORANGE_MAPLE_LEAVES, GOLDEN_MAPLE_LEAVES);
    /** Every path registered as a block; each also has a block item of the same path. */
    public static final List<String> BLOCKS = List.of(MAPLE_LOG, STRIPPED_MAPLE_LOG, MAPLE_WOOD, MAPLE_PLANKS,
            RED_MAPLE_LEAVES, ORANGE_MAPLE_LEAVES, GOLDEN_MAPLE_LEAVES, MAPLE_SAPLING, FALLEN_MAPLE_LEAVES);

    /** Configured features grown by the maple sapling: the usual tree and the rarer bigger one. */
    public static final String SAPLING_TREE = "maple_sapling_small";
    public static final String SAPLING_SECONDARY_TREE = "maple_sapling_medium";

    public static String id(String path) { return MOD_ID + ":" + path; }

    private TerraIds() {}
}
