package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.BirdLogic;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacementType;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Entity types, spawn eggs, spawn rules and biome spawns of the wildlife prototype. */
public final class WildlifeEntities {
    /** Free block whose support is foliage, a log or solid ground: where a small bird can appear. */
    private static final SpawnPlacementType ON_PERCH = (LevelReader level, BlockPos pos, EntityType<?> type) -> {
        BlockState below = level.getBlockState(pos.below());
        return level.getBlockState(pos).isAir() && level.getFluidState(pos.below()).isEmpty()
                && (below.is(BlockTags.LEAVES) || below.is(BlockTags.LOGS) || below.blocksMotion());
    };

    /*
     * Category AMBIENT: NaturalSpawner counts mobs by their type's category, so birds never use up the
     * passive-animal (CREATURE) cap; they share the ambient cap with bats. (MISC is not an option: Fabric
     * rejects biome spawns for MISC types because vanilla would replace them with pigs.) The biome entry sits in
     * the CREATURE list so birds arrive with chunk generation like other animals; they persist, and the density
     * is bounded by BirdLogic's local cap in the spawn rule and by the birds' own surplus check.
     */
    public static final EntityType<BirdEntity> SONGBIRD = bird(BirdKind.SONGBIRD);

    public static final Item SONGBIRD_EGG = egg("songbird", SONGBIRD, 0x7B5A3C, 0xD8622A);

    private WildlifeEntities() {}

    public static void register() {
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.SPAWN_EGGS).register(entries -> {
            entries.accept(SONGBIRD_EGG);
        });
        // Keyed by biome id: without the terra mod the selectors match nothing and nothing else changes.
        BiomeModifications.addSpawn(BiomeSelectors.includeByKey(biome("maple_wood"), biome("old_growth_redwood"),
                biome("alpine_meadow")), MobCategory.CREATURE, SONGBIRD, 6, 2, 3);
    }

    private static EntityType<BirdEntity> bird(BirdKind kind) {
        EntityType.EntityFactory<BirdEntity> factory = (type, level) -> new BirdEntity(type, level, kind);
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, id(kind.path()),
                FabricEntityType.Builder.<BirdEntity>createMob(factory, MobCategory.AMBIENT, mob -> mob
                                .spawnRestriction(ON_PERCH, Heightmap.Types.MOTION_BLOCKING,
                                        (type, level, spawnType, pos, random) -> birdSpawnAllowed(kind, level, spawnType, pos))
                                .defaultAttributes(() -> BirdEntity.createAttributes(kind)))
                        .sized(kind.width(), kind.height()).eyeHeight(kind.height() * 0.7f).clientTrackingRange(8)
                        .build());
    }

    // Worldgen regions cannot be asked for entities; there the group size bounds the number and the birds'
    // own surplus check enforces the cap once the chunk is live.
    private static boolean birdSpawnAllowed(BirdKind kind, ServerLevelAccessor level, MobSpawnType spawnType,
                                            BlockPos pos) {
        if (spawnType == MobSpawnType.CHUNK_GENERATION || !(level instanceof ServerLevel server)) return true;
        return BirdLogic.capAllows(kind.profile(), BirdEntity.countNear(server, kind, Vec3.atCenterOf(pos)));
    }

    private static Item egg(String name, EntityType<? extends Mob> type, int base, int spots) {
        return Registry.register(BuiltInRegistries.ITEM, id(name + "_spawn_egg"),
                new SpawnEggItem(type, base, spots, new Item.Properties()));
    }

    private static ResourceKey<Biome> biome(String path) {
        return ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("jonacraft_terra", path));
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(JonaCraftWildlife.MOD_ID, path);
    }
}
