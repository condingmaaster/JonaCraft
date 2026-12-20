package io.github.codingjona.jonacraft.terra;

import java.util.ArrayList;
import java.util.List;

/** Namespaced ids owned by the Terra module. Pure Java so tests can check resources against them. */
public final class TerraIds {
    public static final String MOD_ID = BiomeSelector.NAMESPACE;

    /**
     * Block paths of one wood family. The thirteen wood blocks follow the vanilla naming scheme; leaves,
     * sapling and extra blocks differ per family.
     *
     * @param name    wood name used in every path, for example {@code maple}
     * @param leaves  leaf blocks of this tree, all dropping {@code sapling}
     * @param sapling sapling block
     * @param extras  further blocks belonging to the family (not wood, not leaves)
     */
    public record Wood(String name, List<String> leaves, String sapling, List<String> extras) {
        public Wood {
            if (!name.matches("[a-z]{3,16}")) throw new IllegalArgumentException("Invalid wood name: " + name);
            leaves = List.copyOf(leaves);
            extras = List.copyOf(extras);
        }

        public String log() { return name + "_log"; }
        public String strippedLog() { return "stripped_" + name + "_log"; }
        public String wood() { return name + "_wood"; }
        public String strippedWood() { return "stripped_" + name + "_wood"; }
        public String planks() { return name + "_planks"; }
        public String stairs() { return name + "_stairs"; }
        public String slab() { return name + "_slab"; }
        public String fence() { return name + "_fence"; }
        public String fenceGate() { return name + "_fence_gate"; }
        public String door() { return name + "_door"; }
        public String trapdoor() { return name + "_trapdoor"; }
        public String pressurePlate() { return name + "_pressure_plate"; }
        public String button() { return name + "_button"; }
        /** Standing sign block; also the path of the sign item. */
        public String sign() { return name + "_sign"; }
        public String wallSign() { return name + "_wall_sign"; }
        /** Ceiling hanging sign block; also the path of the hanging sign item. */
        public String hangingSign() { return name + "_hanging_sign"; }
        public String wallHangingSign() { return name + "_wall_hanging_sign"; }
        /** Path of the block and item tag holding the four log-like blocks. */
        public String logsTag() { return name + "_logs"; }

        /** Blocks with an axis property, in the order used by the {@code <name>_logs} tag. */
        public List<String> pillars() { return List.of(log(), wood(), strippedLog(), strippedWood()); }

        /** The thirteen wood blocks in creative-tab order (same order as the vanilla wood sets). */
        public List<String> woodBlocks() {
            return List.of(log(), wood(), strippedLog(), strippedWood(), planks(), stairs(), slab(), fence(),
                    fenceGate(), door(), trapdoor(), pressurePlate(), button());
        }

        /**
         * The four sign blocks. They are not part of {@link #blocks()}: a sign item places either its
         * standing or its wall block, so the wall blocks have no item or model of their own.
         */
        public List<String> signBlocks() { return List.of(sign(), wallSign(), hangingSign(), wallHangingSign()); }

        /** The two sign items, named like the standing sign and the ceiling hanging sign block. */
        public List<String> signItems() { return List.of(sign(), hangingSign()); }

        /** Every block of the family with a block item of its own: wood blocks, leaves, sapling, extras. */
        public List<String> blocks() {
            List<String> all = new ArrayList<>(woodBlocks());
            all.addAll(leaves);
            all.add(sapling);
            all.addAll(extras);
            return List.copyOf(all);
        }
    }

    public static final String MAPLE_LOG = "maple_log";
    public static final String STRIPPED_MAPLE_LOG = "stripped_maple_log";
    public static final String MAPLE_WOOD = "maple_wood";
    public static final String MAPLE_PLANKS = "maple_planks";
    public static final String RED_MAPLE_LEAVES = "red_maple_leaves";
    public static final String ORANGE_MAPLE_LEAVES = "orange_maple_leaves";
    public static final String GOLDEN_MAPLE_LEAVES = "golden_maple_leaves";
    public static final String MAPLE_SAPLING = "maple_sapling";
    public static final String FALLEN_MAPLE_LEAVES = "fallen_maple_leaves";

