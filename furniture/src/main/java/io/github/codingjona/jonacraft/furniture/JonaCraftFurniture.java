package io.github.codingjona.jonacraft.furniture;

import io.github.codingjona.jonacraft.furniture.logic.Boxes;
import io.github.codingjona.jonacraft.furniture.logic.FurnitureIds;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.fabric.api.registry.FuelRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Common entrypoint: registers pressboard, the laminated building set and the flat-pack furniture. */
public final class JonaCraftFurniture implements ModInitializer {
    public static final String MOD_ID = FurnitureIds.MOD_ID;
    private static final Logger LOGGER = LoggerFactory.getLogger("JonaCraft Furniture");
    /** Items that burn briefly in a furnace; holds Industry's sawdust as an optional entry. */
    public static final TagKey<Item> SAWDUST_FUEL = TagKey.create(Registries.ITEM, id("sawdust_fuel"));
    public static final int SAWDUST_BURN_TICKS = 100;

    public static final Map<String, Block> BLOCKS = new LinkedHashMap<>();
    public static EntityType<SeatEntity> SEAT;
    public static BlockEntityType<StorageBlockEntity> STORAGE;

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        block(FurnitureIds.PRESSBOARD, new Block(board(MapColor.WOOD).strength(1.5f, 2.0f)));
        for (String finish : FurnitureIds.FINISHES) {
            MapColor color = color(finish);
            Block full = block(finish + "_laminated_pressboard", new Block(board(color).strength(2.0f, 3.0f)));
            block(finish + "_laminated_pressboard_stairs",
                    new LaminateStairBlock(full.defaultBlockState(), board(color).strength(2.0f, 3.0f)));
            block(finish + "_laminated_pressboard_slab", new SlabBlock(board(color).strength(2.0f, 3.0f)));
            block(finish + "_laminated_pressboard_panel", new PanelBlock(board(color).strength(1.0f, 1.5f).noOcclusion()));
        }
        List<Block> storage = new ArrayList<>();
        for (String finish : FurnitureIds.FINISHES) {
            MapColor color = color(finish);
            storage.add(block(finish + "_shelf_unit", new ShelfUnitBlock(piece(color), Boxes.SHELF_UNIT)));
            block(finish + "_side_table", new FurnitureBlock(piece(color), Boxes.SIDE_TABLE, false));
            block(finish + "_dining_table", new TableBlock(piece(color)));
            block(finish + "_chair", new ChairBlock(piece(color)));
            storage.add(block(finish + "_drawer_chest", new StorageBlock(piece(color), Boxes.DRAWER_CHEST, 3)));
            storage.add(block(finish + "_wall_shelf", new WallShelfBlock(piece(color), Boxes.WALL_SHELF)));
        }
        if (!new ArrayList<>(BLOCKS.keySet()).equals(FurnitureIds.allBlocks())) {
            throw new IllegalStateException("Registered blocks differ from FurnitureIds.allBlocks()");
        }

        STORAGE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(FurnitureIds.STORAGE),
                BlockEntityType.Builder.of(StorageBlockEntity::new, storage.toArray(Block[]::new)).build(null));
        SEAT = Registry.register(BuiltInRegistries.ENTITY_TYPE, id(FurnitureIds.SEAT),
                EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC)
                        .sized(0.375f, 0.125f).noSave().fireImmune().clientTrackingRange(8).updateInterval(20)
                        .build(FurnitureIds.SEAT));

        FlammableBlockRegistry flammable = FlammableBlockRegistry.getDefaultInstance();
        BLOCKS.values().forEach(block -> flammable.add(block, 5, 20));
        // Through a tag with an optional entry: independent of mod load order and absent without Industry.
        FuelRegistry.INSTANCE.add(SAWDUST_FUEL, SAWDUST_BURN_TICKS);

        LOGGER.info("JonaCraft Furniture ready: {} blocks, seat entity, storage block entity.", BLOCKS.size());
    }

    private static Block block(String name, Block block) {
        Registry.register(BuiltInRegistries.BLOCK, id(name), block);
        Registry.register(BuiltInRegistries.ITEM, id(name), new BlockItem(block, new Item.Properties()));
        BLOCKS.put(name, block);
        return block;
    }

    private static MapColor color(String finish) {
        return switch (finish) {
            case "white" -> MapColor.SNOW;
            case "birch" -> MapColor.SAND;
            case "charcoal" -> MapColor.COLOR_GRAY;
            default -> throw new IllegalArgumentException(finish);
        };
    }

    private static BlockBehaviour.Properties board(MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).instrument(NoteBlockInstrument.BASS)
                .sound(SoundType.WOOD).ignitedByLava();
    }

    private static BlockBehaviour.Properties piece(MapColor color) {
        return board(color).strength(1.5f, 2.0f).noOcclusion();
    }

    /** {@link StairBlock}'s constructor is protected. */
    private static final class LaminateStairBlock extends StairBlock {
        LaminateStairBlock(BlockState base, Properties properties) {
            super(base, properties);
        }
    }
}
