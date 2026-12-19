package io.github.codingjona.jonacraft.furniture;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.furniture.logic.ShelfLayout;

/**
 * Wall shelf: a board on two brackets against the wall it was placed on, holding {@value ShelfLayout#WALL_SLOTS}
 * items that stand on the board in the world (drawn by the shelf unit renderer, sent to clients like a shelf unit's).
 * Right-click opens the vanilla hopper screen with its five slots; breaking it drops the contents.
 */
public class WallShelfBlock extends StorageBlock {
    private final double[][] boxes;

    public WallShelfBlock(Properties properties, double[][] boxes) {
        super(properties, boxes, ShelfLayout.WALL_SLOTS, true, true);
        this.boxes = boxes;
    }

    @Override
    protected MapCodec<StorageBlock> codec() {
        return simpleCodec(properties -> new WallShelfBlock(properties, boxes));
    }
}
