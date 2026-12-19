package io.github.codingjona.jonacraft.furniture;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The invisible light that follows a player carrying a lit lamp (see {@link HeldLight}). It has no shape, no
 * collision, no drops and no item, can be replaced by anything, is destroyed by pistons and lets skylight through. It
 * is deliberately not an air block ({@code isAir()} stays false), so nothing that treats air specially can mistake it.
 * It cleans itself up: placed, it schedules a check every {@link #CHECK_TICKS} ticks and removes itself as soon as no
 * carrier of a lit lamp is tracking it, which covers crashes, chunk unloads, deaths and dimension changes.
 */
public class HeldLampLightBlock extends Block {
    public static final int CHECK_TICKS = 20;
    private static final MapCodec<HeldLampLightBlock> CODEC = simpleCodec(HeldLampLightBlock::new);

    public HeldLampLightBlock(Properties properties) {
        super(properties);
    }

    static Properties lightProperties(int level) {
        return Properties.of().replaceable().noCollission().noOcclusion().noLootTable().instabreak()
                .pushReaction(PushReaction.DESTROY).lightLevel(state -> level).isValidSpawn((s, g, p, t) -> false)
                .isSuffocating((s, g, p) -> false).isViewBlocking((s, g, p) -> false);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0f;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level instanceof ServerLevel server && !oldState.is(this)) {
            server.scheduleTick(pos, this, CHECK_TICKS);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (HeldLight.isWanted(level, pos)) {
            level.scheduleTick(pos, this, CHECK_TICKS);
        } else {
            level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }
}
