package io.github.codingjona.jonacraft.furniture;

import io.github.codingjona.jonacraft.furniture.logic.Boxes;
import io.github.codingjona.jonacraft.furniture.logic.FurnitureConfig;
import io.github.codingjona.jonacraft.furniture.logic.FurnitureIds;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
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
import net.minecraft.world.level.material.PushReaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Common entrypoint: registers pressboard, the laminated building set and the flat-pack furniture. */
public final class JonaCraftFurniture implements ModInitializer {
    public static final String MOD_ID = FurnitureIds.MOD_ID;
    static final Logger LOGGER = LoggerFactory.getLogger("JonaCraft Furniture");
    /** Items that burn briefly in a furnace; holds Industry's sawdust as an optional entry. */
    public static final TagKey<Item> SAWDUST_FUEL = TagKey.create(Registries.ITEM, id("sawdust_fuel"));
    public static final int SAWDUST_BURN_TICKS = 100;
    /** Oils an oil lamp burns; holds Industry's seed oil as an optional entry, so it is empty without Industry. */
    public static final TagKey<Item> LAMP_OIL = TagKey.create(Registries.ITEM, id("lamp_oil"));

    public static final Map<String, Block> BLOCKS = new LinkedHashMap<>();
    public static EntityType<SeatEntity> SEAT;
    public static BlockEntityType<StorageBlockEntity> STORAGE;
    public static BlockEntityType<OilLampBlockEntity> OIL_LAMP;
    private static volatile FurnitureConfig config = FurnitureConfig.DEFAULTS;

    public static FurnitureConfig config() {
        return config;
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        config = loadConfig();
        FurnitureSettings.publish();
        FeatureCondition.register();
        LampComponents.register();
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
        Block lamp = lamp(FurnitureIds.OIL_LAMP, new OilLampBlock(lampProperties()));
        Block wallLamp = lamp(FurnitureIds.WALL_OIL_LAMP, new WallOilLampBlock(lampProperties()));
        // One item places both: on a top face the standing lamp, on the side of a block the wall lamp (Fabric's
        // registry maps both blocks to it, so pick block on a wall lamp gives the oil lamp).
        Registry.register(BuiltInRegistries.ITEM, id(FurnitureIds.OIL_LAMP),
                new OilLampItem(lamp, wallLamp, new Item.Properties()));
        // The invisible carried light: a block without item, not part of BLOCKS (no model, loot or recipe entries).
        HeldLight.LIGHT = Registry.register(BuiltInRegistries.BLOCK, id(FurnitureIds.HELD_LIGHT),
                new HeldLampLightBlock(HeldLampLightBlock.lightProperties(config.lightLevel())));
        HeldLight.init();
        OilLampItem.register();
        if (!new ArrayList<>(BLOCKS.keySet()).equals(FurnitureIds.allBlocks())) {
            throw new IllegalStateException("Registered blocks differ from FurnitureIds.allBlocks()");
        }

        STORAGE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(FurnitureIds.STORAGE),
                BlockEntityType.Builder.of(StorageBlockEntity::new, storage.toArray(Block[]::new)).build(null));
        SEAT = Registry.register(BuiltInRegistries.ENTITY_TYPE, id(FurnitureIds.SEAT),
                EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC)
                        .sized(0.375f, 0.125f).noSave().fireImmune().clientTrackingRange(8).updateInterval(20)
                        .build(FurnitureIds.SEAT));
        OIL_LAMP = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(FurnitureIds.LAMP_BLOCK_ENTITY),
                BlockEntityType.Builder.of(OilLampBlockEntity::new, lamp, wallLamp).build(null));

        FlammableBlockRegistry flammable = FlammableBlockRegistry.getDefaultInstance();
        // Iron and glass lamps do not burn.
        BLOCKS.values().stream().filter(block -> block != lamp && block != wallLamp)
                .forEach(block -> flammable.add(block, 5, 20));
        // Through a tag with an optional entry: independent of mod load order and absent without Industry.
        FuelRegistry.INSTANCE.add(SAWDUST_FUEL, SAWDUST_BURN_TICKS);

        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(FurnitureDebug::tick);
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> FurnitureDebug.register(dispatcher));

        LOGGER.info("JonaCraft Furniture ready: {} blocks, seat entity, storage and oil lamp block entities; "
                + "oil_lamp.enabled={}.", BLOCKS.size(), config.oilLamp());
    }

    private static Block block(String name, Block block) {
        Registry.register(BuiltInRegistries.BLOCK, id(name), block);
        Registry.register(BuiltInRegistries.ITEM, id(name), new BlockItem(block, new Item.Properties()));
        BLOCKS.put(name, block);
        return block;
    }

    private static Block lamp(String name, Block block) {
        Registry.register(BuiltInRegistries.BLOCK, id(name), block);
        BLOCKS.put(name, block);
        return block;
    }

    /** Like a lantern: metal, needs a pickaxe, broken by pistons; light 14 while lit. */
    private static BlockBehaviour.Properties lampProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).forceSolidOn().requiresCorrectToolForDrops()
                .strength(2.0f).sound(SoundType.LANTERN).lightLevel(OilLamps::light).noOcclusion()
                .pushReaction(PushReaction.DESTROY);
    }

    /** Reads {@code config/jonacraft_furniture.properties}, writing the defaults when it is missing. Never throws. */
    private static FurnitureConfig loadConfig() {
        Path file;
        try {
            file = FabricLoader.getInstance().getConfigDir().resolve(FurnitureConfig.FILE);
        } catch (RuntimeException e) {
            LOGGER.warn("No config directory, using defaults", e);
            return FurnitureConfig.DEFAULTS;
        }
        Properties properties = new Properties();
        try {
            if (Files.isRegularFile(file)) {
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    properties.load(reader);
                }
            } else {
                Files.createDirectories(file.getParent());
                Files.writeString(file, FurnitureConfig.DEFAULTS.toFileText(), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            LOGGER.warn("Could not read or write {}, using defaults", file, e);
            properties.clear();
        }
        return FurnitureConfig.parse(properties);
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
