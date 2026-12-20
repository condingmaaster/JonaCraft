package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/**
 * Block of a processing machine (hand mill, saw bench). Interaction rule (main hand decides):
 * <ul>
 *   <li>empty hand: crank; the action bar shows the status and how to open the screen;</li>
 *   <li>sneaking with both hands empty: open the screen;</li>
 *   <li>an item the machine can process: quick-insert the held stack;</li>
 *   <li>any other item: open the screen (the held item is not used).</li>
 * </ul>
 * Sneaking while holding an item never reaches the block (vanilla uses the item instead).
 * Shafts drive the machine through its left and right faces: the axis across the front.
 */
public abstract class ProcessingBlock extends BaseEntityBlock implements RotationPart {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    protected ProcessingBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    protected abstract Machine machine();

    /** A machine switched off in the config is no consumer: it takes no share of a line's power. */
    @Override public RotationNetwork.Part rotationPart(BlockState state) {
        if (!machine().enabled()) return RotationNetwork.Part.NONE;
        Direction.Axis facing = state.getValue(FACING).getAxis();
        return RotationNetwork.Part.consumer(RotationPart.axisIndex(
                facing == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ProcessingBlockEntity(machine(), pos, state);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, machine().entityType(),
                level.isClientSide ? ProcessingBlockEntity::clientTick : ProcessingBlockEntity::serverTick);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                        Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ProcessingBlockEntity machine) {
            if (machine().accepts(level, stack) || machine().acceptsVessel(level, stack)) machine.insertFrom(player, stack);
            else player.openMenu(machine);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ProcessingBlockEntity machine) {
            if (player.isShiftKeyDown()) player.openMenu(machine);
            else machine.crank(player);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          TooltipFlag flag) {
        for (String line : new String[]{"crank", "open", "shaft", "sides"}) {
            tooltip.add(Component.translatable(machine().key("tooltip", line)).withStyle(ChatFormatting.GRAY));
        }
        if (machine() == JonaCraftIndustry.HAND_MILL_MACHINE) {
            tooltip.add(Component.translatable("tooltip." + JonaCraftIndustry.MOD_ID + ".hand_mill.turntable").withStyle(ChatFormatting.GRAY));
        }
        // The press says it plainly: one bottle goes into every bottle of oil (it is not lost, it is the oil's bottle).
        if (machine().usesVessels()) {
            tooltip.add(Component.translatable(machine().key("tooltip", "bottle")).withStyle(ChatFormatting.GRAY));
        }
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof ProcessingBlockEntity machine) {
            machine.dropContents();
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}
