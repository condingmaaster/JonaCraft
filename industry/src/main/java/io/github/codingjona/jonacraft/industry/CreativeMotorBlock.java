package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.industry.logic.CreativeMotorRule;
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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/**
 * Creative-only test motor: a rotation source with a settable power, for trying machines without building a
 * water channel. Right-click with an empty hand cycles 4 / 8 / 16 / 32 / off, sneaking cycles backwards; the
 * value is shown in the action bar and kept in the block state ({@link #SETTING}, saved with the world).
 *
 * <p>Network connection: a source needs an axis, so the motor drives the line along one axis like a water
 * wheel's axle ({@link #AXIS}, set from the face it is placed against, like a log): shafts and machine faces
 * on its two ends on that axis connect, the other four faces do not. It has no recipe and no loot table, so
 * nothing in survival gives it; it is listed in the creative tab only.
 */
public final class CreativeMotorBlock extends Block implements EntityBlock, RotationPart {
    public static final MapCodec<CreativeMotorBlock> CODEC = simpleCodec(CreativeMotorBlock::new);
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;
    public static final IntegerProperty SETTING = IntegerProperty.create("setting", 0, CreativeMotorRule.SETTINGS - 1);

    public CreativeMotorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.X).setValue(SETTING, CreativeMotorRule.DEFAULT));
    }

    @Override protected MapCodec<CreativeMotorBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, SETTING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(AXIS, context.getClickedFace().getAxis());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        if ((rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90)
                && state.getValue(AXIS) != Direction.Axis.Y) {
            return state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
        }
        return state;
    }

    @Override public RotationNetwork.Part rotationPart(BlockState state) {
        return RotationNetwork.Part.source(RotationPart.axisIndex(state.getValue(AXIS)));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CreativeMotorBlockEntity(pos, state);
    }

    @SuppressWarnings("unchecked")
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != JonaCraftIndustry.CREATIVE_MOTOR_ENTITY) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<CreativeMotorBlockEntity>) CreativeMotorBlockEntity::serverTick;
    }

    /**
     * Empty main hand: next setting (previous while sneaking), shown in the action bar and sent to the line at
     * once. Only creative-mode players change it; anyone else just reads the current setting.
     */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide && !player.isCreative()) {
            player.displayClientMessage(settingText(state), true);   // only creative players change it; others read it
        } else if (!level.isClientSide) {
            BlockState next = state.setValue(SETTING, CreativeMotorRule.cycle(state.getValue(SETTING), player.isShiftKeyDown()));
            level.setBlock(pos, next, Block.UPDATE_ALL);
            if (level.getBlockEntity(pos) instanceof CreativeMotorBlockEntity motor) motor.send(level, pos, next);
            player.displayClientMessage(settingText(next), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** "Creative motor: power 8" or "Creative motor: off". */
    static Component settingText(BlockState state) {
        int power = CreativeMotorRule.power(state.getValue(SETTING));
        return power > 0
                ? Component.translatable("message." + JonaCraftIndustry.MOD_ID + ".creative_motor.power", power)
                : Component.translatable("message." + JonaCraftIndustry.MOD_ID + ".creative_motor.off");
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.creative_motor").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.creative_motor.use").withStyle(ChatFormatting.GRAY));
    }
}