    public static final Wood MAPLE = new Wood("maple",
            List.of(RED_MAPLE_LEAVES, ORANGE_MAPLE_LEAVES, GOLDEN_MAPLE_LEAVES), MAPLE_SAPLING,
            List.of(FALLEN_MAPLE_LEAVES));

    public static final String REDWOOD_LEAVES = "redwood_leaves";
    public static final String REDWOOD_SAPLING = "redwood_sapling";

    public static final Wood REDWOOD = new Wood("redwood", List.of(REDWOOD_LEAVES), REDWOOD_SAPLING, List.of());

    /** Every wood family, in registration order. */
    public static final String LARCH_LEAVES = "larch_leaves";
    public static final String LARCH_SAPLING = "larch_sapling";

    public static final Wood LARCH = new Wood("larch", List.of(LARCH_LEAVES), LARCH_SAPLING, List.of());

    public static final String ALDER_LEAVES = "alder_leaves";
    public static final String ALDER_SAPLING = "alder_sapling";

    /** Alder of the valley floodplain: dark bark, orange-red heartwood, round leaves with small cones. */
    public static final Wood ALDER = new Wood("alder", List.of(ALDER_LEAVES), ALDER_SAPLING, List.of());

    public static final List<Wood> WOODS = List.of(MAPLE, REDWOOD, LARCH, ALDER);

    /** Blocks with an axis property (pillar block states). */
    public static final List<String> PILLARS = WOODS.stream().flatMap(wood -> wood.pillars().stream()).toList();
    /** Leaf blocks of every family. */
    public static final List<String> LEAVES = WOODS.stream().flatMap(wood -> wood.leaves().stream()).toList();
    /** Sapling blocks of every family. */
    public static final List<String> SAPLINGS = WOODS.stream().map(Wood::sapling).toList();
    /** Blocks of the wood families that have a block item of the same path (signs are separate). */
    public static final List<String> WOOD_BLOCKS = WOODS.stream().flatMap(wood -> wood.blocks().stream()).toList();

    public static final String GENTIAN = "gentian";
    public static final String EDELWEISS = "edelweiss";
    public static final String ALPINE_ASTER = "alpine_aster";
    public static final String ALPINE_GRASS = "alpine_grass";
    public static final String TALL_ALPINE_GRASS = "tall_alpine_grass";
    public static final String MOUNTAIN_HEATHER = "mountain_heather";
    public static final String LICHEN_STONE = "lichen_stone";
    /** Floodplain and stream bank plants: a waterline sedge and two wet-meadow flowers. */
    public static final String SEDGE = "sedge";
    public static final String MARSH_MARIGOLD = "marsh_marigold";
    public static final String MEADOWSWEET = "meadowsweet";
    /** The plants of the valley floodplain and the stream banks (the others are alpine). */
    public static final List<String> VALLEY_PLANTS = List.of(SEDGE, MARSH_MARIGOLD, MEADOWSWEET);

