package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Hand-cranked mill; see {@link ProcessingBlock} for the interaction rule. */
public final class HandMillBlock extends ProcessingBlock {
    public static final MapCodec<HandMillBlock> CODEC = simpleCodec(HandMillBlock::new);
    /** Plinth, millstones and hopper; the crank handle is left out so the outline is rotation-independent. */
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0, 0, 0, 16, 5, 16),
            Block.box(2, 5, 2, 14, 11, 14),
            Block.box(4, 11, 4, 12, 16, 12));

    public HandMillBlock(Properties properties) { super(properties); }

    @Override protected MapCodec<HandMillBlock> codec() { return CODEC; }

    @Override protected Machine machine() { return JonaCraftIndustry.HAND_MILL_MACHINE; }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
