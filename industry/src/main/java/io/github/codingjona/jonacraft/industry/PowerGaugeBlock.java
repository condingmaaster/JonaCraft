package io.github.codingjona.jonacraft.industry;

import com.mojang.serialization.MapCodec;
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
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Power gauge: a small wooden housing with a dial, set into a shaft line. To the network it is a piece of
 * shaft along the axis across its front (like the machines' shaft faces), so it passes rotation on
 * unchanged and receives the same leases as a shaft. The needle shows the power on the line; using the
 * gauge with an empty hand prints the exact numbers in the action bar. It has no redstone output.
 */
public final class PowerGaugeBlock extends Block implements EntityBlock, RotationPart {
    public static final MapCodec<PowerGaugeBlock> CODEC = simpleCodec(PowerGaugeBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** Housing and dial, plus the axle stubs on the shaft axis. */
    private static final VoxelShape SHAPE_NS = Shapes.or(
            Block.box(3, 3, 3, 13, 13, 12),
            Block.box(0, 5, 5, 16, 11, 11));
    private static final VoxelShape SHAPE_EW = Shapes.or(
            Block.box(3, 3, 3, 12, 13, 13),
            Block.box(5, 5, 0, 11, 11, 16));
    private static final VoxelShape SHAPE_SOUTH = Shapes.or(
            Block.box(3, 3, 4, 13, 13, 13),
            Block.box(0, 5, 5, 16, 11, 11));
    private static final VoxelShape SHAPE_EAST = Shapes.or(
            Block.box(4, 3, 3, 13, 13, 13),
            Block.box(5, 5, 0, 11, 11, 16));

    public PowerGaugeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<PowerGaugeBlock> codec() { return CODEC; }

    /** The shaft axis: across the front, so the dial faces whoever placed it. */
    public static Direction.Axis shaftAxis(BlockState state) {
        return state.getValue(FACING).getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
    }

    @Override public RotationNetwork.Part rotationPart(BlockState state) {
        return RotationNetwork.Part.shaft(RotationPart.axisIndex(shaftAxis(state)));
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

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case SOUTH -> SHAPE_SOUTH;
            case EAST -> SHAPE_EAST;
            case WEST -> SHAPE_EW;
            default -> SHAPE_NS;
        };
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PowerGaugeBlockEntity(pos, state);
    }

    @SuppressWarnings("unchecked")
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != JonaCraftIndustry.POWER_GAUGE_ENTITY) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<PowerGaugeBlockEntity>) PowerGaugeBlockEntity::serverTick;
    }

    /** Empty main hand: the exact reading in the action bar. Anything held is used normally (placing shafts). */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PowerGaugeBlockEntity gauge) {
            player.displayClientMessage(gauge.readingText(), true);
            level.playSound(null, pos, JonaCraftIndustry.GAUGE_SOUND, SoundSource.BLOCKS, 0.5f,
                    0.95f + level.random.nextFloat() * 0.1f);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                          TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.power_gauge").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.jonacraft_industry.power_gauge.read").withStyle(ChatFormatting.GRAY));
    }
}
