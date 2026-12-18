package io.github.codingjona.jonacraft.industry.logic;

import java.util.List;

/** Namespaced ids owned by the Industry module. Pure Java so tests can check resources against them. */
public final class IndustryIds {
    public static final String MOD_ID = "jonacraft_industry";
    public static final String HAND_MILL = "hand_mill";
    public static final String IRON_CONCENTRATE = "iron_concentrate";

    /** Paths registered as blocks (each also has a block item and a block entity of the same path). */
    public static final List<String> BLOCKS = List.of(HAND_MILL);
    /** Paths registered as plain items. */
    public static final List<String> ITEMS = List.of(IRON_CONCENTRATE);

    public static String id(String path) { return MOD_ID + ":" + path; }

    private IndustryIds() {}
}