    /** Small alpine flowers (vanilla {@code small_flowers} tag, dye recipes, suspicious stew). */
    public static final List<String> FLOWERS = List.of(GENTIAN, EDELWEISS, ALPINE_ASTER, MARSH_MARIGOLD, MEADOWSWEET);
    /** Two blocks high; the block state has a {@code half} property and the item shows the upper half. */
    public static final List<String> DOUBLE_PLANTS = List.of(TALL_ALPINE_GRASS, "tall_glowcap");
    /** Plants drawn as a cross of two flat cutout textures, in registration order. */
    public static final List<String> PLANTS = List.of(GENTIAN, EDELWEISS, ALPINE_ASTER, ALPINE_GRASS,
            TALL_ALPINE_GRASS, MOUNTAIN_HEATHER, SEDGE, MARSH_MARIGOLD, MEADOWSWEET);
    /** Plants that drop only when cut with shears. */
    public static final List<String> SHEARED = List.of(ALPINE_GRASS, TALL_ALPINE_GRASS, SEDGE);
    /** Double plant and the single block it drops (two of them). */
    public static final java.util.Map<String, String> SHORT_FORMS = java.util.Map.of(TALL_ALPINE_GRASS, ALPINE_GRASS);
    /** Plain full cubes mined with a pickaxe. */
    public static final String CRYSTAL_BLOCK = "crystal_block";
    public static final String CRYSTAL_LAMP = "crystal_lamp";
    public static final String CITRINE_BLOCK = "citrine_block";
    public static final List<String> STONES = List.of(LICHEN_STONE, CRYSTAL_BLOCK, CRYSTAL_LAMP, CITRINE_BLOCK);
    /** Models of the lichen stone; its block state picks one at random. */
    public static final List<String> LICHEN_STONE_MODELS = List.of(LICHEN_STONE, "lichen_stone_pale",
            "lichen_stone_crusted");

    /**
     * Rounded river pebbles on stream banks: one to three stones per block ({@code pebbles} property), stacked by
     * using more on the block like sea pickles, waterloggable, dropping one item per stone.
     */
    public static final String RIVER_PEBBLES = "river_pebbles";
    public static final List<String> PEBBLES = List.of(RIVER_PEBBLES);

    public static final String GLOWCAP_MUSHROOM = "glowcap_mushroom";
    public static final String TALL_GLOWCAP = "tall_glowcap";
    /** Glowing cave mushrooms: cross models like the alpine plants, but growing on any solid block. */
    public static final List<String> CAVE_PLANTS = List.of(GLOWCAP_MUSHROOM, TALL_GLOWCAP);
    public static final String BLUE_CRYSTAL_CLUSTER = "blue_crystal_cluster";
    public static final String VIOLET_CRYSTAL_CLUSTER = "violet_crystal_cluster";
    /** Directional crystal clusters (six facings, like the vanilla amethyst cluster). */
    public static final List<String> CLUSTERS = List.of(BLUE_CRYSTAL_CLUSTER, VIOLET_CRYSTAL_CLUSTER);
    /** Citrine clusters in three sizes (smallest first): six facings, grown on cave walls by the grotto feature. */
    public static final List<String> CITRINE_CLUSTERS = List.of("small_citrine_cluster", "medium_citrine_cluster",
            "large_citrine_cluster");

    public static final String CRYSTAL_SHARD = "crystal_shard";
    public static final String GLOWCAP_STEW = "glowcap_stew";
    public static final String CITRINE_SHARD = "citrine_shard";
    /** Items that are not block items. */
    public static final List<String> ITEMS = List.of(CRYSTAL_SHARD, GLOWCAP_STEW, CITRINE_SHARD);
    /** Placed features of the underground decoration step, in the order every biome lists them. */
    public static final List<String> CAVE_FEATURES = List.of("glowcap_patch", "crystal_patch_floor",
            "crystal_patch_ceiling");
    /** Feature type (registered in code) and configured/placed feature of the Highlands mountain streams. */
    public static final String STREAM_FEATURE_TYPE = "mountain_stream";
    public static final String STREAM_FEATURE = "mountain_stream";
    /** Feature type and configured/placed feature of the citrine grottos (clusters on cave walls). */
    public static final String CRYSTAL_FEATURE_TYPE = "cave_crystals";
    public static final String CRYSTAL_FEATURE = "citrine_grotto";
    /** Feature types registered in code; configured features may use them as {@code type}. */
    public static final List<String> FEATURE_TYPES = List.of(STREAM_FEATURE_TYPE, CRYSTAL_FEATURE_TYPE);
    /** Placed features added to biomes by code (every overworld biome, inert outside the Highlands preset). */
    public static final List<String> CODE_FEATURES = List.of(STREAM_FEATURE, CRYSTAL_FEATURE);
    /** Dye recipes {@code <dye>_dye_from_<plant>}: plant path and vanilla dye colour. */
    public static final java.util.Map<String, String> DYES = java.util.Map.of(GENTIAN, "blue", EDELWEISS, "white",
            ALPINE_ASTER, "purple", MOUNTAIN_HEATHER, "pink", "glowcap_mushroom", "cyan", MARSH_MARIGOLD, "yellow",
            MEADOWSWEET, "white");

