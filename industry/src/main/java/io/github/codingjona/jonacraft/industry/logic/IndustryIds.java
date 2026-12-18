package io.github.codingjona.jonacraft.industry.logic;

import java.util.List;

/** Namespaced ids owned by the Industry module. Pure Java so tests can check resources against them. */
public final class IndustryIds {
    public static final String MOD_ID = "jonacraft_industry";
    public static final String HAND_MILL = "hand_mill";
    public static final String IRON_CONCENTRATE = "iron_concentrate";
    public static final String SHAFT = "shaft";
    public static final String WATER_WHEEL = "water_wheel";

    /** Paths registered as blocks (each also has a block item and a block entity of the same path). */
    public static final List<String> BLOCKS = List.of(HAND_MILL, SHAFT, WATER_WHEEL);
    /** Wooden blocks: mined with an axe; all others in {@link #BLOCKS} need a pickaxe. */
    public static final List<String> AXE_BLOCKS = List.of(SHAFT, WATER_WHEEL);
    /** Blocks whose model is split into a static part and a "_rotor" model turned by the renderer. */
    public static final List<String> ROTOR_BLOCKS = List.of(HAND_MILL, SHAFT, WATER_WHEEL);
    /** Paths registered as plain items. */
    public static final String COPPER_CONCENTRATE = "copper_concentrate";
    public static final String GOLD_CONCENTRATE = "gold_concentrate";
    public static final String FLOUR = "flour";
    /** Recipe type and serializer id of milling recipes. */
    public static final String MILLING = "milling";
    public static final List<String> ITEMS = List.of(IRON_CONCENTRATE, COPPER_CONCENTRATE, GOLD_CONCENTRATE, FLOUR);

    public static String id(String path) { return MOD_ID + ":" + path; }

    private IndustryIds() {}
}
