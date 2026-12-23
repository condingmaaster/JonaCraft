package io.github.codingjona.jonacraft.industry.logic;

import java.util.List;

/** Namespaced ids owned by the Industry module. Pure Java so tests can check resources against them. */
public final class IndustryIds {
    public static final String MOD_ID = "jonacraft_industry";
    public static final String HAND_MILL = "hand_mill";
    public static final String IRON_CONCENTRATE = "iron_concentrate";
    public static final String SHAFT = "shaft";
    public static final String WATER_WHEEL = "water_wheel";
    /** Invisible body part of the water wheel: a block without item, drops, recipe or block entity. */
    public static final String WATER_WHEEL_PART = "water_wheel_part";
    public static final String SAW_BENCH = "saw_bench";
    public static final String GEARBOX = "gearbox";
    public static final String SAWDUST = "sawdust";
    /** Recipe type and serializer id of sawing recipes. */
    public static final String SAWING = "sawing";
    /** Shaft-driven screw press: seeds to seed oil (in glass bottles) and press cake. */
    public static final String SCREW_PRESS = "screw_press";
    /** Recipe type and serializer id of pressing recipes. */
    public static final String PRESSING = "pressing";
    /** In-line gauge that shows the power its shaft line carries. */
    public static final String POWER_GAUGE = "power_gauge";
    /** Creative-only test motor: not in {@link #BLOCKS} because it has no loot table, recipe or survival use. */
    public static final String CREATIVE_MOTOR = "creative_motor";
    /** Wooden gravity chute: moves single items down or diagonally down, no power. */
    public static final String CHUTE = "chute";
    /** Shaft-driven conveyor belt. */
    public static final String BELT = "belt";
    /** Inline reduction gear: a 2:1 gear in a shaft line (slower and stronger on the big side, see GearStage). */
    public static final String REDUCTION_GEAR = "reduction_gear";
    /** Rotor with four blades in the wind: a rotation source that gives more power the higher it stands (see WindRule). */
    public static final String WIND_ROTOR = "wind_rotor";
    /** Rotation consumer that harvests and replants ripe crops in front of it. */
    public static final String HARVESTER = "harvester";
    /** The low-voltage network: generator (rotation to energy), copper cable and electric motor (energy to rotation). */
    public static final String GENERATOR = "generator";
    public static final String ELECTRIC_MOTOR = "electric_motor";
    public static final String COPPER_CABLE = "copper_cable";
    public static final String BATTERY = "battery";
    public static final List<String> ELECTRIC_BLOCKS = List.of(GENERATOR, ELECTRIC_MOTOR, COPPER_CABLE, BATTERY);

