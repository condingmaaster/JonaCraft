package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.industry.logic.ElectricNet;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/** Battery: stores surplus energy of its network and gives it back when the generators fall short. */
public final class BatteryBlock extends BaseEntityBlock implements ElectricPart {
    public static final MapCodec<BatteryBlock> CODEC = simpleCodec(BatteryBlock::new);

    public BatteryBlock(Properties properties) { super(properties); }

    @Override protected MapCodec<BatteryBlock> codec() { return CODEC; }

    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BatteryBlockEntity(pos, state);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof BatteryBlockEntity battery) {
            player.displayClientMessage(Component.translatable("message." + JonaCraftIndustry.MOD_ID + ".battery.status",
                    battery.stored(), ElectricNet.BATTERY_CAPACITY), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.battery").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.battery.2").withStyle(ChatFormatting.GRAY));
    }
}
