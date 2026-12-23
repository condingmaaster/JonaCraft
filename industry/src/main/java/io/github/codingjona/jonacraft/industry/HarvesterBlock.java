package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.industry.logic.HarvestRule;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/** Mechanical harvester: a rotation consumer that harvests and replants the crops in front of it (see the block entity). */
public final class HarvesterBlock extends Block implements EntityBlock, RotationPart {
    public static final MapCodec<HarvesterBlock> CODEC = simpleCodec(HarvesterBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    public HarvesterBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<HarvesterBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    /** The shaft connects on the two sides of the machine, across its working direction. */
    @Override public RotationNetwork.Part rotationPart(BlockState state) {
        Direction.Axis facing = state.getValue(FACING).getAxis();
        return RotationNetwork.Part.consumer(RotationPart.axisIndex(
                facing == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HarvesterBlockEntity(pos, state);
    }

    @SuppressWarnings("unchecked")
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != JonaCraftIndustry.HARVESTER_ENTITY) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<HarvesterBlockEntity>) HarvesterBlockEntity::serverTick;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof HarvesterBlockEntity machine) {
            int power = machine.power(level.getGameTime());
            player.displayClientMessage(power < HarvestRule.MIN_POWER
                    ? Component.translatable("message." + JonaCraftIndustry.MOD_ID + ".harvester.slow", power, HarvestRule.MIN_POWER)
                    : Component.translatable("message." + JonaCraftIndustry.MOD_ID + ".harvester.running", power,
                            HarvestRule.period(power) / 20.0, machine.harvested()), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.harvester").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.harvester.2").withStyle(ChatFormatting.GRAY));
    }
}
