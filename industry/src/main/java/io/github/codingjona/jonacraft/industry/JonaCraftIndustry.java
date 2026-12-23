package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.core.CapabilityRegistry;
import io.github.codingjona.jonacraft.core.JonaCraftCore;
import io.github.codingjona.jonacraft.industry.logic.IndustryIds;
import io.github.codingjona.jonacraft.industry.logic.PressCakeUses;
import io.github.codingjona.jonacraft.industry.logic.MachinePower;
import io.github.codingjona.jonacraft.industry.logic.MillRecipes;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.registry.CompostingChanceRegistry;
import net.fabricmc.fabric.api.registry.FuelRegistry;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

import java.util.List;

/**
 * Common entrypoint of the Industry module: registers the shaft-driven machines (hand mill, saw bench, screw
 * press), the shaft line parts (shaft, gearbox, power gauge, water wheel) and their items. No client-only code.
 */
public final class JonaCraftIndustry implements ModInitializer {
    public static final String MOD_ID = IndustryIds.MOD_ID;

    /**
     * Small built-in milling table, published to Core as a read-only capability. Mills in a world use the
     * datapack recipes ({@link #MILLING}); this table only stands in where no world is known.
     */
    public static final MillRecipes MILL_RECIPES = MillRecipes.defaults();
    public static final CapabilityRegistry.Key<MillRecipes> MILL_RECIPES_CAPABILITY =
            new CapabilityRegistry.Key<>(IndustryIds.id("mill_recipes"), 1, MillRecipes.class);

