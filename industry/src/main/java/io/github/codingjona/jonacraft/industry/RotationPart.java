package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Implemented by blocks that take part in rotation networks. This is the whole connection contract for
 * other machines: say what the block is ({@link RotationNetwork.Part}) and, for shafts and consumers, let
 * the block entity implement {@link RotationReceiver}.
 */
public interface RotationPart {
    RotationNetwork.Part rotationPart(BlockState state);

    static int axisIndex(Direction.Axis axis) {
        return switch (axis) {
            case X -> RotationNetwork.AXIS_X;
            case Y -> RotationNetwork.AXIS_Y;
            case Z -> RotationNetwork.AXIS_Z;
        };
    }
}
