package io.github.codingjona.jonacraft.terra.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Sedge: a stiff grass-like tuft of wet ground. Like short grass (replaceable, drops only with shears), but it
 * also roots in the waterline soils sand, gravel and clay, where the stream banks and lake shores are.
 */
public final class SedgeBlock extends BushBlock {
    public static final MapCodec<SedgeBlock> CODEC = simpleCodec(SedgeBlock::new);
    private static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 14.0, 14.0);

    public SedgeBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override protected MapCodec<SedgeBlock> codec() {
        return CODEC;
    }

    @Override protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
        return super.mayPlaceOn(state, level, pos) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL)
                || state.is(Blocks.CLAY);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
