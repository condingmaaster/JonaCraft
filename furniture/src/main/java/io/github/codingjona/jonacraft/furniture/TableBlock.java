package io.github.codingjona.jonacraft.furniture;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.furniture.logic.Boxes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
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
 * Dining table. Tables of the same finish join with every horizontal neighbour of the same finish, so rows of any
 * length and large surfaces form; legs stand only in corners where both sides are open. There is no length limit:
 * each block only looks at its four direct neighbours.
 *
 * <p>The properties are relative to {@code axis} (kept from the first version, so tables saved before keep their
 * meaning): {@code neg}/{@code pos} are the joined ends towards the negative/positive direction of the axis,
 * {@code left}/{@code right} the joined sides as seen looking along the axis towards positive (axis x: north/south,
 * axis z: east/west). {@code left} and {@code right} were added later and default to false.
 */
public class TableBlock extends Block {
    public static final MapCodec<TableBlock> CODEC = simpleCodec(TableBlock::new);
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    public static final BooleanProperty NEG = BooleanProperty.create("neg");
    public static final BooleanProperty POS = BooleanProperty.create("pos");
    public static final BooleanProperty LEFT = BooleanProperty.create("left");
    public static final BooleanProperty RIGHT = BooleanProperty.create("right");
    /** North, east, south, west: the order of quarter turns from north. */
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private final VoxelShape[] shapes = new VoxelShape[16];

    public TableBlock(Properties properties) {
        super(properties);
        for (int mask = 0; mask < 16; mask++) {
            boolean[] joined = new boolean[4];
            for (int side = 0; side < 4; side++) {
                joined[side] = (mask & (1 << side)) != 0;
            }
            shapes[mask] = FurnitureBlock.shapeOf(Boxes.table(joined));
        }
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.X)
                .setValue(NEG, false).setValue(POS, false).setValue(LEFT, false).setValue(RIGHT, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, NEG, POS, LEFT, RIGHT);
    }

    /** The property that says whether the neighbour in world direction {@code side} is joined. */
    static BooleanProperty property(Direction.Axis axis, Direction side) {
        if (axis == Direction.Axis.X) {
            return switch (side) {
                case WEST -> NEG;
                case EAST -> POS;
                case NORTH -> LEFT;
                default -> RIGHT;
            };
        }
        return switch (side) {
            case NORTH -> NEG;
            case SOUTH -> POS;
            case EAST -> LEFT;
            default -> RIGHT;
        };
    }

    private static int mask(BlockState state) {
        Direction.Axis axis = state.getValue(AXIS);
        int mask = 0;
        for (int side = 0; side < 4; side++) {
            if (state.getValue(property(axis, SIDES[side]))) {
                mask |= 1 << side;
            }
        }
        return mask;
    }

    private static BlockState withMask(BlockState state, Direction.Axis axis, int mask) {
        BlockState out = state.setValue(AXIS, axis);
        for (int side = 0; side < 4; side++) {
            out = out.setValue(property(axis, SIDES[side]), (mask & (1 << side)) != 0);
        }
        return out;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockGetter level = context.getLevel();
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

    private BlockState connect(BlockState state, BlockGetter level, BlockPos pos) {
        int mask = 0;
        for (int side = 0; side < 4; side++) {
            if (level.getBlockState(pos.relative(SIDES[side])).is(this)) {
                mask |= 1 << side;
            }
        }
        return withMask(state, state.getValue(AXIS), mask);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        return direction.getAxis().isHorizontal() ? connect(state, level, pos) : state;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes[mask(state)];
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        int mask = mask(state);
        int turned = 0;
        for (int side = 0; side < 4; side++) {
            if ((mask & (1 << side)) != 0) {
                turned |= 1 << indexOf(rotation.rotate(SIDES[side]));
            }
        }
        Direction.Axis axis = rotation.rotate(Direction.fromAxisAndDirection(state.getValue(AXIS),
                Direction.AxisDirection.POSITIVE)).getAxis();
        return withMask(state, axis, turned);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        int mask = mask(state);
        int mirrored = 0;
        for (int side = 0; side < 4; side++) {
            if ((mask & (1 << side)) != 0) {
                mirrored |= 1 << indexOf(mirror.mirror(SIDES[side]));
            }
        }
        return withMask(state, state.getValue(AXIS), mirrored);
    }

    private static int indexOf(Direction side) {
        for (int i = 0; i < 4; i++) {
            if (SIDES[i] == side) {
                return i;
            }
        }
        throw new IllegalArgumentException(side.toString());
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }
}