    public static final Block HAND_MILL = new HandMillBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.STONE)
            .strength(2.5f, 6.0f)
            .sound(SoundType.STONE)
            .requiresCorrectToolForDrops()
            .noOcclusion());
    public static final Item HAND_MILL_ITEM = new BlockItem(HAND_MILL, new Item.Properties());
    public static final Item IRON_CONCENTRATE = new Item(new Item.Properties());
    public static final Item COPPER_CONCENTRATE = new Item(new Item.Properties());
    public static final Item GOLD_CONCENTRATE = new Item(new Item.Properties());
    public static final Item FLOUR = new Item(new Item.Properties());
    /** Milling recipes of the loaded datapacks ({@code "type": "jonacraft_industry:milling"}). */
    public static final MachineRecipe.Kind MILLING = new MachineRecipe.Kind(IndustryIds.MILLING);
    /** Sawing recipes of the loaded datapacks ({@code "type": "jonacraft_industry:sawing"}). */
    public static final MachineRecipe.Kind SAWING = new MachineRecipe.Kind(IndustryIds.SAWING);
    public static final Item SAWDUST = new Item(new Item.Properties());
    public static final Item DOUGH = new Item(new Item.Properties());
    /** Replaceable, not solid (water washes it away, pistons destroy it), burns, never melts; shovel is the tool. */
    public static final Block SAWDUST_PILE = new SawdustPileBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.SAND)
            .strength(0.1f)
            .sound(SoundType.SAND)
            .replaceable()
            .forceSolidOff()
            .ignitedByLava()
            .pushReaction(PushReaction.DESTROY));
    /** Own synthesized working sounds (see industry/SOUND_SOURCES.md); played in the BLOCKS category. */
    public static final SoundEvent SAW_SOUND = SoundEvent.createVariableRangeEvent(id(IndustryIds.SOUND_SAW));
    public static final SoundEvent GRIND_SOUND = SoundEvent.createVariableRangeEvent(id(IndustryIds.SOUND_GRIND));
    public static final Machine HAND_MILL_MACHINE = new Machine(IndustryIds.HAND_MILL, MILLING, MILL_RECIPES,
            () -> JonaCraftIndustry.HAND_MILL_ENTITY, () -> JonaCraftIndustry.HAND_MILL_MENU,
            GRIND_SOUND, 0.5f, 1.0f);
    public static final Machine SAW_BENCH_MACHINE = new Machine(IndustryIds.SAW_BENCH, SAWING, new MillRecipes(List.of()),
            () -> JonaCraftIndustry.SAW_BENCH_ENTITY, () -> JonaCraftIndustry.SAW_BENCH_MENU,
            SAW_SOUND, 0.55f, 1.0f);
    public static final BlockEntityType<ProcessingBlockEntity> HAND_MILL_ENTITY = BlockEntityType.Builder.of(
            (pos, state) -> new ProcessingBlockEntity(JonaCraftIndustry.HAND_MILL_MACHINE, pos, state), HAND_MILL).build(null);
    public static final Block SAW_BENCH = new SawBenchBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD)
            .strength(2.0f, 3.0f)
            .sound(SoundType.WOOD)
            .ignitedByLava()
            .noOcclusion());
    public static final Item SAW_BENCH_ITEM = new BlockItem(SAW_BENCH, new Item.Properties());
    public static final BlockEntityType<ProcessingBlockEntity> SAW_BENCH_ENTITY = BlockEntityType.Builder.of(
            (pos, state) -> new ProcessingBlockEntity(JonaCraftIndustry.SAW_BENCH_MACHINE, pos, state), SAW_BENCH).build(null);
    public static final Block SHAFT = new ShaftBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD)
            .strength(1.5f, 3.0f)
            .sound(SoundType.WOOD)
            .ignitedByLava()
            .noOcclusion());
    public static final Item SHAFT_ITEM = new BlockItem(SHAFT, new Item.Properties());
    public static final BlockEntityType<ShaftBlockEntity> SHAFT_ENTITY =
            BlockEntityType.Builder.of(ShaftBlockEntity::new, SHAFT).build(null);
    public static final Block GEARBOX = new GearboxBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD)
            .strength(2.0f, 3.0f)
            .sound(SoundType.WOOD)
            .ignitedByLava()
            .noOcclusion());
    public static final Item GEARBOX_ITEM = new BlockItem(GEARBOX, new Item.Properties());
    public static final BlockEntityType<ShaftBlockEntity> GEARBOX_ENTITY = BlockEntityType.Builder.of(
            (pos, state) -> new ShaftBlockEntity(JonaCraftIndustry.GEARBOX_ENTITY, pos, state), GEARBOX).build(null);
    /** Inline 2:1 reduction gear (see {@link ReductionGearBlock}); its block entity only carries the stage and spin of a shaft. */
    public static final Block REDUCTION_GEAR = new ReductionGearBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD)
            .strength(2.0f, 3.0f)
            .sound(SoundType.WOOD)
            .ignitedByLava()
            .noOcclusion());
    public static final Item REDUCTION_GEAR_ITEM = new BlockItem(REDUCTION_GEAR, new Item.Properties());
    public static final BlockEntityType<ShaftBlockEntity> REDUCTION_GEAR_ENTITY = BlockEntityType.Builder.of(
            (pos, state) -> new ShaftBlockEntity(JonaCraftIndustry.REDUCTION_GEAR_ENTITY, pos, state), REDUCTION_GEAR).build(null);
    public static final Block WATER_WHEEL = new WaterWheelBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD)
            .strength(2.0f, 3.0f)
            .sound(SoundType.WOOD)
            .ignitedByLava()
            .noOcclusion());
    /**
     * Forced solid so that water treats the small shapes as an obstacle and never washes a part away;
     * immovable for pistons; lets light through and is no place to spawn, suffocate or conduct redstone.
     */
    public static final Block WATER_WHEEL_PART = new WaterWheelPartBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD)
            .strength(2.0f, 3.0f)
            .sound(SoundType.WOOD)
            .ignitedByLava()
            .noOcclusion()
            .noLootTable()
            .forceSolidOn()
            .pushReaction(PushReaction.BLOCK)
            .isValidSpawn((state, level, pos, type) -> false)
            .isRedstoneConductor((state, level, pos) -> false)
            .isSuffocating((state, level, pos) -> false)
            .isViewBlocking((state, level, pos) -> false));
    public static final Item WATER_WHEEL_ITEM = new BlockItem(WATER_WHEEL, new Item.Properties());
    public static final BlockEntityType<WaterWheelBlockEntity> WATER_WHEEL_ENTITY =
            BlockEntityType.Builder.of(WaterWheelBlockEntity::new, WATER_WHEEL).build(null);
    /** Plain menu type: the screen needs no block position, all values arrive through the menu sync. */
    public static final MenuType<ProcessingMenu> HAND_MILL_MENU = new MenuType<>(
            (id, inventory) -> new ProcessingMenu(JonaCraftIndustry.HAND_MILL_MACHINE, id, inventory), FeatureFlags.VANILLA_SET);
    public static final MenuType<ProcessingMenu> SAW_BENCH_MENU = new MenuType<>(
            (id, inventory) -> new ProcessingMenu(JonaCraftIndustry.SAW_BENCH_MACHINE, id, inventory), FeatureFlags.VANILLA_SET);

    /** Pressing recipes of the loaded datapacks ({@code "type": "jonacraft_industry:pressing"}). */
    public static final MachineRecipe.Kind PRESSING = new MachineRecipe.Kind(IndustryIds.PRESSING, true);
    /** Own synthesized creak of the screw press (see industry/SOUND_SOURCES.md). */
    public static final SoundEvent PRESS_SOUND = SoundEvent.createVariableRangeEvent(id(IndustryIds.SOUND_PRESS));
    /** Own synthesized transport sounds (see industry/SOUND_SOURCES.md): belt loop, chute drop, gauge click. */
    public static final SoundEvent BELT_SOUND = SoundEvent.createVariableRangeEvent(id(IndustryIds.SOUND_BELT));
    public static final SoundEvent CHUTE_SOUND = SoundEvent.createVariableRangeEvent(id(IndustryIds.SOUND_CHUTE));
    public static final SoundEvent GAUGE_SOUND = SoundEvent.createVariableRangeEvent(id(IndustryIds.SOUND_GAUGE));
    public static final Machine SCREW_PRESS_MACHINE = new Machine(IndustryIds.SCREW_PRESS, PRESSING,
            MillRecipes.pressingDefaults(), () -> JonaCraftIndustry.SCREW_PRESS_ENTITY, () -> JonaCraftIndustry.SCREW_PRESS_MENU,
            PRESS_SOUND, 0.5f, 1.0f, MachinePower.SCREW_PRESS_MIN, IndustryIds.FEATURE_PRESS);
    public static final Block SCREW_PRESS = new ScrewPressBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD)
            .strength(2.0f, 3.0f)
            .sound(SoundType.WOOD)
            .ignitedByLava()
            .noOcclusion());
    public static final Item SCREW_PRESS_ITEM = new BlockItem(SCREW_PRESS, new Item.Properties());
    public static final BlockEntityType<ProcessingBlockEntity> SCREW_PRESS_ENTITY = BlockEntityType.Builder.of(
            (pos, state) -> new ProcessingBlockEntity(JonaCraftIndustry.SCREW_PRESS_MACHINE, pos, state), SCREW_PRESS).build(null);
    public static final MenuType<ProcessingMenu> SCREW_PRESS_MENU = new MenuType<>(
            (id, inventory) -> new ProcessingMenu(JonaCraftIndustry.SCREW_PRESS_MACHINE, id, inventory), FeatureFlags.VANILLA_SET);
    /** Pressed seed oil in a bottle; the bottle comes back when it is used in crafting, like honey. */
    public static final Item SEED_OIL = new Item(new Item.Properties().craftRemainder(Items.GLASS_BOTTLE).stacksTo(16));
    /** What is left of the seeds: animal feed (vanilla food tags), a weak furnace fuel and compost; not edible. */
    public static final Item PRESS_CAKE = new TooltipItem(new Item.Properties(), IndustryIds.PRESS_CAKE);
    /** Press cake and flour: food every farm animal accepts (see {@link PressCakeUses}); not edible. */
    public static final Item ANIMAL_FEED = new TooltipItem(new Item.Properties(), IndustryIds.ANIMAL_FEED);
    public static final Item IRON_PLATE = new TooltipItem(new Item.Properties(), IndustryIds.IRON_PLATE);
    public static final Item COPPER_PLATE = new TooltipItem(new Item.Properties(), IndustryIds.COPPER_PLATE);
    public static final Item GOLD_PLATE = new TooltipItem(new Item.Properties(), IndustryIds.GOLD_PLATE);
    public static final Block POWER_GAUGE = new PowerGaugeBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD)
            .strength(1.5f, 3.0f)
            .sound(SoundType.WOOD)
            .ignitedByLava()
            .noOcclusion());
    public static final Item POWER_GAUGE_ITEM = new BlockItem(POWER_GAUGE, new Item.Properties());
    public static final BlockEntityType<PowerGaugeBlockEntity> POWER_GAUGE_ENTITY =
            BlockEntityType.Builder.of(PowerGaugeBlockEntity::new, POWER_GAUGE).build(null);
    /** Creative-only test source: no loot table, no recipe, set by right-click (see {@link CreativeMotorBlock}). */
    public static final Block CREATIVE_MOTOR = new CreativeMotorBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL)
            .strength(2.0f, 6.0f)
            .sound(SoundType.METAL)
            .noLootTable());
    /** Wind-driven rotation source (see {@link WindRotorBlock}); crafted from planks, iron plates and a shaft. */
    public static final Block WIND_ROTOR = new WindRotorBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD)
            .strength(2.0f, 3.0f)
            .sound(SoundType.WOOD)
            .noOcclusion());
    public static final Item WIND_ROTOR_ITEM = new BlockItem(WIND_ROTOR, new Item.Properties());
    public static final BlockEntityType<WindRotorBlockEntity> WIND_ROTOR_ENTITY =
            BlockEntityType.Builder.of(WindRotorBlockEntity::new, WIND_ROTOR).build(null);
    public static final Block HARVESTER = new HarvesterBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD).strength(2.0f, 3.0f).sound(SoundType.WOOD));
    public static final Item HARVESTER_ITEM = new BlockItem(HARVESTER, new Item.Properties());
    public static final BlockEntityType<HarvesterBlockEntity> HARVESTER_ENTITY =
            BlockEntityType.Builder.of(HarvesterBlockEntity::new, HARVESTER).build(null);
    public static final Block GENERATOR = new GeneratorBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL).strength(3.0f, 6.0f).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final Item GENERATOR_ITEM = new BlockItem(GENERATOR, new Item.Properties());
    public static final BlockEntityType<GeneratorBlockEntity> GENERATOR_ENTITY =
            BlockEntityType.Builder.of(GeneratorBlockEntity::new, GENERATOR).build(null);
    public static final Block ELECTRIC_MOTOR = new ElectricMotorBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL).strength(3.0f, 6.0f).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final Item ELECTRIC_MOTOR_ITEM = new BlockItem(ELECTRIC_MOTOR, new Item.Properties());
    public static final BlockEntityType<ElectricMotorBlockEntity> ELECTRIC_MOTOR_ENTITY =
            BlockEntityType.Builder.of(ElectricMotorBlockEntity::new, ELECTRIC_MOTOR).build(null);
    public static final Block BATTERY = new BatteryBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL).strength(3.0f, 6.0f).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final Item BATTERY_ITEM = new BlockItem(BATTERY, new Item.Properties());
    public static final BlockEntityType<BatteryBlockEntity> BATTERY_ENTITY =
            BlockEntityType.Builder.of(BatteryBlockEntity::new, BATTERY).build(null);
    public static final Block COPPER_CABLE = new CableBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_ORANGE).strength(0.8f, 3.0f).sound(SoundType.COPPER).noOcclusion());
    public static final Item COPPER_CABLE_ITEM = new BlockItem(COPPER_CABLE, new Item.Properties());
    public static final Item CREATIVE_MOTOR_ITEM = new BlockItem(CREATIVE_MOTOR, new Item.Properties());
    public static final BlockEntityType<CreativeMotorBlockEntity> CREATIVE_MOTOR_ENTITY =
            BlockEntityType.Builder.of(CreativeMotorBlockEntity::new, CREATIVE_MOTOR).build(null);
    /** Wooden gravity chute: single items downhill, no power. */
    public static final Block CHUTE = new ChuteBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD)
            .strength(1.5f, 3.0f)
            .sound(SoundType.WOOD)
            .ignitedByLava()
            .noOcclusion());
    public static final Item CHUTE_ITEM = new BlockItem(CHUTE, new Item.Properties());
    public static final BlockEntityType<ChuteBlockEntity> CHUTE_ENTITY =
            BlockEntityType.Builder.of(ChuteBlockEntity::new, CHUTE).build(null);
    /** Shaft-driven conveyor belt. */
    public static final Block BELT = new BeltBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD)
            .strength(1.0f, 3.0f)
            .sound(SoundType.WOOD)
            .ignitedByLava()
            .noOcclusion());
    public static final Item BELT_ITEM = new BlockItem(BELT, new Item.Properties());
    public static final BlockEntityType<BeltBlockEntity> BELT_ENTITY =
            BlockEntityType.Builder.of(BeltBlockEntity::new, BELT).build(null);

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override public void onInitialize() {
        Registry.register(BuiltInRegistries.SOUND_EVENT, id(IndustryIds.SOUND_SAW), SAW_SOUND);
        Registry.register(BuiltInRegistries.SOUND_EVENT, id(IndustryIds.SOUND_GRIND), GRIND_SOUND);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.HAND_MILL), HAND_MILL);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.HAND_MILL), HAND_MILL_ITEM);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.IRON_CONCENTRATE), IRON_CONCENTRATE);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.COPPER_CONCENTRATE), COPPER_CONCENTRATE);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.GOLD_CONCENTRATE), GOLD_CONCENTRATE);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.FLOUR), FLOUR);
        Registry.register(BuiltInRegistries.RECIPE_TYPE, id(IndustryIds.MILLING), MILLING.type());
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id(IndustryIds.MILLING), MILLING.serializer());
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.HAND_MILL), HAND_MILL_ENTITY);
        Registry.register(BuiltInRegistries.MENU, id(IndustryIds.HAND_MILL), HAND_MILL_MENU);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.SAW_BENCH), SAW_BENCH);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.SAW_BENCH), SAW_BENCH_ITEM);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.SAWDUST), SAWDUST);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.DOUGH), DOUGH);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.SAWDUST_PILE), SAWDUST_PILE);
        FlammableBlockRegistry.getDefaultInstance().add(SAWDUST_PILE, 60, 100);
        IndustryConfig.load();
        IndustrySettings.publish();
        Registry.register(BuiltInRegistries.RECIPE_TYPE, id(IndustryIds.SAWING), SAWING.type());
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id(IndustryIds.SAWING), SAWING.serializer());
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.SAW_BENCH), SAW_BENCH_ENTITY);
        Registry.register(BuiltInRegistries.MENU, id(IndustryIds.SAW_BENCH), SAW_BENCH_MENU);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.SHAFT), SHAFT);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.SHAFT), SHAFT_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.SHAFT), SHAFT_ENTITY);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.GEARBOX), GEARBOX);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.GEARBOX), GEARBOX_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.GEARBOX), GEARBOX_ENTITY);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.REDUCTION_GEAR), REDUCTION_GEAR);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.REDUCTION_GEAR), REDUCTION_GEAR_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.REDUCTION_GEAR), REDUCTION_GEAR_ENTITY);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.WATER_WHEEL), WATER_WHEEL);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.WATER_WHEEL_PART), WATER_WHEEL_PART);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.WATER_WHEEL), WATER_WHEEL_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.WATER_WHEEL), WATER_WHEEL_ENTITY);
        // Registered whether switched on or not, so worlds that contain them always load (see FeatureSwitches).
        Registry.register(BuiltInRegistries.SOUND_EVENT, id(IndustryIds.SOUND_PRESS), PRESS_SOUND);
        Registry.register(BuiltInRegistries.SOUND_EVENT, id(IndustryIds.SOUND_BELT), BELT_SOUND);
        Registry.register(BuiltInRegistries.SOUND_EVENT, id(IndustryIds.SOUND_CHUTE), CHUTE_SOUND);
        Registry.register(BuiltInRegistries.SOUND_EVENT, id(IndustryIds.SOUND_GAUGE), GAUGE_SOUND);
        Registry.register(BuiltInRegistries.RECIPE_TYPE, id(IndustryIds.PRESSING), PRESSING.type());
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id(IndustryIds.PRESSING), PRESSING.serializer());
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.SCREW_PRESS), SCREW_PRESS);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.SCREW_PRESS), SCREW_PRESS_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.SCREW_PRESS), SCREW_PRESS_ENTITY);
        Registry.register(BuiltInRegistries.MENU, id(IndustryIds.SCREW_PRESS), SCREW_PRESS_MENU);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.SEED_OIL), SEED_OIL);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.PRESS_CAKE), PRESS_CAKE);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.IRON_PLATE), IRON_PLATE);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.COPPER_PLATE), COPPER_PLATE);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.GOLD_PLATE), GOLD_PLATE);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.POWER_GAUGE), POWER_GAUGE);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.POWER_GAUGE), POWER_GAUGE_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.POWER_GAUGE), POWER_GAUGE_ENTITY);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.CHUTE), CHUTE);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.CHUTE), CHUTE_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.CHUTE), CHUTE_ENTITY);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.BELT), BELT);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.BELT), BELT_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.BELT), BELT_ENTITY);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.HARVESTER), HARVESTER);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.HARVESTER), HARVESTER_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.HARVESTER), HARVESTER_ENTITY);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.GENERATOR), GENERATOR);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.GENERATOR), GENERATOR_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.GENERATOR), GENERATOR_ENTITY);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.ELECTRIC_MOTOR), ELECTRIC_MOTOR);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.ELECTRIC_MOTOR), ELECTRIC_MOTOR_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.ELECTRIC_MOTOR), ELECTRIC_MOTOR_ENTITY);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.BATTERY), BATTERY);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.BATTERY), BATTERY_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.BATTERY), BATTERY_ENTITY);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.COPPER_CABLE), COPPER_CABLE);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.COPPER_CABLE), COPPER_CABLE_ITEM);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.WIND_ROTOR), WIND_ROTOR);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.WIND_ROTOR), WIND_ROTOR_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.WIND_ROTOR), WIND_ROTOR_ENTITY);
        Registry.register(BuiltInRegistries.BLOCK, id(IndustryIds.CREATIVE_MOTOR), CREATIVE_MOTOR);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.CREATIVE_MOTOR), CREATIVE_MOTOR_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(IndustryIds.CREATIVE_MOTOR), CREATIVE_MOTOR_ENTITY);
        Registry.register(BuiltInRegistries.ITEM, id(IndustryIds.ANIMAL_FEED), ANIMAL_FEED);
        CompostingChanceRegistry.INSTANCE.add(PRESS_CAKE, PressCakeUses.CAKE_COMPOST_CHANCE);
        FuelRegistry.INSTANCE.add(PRESS_CAKE, PressCakeUses.CAKE_FUEL_TICKS);
        FeatureCondition.register();
        IndustryDebug.register();

        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS)
                .register(entries -> {
                    entries.accept(HAND_MILL_ITEM);
                    entries.accept(SAW_BENCH_ITEM);
                    if (SCREW_PRESS_MACHINE.enabled()) entries.accept(SCREW_PRESS_ITEM);
                    entries.accept(SHAFT_ITEM);
                    entries.accept(GEARBOX_ITEM);
                    if (IndustryConfig.features().gear()) entries.accept(REDUCTION_GEAR_ITEM);
                    if (IndustryConfig.features().gauge()) entries.accept(POWER_GAUGE_ITEM);
                    entries.accept(WATER_WHEEL_ITEM);
                    if (IndustryConfig.features().chute()) entries.accept(CHUTE_ITEM);
                    if (IndustryConfig.features().belt()) entries.accept(BELT_ITEM);
                    entries.accept(WIND_ROTOR_ITEM);
                    entries.accept(HARVESTER_ITEM);
                    entries.accept(COPPER_CABLE_ITEM);
                    entries.accept(GENERATOR_ITEM);
                    entries.accept(ELECTRIC_MOTOR_ITEM);
                    entries.accept(BATTERY_ITEM);
                    entries.accept(CREATIVE_MOTOR_ITEM);
                });
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.INGREDIENTS)
                .register(entries -> {
                    entries.accept(IRON_CONCENTRATE);
                    entries.accept(COPPER_CONCENTRATE);
                    entries.accept(GOLD_CONCENTRATE);
                    entries.accept(FLOUR);
                    entries.accept(SAWDUST);
                    entries.accept(DOUGH);
                    if (SCREW_PRESS_MACHINE.enabled()) {
                        entries.accept(SEED_OIL);
                        entries.accept(PRESS_CAKE);
                        entries.accept(ANIMAL_FEED);
                        entries.accept(IRON_PLATE);
                        entries.accept(COPPER_PLATE);
                        entries.accept(GOLD_PLATE);
                    }
                });

        JonaCraftCore.capabilities().register(MILL_RECIPES_CAPABILITY, MILL_RECIPES);
        JonaCraftCore.LOGGER.info("JonaCraft Industry initialized (hand mill, saw bench, screw press, shaft, gearbox, reduction gear, power gauge, water wheel)");
    }
}
