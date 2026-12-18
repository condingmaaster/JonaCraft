package io.github.codingjona.jonacraft.terra.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Mountain heather: a low ground-cover plant with the vanilla bush rules (grows on dirt-like blocks). */
public final class HeatherBlock extends BushBlock {
    public static final MapCodec<HeatherBlock> CODEC = simpleCodec(HeatherBlock::new);
    private static final VoxelShape SHAPE = Block.box(1.0, 0.0, 1.0, 15.0, 8.0, 15.0);

    public HeatherBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override protected MapCodec<HeatherBlock> codec() {
        return CODEC;
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
