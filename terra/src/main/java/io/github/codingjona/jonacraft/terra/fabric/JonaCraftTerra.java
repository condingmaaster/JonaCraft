package io.github.codingjona.jonacraft.terra.fabric;

import io.github.codingjona.jonacraft.terra.TerraIds;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.registry.CompostingChanceRegistry;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.fabric.api.registry.StrippableBlockRegistry;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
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
 * Common entry point of the Terra module: registers the maple blocks and their items. The biome,
 * the trees and the preview world preset are pure data (see {@code data/jonacraft_terra/worldgen}).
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

    public static final Block MAPLE_LOG = pillar(MapColor.SAND, MapColor.COLOR_BROWN);
    public static final Block STRIPPED_MAPLE_LOG = pillar(MapColor.SAND, MapColor.SAND);
    public static final Block MAPLE_WOOD = pillar(MapColor.COLOR_BROWN, MapColor.COLOR_BROWN);
    public static final Block MAPLE_PLANKS = new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.SAND)
            .instrument(NoteBlockInstrument.BASS)
            .strength(2.0f, 3.0f)
            .sound(SoundType.WOOD)
            .ignitedByLava());
    public static final Block RED_MAPLE_LEAVES = leaves(MapColor.COLOR_RED);
    public static final Block ORANGE_MAPLE_LEAVES = leaves(MapColor.COLOR_ORANGE);
    public static final Block GOLDEN_MAPLE_LEAVES = leaves(MapColor.COLOR_YELLOW);
    public static final Block MAPLE_SAPLING = new MapleSaplingBlock(MAPLE_GROWER, BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_ORANGE)
            .noCollission()
            .randomTicks()
            .instabreak()
            .sound(SoundType.GRASS)
            .pushReaction(PushReaction.DESTROY));
    public static final Block FALLEN_MAPLE_LEAVES = new FallenLeavesBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.TERRACOTTA_ORANGE)
            .noCollission()
            .instabreak()
            .replaceable()
            .sound(SoundType.GRASS)
            .ignitedByLava()
            .pushReaction(PushReaction.DESTROY));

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
            items.put(path, Registry.register(BuiltInRegistries.ITEM, id(path),
                    new BlockItem(block, new Item.Properties())));
        });

        StrippableBlockRegistry.register(MAPLE_LOG, STRIPPED_MAPLE_LOG);

        // Same burn values as the vanilla equivalents (logs 5/5, planks 5/20, leaves 30/60).
        FlammableBlockRegistry flammable = FlammableBlockRegistry.getDefaultInstance();
        flammable.add(MAPLE_LOG, 5, 5);
        flammable.add(STRIPPED_MAPLE_LOG, 5, 5);
        flammable.add(MAPLE_WOOD, 5, 5);
        flammable.add(MAPLE_PLANKS, 5, 20);
        flammable.add(RED_MAPLE_LEAVES, 30, 60);
        flammable.add(ORANGE_MAPLE_LEAVES, 30, 60);
        flammable.add(GOLDEN_MAPLE_LEAVES, 30, 60);
        flammable.add(FALLEN_MAPLE_LEAVES, 30, 60);

        for (String path : List.of(TerraIds.RED_MAPLE_LEAVES, TerraIds.ORANGE_MAPLE_LEAVES,
                TerraIds.GOLDEN_MAPLE_LEAVES, TerraIds.MAPLE_SAPLING, TerraIds.FALLEN_MAPLE_LEAVES)) {
            CompostingChanceRegistry.INSTANCE.add(items.get(path), 0.3f);
        }

        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.BUILDING_BLOCKS).register(entries -> {
            for (String path : List.of(TerraIds.MAPLE_LOG, TerraIds.MAPLE_WOOD, TerraIds.STRIPPED_MAPLE_LOG,
                    TerraIds.MAPLE_PLANKS)) {
                entries.accept(items.get(path));
            }
        });
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.NATURAL_BLOCKS).register(entries -> {
            for (String path : List.of(TerraIds.MAPLE_LOG, TerraIds.RED_MAPLE_LEAVES, TerraIds.ORANGE_MAPLE_LEAVES,
                    TerraIds.GOLDEN_MAPLE_LEAVES, TerraIds.MAPLE_SAPLING, TerraIds.FALLEN_MAPLE_LEAVES)) {
                entries.accept(items.get(path));
            }
        });

        LOGGER.info("JonaCraft Terra loaded: {} maple blocks, biome {}:maple_wood and its preview world preset",
                BLOCKS.size(), MOD_ID);
    }

    private static Map<String, Block> blocks() {
        Map<String, Block> blocks = new LinkedHashMap<>();
        blocks.put(TerraIds.MAPLE_LOG, MAPLE_LOG);
        blocks.put(TerraIds.STRIPPED_MAPLE_LOG, STRIPPED_MAPLE_LOG);
        blocks.put(TerraIds.MAPLE_WOOD, MAPLE_WOOD);
        blocks.put(TerraIds.MAPLE_PLANKS, MAPLE_PLANKS);
        blocks.put(TerraIds.RED_MAPLE_LEAVES, RED_MAPLE_LEAVES);
        blocks.put(TerraIds.ORANGE_MAPLE_LEAVES, ORANGE_MAPLE_LEAVES);
        blocks.put(TerraIds.GOLDEN_MAPLE_LEAVES, GOLDEN_MAPLE_LEAVES);
        blocks.put(TerraIds.MAPLE_SAPLING, MAPLE_SAPLING);
        blocks.put(TerraIds.FALLEN_MAPLE_LEAVES, FALLEN_MAPLE_LEAVES);
        return blocks;
    }

    private static ResourceKey<ConfiguredFeature<?, ?>> feature(String path) {
        return ResourceKey.create(Registries.CONFIGURED_FEATURE, id(path));
    }

    /** Like a vanilla log: the map colour depends on whether the end grain or the side faces up. */
    private static Block pillar(MapColor end, MapColor side) {
        return new RotatedPillarBlock(BlockBehaviour.Properties.of()
                .mapColor(state -> state.getValue(RotatedPillarBlock.AXIS) == Direction.Axis.Y ? end : side)
                .instrument(NoteBlockInstrument.BASS)
                .strength(2.0f)
                .sound(SoundType.WOOD)
                .ignitedByLava());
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
