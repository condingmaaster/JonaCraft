package io.github.codingjona.jonacraft.industry;

import net.minecraft.util.StringRepresentable;

/**
 * Shape of a belt segment along its travel direction: flat, climbing one block towards the front
 * ({@link #UP}), or descending one block towards the front ({@link #DOWN}); or a flat quarter-turn curve fed
 * from the left ({@link #CURVE_LEFT}) or the right ({@link #CURVE_RIGHT}) side. Curves and slopes never combine.
 */
public enum BeltSlope implements StringRepresentable {
    FLAT("flat"),
    UP("up"),
    DOWN("down"),
    CURVE_LEFT("curve_left"),
    CURVE_RIGHT("curve_right");

    private final String name;

    BeltSlope(String name) { this.name = name; }

    @Override public String getSerializedName() { return name; }
}
