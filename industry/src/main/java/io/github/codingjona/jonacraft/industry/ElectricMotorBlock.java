package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.industry.logic.ElectricNet;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/** Electric motor: a rotation source along its axis driven by the energy the network grants it (see {@link ElectricNet}). */
public final class ElectricMotorBlock extends Block implements EntityBlock, RotationPart, ElectricPart {
    public static final MapCodec<ElectricMotorBlock> CODEC = simpleCodec(ElectricMotorBlock::new);
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;

    public ElectricMotorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.X));
    }

    @Override protected MapCodec<ElectricMotorBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(AXIS, context.getClickedFace().getAxis());
    }

    @Override public RotationNetwork.Part rotationPart(BlockState state) {
        return RotationNetwork.Part.source(RotationPart.axisIndex(state.getValue(AXIS)));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ElectricMotorBlockEntity(pos, state);
    }

    @SuppressWarnings("unchecked")
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != JonaCraftIndustry.ELECTRIC_MOTOR_ENTITY) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<ElectricMotorBlockEntity>) ElectricMotorBlockEntity::serverTick;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ElectricMotorBlockEntity motor) {
            long now = level.getGameTime();
            player.displayClientMessage(Component.translatable("message." + JonaCraftIndustry.MOD_ID + ".electric_motor.status",
                    motor.energy(now), ElectricNet.MOTOR_DEMAND, motor.power(now)), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.electric_motor").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.electric_motor.2").withStyle(ChatFormatting.GRAY));
    }
}
