package io.github.codingjona.jonacraft.furniture;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.furniture.logic.Boxes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Dining table. Tables of the same finish join along one horizontal axis: a joined end has no legs.
 * {@code neg} and {@code pos} say whether the end towards the negative or positive direction of the axis is joined.
 */
public class TableBlock extends Block {
    public static final MapCodec<TableBlock> CODEC = simpleCodec(TableBlock::new);
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    public static final BooleanProperty NEG = BooleanProperty.create("neg");
    public static final BooleanProperty POS = BooleanProperty.create("pos");
    private final VoxelShape[] shapes = new VoxelShape[8];

    public TableBlock(Properties properties) {
        super(properties);
        for (int i = 0; i < 8; i++) {
            boolean z = (i & 1) != 0;
            boolean neg = (i & 2) != 0;
            boolean pos = (i & 4) != 0;
            double[][] boxes = Boxes.concat(
                    Boxes.TABLE_TOP,
                    neg ? new double[0][] : Boxes.TABLE_LEGS_NEG,
                    pos ? new double[0][] : Boxes.TABLE_LEGS_POS);
            // A quarter turn maps the low-x end to the low-z end, so "neg" keeps its meaning on both axes.
            shapes[i] = FurnitureBlock.shapeOf(Boxes.rotate(boxes, z ? 1 : 0));
        }
        registerDefaultState(stateDefinition.any()
                .setValue(AXIS, Direction.Axis.X).setValue(NEG, false).setValue(POS, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, NEG, POS);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        LevelReader level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        // Across the player's view by default; next to an existing table of this kind, continue its line.
        Direction.Axis axis = context.getHorizontalDirection().getClockWise().getAxis();
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockState neighbour = level.getBlockState(pos.relative(direction));
            if (neighbour.is(this) && neighbour.getValue(AXIS) == direction.getAxis()) {
                axis = direction.getAxis();
                break;
            }
        }
        return connect(defaultBlockState().setValue(AXIS, axis), level, pos);
    }

    private BlockState connect(BlockState state, LevelReader level, BlockPos pos) {
        Direction.Axis axis = state.getValue(AXIS);
        Direction negative = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE);
        return state
                .setValue(NEG, joins(level.getBlockState(pos.relative(negative)), axis))
                .setValue(POS, joins(level.getBlockState(pos.relative(negative.getOpposite())), axis));
    }

    private boolean joins(BlockState neighbour, Direction.Axis axis) {
        return neighbour.is(this) && neighbour.getValue(AXIS) == axis;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        return direction.getAxis() == state.getValue(AXIS) ? connect(state, level, pos) : state;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes[(state.getValue(AXIS) == Direction.Axis.Z ? 1 : 0)
                | (state.getValue(NEG) ? 2 : 0) | (state.getValue(POS) ? 4 : 0)];
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        if (rotation == Rotation.NONE) {
            return state;
        }
        Direction.Axis axis = state.getValue(AXIS);
        boolean neg = state.getValue(NEG);
        boolean pos = state.getValue(POS);
        Direction negative = rotation.rotate(Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE));
        boolean swap = negative.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        return state.setValue(AXIS, negative.getAxis()).setValue(NEG, swap ? pos : neg).setValue(POS, swap ? neg : pos);
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }
}
