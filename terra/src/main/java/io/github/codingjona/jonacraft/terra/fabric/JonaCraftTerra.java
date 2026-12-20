package io.github.codingjona.jonacraft.terra.fabric;

import io.github.codingjona.jonacraft.terra.TerraIds;
import io.github.codingjona.jonacraft.terra.fabric.worldgen.TerraWorldgen;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.registry.CompostingChanceRegistry;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Common entry point of the Terra module: registers the wood families (see {@link WoodFamily}), their
 * leaves, saplings and extra blocks, and the block items. Biomes, trees and preview world presets are pure
 * data (see {@code data/jonacraft_terra/worldgen}).
 * No client-only code; render layers are set in {@code client.JonaCraftTerraClient}.
 */
public final class JonaCraftTerra implements ModInitializer {
    public static final String MOD_ID = TerraIds.MOD_ID;
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** Sapling growth: usually a small maple, sometimes (10%) a medium one; both are data-driven features. */
    public static final TreeGrower MAPLE_GROWER = new TreeGrower(MOD_ID + "_maple", 0.1f,
            Optional.empty(), Optional.empty(),
            Optional.of(feature(TerraIds.SAPLING_TREE)), Optional.of(feature(TerraIds.SAPLING_SECONDARY_TREE)),
            Optional.empty(), Optional.empty());

    /**
     * Redwood sapling growth: a single sapling grows the normal redwood, four saplings in a 2x2 square grow
     * the giant one (vanilla mega tree rule, as for spruce). Argument order checked against the vanilla
     * spruce grower: name, secondary chance, mega, secondary mega, tree, secondary tree, flowers.
     */
    public static final TreeGrower REDWOOD_GROWER = new TreeGrower(MOD_ID + "_redwood", 0.0f,
            Optional.of(feature(TerraIds.REDWOOD_MEGA_TREE)), Optional.empty(),
            Optional.of(feature(TerraIds.REDWOOD_TREE)), Optional.empty(),
            Optional.empty(), Optional.empty());

    /** Larch sapling growth: usually the slender larch, sometimes (25%) the tall one. */
    public static final TreeGrower LARCH_GROWER = new TreeGrower(MOD_ID + "_larch", 0.25f,
            Optional.empty(), Optional.empty(),
            Optional.of(feature(TerraIds.LARCH_TREE)), Optional.of(feature(TerraIds.LARCH_TALL_TREE)),
            Optional.empty(), Optional.empty());

    /**
     * Alder sapling growth: usually the single-stemmed alder, sometimes (20%) the multi-stemmed clump that
     * alders form along streams.
     */
    public static final TreeGrower ALDER_GROWER = new TreeGrower(MOD_ID + "_alder", 0.2f,
            Optional.empty(), Optional.empty(),
            Optional.of(feature(TerraIds.ALDER_TREE)), Optional.of(feature(TerraIds.ALDER_CLUMP_TREE)),
            Optional.empty(), Optional.empty());

    public static final WoodFamily MAPLE = new WoodFamily(TerraIds.MAPLE, MapColor.SAND, MapColor.COLOR_BROWN);
    public static final WoodFamily REDWOOD = new WoodFamily(TerraIds.REDWOOD, MapColor.TERRACOTTA_RED,
            MapColor.TERRACOTTA_BROWN);
    /** Every wood family; the order must be {@link TerraIds#WOODS}. */
    public static final WoodFamily LARCH = new WoodFamily(TerraIds.LARCH, MapColor.TERRACOTTA_ORANGE,
            MapColor.TERRACOTTA_GRAY);
    public static final WoodFamily ALDER = new WoodFamily(TerraIds.ALDER, MapColor.TERRACOTTA_ORANGE,
            MapColor.TERRACOTTA_BLACK);
    public static final List<WoodFamily> WOODS = List.of(MAPLE, REDWOOD, LARCH, ALDER);

