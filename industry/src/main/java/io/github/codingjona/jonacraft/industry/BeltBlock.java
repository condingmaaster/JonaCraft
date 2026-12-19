package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.industry.logic.IndustryIds;
import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Shaft-driven conveyor belt, 6 pixels high. Items ride towards {@link #FACING} and are handed to the
 * block in front: another belt (straight on, or from the side for a corner), a chute, a machine or any
 * container. A full or missing target stops the belt's front item; nothing is ever spilled. To the rotation
 * network a belt is a small consumer that also passes rotation on along both horizontal axes, so one shaft
 * at any belt drives the whole connected line. No redstone of any kind.
 */
public final class BeltBlock extends Block implements EntityBlock, RotationPart {
    public static final MapCodec<BeltBlock> CODEC = simpleCodec(BeltBlock::new);
    /** Direction the items travel. */
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 6, 16);

    public BeltBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<BeltBlock> codec() { return CODEC; }

    @Override public RotationNetwork.Part rotationPart(BlockState state) {
        return IndustryConfig.features().enabled(IndustryIds.FEATURE_BELT) ? RotationNetwork.Part.BELT : RotationNetwork.Part.NONE;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    /** Items run away from the player who places it. */
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BeltBlockEntity(pos, state); }

    @SuppressWarnings("unchecked")
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (type != JonaCraftIndustry.BELT_ENTITY) return null;
        return level.isClientSide
                ? (BlockEntityTicker<T>) (BlockEntityTicker<BeltBlockEntity>) BeltBlockEntity::clientTick
                : (BlockEntityTicker<T>) (BlockEntityTicker<BeltBlockEntity>) BeltBlockEntity::serverTick;
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from,
                                             boolean moving) {
        super.neighborChanged(state, level, pos, block, from, moving);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof BeltBlockEntity belt) belt.wake();
    }

    /** Breaking a belt drops every item on it; nothing is lost. */
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof BeltBlockEntity belt) {
            belt.dropAll();
        }
        super.onRemove(state, level, pos, newState, moving);
    }

    /** Empty hand: what the belt carries and why it does or does not run, in the action bar. */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof BeltBlockEntity belt) {
            player.displayClientMessage(belt.statusText(), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.belt").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.belt.power").withStyle(ChatFormatting.GRAY));
    }
}
