package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.industry.logic.IndustryIds;
import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Reduction gear: a 2:1 gear set into a shaft line. {@link #FACING} points to the side of its big wheel; the
 * shaft axis is the axis of that direction. To the network it is a gear part ({@link RotationNetwork.Part#gear}):
 * power passes through unchanged, but rotation that enters at the small wheel and leaves at the big one is one
 * gear stage higher (slower, stronger), the other way round one lower; see
 * {@link io.github.codingjona.jonacraft.industry.logic.GearStage}. Placed like the power gauge (across the
 * player's view, the big wheel on the right; looking steeply up or down it stands upright); using it with an
 * empty hand while sneaking flips it. Switched off in the config it is a plain shaft piece.
 */
public final class ReductionGearBlock extends Block implements EntityBlock, RotationPart {
    public static final MapCodec<ReductionGearBlock> CODEC = simpleCodec(ReductionGearBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    /** Looking more steeply than this (degrees from the horizon) places the gear upright. */
    private static final float UPRIGHT_PITCH = 70.0f;
    /** Housing around the wheels plus the axle stubs, per shaft axis. */
    private static final VoxelShape SHAPE_X = Shapes.or(Block.box(2, 3, 3, 14, 13, 13), Block.box(0, 5, 5, 16, 11, 11));
    private static final VoxelShape SHAPE_Y = Shapes.or(Block.box(3, 2, 3, 13, 14, 13), Block.box(5, 0, 5, 11, 16, 11));
    private static final VoxelShape SHAPE_Z = Shapes.or(Block.box(3, 3, 2, 13, 13, 14), Block.box(5, 5, 0, 11, 11, 16));

    public ReductionGearBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.EAST));
    }

    @Override protected MapCodec<ReductionGearBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    /** Across the view like the gauge, the big wheel to the player's right; upright when looking steeply. */
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Player player = context.getPlayer();
        if (player != null && Math.abs(player.getXRot()) > UPRIGHT_PITCH) {
            return defaultBlockState().setValue(FACING, Direction.UP);
        }
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getClockWise());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING).getAxis()) {
            case X -> SHAPE_X;
            case Y -> SHAPE_Y;
            case Z -> SHAPE_Z;
        };
    }

    /** The gear, or a plain shaft piece along the same axis while the feature is switched off. */
    @Override public RotationNetwork.Part rotationPart(BlockState state) {
        Direction facing = state.getValue(FACING);
        int axis = RotationPart.axisIndex(facing.getAxis());
        return IndustryConfig.features().enabled(IndustryIds.FEATURE_GEAR)
                ? RotationNetwork.Part.gear(axis, facing.getAxisDirection().getStep())
                : RotationNetwork.Part.shaft(axis);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ShaftBlockEntity(JonaCraftIndustry.REDUCTION_GEAR_ENTITY, pos, state);
    }

    @SuppressWarnings("unchecked")
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != JonaCraftIndustry.REDUCTION_GEAR_ENTITY) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<ShaftBlockEntity>) ShaftBlockEntity::serverTick;
    }

    /**
     * Empty main hand: sneaking flips the gear (the big wheel to the other side), otherwise the action bar says
     * which side is which. Anything held is used normally (placing shafts against it).
     */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide) {
            if (player.isShiftKeyDown()) {
                BlockState flipped = state.setValue(FACING, state.getValue(FACING).getOpposite());
                level.setBlock(pos, flipped, Block.UPDATE_ALL);
                level.playSound(null, pos, JonaCraftIndustry.GAUGE_SOUND, SoundSource.BLOCKS, 0.5f,
                        0.8f + level.random.nextFloat() * 0.1f);
                player.displayClientMessage(Component.translatable("message." + JonaCraftIndustry.MOD_ID + ".reduction_gear.flipped"), true);
            } else {
                player.displayClientMessage(Component.translatable("message." + JonaCraftIndustry.MOD_ID + ".reduction_gear.info"), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.reduction_gear").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.reduction_gear.flip").withStyle(ChatFormatting.GRAY));
    }
}
