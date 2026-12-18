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

    /** Paths registered as blocks (each also has a block item and a block entity of the same path). */
    public static final List<String> BLOCKS = List.of(HAND_MILL, SHAFT, WATER_WHEEL, SAW_BENCH, GEARBOX);
    /** Wooden blocks: mined with an axe; all others in {@link #BLOCKS} need a pickaxe. */
    public static final List<String> AXE_BLOCKS = List.of(SHAFT, WATER_WHEEL, SAW_BENCH, GEARBOX);
    /** Blocks whose model is split into a static part and a "_rotor" model turned by the renderer. */
    public static final List<String> ROTOR_BLOCKS = List.of(HAND_MILL, SHAFT, WATER_WHEEL, SAW_BENCH, GEARBOX);
    /** Processing machines: blocks with the shared slots, screen, hopper faces and shaft input. */
    public static final List<String> MACHINES = List.of(HAND_MILL, SAW_BENCH);
    /** Paths registered as plain items. */
    public static final String COPPER_CONCENTRATE = "copper_concentrate";
    public static final String GOLD_CONCENTRATE = "gold_concentrate";
    public static final String FLOUR = "flour";
    /** Recipe type and serializer id of milling recipes. */
    public static final String MILLING = "milling";
    /** Flour and water, baked into bread with a better wheat-to-bread ratio than vanilla. */
    public static final String DOUGH = "dough";
    public static final List<String> ITEMS = List.of(IRON_CONCENTRATE, COPPER_CONCENTRATE, GOLD_CONCENTRATE, FLOUR, SAWDUST, DOUGH);
    /** Food recipes that use flour (file names under data/jonacraft_industry/recipe/). */
    public static final List<String> FLOUR_RECIPES = List.of("bread_from_flour", "dough", "bread_from_smelting_dough",
            "bread_from_smoking_dough", "bread_from_campfire_cooking_dough", "cake_from_flour", "cookie_from_flour",
            "pumpkin_pie_from_flour");

    /** Layered sawdust that piles up around a working saw bench: a block without item, recipe or block entity. */
    public static final String SAWDUST_PILE = "sawdust_pile";

    /** Sound event paths (as registered and as keys of assets/jonacraft_industry/sounds.json). */
    public static final String SOUND_SAW = "block.saw_bench.saw";
    public static final String SOUND_GRIND = "block.hand_mill.grind";
    public static final List<String> SOUND_EVENTS = List.of(SOUND_SAW, SOUND_GRIND);

    public static String id(String path) { return MOD_ID + ":" + path; }

    private IndustryIds() {}
}
