package io.github.codingjona.jonacraft.furniture.logic;

/**
 * Where the nine slots of a shelf unit stand, in model pixels of a shelf whose front faces north (front edge at
 * z = 0, back panel at z = 15). Slots 0-3 stand on the middle shelf (top at y = 9), slots 4-8 on the bottom board
 * (top at y = 2), each row from left to right as seen from the front (high x to low x). The wall shelf's five slots
 * stand in one row on its board (see {@link #WALL_SLOTS}). Pure arithmetic, no Minecraft
 * classes, so the self-test can check it.
 */
public final class ShelfLayout {
    public static final int SLOTS = 9;
    /** Edge length of a block item's cube, in pixels. */
    public static final float BLOCK_SIZE = 3.5f;
    /** Height of a flat item standing upright, in pixels (the compartments are 6 pixels high). */
    public static final float FLAT_SIZE = 5f;
    public static final float LEAN_DEGREES = 8f;
    private static final float[] UPPER_X = {12.9f, 9.65f, 6.35f, 3.1f};
    private static final float[] LOWER_X = {13.2f, 10.6f, 8.0f, 5.4f, 2.8f};

    private ShelfLayout() {
    }

    public static float x(int slot) {
        return slot < 4 ? UPPER_X[slot] : LOWER_X[slot - 4];
    }

    /**
     * Height of the board the slot stands on. A shelf connected to one below has no base of its own: its lower row
     * stands on the lower shelf's top board, level with this block's floor.
     */
    public static float y(int slot, boolean connectedBelow) {
        return slot < 4 ? 9f : connectedBelow ? 0f : 2f;
    }

    /** Flat items lean against the back, staggered a little; blocks stand in the middle of the board. */
    public static float z(int slot, boolean block) {
        if (block) {
            return slot % 2 == 0 ? 9.0f : 10.0f;
        }
        return slot % 2 == 0 ? 12.6f : 11.8f;
    }

    // ---------------------------------------------------------------- wall shelf
    /** Slots of a wall shelf: one row on its board, alternating between a front and a back position. */
    public static final int WALL_SLOTS = 5;
    private static final float[] WALL_X = {14f, 11f, 8f, 5f, 2f};
    /** Top of the wall shelf's board (board y 8..10, depth z 9..16 with the wall behind z = 16). */
    public static final float WALL_BOARD_TOP = 10f;

    /** Left to right as seen from the front (high x to low x), 3 pixels apart over the full board width. */
    public static float wallX(int slot) {
        return WALL_X[slot];
    }

    /**
     * Blocks stand alternately at the front and the back of the 7 pixel deep board, so neighbouring cubes (3 pixels
     * apart) sit in different rows; flat items lean against the wall, staggered a little.
     */
    public static float wallZ(int slot, boolean block) {
        if (block) {
            return slot % 2 == 0 ? 11.0f : 14.0f;
        }
        return slot % 2 == 0 ? 13.8f : 13.0f;
    }

    // ---------------------------------------------------------------- shared by both pieces
    /** X of a slot on a wall shelf ({@code wall}) or a shelf unit. */
    public static float x(boolean wall, int slot) {
        return wall ? wallX(slot) : x(slot);
    }

    public static float y(boolean wall, int slot, boolean connectedBelow) {
        return wall ? WALL_BOARD_TOP : y(slot, connectedBelow);
    }

    public static float z(boolean wall, int slot, boolean block) {
        return wall ? wallZ(slot, block) : z(slot, block);
    }

    public static int slots(boolean wall) {
        return wall ? WALL_SLOTS : SLOTS;
    }

    /** A small turn per slot, fixed by position and slot so the same shelf always looks the same. */
    public static float yawDegrees(long seed, int slot, boolean block) {
        long h = seed * 0x9E3779B97F4A7C15L + slot * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        float unit = ((h >>> 40) & 0xFFFF) / 65535f;
        float range = block ? 14f : 7f;
        return (unit * 2f - 1f) * range;
    }
}
