package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Shaft-driven screw press: a basin with a spout at the front, two posts at the sides (where the shafts
 * connect) and a crossbeam carrying a vertical screw with a pressing plate. See {@link ProcessingBlock} for
 * the interaction rule; unlike the hand mill it cannot be cranked (see
 * {@link io.github.codingjona.jonacraft.industry.logic.MachinePower}). The outline leaves out the turning
 * screw and plate, which stay inside it.
 */
public final class ScrewPressBlock extends ProcessingBlock {
    public static final MapCodec<ScrewPressBlock> CODEC = simpleCodec(ScrewPressBlock::new);
    /** Posts left and right (along X) as the model is authored, facing north. */
    private static final VoxelShape SHAPE_NS = Shapes.or(
            Block.box(1, 0, 1, 15, 5, 15),
            Block.box(1, 5, 6, 3, 16, 10),
            Block.box(13, 5, 6, 15, 16, 10),
            Block.box(3, 13, 6, 13, 16, 10),
            Block.box(0, 6, 6, 1, 10, 10),
            Block.box(15, 6, 6, 16, 10, 10));
    /** The same turned by 90 degrees, posts front and back of the block (along Z). */
    private static final VoxelShape SHAPE_EW = Shapes.or(
            Block.box(1, 0, 1, 15, 5, 15),
            Block.box(6, 5, 1, 10, 16, 3),
            Block.box(6, 5, 13, 10, 16, 15),
            Block.box(6, 13, 3, 10, 16, 13),
            Block.box(6, 6, 0, 10, 10, 1),
            Block.box(6, 6, 15, 10, 10, 16));

    public ScrewPressBlock(Properties properties) { super(properties); }

    @Override protected MapCodec<ScrewPressBlock> codec() { return CODEC; }

    @Override protected Machine machine() { return JonaCraftIndustry.SCREW_PRESS_MACHINE; }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? SHAPE_NS : SHAPE_EW;
    }
}