    /** Every path registered as a block with a plain block item of the same path (signs are separate). */
    public static final List<String> BLOCKS = java.util.stream.Stream.of(WOOD_BLOCKS, PLANTS, STONES, CAVE_PLANTS,
                    CLUSTERS, CITRINE_CLUSTERS, PEBBLES)
            .flatMap(List::stream).toList();
    /** Sign blocks of every family: standing, wall, ceiling hanging and wall hanging. */
    public static final List<String> SIGN_BLOCKS = WOODS.stream().flatMap(wood -> wood.signBlocks().stream()).toList();
    /** Sign items of every family; each is also the path of the block it places on the floor or ceiling. */
    public static final List<String> SIGN_ITEMS = WOODS.stream().flatMap(wood -> wood.signItems().stream()).toList();

    /** Configured features grown by the maple sapling: the usual tree and the rarer bigger one. */
    public static final String SAPLING_TREE = "maple_sapling_small";
    public static final String SAPLING_SECONDARY_TREE = "maple_sapling_medium";

    /** Configured features grown by the redwood sapling: one sapling, and a 2x2 square of saplings. */
    public static final String REDWOOD_TREE = "redwood";
    public static final String REDWOOD_MEGA_TREE = "mega_redwood";

    /** Configured features grown by the larch sapling: the usual slender tree and the rarer tall one. */
    public static final String LARCH_TREE = "larch";
    public static final String LARCH_TALL_TREE = "tall_larch";

    /** Configured features grown by the alder sapling: the single-stemmed tree and the rarer multi-stemmed clump. */
    public static final String ALDER_TREE = "alder";
    public static final String ALDER_CLUMP_TREE = "alder_clump";
    /** The Highlands valley floor biome ("Bergtal-Aue") and its vegetation. */
    public static final String FLOODPLAIN = "valley_floodplain";

    /**
     * Built-in resource pack (folder {@code resourcepacks/<path>} of the mod) that redraws the vanilla sign
     * textures in the style of our own signs. Enabled by default, can be switched off by the player.
     */
    public static final String SIGN_PACK = "jonacraft_signs";
    /** Translation key of the pack name; the description key is this plus {@code .description}. */
    public static final String SIGN_PACK_NAME_KEY = "pack." + MOD_ID + ".signs";
    /** Vanilla 1.21.1 wood types with sign textures, as named in the vanilla texture files. */
    public static final List<String> VANILLA_SIGN_WOODS = List.of("oak", "spruce", "birch", "jungle", "acacia",
            "dark_oak", "mangrove", "cherry", "bamboo", "crimson", "warped");

    /**
     * Optional second built-in pack, off by default: lighter boards for {@link #DARK_SIGN_WOODS}, whose
     * default redraws are as dark as their planks. It only overrides when placed above {@link #SIGN_PACK}.
     */
    public static final String SIGN_PACK_LIGHT = "jonacraft_signs_light";
    public static final String SIGN_PACK_LIGHT_NAME_KEY = "pack." + MOD_ID + ".signs_light";
    /** Vanilla woods whose default sign boards are dark; the only woods in {@link #SIGN_PACK_LIGHT}. */
    public static final List<String> DARK_SIGN_WOODS = List.of("spruce", "dark_oak", "mangrove", "crimson");

    public static String id(String path) { return MOD_ID + ":" + path; }

    private TerraIds() {}
}
