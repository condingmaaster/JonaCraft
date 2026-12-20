package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Wooden gravity chute: an open wooden funnel. It takes one item at a time from the container above it
 * (through that container's bottom face, like a hopper would) or from a dropped item that lands in it,
 * and lets it fall into the block below, or one block down and one to the side when it points sideways.
 * No power, no filter, only downhill, half as fast as a hopper. No redstone of any kind.
 */
public final class ChuteBlock extends Block implements EntityBlock {
    public static final MapCodec<ChuteBlock> CODEC = simpleCodec(ChuteBlock::new);
    /** Down, or the side its spout points to (the item then lands one block down on that side). */
    public static final DirectionProperty FACING = BlockStateProperties.FACING_HOPPER;

    private static final VoxelShape BASIN = Shapes.join(Block.box(1, 8, 1, 15, 16, 15),
            Block.box(3, 9, 3, 13, 16, 13), BooleanOp.ONLY_FIRST);
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        SHAPES.put(Direction.DOWN, Shapes.or(BASIN, Block.box(5, 0, 5, 11, 8, 11)));
        SHAPES.put(Direction.NORTH, Shapes.or(BASIN, Block.box(5, 2, 0, 11, 8, 8)));
        SHAPES.put(Direction.SOUTH, Shapes.or(BASIN, Block.box(5, 2, 8, 11, 8, 16)));
        SHAPES.put(Direction.WEST, Shapes.or(BASIN, Block.box(0, 2, 5, 8, 8, 11)));
        SHAPES.put(Direction.EAST, Shapes.or(BASIN, Block.box(8, 2, 5, 16, 8, 11)));
    }

    public ChuteBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.DOWN));
    }

    @Override protected MapCodec<ChuteBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    /** Like a hopper: placed against the side of a block it points there, otherwise straight down. */
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction towards = context.getClickedFace().getOpposite();
        return defaultBlockState().setValue(FACING, towards.getAxis() == Direction.Axis.Y ? Direction.DOWN : towards);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override protected boolean isPathfindable(BlockState state, PathComputationType type) { return false; }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ChuteBlockEntity(pos, state); }

    @SuppressWarnings("unchecked")
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != JonaCraftIndustry.CHUTE_ENTITY) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<ChuteBlockEntity>) ChuteBlockEntity::serverTick;
    }

    /** A dropped item resting in the basin is caught, one item at a time (an event, not a search). */
    @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !(entity instanceof ItemEntity item) || item.getY() < pos.getY() + 0.5) return;
        if (level.getBlockEntity(pos) instanceof ChuteBlockEntity chute) chute.catchItem(item);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from,
                                             boolean moving) {
        super.neighborChanged(state, level, pos, block, from, moving);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ChuteBlockEntity chute) chute.wake();
    }

    /** Breaking the chute drops the item it holds; nothing is lost. */
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof ChuteBlockEntity chute) {
            ItemStack held = chute.takeAll();
            if (!held.isEmpty()) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, held);
        }
        super.onRemove(state, level, pos, newState, moving);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.chute").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.chute.place").withStyle(ChatFormatting.GRAY));
    }
}
