package io.github.codingjona.jonacraft.automation;

import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.ArrayList;
import java.util.List;

/**
 * Programmable controller: holds a script (programmed with a book and quill or a written book, one use) that it
 * runs about twice a second, reading redstone and adjacent containers and driving redstone outputs and item moves.
 * Empty-hand use shows the last log, error and steps used. See {@link io.github.codingjona.jonacraft.automation.logic.Script}.
 */
public final class ControllerBlock extends BaseEntityBlock {
    public static final MapCodec<ControllerBlock> CODEC = simpleCodec(ControllerBlock::new);

    public ControllerBlock(Properties properties) { super(properties); }

    @Override protected MapCodec<ControllerBlock> codec() { return CODEC; }

    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ControllerBlockEntity(pos, state);
    }

    @SuppressWarnings("unchecked")
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != JonaCraftAutomation.CONTROLLER_ENTITY) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<ControllerBlockEntity>) ControllerBlockEntity::serverTick;
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }

    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        // The direction points from the asking neighbour to this block, so the side that faces the neighbour is its opposite.
        return level.getBlockEntity(pos) instanceof ControllerBlockEntity controller
                ? controller.output(direction.getOpposite()) : 0;
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                        Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(Items.WRITABLE_BOOK) && !stack.is(Items.WRITTEN_BOOK)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ControllerBlockEntity controller) {
            String error = controller.program(pagesOf(stack));
            player.displayClientMessage(error == null
                    ? Component.translatable("message.jonacraft_automation.programmed")
                    : Component.translatable("message.jonacraft_automation.rejected", error), false);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ControllerBlockEntity controller) {
            for (Component line : controller.describe()) player.displayClientMessage(line, false);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** The pages of a book joined by line breaks. */
    static String pagesOf(ItemStack book) {
        List<String> pages = new ArrayList<>();
        var writable = book.get(DataComponents.WRITABLE_BOOK_CONTENT);
        if (writable != null) writable.getPages(false).forEach(pages::add);
        var written = book.get(DataComponents.WRITTEN_BOOK_CONTENT);
        if (written != null) written.pages().forEach(page -> pages.add(page.raw().getString()));
        return String.join("\n", pages);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          net.minecraft.world.item.TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.jonacraft_automation.controller").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.jonacraft_automation.controller.2").withStyle(ChatFormatting.GRAY));
    }
}
