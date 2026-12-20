package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import io.github.codingjona.jonacraft.industry.logic.WheelGeometry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Wooden water wheel on a horizontal axle. Flowing water next to its rim makes rotation, which leaves
 * through shafts on the axle (both ends).
 *
 * <p>Footprint: this block is the hub, with a collision box 12 wide along the axle. The drawn wheel is 44
 * pixels across and so reaches 14 pixels into the eight positions around the hub in its plane; those hold
 * invisible {@link WaterWheelPartBlock}s that give the wheel its outline and collision there. A wheel can
 * only be placed where all eight are free, and it forms and dissolves its body itself. A hub without a
 * body (from a world saved before the body existed, or set by a command into a blocked place) keeps
 * working by the old rule and forms its body as soon as the eight positions are free and dry; it never
 * displaces the water that drives it.
 */
public final class WaterWheelBlock extends Block implements EntityBlock, RotationPart {
    public static final MapCodec<WaterWheelBlock> CODEC = simpleCodec(WaterWheelBlock::new);
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    private static final VoxelShape SHAPE_X = Block.box(2, 0, 0, 14, 16, 16);
    private static final VoxelShape SHAPE_Z = Block.box(0, 0, 2, 16, 16, 14);

    public WaterWheelBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Z));
    }

    @Override protected MapCodec<WaterWheelBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS);
    }

    /**
     * The axle points along the player's view, so the wheel is seen face-on when placed. Placement is
     * refused, with a note above the hotbar, unless the eight positions of the body are free.
     */
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction.Axis axis = context.getHorizontalDirection().getAxis();
        Level level = context.getLevel();
        if (!bodyFree(level, context.getClickedPos(), axis, true)) {
            Player player = context.getPlayer();
            if (player != null && !level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.jonacraft_industry.water_wheel.blocked"), true);
            }
            return null;
        }
        return defaultBlockState().setValue(AXIS, axis);
    }

    /** Position of the body part at {@code (side, up)} from the hub, written into {@code cursor}. */
    static BlockPos.MutableBlockPos spot(BlockPos.MutableBlockPos cursor, BlockPos hub, Direction.Axis axis, int side, int up) {
        boolean alongX = axis == Direction.Axis.X;
        return cursor.set(hub.getX() + (alongX ? 0 : side), hub.getY() + up, hub.getZ() + (alongX ? side : 0));
    }

    private static BlockState partState(Direction.Axis axis, int side, int up) {
        return JonaCraftIndustry.WATER_WHEEL_PART.defaultBlockState()
                .setValue(WaterWheelPartBlock.AXIS, axis)
                .setValue(WaterWheelPartBlock.SIDE, side + 1)
                .setValue(WaterWheelPartBlock.UP, up + 1);
    }

    /** Whether {@code state} is this hub's body part for {@code (side, up)}. */
    static boolean isPart(BlockState state, Direction.Axis axis, int side, int up) {
        return state == partState(axis, side, up);
    }

    /**
     * Whether the body could be formed around {@code hub}: all eight positions loaded, inside the world and
     * holding nothing but air, replaceable plants and the like, water, or parts of this very hub. Water
     * only counts as free when {@code water} is set: someone placing a wheel may displace it, but a hub
     * forming its body by itself never does, because the water in those positions is what drives a hub
     * without a body. Never loads a chunk.
     */
    static boolean bodyFree(Level level, BlockPos hub, Direction.Axis axis, boolean water) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int[] at : WheelGeometry.spots()) {
            spot(cursor, hub, axis, at[0], at[1]);
            if (level.isOutsideBuildHeight(cursor) || !level.isLoaded(cursor)) return false;
            BlockState state = level.getBlockState(cursor);
            if (isPart(state, axis, at[0], at[1])) continue;
            FluidState fluid = state.getFluidState();
            if (!fluid.isEmpty() && (!water || !fluid.is(FluidTags.WATER))) return false;
            if (!state.isAir() && !state.canBeReplaced()) return false;
        }
        return true;
    }

    /** Whether all eight body parts of {@code hub} are in place. Never loads a chunk. */
    static boolean bodyComplete(Level level, BlockPos hub, Direction.Axis axis) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int[] at : WheelGeometry.spots()) {
            spot(cursor, hub, axis, at[0], at[1]);
            if (!level.isLoaded(cursor) || !isPart(level.getBlockState(cursor), axis, at[0], at[1])) return false;
        }
        return true;
    }

    /** Puts the eight parts in place if {@link #bodyFree} allows; returns whether the body now exists. */
    static boolean formBody(Level level, BlockPos hub, Direction.Axis axis, boolean water) {
        if (!bodyFree(level, hub, axis, water)) return false;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int[] at : WheelGeometry.spots()) {
            spot(cursor, hub, axis, at[0], at[1]);
            BlockState part = partState(axis, at[0], at[1]);
            if (level.getBlockState(cursor) != part) level.setBlock(cursor, part, Block.UPDATE_ALL);
        }
        return true;
    }

    /** A freshly set hub (placed by a player or a command) forms its body at once where it can. */
    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moved) {
        super.onPlace(state, level, pos, oldState, moved);
        if (!level.isClientSide && !oldState.is(this)) formBody(level, pos, state.getValue(AXIS), true);
    }

    /** The body goes with the hub. Parts in chunks that are not loaded are left to remove themselves. */
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, level, pos, newState, moved);
        if (level.isClientSide || state.is(newState.getBlock())) return;
        Direction.Axis axis = state.getValue(AXIS);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int[] at : WheelGeometry.spots()) {
            spot(cursor, pos, axis, at[0], at[1]);
            if (level.isLoaded(cursor) && isPart(level.getBlockState(cursor), axis, at[0], at[1])) {
                level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        if (rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90) {
            return state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
        }
        return state;
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(AXIS) == Direction.Axis.X ? SHAPE_X : SHAPE_Z;
    }

    /**
     * Empty main hand: the wheel says in the action bar what it delivers, how many of its positions have
     * flowing water and the one most useful next step. It reads the numbers of its own once-a-second
     * evaluation, so a click scans nothing. Anything held is used normally.
     */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        return explain(level, pos, player);
    }

    static InteractionResult explain(Level level, BlockPos hub, Player player) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockEntity(hub) instanceof WaterWheelBlockEntity wheel) {
            player.displayClientMessage(wheel.explanation(), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public RotationNetwork.Part rotationPart(BlockState state) {
        return RotationNetwork.Part.source(RotationPart.axisIndex(state.getValue(AXIS)));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WaterWheelBlockEntity(pos, state);
    }

    @SuppressWarnings("unchecked")
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != JonaCraftIndustry.WATER_WHEEL_ENTITY) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<WaterWheelBlockEntity>) WaterWheelBlockEntity::serverTick;
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.water_wheel").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.water_wheel.space").withStyle(ChatFormatting.GRAY));
    }
}
