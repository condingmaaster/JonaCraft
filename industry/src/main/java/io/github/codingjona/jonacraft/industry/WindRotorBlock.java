package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import io.github.codingjona.jonacraft.industry.logic.WindRule;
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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/**
 * A rotor with four blades turning in the wind: a rotation source along a horizontal axis whose shafts and machine
 * faces on its two ends connect (like the creative motor's axle). Its power comes from {@link WindRule}; empty-hand
 * use shows what it measures. The blades turn in the plane across the axis, so that plane should be free.
 */
public final class WindRotorBlock extends Block implements EntityBlock, RotationPart {
    public static final MapCodec<WindRotorBlock> CODEC = simpleCodec(WindRotorBlock::new);
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;

    public WindRotorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.X));
    }

    @Override protected MapCodec<WindRotorBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction.Axis clicked = context.getClickedFace().getAxis();
        // Placed against a side wall the axle runs into the wall; on floor or ceiling it follows the player's look.
        return defaultBlockState().setValue(AXIS, clicked.isHorizontal() ? clicked : context.getHorizontalDirection().getAxis());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        if (rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90) {
            return state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
        }
        return state;
    }

    @Override public RotationNetwork.Part rotationPart(BlockState state) {
        return RotationNetwork.Part.source(RotationPart.axisIndex(state.getValue(AXIS)));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WindRotorBlockEntity(pos, state);
    }

    @SuppressWarnings("unchecked")
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != JonaCraftIndustry.WIND_ROTOR_ENTITY) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<WindRotorBlockEntity>) WindRotorBlockEntity::serverTick;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof WindRotorBlockEntity rotor) {
            player.displayClientMessage(statusText(rotor), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    static Component statusText(WindRotorBlockEntity rotor) {
        String base = "message." + JonaCraftIndustry.MOD_ID + ".wind_rotor.";
        if (rotor.wind() <= 0) return Component.translatable(base + "calm");
        if (rotor.power() <= 0) return Component.translatable(base + "blocked", rotor.free(), WindRule.CELLS);
        return Component.translatable(base + "power", rotor.power(), rotor.wind(), rotor.free(), WindRule.CELLS);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.wind_rotor").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.wind_rotor.2").withStyle(ChatFormatting.GRAY));
    }
}