    public static final Block RED_MAPLE_LEAVES = leaves(MapColor.COLOR_RED);
    public static final Block ORANGE_MAPLE_LEAVES = leaves(MapColor.COLOR_ORANGE);
    public static final Block GOLDEN_MAPLE_LEAVES = leaves(MapColor.COLOR_YELLOW);
    public static final Block MAPLE_SAPLING = sapling(MAPLE_GROWER, MapColor.COLOR_ORANGE);
    public static final Block REDWOOD_LEAVES = leaves(MapColor.PLANT);
    public static final Block REDWOOD_SAPLING = sapling(REDWOOD_GROWER, MapColor.PLANT);
    public static final Block LARCH_LEAVES = leaves(MapColor.COLOR_YELLOW);
    public static final Block LARCH_SAPLING = sapling(LARCH_GROWER, MapColor.COLOR_YELLOW);
    public static final Block ALDER_LEAVES = leaves(MapColor.PLANT);
    public static final Block ALDER_SAPLING = sapling(ALDER_GROWER, MapColor.PLANT);
    public static final Block FALLEN_MAPLE_LEAVES = new FallenLeavesBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.TERRACOTTA_ORANGE)
            .noCollission()
            .instabreak()
            .replaceable()
            .sound(SoundType.GRASS)
            .ignitedByLava()
            .pushReaction(PushReaction.DESTROY));

    // Alpine plants: vanilla flower properties (no collision, instant break, random XZ offset); the stew
    // effects follow comparable vanilla flowers (night vision 5 s, regeneration 8 s, saturation 0.35 s).
    public static final Block GENTIAN = new FlowerBlock(MobEffects.NIGHT_VISION, 5.0f, plant(MapColor.COLOR_BLUE));
    public static final Block EDELWEISS = new FlowerBlock(MobEffects.REGENERATION, 8.0f, plant(MapColor.SNOW));
    public static final Block ALPINE_ASTER = new FlowerBlock(MobEffects.SATURATION, 0.35f,
            plant(MapColor.COLOR_PURPLE));
    public static final Block ALPINE_GRASS = new AlpineGrassBlock(plant(MapColor.PLANT).replaceable()
            .ignitedByLava());
    public static final Block TALL_ALPINE_GRASS = new DoublePlantBlock(plant(MapColor.PLANT).replaceable()
            .ignitedByLava());
    public static final Block MOUNTAIN_HEATHER = new HeatherBlock(plant(MapColor.COLOR_PINK).ignitedByLava());
    // Floodplain plants. Stew effects as the comparable vanilla flowers: marsh marigold like the dandelion
    // (saturation 0.35 s), meadowsweet like the oxeye daisy (regeneration 8 s; it is the old aspirin plant).
    public static final Block SEDGE = new SedgeBlock(plant(MapColor.PLANT).replaceable().ignitedByLava());
    public static final Block MARSH_MARIGOLD = new FlowerBlock(MobEffects.SATURATION, 0.35f,
            plant(MapColor.COLOR_YELLOW));
    public static final Block MEADOWSWEET = new FlowerBlock(MobEffects.REGENERATION, 8.0f, plant(MapColor.SNOW));
    /** Small stones: quick to break by hand, stone sounds, pushed pistons break them. */
    public static final Block RIVER_PEBBLES = new RiverPebblesBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.STONE)
            .noCollission()
            .strength(0.2f)
            .sound(SoundType.STONE)
            .pushReaction(PushReaction.DESTROY));
    /** Plain stone values (strength 1.5, blast resistance 6, needs a pickaxe to drop). */
    public static final Block LICHEN_STONE = new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.STONE)
            .instrument(NoteBlockInstrument.BASEDRUM)
            .requiresCorrectToolForDrops()
            .strength(1.5f, 6.0f));

    /** Amethyst-like block: crystal sound, stone strength, needs a pickaxe. */
    public static final Block CRYSTAL_BLOCK = new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_LIGHT_BLUE)
            .sound(SoundType.AMETHYST)
            .requiresCorrectToolForDrops()
            .strength(1.5f));
    /** Full light (15) like a sea lantern, breaks quickly with a glass sound and always drops itself. */
    public static final Block CRYSTAL_LAMP = new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_LIGHT_BLUE)
            .sound(SoundType.GLASS)
            .lightLevel(state -> 15)
            .strength(0.3f));
    public static final Block GLOWCAP_MUSHROOM = new GlowcapBlock(cavePlant().lightLevel(state -> 7));
    public static final Block TALL_GLOWCAP = new TallGlowcapBlock(cavePlant().lightLevel(state -> 10));
    public static final Block BLUE_CRYSTAL_CLUSTER = cluster(MapColor.COLOR_BLUE);
    public static final Block VIOLET_CRYSTAL_CLUSTER = cluster(MapColor.COLOR_PURPLE);
    /**
     * Citrine: the vanilla amethyst sounds pitched up into a brighter, glassier chime (no new sound files).
     * Block and clusters share the colour; the clusters glow softly, the bigger the brighter.
     */
    private static final SoundType CITRINE_CLUSTER_SOUND = new SoundType(0.9f, 1.4f,
            SoundEvents.AMETHYST_CLUSTER_BREAK, SoundEvents.AMETHYST_CLUSTER_STEP, SoundEvents.AMETHYST_CLUSTER_PLACE,
            SoundEvents.AMETHYST_CLUSTER_HIT, SoundEvents.AMETHYST_CLUSTER_FALL);
    private static final SoundType CITRINE_BLOCK_SOUND = new SoundType(1.0f, 1.3f,
            SoundEvents.AMETHYST_BLOCK_BREAK, SoundEvents.AMETHYST_BLOCK_STEP, SoundEvents.AMETHYST_BLOCK_PLACE,
            SoundEvents.AMETHYST_BLOCK_HIT, SoundEvents.AMETHYST_BLOCK_FALL);
    public static final Block CITRINE_BLOCK = new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.GOLD)
            .sound(CITRINE_BLOCK_SOUND)
            .requiresCorrectToolForDrops()
            .strength(1.5f));
    /** Collision boxes follow the models: small 4 high, 4 from the edge; medium 9/3; large 13/2. */
    public static final Block SMALL_CITRINE_CLUSTER = citrineCluster(4.0f, 4.0f, 2);
    public static final Block MEDIUM_CITRINE_CLUSTER = citrineCluster(9.0f, 3.0f, 3);
    public static final Block LARGE_CITRINE_CLUSTER = citrineCluster(13.0f, 2.0f, 5);

    /** Registration order; the paths must be exactly {@link TerraIds#BLOCKS}. */
    private static final Map<String, Block> BLOCKS = blocks();

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override public void onInitialize() {
        if (!List.copyOf(BLOCKS.keySet()).equals(TerraIds.BLOCKS)) {
            throw new IllegalStateException("Registered blocks differ from TerraIds.BLOCKS");
        }
        Map<String, Item> items = new LinkedHashMap<>();
        BLOCKS.forEach((path, block) -> {
            Registry.register(BuiltInRegistries.BLOCK, id(path), block);
            // Doors need the vanilla two-block item so the upper half is placed correctly.
            Item item = block instanceof DoorBlock || block instanceof DoublePlantBlock
                    ? new DoubleHighBlockItem(block, new Item.Properties())
                    : new BlockItem(block, new Item.Properties());
            items.put(path, Registry.register(BuiltInRegistries.ITEM, id(path), item));
        });

        // Plain items. The stew restores as much as mushroom stew, can always be eaten, gives 30 seconds of
        // night vision and leaves the bowl.
        items.put(TerraIds.CRYSTAL_SHARD, Registry.register(BuiltInRegistries.ITEM, id(TerraIds.CRYSTAL_SHARD),
                new Item(new Item.Properties())));
        items.put(TerraIds.CITRINE_SHARD, Registry.register(BuiltInRegistries.ITEM, id(TerraIds.CITRINE_SHARD),
                new Item(new Item.Properties())));
        items.put(TerraIds.GLOWCAP_STEW, Registry.register(BuiltInRegistries.ITEM, id(TerraIds.GLOWCAP_STEW),
                new Item(new Item.Properties().stacksTo(1).food(new FoodProperties.Builder()
                        .nutrition(6)
                        .saturationModifier(0.6f)
                        .alwaysEdible()
                        .effect(new MobEffectInstance(MobEffects.NIGHT_VISION, 600), 1.0f)
                        .usingConvertsTo(Items.BOWL)
                        .build()))));
        if (!items.keySet().containsAll(TerraIds.ITEMS)) throw new IllegalStateException("Missing plain items");
        for (String plant : TerraIds.CAVE_PLANTS) CompostingChanceRegistry.INSTANCE.add(items.get(plant), 0.65f);

        // Signs: four blocks and two items per family, using the vanilla sign block entities.
        for (WoodFamily wood : WOODS) {
            wood.signBlocks().forEach((path, block) -> Registry.register(BuiltInRegistries.BLOCK, id(path), block));
            wood.registerSignBlockEntities();
            // A loot table key read before registration would be cached as minecraft:blocks/air.
            wood.signBlocks().forEach((path, block) -> {
                if (!block.getLootTable().location().equals(id("blocks/" + path))) {
                    throw new IllegalStateException("Wrong loot table for " + path + ": " + block.getLootTable());
                }
            });
            wood.createSignItems().forEach((path, item) ->
                    items.put(path, Registry.register(BuiltInRegistries.ITEM, id(path), item)));
        }

        // Same burn values as the vanilla equivalents (logs 5/5, planks 5/20, leaves 30/60). Furnace fuel
        // needs no code: vanilla derives it from the item tags (logs, planks, wooden_slabs, ...).
        WOODS.forEach(WoodFamily::registerBehaviour);
        FlammableBlockRegistry flammable = FlammableBlockRegistry.getDefaultInstance();
        for (String leaves : TerraIds.LEAVES) flammable.add(BLOCKS.get(leaves), 30, 60);
        flammable.add(FALLEN_MAPLE_LEAVES, 30, 60);
        // Like vanilla grass and flowers: 60/100. Compost chances as short grass, tall grass and flowers.
        for (String plant : TerraIds.PLANTS) {
            flammable.add(BLOCKS.get(plant), 60, 100);
            CompostingChanceRegistry.INSTANCE.add(items.get(plant), TerraIds.FLOWERS.contains(plant) ? 0.65f
                    : TerraIds.DOUBLE_PLANTS.contains(plant) ? 0.5f : 0.3f);
        }

        for (TerraIds.Wood wood : TerraIds.WOODS) {
            for (String path : wood.blocks().subList(wood.woodBlocks().size(), wood.blocks().size())) {
                CompostingChanceRegistry.INSTANCE.add(items.get(path), 0.3f);
            }
        }

        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.BUILDING_BLOCKS).register(entries -> {
            for (TerraIds.Wood wood : TerraIds.WOODS) {
                for (String path : wood.woodBlocks()) entries.accept(items.get(path));
            }
        });
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.NATURAL_BLOCKS).register(entries -> {
            for (TerraIds.Wood wood : TerraIds.WOODS) {
                entries.accept(items.get(wood.log()));
                for (String path : wood.blocks().subList(wood.woodBlocks().size(), wood.blocks().size())) {
                    entries.accept(items.get(path));
                }
            }
            for (String path : TerraIds.PLANTS) entries.accept(items.get(path));
            for (String path : TerraIds.STONES) entries.accept(items.get(path));
            for (String path : TerraIds.CAVE_PLANTS) entries.accept(items.get(path));
            for (String path : TerraIds.CLUSTERS) entries.accept(items.get(path));
            for (String path : TerraIds.CITRINE_CLUSTERS) entries.accept(items.get(path));
            for (String path : TerraIds.PEBBLES) entries.accept(items.get(path));
        });
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.INGREDIENTS).register(entries -> {
            entries.accept(items.get(TerraIds.CRYSTAL_SHARD));
            entries.accept(items.get(TerraIds.CITRINE_SHARD));
        });
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(entries ->
                entries.accept(items.get(TerraIds.GLOWCAP_STEW)));

        // Behind the last vanilla overworld wood, in the vanilla order sign, hanging sign.
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(entries ->
                entries.addAfter(Items.CHERRY_HANGING_SIGN,
                        TerraIds.SIGN_ITEMS.stream().map(items::get).toArray(Item[]::new)));

        // Highlands streams and citrine grottos: feature types, placement (inert outside Highlands worlds) and
        // the debug command.
        TerraWorldgen.register(TerraIds.CITRINE_CLUSTERS.stream().map(BLOCKS::get).toList(), RIVER_PEBBLES, SEDGE);

        LOGGER.info("JonaCraft Terra loaded: {} blocks and {} sign blocks, {} wood families, data-driven biomes"
                + " and preview presets", BLOCKS.size(), TerraIds.SIGN_BLOCKS.size(), WOODS.size());
    }

    private static Map<String, Block> blocks() {
        Map<String, Block> blocks = new LinkedHashMap<>(MAPLE.blocks());
        blocks.put(TerraIds.RED_MAPLE_LEAVES, RED_MAPLE_LEAVES);
        blocks.put(TerraIds.ORANGE_MAPLE_LEAVES, ORANGE_MAPLE_LEAVES);
        blocks.put(TerraIds.GOLDEN_MAPLE_LEAVES, GOLDEN_MAPLE_LEAVES);
        blocks.put(TerraIds.MAPLE_SAPLING, MAPLE_SAPLING);
        blocks.put(TerraIds.FALLEN_MAPLE_LEAVES, FALLEN_MAPLE_LEAVES);
        blocks.putAll(REDWOOD.blocks());
        blocks.put(TerraIds.REDWOOD_LEAVES, REDWOOD_LEAVES);
        blocks.put(TerraIds.REDWOOD_SAPLING, REDWOOD_SAPLING);
        blocks.putAll(LARCH.blocks());
        blocks.put(TerraIds.LARCH_LEAVES, LARCH_LEAVES);
        blocks.put(TerraIds.LARCH_SAPLING, LARCH_SAPLING);
        blocks.putAll(ALDER.blocks());
        blocks.put(TerraIds.ALDER_LEAVES, ALDER_LEAVES);
        blocks.put(TerraIds.ALDER_SAPLING, ALDER_SAPLING);
        blocks.put(TerraIds.GENTIAN, GENTIAN);
        blocks.put(TerraIds.EDELWEISS, EDELWEISS);
        blocks.put(TerraIds.ALPINE_ASTER, ALPINE_ASTER);
        blocks.put(TerraIds.ALPINE_GRASS, ALPINE_GRASS);
        blocks.put(TerraIds.TALL_ALPINE_GRASS, TALL_ALPINE_GRASS);
        blocks.put(TerraIds.MOUNTAIN_HEATHER, MOUNTAIN_HEATHER);
        blocks.put(TerraIds.SEDGE, SEDGE);
        blocks.put(TerraIds.MARSH_MARIGOLD, MARSH_MARIGOLD);
        blocks.put(TerraIds.MEADOWSWEET, MEADOWSWEET);
        blocks.put(TerraIds.LICHEN_STONE, LICHEN_STONE);
        blocks.put(TerraIds.CRYSTAL_BLOCK, CRYSTAL_BLOCK);
        blocks.put(TerraIds.CRYSTAL_LAMP, CRYSTAL_LAMP);
        blocks.put(TerraIds.CITRINE_BLOCK, CITRINE_BLOCK);
        blocks.put(TerraIds.GLOWCAP_MUSHROOM, GLOWCAP_MUSHROOM);
        blocks.put(TerraIds.TALL_GLOWCAP, TALL_GLOWCAP);
        blocks.put(TerraIds.BLUE_CRYSTAL_CLUSTER, BLUE_CRYSTAL_CLUSTER);
        blocks.put(TerraIds.VIOLET_CRYSTAL_CLUSTER, VIOLET_CRYSTAL_CLUSTER);
        blocks.put(TerraIds.CITRINE_CLUSTERS.get(0), SMALL_CITRINE_CLUSTER);
        blocks.put(TerraIds.CITRINE_CLUSTERS.get(1), MEDIUM_CITRINE_CLUSTER);
        blocks.put(TerraIds.CITRINE_CLUSTERS.get(2), LARGE_CITRINE_CLUSTER);
        blocks.put(TerraIds.RIVER_PEBBLES, RIVER_PEBBLES);
        return blocks;
    }

    /** Blocks drawn on the cutout layer: saplings, litter, doors and trapdoors (see the client entrypoint). */
    public static List<Block> cutoutBlocks() {
        List<Block> cutout = new ArrayList<>();
        for (TerraIds.Wood wood : TerraIds.WOODS) {
            for (String path : List.of(wood.door(), wood.trapdoor(), wood.sapling())) cutout.add(BLOCKS.get(path));
            for (String path : wood.extras()) cutout.add(BLOCKS.get(path));
        }
        for (String path : TerraIds.PLANTS) cutout.add(BLOCKS.get(path));
        for (String path : TerraIds.CAVE_PLANTS) cutout.add(BLOCKS.get(path));
        for (String path : TerraIds.CLUSTERS) cutout.add(BLOCKS.get(path));
        for (String path : TerraIds.CITRINE_CLUSTERS) cutout.add(BLOCKS.get(path));
        for (String path : TerraIds.PEBBLES) cutout.add(BLOCKS.get(path));
        return cutout;
    }

    /** Leaf blocks, drawn on the mipped cutout layer. */
    public static List<Block> leafBlocks() {
        return TerraIds.LEAVES.stream().map(BLOCKS::get).toList();
    }

    private static ResourceKey<ConfiguredFeature<?, ?>> feature(String path) {
        return ResourceKey.create(Registries.CONFIGURED_FEATURE, id(path));
    }

    /** Shared plant properties: walk-through, breaks instantly, grass sound, shifted a little per position. */
    private static BlockBehaviour.Properties plant(MapColor colour) {
        return BlockBehaviour.Properties.of()
                .mapColor(colour)
                .noCollission()
                .instabreak()
                .sound(SoundType.GRASS)
                .offsetType(BlockBehaviour.OffsetType.XZ)
                .pushReaction(PushReaction.DESTROY);
    }

    /** Glowcaps: walk-through, instant break, fungus-like sound; the caller adds the light level. */
    private static BlockBehaviour.Properties cavePlant() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_CYAN)
                .noCollission()
                .instabreak()
                .sound(SoundType.GRASS)
                .pushReaction(PushReaction.DESTROY);
    }

    /** Like the vanilla amethyst cluster (7 high, 3 from the edge, light 5), in our own colours. */
    private static Block cluster(MapColor colour) {
        return new AmethystClusterBlock(7.0f, 3.0f, BlockBehaviour.Properties.of()
                .mapColor(colour)
                .forceSolidOn()
                .noOcclusion()
                .sound(SoundType.AMETHYST_CLUSTER)
                .strength(1.5f)
                .lightLevel(state -> 5)
                .requiresCorrectToolForDrops()
                .pushReaction(PushReaction.DESTROY));
    }

    /** A citrine cluster of one size: amethyst cluster behaviour (six facings, waterloggable, needs support). */
    private static Block citrineCluster(float height, float offset, int light) {
        return new AmethystClusterBlock(height, offset, BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_ORANGE)
                .forceSolidOn()
                .noOcclusion()
                .sound(CITRINE_CLUSTER_SOUND)
                .strength(1.5f)
                .lightLevel(state -> light)
                .requiresCorrectToolForDrops()
                .pushReaction(PushReaction.DESTROY));
    }

    /** Vanilla sapling behaviour and properties. */
    private static Block sapling(TreeGrower grower, MapColor colour) {
        return new MapleSaplingBlock(grower, BlockBehaviour.Properties.of()
                .mapColor(colour)
                .noCollission()
                .randomTicks()
                .instabreak()
                .sound(SoundType.GRASS)
                .pushReaction(PushReaction.DESTROY));
    }

    /** Same behaviour as vanilla leaves: decay, light passes, no suffocation, only parrots and ocelots spawn. */
    private static Block leaves(MapColor colour) {
        return new LeavesBlock(BlockBehaviour.Properties.of()
                .mapColor(colour)
                .strength(0.2f)
                .randomTicks()
                .sound(SoundType.GRASS)
                .noOcclusion()
                .isValidSpawn((state, level, pos, type) -> type == EntityType.OCELOT || type == EntityType.PARROT)
                .isSuffocating((state, level, pos) -> false)
                .isViewBlocking((state, level, pos) -> false)
                .isRedstoneConductor((state, level, pos) -> false)
                .ignitedByLava()
                .pushReaction(PushReaction.DESTROY));
    }
}
