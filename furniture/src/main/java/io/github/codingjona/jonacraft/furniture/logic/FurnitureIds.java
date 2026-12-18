package io.github.codingjona.jonacraft.furniture.logic;

import java.util.ArrayList;
import java.util.List;

/** Names of everything this module registers. Free of Minecraft classes so the self-test can use it. */
public final class FurnitureIds {
    public static final String MOD_ID = "jonacraft_furniture";
    public static final String PRESSBOARD = "pressboard";
    public static final List<String> FINISHES = List.of("white", "birch", "charcoal");
    public static final List<String> BUILDING = List.of(
            "laminated_pressboard", "laminated_pressboard_stairs", "laminated_pressboard_slab", "laminated_pressboard_panel");
    public static final List<String> FURNITURE = List.of(
            "shelf_unit", "side_table", "dining_table", "chair", "drawer_chest", "wall_shelf");
    public static final String SEAT = "seat";
    public static final String STORAGE = "storage";

    private FurnitureIds() {
    }

    public static String of(String finish, String kind) {
        return finish + "_" + kind;
    }

    /** Every block id (each has a block item of the same id), in creative-tab order. */
    public static List<String> allBlocks() {
        List<String> ids = new ArrayList<>();
        ids.add(PRESSBOARD);
        for (String finish : FINISHES) {
            for (String kind : BUILDING) {
                ids.add(of(finish, kind));
            }
        }
        for (String finish : FINISHES) {
            for (String kind : FURNITURE) {
                ids.add(of(finish, kind));
            }
        }
        return List.copyOf(ids);
    }
}
