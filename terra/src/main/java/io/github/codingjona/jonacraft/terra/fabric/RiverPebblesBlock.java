package io.github.codingjona.jonacraft.terra.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Rounded river pebbles: one to three stones lying on a block, stacked like sea pickles by using another
 * pebble on them. Waterloggable, needs a sturdy top face below, walk-through (the stones are only a few pixels
 * high). The loot table drops one pebble per stone.
 */
public final class RiverPebblesBlock extends Block implements SimpleWaterloggedBlock {
    public static final MapCodec<RiverPebblesBlock> CODEC = simpleCodec(RiverPebblesBlock::new);
    public static final int MAX_PEBBLES = 3;
    public static final IntegerProperty PEBBLES = IntegerProperty.create("pebbles", 1, MAX_PEBBLES);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    /** Outline per count: the stones of the models, rounded out to one box. */
    private static final VoxelShape[] SHAPES = {
            Block.box(5.0, 0.0, 5.0, 11.0, 3.0, 11.0),
            Block.box(3.0, 0.0, 3.0, 13.0, 3.0, 13.0),
            Block.box(2.0, 0.0, 2.0, 14.0, 4.0, 14.0)};

    public RiverPebblesBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PEBBLES, 1).setValue(WATERLOGGED, false));
    }

    @Override protected MapCodec<RiverPebblesBlock> codec() {
        return CODEC;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState here = context.getLevel().getBlockState(context.getClickedPos());
        if (here.is(this)) return here.setValue(PEBBLES, Math.min(MAX_PEBBLES, here.getValue(PEBBLES) + 1));
        boolean water = context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER;
        return defaultBlockState().setValue(WATERLOGGED, water);
    }

    @Override protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        return !context.isSecondaryUseActive() && context.getItemInHand().is(asItem())
                && state.getValue(PEBBLES) < MAX_PEBBLES || super.canBeReplaced(state, context);
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    @Override protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour,
                                               LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (!state.canSurvive(level, pos)) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(PEBBLES) - 1];
    }

    @Override protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return type == PathComputationType.WATER && state.getValue(WATERLOGGED) || type == PathComputationType.LAND;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PEBBLES, WATERLOGGED);
    }
}
