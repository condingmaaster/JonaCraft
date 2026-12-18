package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Low wooden bench with a circular saw blade; see {@link ProcessingBlock} for the interaction rule.
 * The outline is the bench without the blade, which turns and reaches four pixels above the table.
 */
public final class SawBenchBlock extends ProcessingBlock {
    public static final MapCodec<SawBenchBlock> CODEC = simpleCodec(SawBenchBlock::new);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 10, 16);

    public SawBenchBlock(Properties properties) { super(properties); }

    @Override protected MapCodec<SawBenchBlock> codec() { return CODEC; }

    @Override protected Machine machine() { return JonaCraftIndustry.SAW_BENCH_MACHINE; }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
