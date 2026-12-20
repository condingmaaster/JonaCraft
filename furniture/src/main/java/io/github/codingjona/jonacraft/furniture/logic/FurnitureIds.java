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
    /** Oil lamp: the standing lamp (with the item) and its wall-mounted form (no item of its own). */
    public static final String OIL_LAMP = "oil_lamp";
    public static final String WALL_OIL_LAMP = "wall_oil_lamp";
    public static final List<String> LAMPS = List.of(OIL_LAMP, WALL_OIL_LAMP);
    /** Invisible light block that follows a player carrying a lit lamp; no item. */
    public static final String HELD_LIGHT = "held_lamp_light";
    /** Block entity type shared by both lamp blocks. */
    public static final String LAMP_BLOCK_ENTITY = "oil_lamp";

    private FurnitureIds() {
    }

    public static String of(String finish, String kind) {
        return finish + "_" + kind;
    }

    /** Every block id, in creative-tab order. Every block except the wall lamp has a block item of the same id. */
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
        ids.addAll(LAMPS);
        return List.copyOf(ids);
    }

    /** Every item id: the block ids without the wall lamp, which is placed with the oil lamp item. */
    public static List<String> allItems() {
        List<String> ids = new ArrayList<>(allBlocks());
        ids.remove(WALL_OIL_LAMP);
        return List.copyOf(ids);
    }
}
