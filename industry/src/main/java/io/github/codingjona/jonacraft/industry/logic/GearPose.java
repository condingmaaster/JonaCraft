package io.github.codingjona.jonacraft.industry.logic;

/**
 * How the reduction gear's models, authored along Y with the big wheel up, are laid towards a facing. Pure
 * Java: the blockstate file and the renderer both use these rotations (the self-test compares the file with
 * this table), so a gear is drawn the way its block state says. The numbers are those of a blockstate
 * variant: {@code x} first, then {@code y}.
 */
public final class GearPose {
    /** Facing names as {@code Direction#getSerializedName} gives them. */
    public static final String[] FACINGS = {"up", "down", "north", "east", "south", "west"};

    /** The "x" rotation of the variant for a facing: 0 up, 180 down, 90 for the four horizontal ones. */
    public static int stateX(String facing) {
        return switch (facing) {
            case "up" -> 0;
            case "down" -> 180;
            default -> 90;
        };
    }

    /** The "y" rotation of the variant for a facing: 0 north (and vertical), then 90 per step clockwise from above. */
    public static int stateY(String facing) {
        return switch (facing) {
            case "east" -> 90;
            case "south" -> 180;
            case "west" -> 270;
            default -> 0;
        };
    }

    private GearPose() {}
}
