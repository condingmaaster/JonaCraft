package io.github.codingjona.jonacraft.industry;

import net.minecraft.util.StringRepresentable;

/**
 * Shape of a belt segment along its travel direction: flat, climbing one block towards the front
 * ({@link #UP}), or descending one block towards the front ({@link #DOWN}).
 */
public enum BeltSlope implements StringRepresentable {
    FLAT("flat"),
    UP("up"),
    DOWN("down");

    private final String name;

    BeltSlope(String name) { this.name = name; }

    @Override public String getSerializedName() { return name; }
}
