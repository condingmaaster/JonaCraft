package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Open wooden frame holding three crossed axles with gears. It passes rotation to all six sides, so shaft
 * lines can turn corners and branch; see {@link RotationNetwork} for how the power is shared. It has no
 * orientation and no settings. The frame is the block model; the axles and gears are drawn by the block
 * entity renderer.
 */
public final class GearboxBlock extends Block implements EntityBlock, RotationPart {
    public static final MapCodec<GearboxBlock> CODEC = simpleCodec(GearboxBlock::new);

    public GearboxBlock(Properties properties) { super(properties); }

    @Override protected MapCodec<GearboxBlock> codec() { return CODEC; }

    @Override public RotationNetwork.Part rotationPart(BlockState state) { return RotationNetwork.Part.GEARBOX; }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ShaftBlockEntity(JonaCraftIndustry.GEARBOX_ENTITY, pos, state);
    }

    @SuppressWarnings("unchecked")
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != JonaCraftIndustry.GEARBOX_ENTITY) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<ShaftBlockEntity>) ShaftBlockEntity::serverTick;
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.gearbox").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.gearbox.split").withStyle(ChatFormatting.GRAY));
    }
}