    /** Paths registered as blocks (each also has a block item and a block entity of the same path). */
    public static final List<String> BLOCKS = List.of(HAND_MILL, SHAFT, WATER_WHEEL, SAW_BENCH, GEARBOX, SCREW_PRESS, POWER_GAUGE, CHUTE, BELT, REDUCTION_GEAR, WIND_ROTOR, HARVESTER);
    /** Wooden blocks: mined with an axe; all others in {@link #BLOCKS} need a pickaxe. */
    public static final List<String> AXE_BLOCKS = List.of(SHAFT, WATER_WHEEL, SAW_BENCH, GEARBOX, SCREW_PRESS, POWER_GAUGE, CHUTE, BELT, REDUCTION_GEAR, WIND_ROTOR, HARVESTER);
    /** Blocks whose model is split into a static part and a "_rotor" model turned by the renderer. */
    public static final List<String> ROTOR_BLOCKS = List.of(HAND_MILL, SHAFT, WATER_WHEEL, SAW_BENCH, GEARBOX, SCREW_PRESS, POWER_GAUGE, REDUCTION_GEAR, WIND_ROTOR);
    /** Processing machines: blocks with the shared slots, screen, hopper faces and shaft input. */
    public static final List<String> MACHINES = List.of(HAND_MILL, SAW_BENCH, SCREW_PRESS);
    /** Paths registered as plain items. */
    public static final String COPPER_CONCENTRATE = "copper_concentrate";
    public static final String GOLD_CONCENTRATE = "gold_concentrate";
    public static final String FLOUR = "flour";
    /** Recipe type and serializer id of milling recipes. */
    public static final String MILLING = "milling";
    /** Flour and water, baked into bread with a better wheat-to-bread ratio than vanilla. */
    public static final String DOUGH = "dough";
    /** Pressed seed oil in a glass bottle; the bottle is returned when the oil is used in crafting. */
    public static final String SEED_OIL = "seed_oil";
    /** What is left of the seeds after pressing: animal feed and compost. */
    public static final String PRESS_CAKE = "press_cake";
    /** Press cake and flour, made into feed that every farm animal accepts. */
    public static final String ANIMAL_FEED = "animal_feed";
    /** Pressed metal sheets: the screw press turns 2 ingots into 3 plates, and plate recipes cost the same count as the ingot recipes. */
    public static final String IRON_PLATE = "iron_plate";
    public static final String COPPER_PLATE = "copper_plate";
    public static final String GOLD_PLATE = "gold_plate";
    public static final List<String> ITEMS = List.of(IRON_CONCENTRATE, COPPER_CONCENTRATE, GOLD_CONCENTRATE, FLOUR, SAWDUST, DOUGH,
            SEED_OIL, PRESS_CAKE, ANIMAL_FEED, IRON_PLATE, COPPER_PLATE, GOLD_PLATE);
    /** Food recipes that use flour (file names under data/jonacraft_industry/recipe/). */
    public static final List<String> FLOUR_RECIPES = List.of("bread_from_flour", "dough", "bread_from_smelting_dough",
            "bread_from_smoking_dough", "bread_from_campfire_cooking_dough", "cake_from_flour", "cookie_from_flour",
            "pumpkin_pie_from_flour");

    /** Layered sawdust that piles up around a working saw bench: a block without item, recipe or block entity. */
    public static final String SAWDUST_PILE = "sawdust_pile";

    /** Sound event paths (as registered and as keys of assets/jonacraft_industry/sounds.json). */
    public static final String SOUND_SAW = "block.saw_bench.saw";
    public static final String SOUND_GRIND = "block.hand_mill.grind";
    public static final String SOUND_PRESS = "block.screw_press.press";
    public static final String SOUND_BELT = "block.belt.run";
    public static final String SOUND_CHUTE = "block.chute.drop";
    public static final String SOUND_GAUGE = "block.power_gauge.click";
    public static final List<String> SOUND_EVENTS = List.of(SOUND_SAW, SOUND_GRIND, SOUND_PRESS, SOUND_BELT, SOUND_CHUTE,
            SOUND_GAUGE);
    /** Sound events made of one seamless loop (one file, replayed at its own length) instead of variants. */
    public static final List<String> LOOP_SOUNDS = List.of(SOUND_BELT);

    /** Load condition type that keeps a recipe out while its feature is switched off in the config. */
    public static final String CONDITION_FEATURE = "feature_enabled";
    /** Config feature names (keys {@code <feature>.enabled}) usable in that condition. */
    public static final String FEATURE_PRESS = "press";
    public static final String FEATURE_GAUGE = "gauge";
    public static final String FEATURE_CHUTE = "chute";
    public static final String FEATURE_BELT = "belt";
    public static final String FEATURE_GEAR = "reduction_gear";
    public static final List<String> FEATURES = List.of(FEATURE_PRESS, FEATURE_GAUGE, FEATURE_CHUTE, FEATURE_BELT, FEATURE_GEAR);
    /** Switch (key {@code belt_carry.enabled}) for running belts carrying mobs and players; no recipe uses it. */
    public static final String SWITCH_BELT_CARRY = "belt_carry";
    /** Switch (key {@code turntable.enabled}) for a running hand mill carrying what stands on it round its axis. */
    public static final String SWITCH_TURNTABLE = "turntable";
    /** Key {@code turntable.rotate_player_view}: the turntable also turns the camera of a player standing on it (default off). */
    public static final String KEY_TURNTABLE_VIEW = "turntable.rotate_player_view";

    public static String id(String path) { return MOD_ID + ":" + path; }

    private IndustryIds() {}
}
