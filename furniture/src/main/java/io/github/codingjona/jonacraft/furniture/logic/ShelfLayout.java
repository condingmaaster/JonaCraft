package io.github.codingjona.jonacraft.furniture.logic;

/**
 * Where the nine slots of a shelf unit stand, in model pixels of a shelf whose front faces north (front edge at
 * z = 0, back panel at z = 15). Slots 0-3 stand on the middle shelf (top at y = 9), slots 4-8 on the bottom board
 * (top at y = 2), each row from left to right as seen from the front (high x to low x). Pure arithmetic, no Minecraft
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
