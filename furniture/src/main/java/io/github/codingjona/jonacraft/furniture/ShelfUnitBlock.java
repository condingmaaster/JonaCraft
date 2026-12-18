package io.github.codingjona.jonacraft.furniture;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.furniture.logic.ShelfGroups;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Shelf unit (nine slots). Shelf units of the same finish and facing that touch side by side or on top of each other
 * connect: {@code left}, {@code right}, {@code up}, {@code down} (as seen from the front) say which neighbours are
 * part of the same shelf. Only {@code right} and {@code down} change the model (the shelf drops its right wall and its
 * base, so the neighbour's wall or top board is the single shared divider). Opening one shelf opens a window of up to
 * six connected shelves as one chest screen, see {@link ShelfGroups}.
 */
public class ShelfUnitBlock extends StorageBlock {
    public static final BooleanProperty LEFT = BooleanProperty.create("left");
    public static final BooleanProperty RIGHT = BooleanProperty.create("right");
    public static final BooleanProperty UP = BooleanProperty.create("up");
    public static final BooleanProperty DOWN = BooleanProperty.create("down");
    private static final MenuType<?>[] MENUS = {MenuType.GENERIC_9x1, MenuType.GENERIC_9x2, MenuType.GENERIC_9x3,
            MenuType.GENERIC_9x4, MenuType.GENERIC_9x5, MenuType.GENERIC_9x6};
    private final double[][] boxes;

    public ShelfUnitBlock(Properties properties, double[][] boxes) {
        super(properties, boxes, 1);
        this.boxes = boxes;
        // Saved states from before the connections existed load with these defaults (not connected).
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(LEFT, false).setValue(RIGHT, false).setValue(UP, false).setValue(DOWN, false));
    }

    @Override
    protected MapCodec<StorageBlock> codec() {
        return simpleCodec(properties -> new ShelfUnitBlock(properties, boxes));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LEFT, RIGHT, UP, DOWN);
    }

    /** The direction to the shelf's right as seen by someone standing in front of it. */
    static Direction right(Direction facing) {
        return facing.getCounterClockWise();
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        return state == null ? null : connect(state, context.getLevel(), context.getClickedPos());
    }

    /** Recomputes the four connection properties from the neighbours. */
    BlockState connect(BlockState state, BlockGetter level, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        Direction right = right(facing);
        return state
                .setValue(RIGHT, joins(state, level.getBlockState(pos.relative(right))))
                .setValue(LEFT, joins(state, level.getBlockState(pos.relative(right.getOpposite()))))
                .setValue(UP, joins(state, level.getBlockState(pos.above())))
                .setValue(DOWN, joins(state, level.getBlockState(pos.below())));
    }

    private boolean joins(BlockState self, BlockState neighbour) {
        return neighbour.is(this) && neighbour.getValue(FACING) == self.getValue(FACING);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        return connect(state, level, pos);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        BlockState mirrored = super.mirror(state, mirror);
        if (mirror == Mirror.NONE) {
            return mirrored;
        }
        return mirrored.setValue(LEFT, state.getValue(RIGHT)).setValue(RIGHT, state.getValue(LEFT));
    }

    /**
     * Shelves placed before connections existed load unconnected; the first server tick after loading fixes their
     * state once. Later changes come through {@link #updateShape}.
     */
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
            BlockEntityType<T> type) {
        if (level.isClientSide || type != JonaCraftFurniture.STORAGE) {
            return null;
        }
        return (tickLevel, pos, tickState, blockEntity) -> {
            if (blockEntity instanceof StorageBlockEntity storage && storage.needsConnectionCheck()) {
                BlockState connected = connect(tickState, tickLevel, pos);
                if (connected != tickState) {
                    tickLevel.setBlock(pos, connected, Block.UPDATE_CLIENTS);
                }
            }
        };
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        List<StorageBlockEntity> window = window(level, pos, state);
        if (window.size() <= 1) {
            return super.useWithoutItem(state, level, pos, player, hit);
        }
        ShelfGroupContainer container = new ShelfGroupContainer(window);
        int rows = container.members();
        Component title = Component.translatable(getDescriptionId());
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, p) -> new ChestMenu(MENUS[rows - 1], id, inventory, container, rows), title));
        return InteractionResult.CONSUME;
    }

    /** The shelves that share a screen with the one at {@code pos}, in screen order (top row first). */
    public List<StorageBlockEntity> window(Level level, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        Direction right = right(facing);
        ShelfGroups.Membership membership = (col, row) -> {
            BlockPos at = pos.relative(right, col).above(row);
            if (!level.isLoaded(at)) {
                return false;
            }
            BlockState other = level.getBlockState(at);
            return joins(state, other) && level.getBlockEntity(at) instanceof StorageBlockEntity;
        };
        List<int[]> group = ShelfGroups.discover(membership, ShelfGroups.MAX_GROUP);
        List<StorageBlockEntity> out = new ArrayList<>();
        for (int[] cell : ShelfGroups.window(group, 0, 0)) {
            if (level.getBlockEntity(pos.relative(right, cell[0]).above(cell[1])) instanceof StorageBlockEntity be) {
                out.add(be);
            }
        }
        return out;
    }
}
